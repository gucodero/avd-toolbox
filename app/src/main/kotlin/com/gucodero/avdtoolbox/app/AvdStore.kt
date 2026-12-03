package com.gucodero.avdtoolbox.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.gucodero.avdtoolbox.core.AppLog
import com.gucodero.avdtoolbox.core.Avd
import com.gucodero.avdtoolbox.core.AvdEdit
import com.gucodero.avdtoolbox.core.AvdFiles
import com.gucodero.avdtoolbox.core.NewAvdSpec
import com.gucodero.avdtoolbox.core.RunState
import com.gucodero.avdtoolbox.core.RunningInfo
import com.gucodero.avdtoolbox.core.Scanner
import com.gucodero.avdtoolbox.core.SdkPaths
import com.gucodero.avdtoolbox.core.Shell
import com.gucodero.avdtoolbox.core.SystemImage
import com.gucodero.avdtoolbox.platform.DesktopPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Paths

enum class LaunchMode(val args: List<String>) {
    NORMAL(emptyList()),
    COLD_BOOT(listOf("-no-snapshot-load")),
    HEADLESS(listOf("-no-window")),
}

data class Banner(val isError: Boolean, val text: String)

/** Estado de la app y acciones sobre los emuladores. Se usa desde el hilo de la interfaz. */
class AvdStore(
    val platform: DesktopPlatform = DesktopPlatform.current,
    private val prefs: AppPrefs = AppPrefs(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)

    var avds by mutableStateOf(emptyList<Avd>()); private set
    var running by mutableStateOf(emptyMap<String, RunningInfo>()); private set
    var images by mutableStateOf(emptyList<SystemImage>()); private set
    var loaded by mutableStateOf(false); private set
    var hasEmulator by mutableStateOf(true); private set
    var hasAdb by mutableStateOf(true); private set
    var banner by mutableStateOf<Banner?>(null)
    var needsPermission by mutableStateOf(false)

    var sdkPath by mutableStateOf(prefs.sdkPath ?: SdkPaths.defaultSdk.toString()); private set

    fun updateSdkPath(path: String) {
        val trimmed = path.trim()
        if (trimmed == sdkPath) return
        sdkPath = trimmed
        prefs.sdkPath = trimmed
        refresh()
    }

    val paths: SdkPaths get() = SdkPaths(Paths.get(sdkPath), SdkPaths.defaultAvdHome)
    val runningCount: Int get() = avds.count { state(it).isActive }

    val placement = WindowPlacement(platform.windows, prefs) {
        scope.launch { if (platform.windows?.isTrusted() == false) needsPermission = true }
    }
    var rememberPositions by mutableStateOf(placement.enabled); private set

    fun updateRememberPositions(value: Boolean) {
        placement.enabled = value
        rememberPositions = value
    }

    private sealed interface Transition {
        val since: Long
        data class Starting(override val since: Long = now()) : Transition
        data class Stopping(override val since: Long = now()) : Transition
        data class Restarting(override val since: Long = now()) : Transition
    }

    private var transitions by mutableStateOf(mapOf<String, Transition>())
    private var refreshing = false
    private var pendingRefresh = false
    private var knownSerials = mapOf<Long, String>()
    private var bootedSerials = setOf<String>()
    private val launched = mutableMapOf<String, Process>()

    init {
        val windows = platform.windows
        if (placement.enabled && windows != null && windows.needsPermission && !windows.isTrusted()) needsPermission = true
        AppLog.write("Accesibilidad: ${windows?.let { if (!it.needsPermission || it.isTrusted()) "concedido" else "falta" } ?: "no aplica"}")
        scope.launch {
            while (isActive) {
                refresh()
                delay(2_500)
            }
        }
    }

    // Estado

    fun state(avd: Avd): RunState {
        val info = running[avd.id]
        return when (transitions[avd.id]) {
            is Transition.Stopping -> RunState.STOPPING
            is Transition.Restarting -> RunState.RESTARTING
            is Transition.Starting -> when {
                info == null -> RunState.STARTING
                info.booted -> RunState.RUNNING
                else -> RunState.BOOTING
            }
            null -> when {
                info == null -> RunState.STOPPED
                info.booted -> RunState.RUNNING
                else -> RunState.BOOTING
            }
        }
    }

    fun refresh() {
        if (refreshing) { pendingRefresh = true; return }
        refreshing = true
        val paths = paths
        val launchedPids = launched.mapValues { it.value.pid() }
        val serials = knownSerials
        val booted = bootedSerials
        scope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                runCatching { Scanner.scan(paths, launchedPids, serials, booted) to (paths.hasEmulator to paths.hasAdb) }
            }
            refreshing = false
            snapshot.onSuccess { (s, tools) -> apply(s, tools.first, tools.second) }
            if (pendingRefresh) { pendingRefresh = false; refresh() }
        }
    }

    private fun apply(s: Scanner.Snapshot, emulator: Boolean, adb: Boolean) {
        if (avds != s.avds) avds = s.avds
        if (running != s.running) running = s.running
        if (images != s.images) images = s.images
        hasEmulator = emulator
        hasAdb = adb
        loaded = true
        knownSerials = s.running.values.mapNotNull { i -> i.serial?.let { i.pid to it } }.toMap()
        bootedSerials = s.running.values.filter { it.booted }.mapNotNull { it.serial }.toSet()
        placement.update(s.running)
        if (needsPermission && platform.windows?.isTrusted() == true) needsPermission = false

        val now = now()
        val next = transitions.toMutableMap()
        for ((id, t) in transitions) {
            val info = s.running[id]
            val age = now - t.since
            val done = when (t) {
                is Transition.Starting -> info?.booted == true || (info == null && age > 120_000)
                is Transition.Stopping -> info == null || age > 30_000
                is Transition.Restarting -> (age > 8_000 && info?.booted == true) || info == null || age > 180_000
            }
            if (done) next.remove(id)
        }
        if (next != transitions) transitions = next
    }

    private fun setTransition(id: String, t: Transition?) {
        transitions = if (t == null) transitions - id else transitions + (id to t)
    }

    // Acciones

    fun start(avd: Avd, mode: LaunchMode = LaunchMode.NORMAL) {
        val paths = paths
        if (!paths.hasEmulator) {
            banner = Banner(true, "No se encontró el emulador en ${paths.emulator}. Revisa la ruta del SDK en Ajustes.")
            return
        }
        if (running[avd.id] != null || launched[avd.id]?.isAlive == true) return

        val process = try {
            Files.createDirectories(avd.logPath.parent)
            ProcessBuilder(listOf(paths.emulator.toString(), "-avd", avd.id) + mode.args)
                .directory(paths.emulator.parent.toFile())
                .redirectInput(ProcessBuilder.Redirect.from(Shell.nullDevice()))
                .redirectErrorStream(true)
                .redirectOutput(avd.logPath.toFile())
                .apply { environment().apply { clear(); putAll(paths.environment) } }
                .start()
        } catch (e: Exception) {
            banner = Banner(true, "No se pudo iniciar el emulador: ${e.message}")
            return
        }
        launched[avd.id] = process
        setTransition(avd.id, Transition.Starting())
        refresh()

        process.onExit().thenAccept { p ->
            scope.launch {
                if (launched[avd.id] === p) launched.remove(avd.id)
                val t = transitions[avd.id]
                if (t is Transition.Starting) setTransition(avd.id, null)
                // 1–127: el emulador terminó con error; ≥128 es una señal (lo cerramos nosotros u otro proceso).
                val status = p.exitValue()
                if (status in 1..127 && t !is Transition.Stopping) {
                    val tail = withContext(Dispatchers.IO) { Scanner.lastErrorLine(avd.logPath) }
                    banner = Banner(true, "“${avd.displayName}” terminó con código $status." + (tail?.let { "\n$it" } ?: ""))
                }
                refresh()
            }
        }
    }

    fun stop(avd: Avd, force: Boolean = false) {
        val info = running[avd.id] ?: return
        setTransition(avd.id, Transition.Stopping())
        val paths = paths
        scope.launch {
            withContext(Dispatchers.IO) {
                var done = false
                if (!force && info.serial != null && paths.hasAdb) {
                    done = Shell.run(paths.adb, listOf("-s", info.serial!!, "emu", "kill"), 6, paths.environment).ok
                }
                if (!done) {
                    ProcessHandle.of(info.pid).ifPresent { if (force) it.destroyForcibly() else it.destroy() }
                }
            }
            refresh()
        }
    }

    /** Reinicio de Android dentro del emulador (como mantener pulsado el botón de encendido → Reiniciar). */
    fun restart(avd: Avd) {
        val info = running[avd.id] ?: return
        val serial = info.serial
        val paths = paths
        if (serial == null || !paths.hasAdb) { coldRestart(avd); return }
        setTransition(avd.id, Transition.Restarting())
        bootedSerials = bootedSerials - serial
        scope.launch {
            val r = withContext(Dispatchers.IO) { Shell.run(paths.adb, listOf("-s", serial, "reboot"), 10, paths.environment) }
            if (!r.ok) banner = Banner(true, "adb reboot falló: ${r.output.trim()}")
            refresh()
        }
    }

    /** Cierra el emulador y lo vuelve a abrir con arranque en frío. */
    fun coldRestart(avd: Avd) {
        val pid = running[avd.id]?.pid ?: return
        stop(avd)
        scope.launch {
            repeat(60) {
                delay(500)
                if (!Scanner.isAlive(pid)) {
                    running = running - avd.id
                    setTransition(avd.id, null)
                    start(avd, LaunchMode.COLD_BOOT)
                    return@launch
                }
            }
            banner = Banner(true, "“${avd.displayName}” no se detuvo a tiempo.")
        }
    }

    fun create(spec: NewAvdSpec, launchAfter: Boolean): Boolean {
        val paths = paths
        val id = try {
            AvdFiles.create(spec, paths, avds.map { it.id.lowercase() }.toSet())
        } catch (e: Exception) {
            banner = Banner(true, "No se pudo crear el dispositivo: ${e.message}")
            return false
        }
        banner = Banner(false, "Se creó “${spec.name}”.")
        scope.launch {
            val list = withContext(Dispatchers.IO) { Scanner.scanAvds(paths.avdHome) }
            avds = list
            if (launchAfter) list.firstOrNull { it.id == id }?.let { start(it) }
        }
        return true
    }

    fun update(avd: Avd, edit: AvdEdit): Boolean = try {
        AvdFiles.update(avd, edit)
        refresh()
        true
    } catch (e: Exception) {
        banner = Banner(true, "No se pudo guardar: ${e.message}")
        false
    }

    fun wipeData(avd: Avd) {
        if (running[avd.id] != null) return
        banner = try {
            AvdFiles.wipeData(avd)
            Banner(false, "Datos de “${avd.displayName}” borrados. El próximo arranque será como nuevo.")
        } catch (e: Exception) {
            Banner(true, "No se pudieron borrar los datos: ${e.message}")
        }
        refresh()
    }

    fun delete(avd: Avd) {
        if (running[avd.id] != null) return
        try {
            AvdFiles.delete(avd, paths.avdHome)
            placement.forget(avd.id)
            avds = avds.filter { it.id != avd.id }
        } catch (e: Exception) {
            banner = Banner(true, "No se pudo eliminar: ${e.message}")
        }
        refresh()
    }

    fun reveal(avd: Avd) = platform.reveal(avd.path)

    fun openLog(avd: Avd) {
        if (Files.exists(avd.logPath)) {
            platform.open(avd.logPath)
        } else {
            banner = Banner(false, "Aún no hay registro: solo existe para emuladores iniciados desde esta app.")
        }
    }

    fun openAvdFolder() = platform.open(paths.avdHome)

    // Inicio de sesión

    val autostartAvailable: Boolean get() = platform.autostart != null
    var launchAtLogin by mutableStateOf(platform.autostart?.isEnabled() == true); private set

    fun updateLaunchAtLogin(value: Boolean) {
        val autostart = platform.autostart ?: return
        try {
            autostart.setEnabled(value)
        } catch (e: Exception) {
            banner = Banner(true, "No se pudo cambiar el inicio automático: ${e.message}")
        }
        launchAtLogin = autostart.isEnabled()
    }

    private companion object {
        fun now() = System.currentTimeMillis()
    }
}
