package com.gucodero.avdtoolbox.core

import java.nio.file.Files
import java.nio.file.Path
import java.text.Normalizer
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.name

data class NewAvdSpec(
    val name: String,
    val profile: DeviceProfile,
    val image: SystemImage,
    val ramMB: Int,
    val storageGB: Int,
    val cores: Int,
    val showFrame: Boolean,
)

data class AvdEdit(
    val displayName: String,
    val ramMB: Int,
    val storageGB: Int,
    val cores: Int,
    val showFrame: Boolean,
)

class AvdException(message: String) : Exception(message)

/** Crear / editar / borrar AVDs escribiendo directamente sus archivos (no requiere avdmanager ni Java). */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
object AvdFiles {
    /** Identificador de archivo a partir del nombre visible: sin acentos ni símbolos y sin repetir. */
    fun makeId(name: String, existing: Set<String>): String {
        val ascii = Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        var id = ascii.map { if (it.isLetterOrDigit() && it.code < 128 || it in "._-") it else '_' }.joinToString("")
        while ("__" in id) id = id.replace("__", "_")
        id = id.trim('_')
        if (id.isEmpty()) id = "AVD"
        var candidate = id
        var n = 2
        while (candidate.lowercase() in existing) candidate = "${id}_${n++}"
        return candidate
    }

    /** Resolución de pantalla definida en el `layout` de un skin. */
    fun skinResolution(skinDir: Path): Pair<Int, Int>? {
        val text = runCatching { Files.readString(skinDir.resolve("layout")) }.getOrNull() ?: return null
        val display = text.indexOf("display")
        if (display < 0) return null
        val rest = text.substring(display + "display".length)
        fun value(key: String): Int? = Regex("\\b$key\\s+(\\d+)").find(rest)?.groupValues?.get(1)?.toIntOrNull()
        val w = value("width") ?: return null
        val h = value("height") ?: return null
        return w to h
    }

    fun create(spec: NewAvdSpec, paths: SdkPaths, existingIds: Set<String>): String {
        val id = makeId(spec.name, existingIds)
        Files.createDirectories(paths.avdHome)
        val dir = paths.avdHome.resolve("$id.avd")
        val ini = paths.avdHome.resolve("$id.ini")
        if (dir.exists() || ini.exists()) throw AvdException("Ya existe un AVD con el identificador $id")
        Files.createDirectories(dir)

        try {
            val profile = spec.profile
            val image = spec.image
            var width = profile.width
            var height = profile.height
            var skinDir: Path? = null
            profile.skin?.let { skin ->
                val d = paths.skins.resolve(skin)
                if (Files.exists(d.resolve("layout"))) {
                    skinDir = d
                    skinResolution(d)?.let { (w, h) -> width = w; height = h }
                }
            }
            val landscape = width > height

            // Tarjeta SD (opcional, la crea mksdcard del propio emulador).
            var hasSD = false
            if (Files.isRegularFile(paths.mksdcard)) {
                hasSD = Shell.run(paths.mksdcard, listOf("-l", "", "512M", dir.resolve("sdcard.img").toString()), 30).ok
            }

            val c = mutableListOf(
                "AvdId" to id,
                "PlayStore.enabled" to image.playStore.toString(),
                "abi.type" to image.abi,
                "avd.ini.displayname" to spec.name,
                "avd.ini.encoding" to "UTF-8",
                "disk.dataPartition.size" to "${spec.storageGB}G",
                "fastboot.chosenSnapshotFile" to "",
                "fastboot.forceChosenSnapshotBoot" to "no",
                "fastboot.forceColdBoot" to "no",
                "fastboot.forceFastBoot" to "yes",
                "hw.accelerometer" to "yes",
                "hw.arc" to "false",
                "hw.audioInput" to "yes",
                "hw.battery" to "yes",
                "hw.camera.back" to "virtualscene",
                "hw.camera.front" to "emulated",
                "hw.cpu.arch" to image.cpuArch,
                "hw.cpu.ncore" to "${spec.cores}",
                "hw.dPad" to "no",
                "hw.device.manufacturer" to profile.manufacturer,
                "hw.device.name" to profile.id,
                "hw.gps" to "yes",
                "hw.gpu.enabled" to "yes",
                "hw.gpu.mode" to "auto",
                "hw.gyroscope" to "yes",
                "hw.initialOrientation" to if (landscape) "landscape" else "portrait",
                "hw.keyboard" to "yes",
                "hw.lcd.density" to "${profile.density}",
                "hw.lcd.height" to "$height",
                "hw.lcd.width" to "$width",
                "hw.mainKeys" to "no",
                "hw.ramSize" to "${spec.ramMB}",
                "hw.sdCard" to if (hasSD) "yes" else "no",
                "hw.sensors.light" to "yes",
                "hw.sensors.magnetic_field" to "yes",
                "hw.sensors.orientation" to "yes",
                "hw.sensors.pressure" to "yes",
                "hw.sensors.proximity" to "yes",
                "hw.trackBall" to "no",
                "image.sysdir.1" to image.relativePath,
                "runtime.network.latency" to "none",
                "runtime.network.speed" to "full",
            )
            if (hasSD) c += "sdcard.size" to "512M"
            c += "showDeviceFrame" to if (spec.showFrame && skinDir != null) "yes" else "no"
            c += "skin.dynamic" to "yes"
            skinDir?.let {
                c += "skin.name" to it.name
                c += "skin.path" to it.toString()
            }
            c += listOf(
                "tag.display" to image.tagDisplays.firstOrNull().orEmpty(),
                "tag.displaynames" to image.tagDisplays.joinToString(","),
                "tag.id" to (image.tagIds.firstOrNull() ?: "default"),
                "tag.ids" to image.tagIds.joinToString(","),
                "target" to image.platformDir,
                "vm.heapSize" to if (profile.kind == DeviceKind.TABLET) "512" else "256",
            )
            IniFile.of(*c.toTypedArray()).write(dir.resolve("config.ini"))

            IniFile.of(
                "avd.ini.encoding" to "UTF-8",
                "path" to dir.toString(),
                "path.rel" to "avd/$id.avd",
                "target" to image.platformDir,
            ).write(ini)
        } catch (e: Exception) {
            runCatching { dir.deleteRecursively() }
            runCatching { Files.deleteIfExists(ini) }
            throw e
        }
        return id
    }

    fun update(avd: Avd, edit: AvdEdit) {
        val ini = IniFile.read(avd.configPath)
        ini["avd.ini.displayname"] = edit.displayName
        ini["hw.ramSize"] = "${edit.ramMB}"
        ini["disk.dataPartition.size"] = "${edit.storageGB}G"
        ini["hw.cpu.ncore"] = "${edit.cores}"
        ini["showDeviceFrame"] = if (edit.showFrame) "yes" else "no"
        ini.write(avd.configPath)
    }

    /** Restablece el estado de fábrica: borra datos de usuario, caché y snapshots. */
    fun wipeData(avd: Avd) {
        val names = listOf(
            "userdata-qemu.img", "userdata-qemu.img.qcow2", "cache.img", "cache.img.qcow2",
            "snapshots", "bootcompleted.ini", "multiinstance.lock", "hardware-qemu.ini.lock",
        )
        for (name in names) {
            val p = avd.path.resolve(name)
            if (p.isDirectory()) p.deleteRecursively() else Files.deleteIfExists(p)
        }
    }

    fun delete(avd: Avd, avdHome: Path) {
        avd.path.deleteRecursively()
        Files.deleteIfExists(avdHome.resolve("${avd.id}.ini"))
        runCatching { Files.deleteIfExists(avd.logPath) }
    }
}
