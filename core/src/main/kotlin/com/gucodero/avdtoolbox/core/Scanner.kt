package com.gucodero.avdtoolbox.core

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.text.Collator
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension

/** Lectura del estado del disco y de los procesos. Todo es bloqueante: llamar fuera del hilo de la interfaz. */
object Scanner {
    data class Snapshot(
        val avds: List<Avd>,
        val running: Map<String, RunningInfo>,
        val images: List<SystemImage>,
    )

    /**
     * @param launched emuladores iniciados desde la app (id del AVD → pid del proceso lanzado). En Windows
     *   Java no ve los argumentos de otros procesos, así que es la única forma de verlos mientras arrancan.
     * @param knownSerials seriales ya conocidos por pid (evita preguntar a adb en cada refresco).
     * @param bootedSerials seriales que ya terminaron de arrancar.
     */
    fun scan(
        paths: SdkPaths,
        launched: Map<String, Long> = emptyMap(),
        knownSerials: Map<Long, String> = emptyMap(),
        bootedSerials: Set<String> = emptySet(),
    ): Snapshot = Snapshot(
        avds = scanAvds(paths.avdHome),
        running = scanRunning(paths, launched, knownSerials, bootedSerials),
        images = scanImages(paths),
    )

    // AVDs

    private val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }

    fun scanAvds(home: Path): List<Avd> {
        val entries = runCatching { home.listDirectoryEntries("*.ini") }.getOrDefault(emptyList())
        val result = mutableListOf<Avd>()
        for (ini in entries) {
            val id = ini.nameWithoutExtension
            val meta = IniFile.read(ini).values
            var dir = home.resolve("$id.avd")
            val metaPath = meta["path"]?.let { runCatching { Paths.get(it) }.getOrNull() }
            if (metaPath != null && metaPath.exists()) {
                dir = metaPath
            } else {
                meta["path.rel"]?.let { rel -> home.parent?.resolve(rel)?.let { dir = it } }
            }
            if (!dir.isDirectory()) continue
            val config = IniFile.read(dir.resolve("config.ini")).values.toMutableMap()
            if (config["target"] == null) meta["target"]?.let { config["target"] = it }
            val name = config["avd.ini.displayname"] ?: id.replace('_', ' ')
            result += Avd(id, name, dir, config, diskUsage(dir))
        }
        return result.sortedWith { a, b -> collator.compare(a.displayName, b.displayName) }
    }

    /** Espacio ocupado en disco. Las imágenes del emulador son dispersas: `du` da el tamaño real. */
    fun diskUsage(dir: Path): Long {
        if (Host.os != Os.WINDOWS) {
            val r = Shell.run(listOf("du", "-sk", dir.toString()), timeoutSeconds = 10)
            r.output.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull()?.let { if (r.ok) return it * 1024 }
        }
        return runCatching {
            Files.walk(dir).use { s -> s.filter { Files.isRegularFile(it) }.mapToLong { Files.size(it) }.sum() }
        }.getOrDefault(0)
    }

    // Imágenes de sistema

    fun scanImages(paths: SdkPaths): List<SystemImage> {
        fun dirs(p: Path) = runCatching { p.listDirectoryEntries().filter { it.isDirectory() && !it.name.startsWith(".") } }
            .getOrDefault(emptyList())

        val images = mutableListOf<SystemImage>()
        for (platform in dirs(paths.systemImages)) {
            for (tag in dirs(platform)) {
                for (abiDir in dirs(tag)) {
                    val props = IniFile.read(abiDir.resolve("source.properties")).values
                    if (props.isEmpty() || !abiDir.resolve("system.img").exists()) continue
                    // "36" + CodeName opcional; algunos SDK guardan "37.0".
                    val api = props["AndroidVersion.ApiLevel"]?.let { level ->
                        if (level.endsWith(".0") && !platform.name.endsWith(".0")) level.dropLast(2) else level
                    } ?: platform.name.removePrefix("android-")
                    images += SystemImage(
                        relativePath = "system-images/${platform.name}/${tag.name}/${abiDir.name}/",
                        platformDir = platform.name,
                        api = api,
                        tagIds = (props["SystemImage.TagId"] ?: tag.name).split(','),
                        tagDisplays = (props["SystemImage.TagDisplay"] ?: tag.name).split(','),
                        abi = props["SystemImage.Abi"] ?: abiDir.name,
                    )
                }
            }
        }
        return images.sortedWith(
            compareByDescending<SystemImage> { it.api.toDoubleOrNull() ?: 0.0 }.thenBy { it.relativePath },
        )
    }

    // Emuladores en ejecución

    /** Una instancia del emulador según su archivo de descubrimiento `pid_<PID>.ini`. */
    data class Discovered(val pid: Long, val avdId: String, val serial: String?)

    fun discover(): List<Discovered> = SdkPaths.discoveryDirs.flatMap { dir ->
        runCatching { dir.listDirectoryEntries("pid_*.ini") }.getOrDefault(emptyList()).mapNotNull { file ->
            val pid = file.nameWithoutExtension.removePrefix("pid_").toLongOrNull() ?: return@mapNotNull null
            if (!isAlive(pid)) return@mapNotNull null
            val v = IniFile.read(file).values
            val avd = v["avd.id"] ?: v["avd.name"] ?: return@mapNotNull null
            Discovered(pid, avd, v["port.serial"]?.let { "emulator-$it" })
        }
    }

    fun isAlive(pid: Long): Boolean = ProcessHandle.of(pid).map { it.isAlive }.orElse(false)

    /** Procesos del emulador con `-avd <id>` en la línea de comandos (macOS y Linux; en Windows no se ven). */
    fun emulatorProcesses(): Map<String, Long> {
        val pids = mutableMapOf<String, Long>()
        ProcessHandle.allProcesses().forEach { p ->
            val info = p.info()
            val command = info.command().orElse("")
            val isQemu = "qemu-system" in command
            if (!isQemu && !command.substringAfterLast('/').substringAfterLast('\\').startsWith("emulator")) return@forEach
            val args = info.arguments().orElse(null)?.toList()
                ?: info.commandLine().orElse("").split(' ').filter { it.isNotEmpty() }
            val i = args.indexOf("-avd")
            if (i < 0 || i + 1 >= args.size) return@forEach
            val avd = args[i + 1]
            // Preferimos el proceso qemu (el que realmente ejecuta la VM y tiene la ventana).
            if (pids[avd] == null || isQemu) pids[avd] = p.pid()
        }
        return pids
    }

    fun scanRunning(
        paths: SdkPaths,
        launched: Map<String, Long>,
        knownSerials: Map<Long, String>,
        bootedSerials: Set<String>,
    ): Map<String, RunningInfo> {
        // 1. Procesos: archivos de descubrimiento, línea de comandos y los que lanzamos nosotros.
        val pids = mutableMapOf<String, Long>()
        val serialByAvd = mutableMapOf<String, String>()
        for (d in discover()) {
            pids[d.avdId] = d.pid
            d.serial?.let { serialByAvd[d.avdId] = it }
        }
        for ((avd, pid) in emulatorProcesses()) pids.putIfAbsent(avd, pid)
        for ((avd, pid) in launched) if (isAlive(pid)) pids.putIfAbsent(avd, pid)
        if (pids.isEmpty()) return emptyMap()

        // 2. Serial adb ya conocido.
        for ((avd, pid) in pids) if (avd !in serialByAvd) knownSerials[pid]?.let { serialByAvd[avd] = it }

        // 3. Si falta alguno, preguntamos a adb.
        val hasAdb = paths.hasAdb
        if (hasAdb && pids.keys.any { it !in serialByAvd }) {
            val devices = Shell.run(paths.adb, listOf("devices"), 8, paths.environment)
            val serials = devices.output.lines()
                .mapNotNull { it.split('\t', ' ').firstOrNull()?.takeIf { s -> s.startsWith("emulator-") } }
            for (serial in serials) {
                if (serial in serialByAvd.values) continue
                val r = Shell.run(paths.adb, listOf("-s", serial, "emu", "avd", "name"), 4, paths.environment)
                val name = r.output.lines().firstOrNull()?.trim()
                if (name != null && name in pids) serialByAvd[name] = serial
            }
        }

        // 4. ¿Terminó de arrancar Android?
        return pids.mapValues { (avd, pid) ->
            val serial = serialByAvd[avd]
            val booted = when {
                !hasAdb -> true
                serial == null -> false
                serial in bootedSerials -> true
                else -> Shell.run(
                    paths.adb, listOf("-s", serial, "shell", "getprop", "sys.boot_completed"), 4, paths.environment,
                ).output.trim() == "1"
            }
            RunningInfo(pid, serial, booted)
        }
    }

    /** Última línea de error del registro del emulador (para explicar por qué se cerró). */
    fun lastErrorLine(log: Path): String? {
        val text = runCatching { String(Files.readAllBytes(log), Charsets.UTF_8) }.getOrNull() ?: return null
        val lines = text.lines().filter { it.isNotBlank() }
        val error = lines.lastOrNull { "ERROR" in it || "FATAL" in it || "PANIC" in it }
        return (error ?: lines.lastOrNull())?.take(220)
    }
}
