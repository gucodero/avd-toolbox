package com.gucodero.avdtoolbox.core

import java.nio.file.Path
import java.nio.file.Paths

enum class Os { MAC, WINDOWS, LINUX }

/** Datos del sistema en el que corre la app. */
object Host {
    val os: Os = System.getProperty("os.name").lowercase().let {
        when {
            it.contains("mac") || it.contains("darwin") -> Os.MAC
            it.contains("win") -> Os.WINDOWS
            else -> Os.LINUX
        }
    }

    val isArm64: Boolean = System.getProperty("os.arch").lowercase().let { it == "aarch64" || it == "arm64" }

    /** ABI de las imágenes de sistema que puede ejecutar este equipo. */
    val abi: String = if (isArm64) "arm64-v8a" else "x86_64"

    val home: Path = Paths.get(System.getProperty("user.home"))

    val cores: Int = Runtime.getRuntime().availableProcessors()

    val env: Map<String, String> = System.getenv()

    /** Nombre de un ejecutable en este sistema ("adb" → "adb.exe" en Windows). */
    fun exe(name: String): String = if (os == Os.WINDOWS) "$name.exe" else name

    /** %LOCALAPPDATA% en Windows. */
    fun localAppData(): Path =
        env["LOCALAPPDATA"]?.takeIf { it.isNotBlank() }?.let(Paths::get) ?: home.resolve("AppData/Local")
}
