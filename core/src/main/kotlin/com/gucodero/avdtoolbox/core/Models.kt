package com.gucodero.avdtoolbox.core

import java.nio.file.Path
import kotlin.math.max
import kotlin.math.min

enum class DeviceKind {
    PHONE, FOLDABLE, TABLET, TV, WEAR, AUTOMOTIVE, DESKTOP, XR;

    companion object {
        fun detect(tags: String, deviceName: String, width: Int, height: Int, density: Int): DeviceKind {
            val t = tags.lowercase()
            val d = deviceName.lowercase()
            return when {
                "tv" in t || "tv" in d -> TV
                "wear" in t || "wear" in d -> WEAR
                "automotive" in t || "automotive" in d -> AUTOMOTIVE
                "xr" in t || "xr" in d -> XR
                "desktop" in t || "desktop" in d -> DESKTOP
                "fold" in d -> FOLDABLE
                "tablet" in d -> TABLET
                density > 0 && min(width, height) / (density / 160.0) >= 600 -> TABLET
                else -> PHONE
            }
        }
    }
}

object AndroidVersions {
    /** Nombre comercial a partir del nivel de API ("37.1" → "Android 17"). */
    fun name(api: String): String {
        val major = api.substringBefore('.').toIntOrNull() ?: 0
        val version = when (major) {
            37 -> "17"
            36 -> "16"
            35 -> "15"
            34 -> "14"
            33 -> "13"
            31, 32 -> "12"
            30 -> "11"
            29 -> "10"
            28 -> "9"
            26, 27 -> "8"
            24, 25 -> "7"
            23 -> "6"
            else -> null
        }
        return version?.let { "Android $it" } ?: "API $api"
    }
}

data class Avd(
    /** Nombre interno (AvdId), p. ej. "Pixel_9_API_37". */
    val id: String,
    val displayName: String,
    val path: Path,
    val config: Map<String, String>,
    val sizeOnDisk: Long,
) {
    val apiLevel: String
        get() {
            config["target"]?.takeIf { it.startsWith("android-") }?.let { return it.removePrefix("android-") }
            config["image.sysdir.1"]?.split('/', '\\')?.getOrNull(1)?.takeIf { it.startsWith("android-") }
                ?.let { return it.removePrefix("android-") }
            return "?"
        }

    val androidName: String get() = AndroidVersions.name(apiLevel)
    val abi: String get() = config["abi.type"].orEmpty()
    val deviceName: String get() = config["hw.device.name"].orEmpty()
    val width: Int get() = config["hw.lcd.width"]?.toIntOrNull() ?: 0
    val height: Int get() = config["hw.lcd.height"]?.toIntOrNull() ?: 0
    val density: Int get() = config["hw.lcd.density"]?.toIntOrNull() ?: 0
    val ramMB: Int get() = config["hw.ramSize"]?.filter(Char::isDigit)?.toIntOrNull() ?: 2048
    val cores: Int get() = config["hw.cpu.ncore"]?.toIntOrNull() ?: 2
    val playStore: Boolean get() = config["PlayStore.enabled"] == "true"
    val showsFrame: Boolean get() = config["showDeviceFrame"] != "no"
    val hasSkin: Boolean get() = config["skin.path"].let { !it.isNullOrEmpty() && it != "_no_skin" }

    /** Tamaño de la partición de datos en GB. */
    val storageGB: Int
        get() {
            val raw = config["disk.dataPartition.size"]?.uppercase() ?: return 6
            val number = raw.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 6.0
            return when {
                raw.endsWith("M") -> max(1, (number / 1024).toInt())
                raw.endsWith("K") || raw.endsWith("B") -> max(1, (number / 1024 / 1024 / 1024).toInt())
                else -> number.toInt()
            }
        }

    val kind: DeviceKind
        get() = DeviceKind.detect(config["tag.ids"] ?: config["tag.id"].orEmpty(), deviceName, width, height, density)

    val deviceLabel: String
        get() {
            DeviceProfile.all.firstOrNull { it.id == deviceName }?.let { return it.name }
            if (deviceName.isEmpty()) return "$width×$height"
            return deviceName.replace('_', ' ').split(' ').joinToString(" ") { w ->
                w.lowercase().replaceFirstChar { it.uppercase() }
            }
        }

    val configPath: Path get() = path.resolve("config.ini")
    val logPath: Path get() = SdkPaths.logsDir.resolve("$id.log")
}

