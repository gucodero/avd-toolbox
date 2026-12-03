package com.gucodero.avdtoolbox.app

import com.gucodero.avdtoolbox.core.RunningInfo
import com.gucodero.avdtoolbox.core.Scanner
import com.gucodero.avdtoolbox.platform.WindowControl
import com.gucodero.avdtoolbox.platform.WindowFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Recuerda en qué pantalla y posición estaba la ventana de cada emulador y la restaura al abrirlo.
 *
 * El emulador no conserva bien su posición con varios monitores (sobre todo si están a la izquierda
 * o encima del principal, con coordenadas negativas): siempre vuelve a la pantalla principal.
 * Todo corre en un único hilo de fondo: en Linux cada consulta lanza `xdotool`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WindowPlacement(
    private val control: WindowControl?,
    private val prefs: AppPrefs,
    /** Se llama cuando hay una posición que restaurar pero falta el permiso del sistema. */
    private val onNeedsPermission: () -> Unit,
) {
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    private val saved: MutableMap<String, WindowFrame> = prefs.loadPositions().toMutableMap()

    /**
     * Emuladores ya gestionados. Si `protect` es true, la restauración no se pudo hacer y solo guardamos
     * cuando el usuario mueve la ventana (para no pisar la posición recordada).
     */
    private data class Tracked(val pid: Long, var protect: Boolean, var baseline: WindowFrame?, var since: Long = now())

    private val tracked = mutableMapOf<String, Tracked>()
    private val restoring = mutableSetOf<Long>()
    private var currentPids = mapOf<String, Long>()

    val available: Boolean get() = control != null

    var enabled: Boolean
        get() = prefs.rememberWindowPositions
        set(value) { prefs.rememberWindowPositions = value }

    fun forget(avdId: String) {
        scope.launch {
            saved.remove(avdId)
            prefs.savePosition(avdId, null)
        }
    }

    /** Se llama en cada refresco con los emuladores en ejecución. */
    fun update(running: Map<String, RunningInfo>) {
        val control = control ?: return
        if (!enabled) return
        scope.launch {
            currentPids = running.mapValues { it.value.pid }
            tracked.entries.removeAll { running[it.key]?.pid != it.value.pid }

            for ((avd, info) in running) {
                val t = tracked[avd]
                if (t != null) {
                    // Ya gestionado: guardamos la posición actual si cambió.
                    val frame = control.mainWindowFrame(info.pid) ?: continue
                    if (t.protect) {
                        // Primera posición vista: es donde la puso el emulador, no el usuario.
                        val baseline = t.baseline
                        if (baseline == null) { t.baseline = frame; t.since = now(); continue }
                        if (baseline.x == frame.x && baseline.y == frame.y) continue
                        // El emulador se recoloca solo al arrancar: esos movimientos no cuentan.
                        if (now() - t.since < 6_000) { t.baseline = frame; continue }
                        t.protect = false
                    }
                    if (saved[avd] != frame) {
                        saved[avd] = frame
                        prefs.savePosition(avd, frame)
                    }
                } else if (info.pid !in restoring) {
                    restoring += info.pid
                    launch { restore(control, avd, info.pid) }
                }
            }
        }
    }

    private suspend fun restore(control: WindowControl, avd: String, pid: Long) {
        var restored = false
        try {
            val target = saved[avd] ?: return
            if (!control.isVisibleOnSomeScreen(target)) return
            if (control.needsPermission && !control.isTrusted()) { onNeedsPermission(); return }

            // Esperar a que aparezca la ventana (hasta ~90 s: el arranque puede tardar).
            var appeared = false
            for (attempt in 0 until 360) {
                if (control.mainWindowFrame(pid) != null) { appeared = true; break }
                if (!Scanner.isAlive(pid)) return
                delay(250)
            }
            if (!appeared) return

            // El emulador se recoloca él mismo justo después de mostrarse: reintentamos hasta que se quede.
            delay(600)
            repeat(5) {
                control.move(pid, target.x, target.y)
                delay(700)
                val now = control.mainWindowFrame(pid)
                if (now != null && abs(now.x - target.x) < 4 && abs(now.y - target.y) < 4) {
                    restored = true
                    return
                }
            }
        } finally {
            restoring -= pid
            // El pid puede haber cambiado mientras tanto (en Windows primero vemos el lanzador).
            if (currentPids[avd] == pid) {
                // Si no se restauró, tomamos la posición actual como referencia para no sobrescribir lo guardado.
                val protect = !restored && saved[avd] != null
                tracked[avd] = Tracked(pid, protect, if (protect) control.mainWindowFrame(pid) else null)
            }
        }
    }

    private companion object {
        fun now() = System.currentTimeMillis()
    }
}
