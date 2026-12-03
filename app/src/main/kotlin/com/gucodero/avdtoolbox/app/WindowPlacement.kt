package com.gucodero.avdtoolbox.app

import com.gucodero.avdtoolbox.core.AppLog
import com.gucodero.avdtoolbox.core.RunningInfo
import com.gucodero.avdtoolbox.core.Scanner
import com.gucodero.avdtoolbox.platform.WindowControl
import com.gucodero.avdtoolbox.platform.WindowFrame
import kotlinx.coroutines.CoroutineExceptionHandler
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
    private val scope = CoroutineScope(
        SupervisorJob() + dispatcher + CoroutineExceptionHandler { _, e -> AppLog.write("Error en WindowPlacement", e) },
    )

    private val saved: MutableMap<String, WindowFrame> = prefs.loadPositions().toMutableMap()

    /**
     * Emuladores ya gestionados. Si `protect` es true, la restauración no se pudo hacer y solo guardamos
     * cuando el usuario mueve la ventana (para no pisar la posición recordada).
     */
    private data class Tracked(val pid: Long, var protect: Boolean, var baseline: WindowFrame?)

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
                        // La referencia es donde dejó la ventana el emulador al abrirse (ya estabilizada):
                        // la posición guardada solo se reemplaza cuando el usuario la mueve de ahí.
                        val baseline = t.baseline
                        if (baseline == null) { t.baseline = frame; continue }
                        if (baseline.x == frame.x && baseline.y == frame.y) continue
                        t.protect = false
                    }
                    if (saved[avd] != frame) {
                        saved[avd] = frame
                        prefs.savePosition(avd, frame)
                        AppLog.write("Posición guardada de $avd: $frame")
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
        var baseline: WindowFrame? = null
        try {
            val target = saved[avd] ?: return
            // Solo los emuladores recién abiertos: si ya estaba abierto al iniciar la app, se respeta
            // dónde está ahora (y esa pasa a ser su posición guardada).
            if (startedSecondsAgo(pid) > RECENT_SECONDS) return

            // Esperar a que aparezca la ventana (hasta ~90 s: el arranque puede tardar).
            var appeared = false
            for (attempt in 0 until 360) {
                if (control.mainWindowFrame(pid) != null) { appeared = true; break }
                if (!Scanner.isAlive(pid)) return
                delay(250)
            }
            if (!appeared) return
            // El emulador se recoloca él mismo justo después de mostrarse.
            delay(1_500)
            baseline = control.mainWindowFrame(pid)

            if (!control.isVisibleOnSomeScreen(target)) {
                AppLog.write("No se restaura $avd: $target ya no cae en ninguna pantalla")
                return
            }
            if (control.needsPermission && !control.isTrusted()) {
                AppLog.write("No se restaura $avd: falta el permiso de Accesibilidad")
                onNeedsPermission()
                return
            }
            // Reintentamos hasta que se quede (a veces el emulador la vuelve a mover).
            repeat(5) {
                control.move(pid, target.x, target.y)
                delay(700)
                val now = control.mainWindowFrame(pid)
                if (now != null && abs(now.x - target.x) < 4 && abs(now.y - target.y) < 4) {
                    restored = true
                    AppLog.write("Restaurado $avd en $target")
                    return
                }
            }
            AppLog.write("No se pudo mover $avd a $target")
        } finally {
            restoring -= pid
            // El pid puede haber cambiado mientras tanto (en Windows primero vemos el lanzador).
            if (currentPids[avd] == pid) {
                // Si había una posición guardada y no se pudo restaurar, no la pisamos con la posición inicial
                // del emulador: se reemplaza solo cuando el usuario mueve la ventana.
                val protect = !restored && saved[avd] != null && startedSecondsAgo(pid) <= RECENT_SECONDS + 120
                tracked[avd] = Tracked(pid, protect, if (protect) baseline ?: control.mainWindowFrame(pid) else null)
            }
        }
    }

    private fun startedSecondsAgo(pid: Long): Long =
        ProcessHandle.of(pid).flatMap { it.info().startInstant() }
            .map { java.time.Duration.between(it, java.time.Instant.now()).seconds }
            .orElse(0)

    private companion object {
        /** Un emulador abierto hace menos de esto se considera recién abierto (el arranque puede tardar). */
        const val RECENT_SECONDS = 120L
    }
}