data class RunningInfo(
    val pid: Long,
    /** Serial de adb, p. ej. "emulator-5554". */
    val serial: String?,
    val booted: Boolean,
)

enum class RunState(val label: String) {
    STOPPED("Detenido"),
    STARTING("Iniciando…"),
    BOOTING("Arrancando Android…"),
    RUNNING("En ejecución"),
    RESTARTING("Reiniciando…"),
    STOPPING("Deteniendo…");

    val isActive: Boolean get() = this != STOPPED
    val isTransient: Boolean get() = this == STARTING || this == BOOTING || this == RESTARTING || this == STOPPING
}

data class SystemImage(
    /** "system-images/android-37.1/google_apis_playstore_ps16k/arm64-v8a/" */
    val relativePath: String,
    /** "android-37.1" */
    val platformDir: String,
    /** "37.1" */
    val api: String,
    val tagIds: List<String>,
    val tagDisplays: List<String>,
    val abi: String,
) {
    val id: String get() = relativePath
    val playStore: Boolean get() = tagIds.any { "playstore" in it }
    val supportedOnHost: Boolean get() = if (Host.isArm64) abi.startsWith("arm64") else abi.startsWith("x86")
    val cpuArch: String
        get() = when (abi) {
            "arm64-v8a" -> "arm64"
            "armeabi-v7a" -> "arm"
            "x86" -> "x86"
            else -> "x86_64"
        }
    val flavor: String
        get() = when {
            playStore -> "Google Play"
            tagIds.any { it.startsWith("google_apis") } -> "Google APIs"
            else -> tagDisplays.firstOrNull() ?: "AOSP"
        }
    val label: String
        get() {
            val pageSize = if ("page_size_16kb" in tagIds) " · 16 KB" else ""
            return "${AndroidVersions.name(api)} (API $api) · $flavor$pageSize"
        }
    val kind: DeviceKind get() = DeviceKind.detect(tagIds.joinToString(","), "", 0, 0, 0)
}

data class DeviceProfile(
    /** hw.device.name */
    val id: String,
    val name: String,
    val manufacturer: String,
    val width: Int,
    val height: Int,
    val density: Int,
    val skin: String?,
    val kind: DeviceKind,
) {
    companion object {
        val custom = DeviceProfile("custom", "Personalizado", "Generic", 1080, 2400, 420, null, DeviceKind.PHONE)

        private fun google(id: String, name: String, w: Int, h: Int, dpi: Int, kind: DeviceKind = DeviceKind.PHONE) =
            DeviceProfile(id, name, "Google", w, h, dpi, id, kind)

        val all: List<DeviceProfile> = listOf(
            DeviceProfile("medium_phone", "Medium Phone", "Generic", 1080, 2400, 420, null, DeviceKind.PHONE),
            DeviceProfile("small_phone", "Small Phone", "Generic", 720, 1280, 320, null, DeviceKind.PHONE),
            google("pixel_10", "Pixel 10", 1080, 2424, 420),
            google("pixel_10_pro", "Pixel 10 Pro", 1280, 2856, 480),
            google("pixel_10_pro_xl", "Pixel 10 Pro XL", 1344, 2992, 480),
            google("pixel_10a", "Pixel 10a", 1080, 2424, 420),
            google("pixel_9", "Pixel 9", 1080, 2424, 420),
            google("pixel_9_pro", "Pixel 9 Pro", 1280, 2856, 480),
            google("pixel_9_pro_xl", "Pixel 9 Pro XL", 1344, 2992, 480),
            google("pixel_9a", "Pixel 9a", 1080, 2424, 420),
            google("pixel_8", "Pixel 8", 1080, 2400, 420),
            google("pixel_8_pro", "Pixel 8 Pro", 1344, 2992, 480),
            google("pixel_8a", "Pixel 8a", 1080, 2400, 420),
            google("pixel_7", "Pixel 7", 1080, 2400, 420),
            google("pixel_7_pro", "Pixel 7 Pro", 1440, 3120, 560),
            google("pixel_7a", "Pixel 7a", 1080, 2400, 420),
            google("pixel_6", "Pixel 6", 1080, 2400, 420),
            google("pixel_6_pro", "Pixel 6 Pro", 1440, 3120, 560),
            DeviceProfile("medium_tablet", "Medium Tablet", "Generic", 2560, 1600, 320, null, DeviceKind.TABLET),
            google("pixel_tablet", "Pixel Tablet", 2560, 1600, 320, DeviceKind.TABLET),
        )
    }
}
