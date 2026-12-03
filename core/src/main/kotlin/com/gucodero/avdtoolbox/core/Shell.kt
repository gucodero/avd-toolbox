package com.gucodero.avdtoolbox.core

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

object Shell {
    data class Result(val status: Int, val output: String) {
        val ok: Boolean get() = status == 0
    }

    /**
     * Ejecuta un comando y espera a que termine. La salida va a un archivo temporal (no a un pipe)
     * porque `adb` puede dejar un daemon que hereda el descriptor y bloquearía la lectura.
     */
    fun run(
        executable: Path,
        args: List<String>,
        timeoutSeconds: Long = 10,
        environment: Map<String, String>? = null,
    ): Result = run(listOf(executable.toString()) + args, timeoutSeconds, environment)

    fun run(command: List<String>, timeoutSeconds: Long = 10, environment: Map<String, String>? = null): Result {
        val out = try {
            Files.createTempFile("avdtoolbox-", ".out")
        } catch (e: Exception) {
            return Result(-1, "No se pudo crear archivo temporal: ${e.message}")
        }
        try {
            val builder = ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(out.toFile())
                .redirectInput(ProcessBuilder.Redirect.from(nullDevice()))
            if (environment != null) builder.environment().apply { clear(); putAll(environment) }
            val process = try {
                builder.start()
            } catch (e: Exception) {
                return Result(-1, e.message ?: e.toString())
            }
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroy()
                if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly()
                return Result(-2, "Tiempo de espera agotado")
            }
            val output = runCatching { String(Files.readAllBytes(out), Charsets.UTF_8) }.getOrDefault("")
            return Result(process.exitValue(), output)
        } finally {
            runCatching { Files.deleteIfExists(out) }
        }
    }

    fun nullDevice(): java.io.File = java.io.File(if (Host.os == Os.WINDOWS) "NUL" else "/dev/null")

    /** Lanza un comando sin esperar (abrir carpetas, archivos…). */
    fun spawn(vararg command: String): Boolean = runCatching {
        ProcessBuilder(*command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        true
    }.getOrDefault(false)
}
