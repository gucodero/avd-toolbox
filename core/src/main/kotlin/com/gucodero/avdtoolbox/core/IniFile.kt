package com.gucodero.avdtoolbox.core

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Archivo .ini simple (clave=valor) que conserva el orden y las líneas desconocidas al reescribirlo. */
class IniFile(lines: List<String> = emptyList()) {
    private val lines = lines.toMutableList()

    val values: Map<String, String>
        get() = buildMap {
            for (line in lines) {
                val eq = line.indexOf('=')
                if (eq < 0) continue
                put(line.substring(0, eq).trim(), line.substring(eq + 1).trim())
            }
        }

    operator fun get(key: String): String? = values[key]

    operator fun set(key: String, value: String?) {
        val index = lines.indexOfFirst { line ->
            val eq = line.indexOf('=')
            eq >= 0 && line.substring(0, eq).trim() == key
        }
        when {
            index >= 0 && value != null -> lines[index] = "$key=$value"
            index >= 0 -> lines.removeAt(index)
            value != null -> lines.add("$key=$value")
        }
    }

    /** Escribe el archivo de forma atómica (temporal + renombrar). */
    fun write(path: Path) {
        val tmp = path.resolveSibling(".${path.fileName}.tmp")
        Files.writeString(tmp, lines.joinToString("\n") + "\n")
        Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        fun read(path: Path): IniFile {
            val text = runCatching { String(Files.readAllBytes(path), Charsets.UTF_8) }.getOrDefault("")
            return IniFile(text.lines().filter { it.isNotEmpty() })
        }

        fun of(vararg pairs: Pair<String, String>): IniFile = IniFile(pairs.map { "${it.first}=${it.second}" })
    }
}
