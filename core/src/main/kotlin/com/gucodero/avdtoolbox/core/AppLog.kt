package com.gucodero.avdtoolbox.core

import java.io.PrintWriter
import java.io.StringWriter
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Registro de la propia app (`app.log`, junto a los registros de los emuladores). Guarda los errores que
 * no se muestran en la interfaz. Se recorta al pasar de 1 MB.
 */
object AppLog {
    val path = SdkPaths.logsDir.resolve("app.log")
    private val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    @Synchronized
    fun write(message: String, error: Throwable? = null) {
        runCatching {
            Files.createDirectories(path.parent)
            if (Files.exists(path) && Files.size(path) > 1_000_000) Files.delete(path)
            val trace = error?.let { e -> StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString() }.orEmpty()
            Files.writeString(
                path, "${LocalDateTime.now().format(time)} $message\n$trace",
                StandardOpenOption.CREATE, StandardOpenOption.APPEND,
            )
        }
    }
}
