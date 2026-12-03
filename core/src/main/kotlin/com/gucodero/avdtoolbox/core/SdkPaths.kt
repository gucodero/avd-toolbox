package com.gucodero.avdtoolbox.core

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** Rutas del Android SDK y del directorio de AVDs. */
data class SdkPaths(val sdk: Path, val avdHome: Path) {
    val emulator: Path get() = sdk.resolve("emulator").resolve(Host.exe("emulator"))
    val adb: Path get() = sdk.resolve("platform-tools").resolve(Host.exe("adb"))
    val mksdcard: Path get() = sdk.resolve("emulator").resolve(Host.exe("mksdcard"))
    val systemImages: Path get() = sdk.resolve("system-images")
    val skins: Path get() = sdk.resolve("skins")

    val hasEmulator: Boolean get() = isExecutable(emulator)
    val hasAdb: Boolean get() = isExecutable(adb)

    /** Variables de entorno que se pasan al emulador y a adb. */
    val environment: Map<String, String>
        get() = Host.env + mapOf(
            "ANDROID_HOME" to sdk.toString(),
            "ANDROID_SDK_ROOT" to sdk.toString(),
            "ANDROID_AVD_HOME" to avdHome.toString(),
        )

    companion object {
        /** Ubicaciones habituales del SDK en cada sistema, en orden de preferencia. */
        fun candidates(): List<Path> {
            val env = Host.env
            val fromEnv = listOfNotNull(env["ANDROID_HOME"], env["ANDROID_SDK_ROOT"])
                .filter { it.isNotBlank() }
                .map { Paths.get(it) }
            val usual = when (Host.os) {
                Os.MAC -> listOf(
                    Host.home.resolve("Library/Android/sdk"),
                    Paths.get("/opt/homebrew/share/android-commandlinetools"),
                    Paths.get("/usr/local/share/android-sdk"),
                )
                Os.WINDOWS -> listOf(
                    Host.localAppData().resolve("Android/Sdk"),
                    Paths.get("C:/Android/Sdk"),
                )
                Os.LINUX -> listOf(
                    Host.home.resolve("Android/Sdk"),
                    Host.home.resolve("Android/sdk"),
                    Paths.get("/opt/android-sdk"),
                    Paths.get("/usr/lib/android-sdk"),
                )
            }
            return fromEnv + usual
        }

        fun detectSdk(): Path? = candidates().firstOrNull { SdkPaths(it, it).hasEmulator }

        val defaultSdk: Path get() = detectSdk() ?: candidates().first()

        val defaultAvdHome: Path
            get() {
                val env = Host.env
                env["ANDROID_AVD_HOME"]?.takeIf { it.isNotBlank() }?.let { return Paths.get(it) }
                env["ANDROID_USER_HOME"]?.takeIf { it.isNotBlank() }?.let { return Paths.get(it).resolve("avd") }
                return Host.home.resolve(".android/avd")
            }

        /** Carpeta de registros de la app (uno por emulador). */
        val logsDir: Path
            get() = when (Host.os) {
                Os.MAC -> Host.home.resolve("Library/Logs/AVDToolbox")
                Os.WINDOWS -> Host.localAppData().resolve("AVDToolbox/Logs")
                Os.LINUX -> (Host.env["XDG_STATE_HOME"]?.takeIf { it.isNotBlank() }?.let(Paths::get)
                    ?: Host.home.resolve(".local/state")).resolve("avd-toolbox/logs")
            }

        /**
         * Carpetas donde el emulador publica un `pid_<PID>.ini` por cada instancia en ejecución
         * (con `avd.id` y `port.serial`). Son las mismas que lee Android Studio.
         */
        val discoveryDirs: List<Path>
            get() = when (Host.os) {
                Os.MAC -> listOf(Host.home.resolve("Library/Caches/TemporaryItems/avd/running"))
                Os.WINDOWS -> listOf(Host.localAppData().resolve("Temp/avd/running"))
                Os.LINUX -> listOfNotNull(
                    Host.env["XDG_RUNTIME_DIR"]?.takeIf { it.isNotBlank() }?.let { Paths.get(it, "avd/running") },
                    Paths.get("/tmp/android-${System.getProperty("user.name")}/avd/running"),
                )
            }

        private fun isExecutable(path: Path): Boolean =
            Files.isRegularFile(path) && (Host.os == Os.WINDOWS || Files.isExecutable(path))
    }
}
