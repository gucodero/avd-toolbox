package com.gucodero.avdtoolbox.platform

import com.gucodero.avdtoolbox.core.Host
import com.gucodero.avdtoolbox.core.Shell
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

internal class LinuxPlatform : DesktopPlatform {
    override val revealLabel = "Mostrar en el gestor de archivos"

    override fun reveal(path: Path) {
        // Los gestores de archivos de escritorio (Nautilus, Dolphin, Nemo…) implementan FileManager1.
        val ok = Shell.run(
            listOf(
                "dbus-send", "--session", "--print-reply", "--dest=org.freedesktop.FileManager1",
                "/org/freedesktop/FileManager1", "org.freedesktop.FileManager1.ShowItems",
                "array:string:${path.toUri()}", "string:",
            ),
            timeoutSeconds = 3,
        ).ok
        if (!ok) open(if (Files.isDirectory(path)) path else path.parent)
    }

    override fun open(path: Path) {
        Shell.spawn("xdg-open", path.toString())
    }

    override val autostart: Autostart? by lazy {
        DesktopPlatform.installedExecutable?.let { XdgAutostart(it) }
    }

    private val isWayland: Boolean
        get() = Host.env["XDG_SESSION_TYPE"].equals("wayland", ignoreCase = true) ||
            (Host.env["WAYLAND_DISPLAY"] != null && Host.env["DISPLAY"] == null)

    private val hasXdotool: Boolean by lazy { Shell.run(listOf("xdotool", "version"), 3).ok }

    override val windows: WindowControl? by lazy {
        if (!isWayland && hasXdotool) XdotoolWindowControl() else null
    }

    override val windowsUnavailableReason: String?
        get() = when {
            windows != null -> null
            isWayland -> "Wayland no permite que una app mueva las ventanas de otra."
            else -> "Instala xdotool para recordar la posición de los emuladores."
        }
}

/** Inicio de sesión con un .desktop en ~/.config/autostart. */
private class XdgAutostart(private val exe: Path) : Autostart {
    private val file: Path
        get() = (Host.env["XDG_CONFIG_HOME"]?.takeIf { it.isNotBlank() }?.let(Paths::get)
            ?: Host.home.resolve(".config")).resolve("autostart/avd-toolbox.desktop")

    override fun isEnabled() = Files.exists(file)

    override fun setEnabled(enabled: Boolean) {
        if (!enabled) {
            Files.deleteIfExists(file)
            return
        }
        Files.createDirectories(file.parent)
        val quoted = "\"" + exe.toString().replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        Files.writeString(
            file,
            """
            [Desktop Entry]
            Type=Application
            Name=AVD Toolbox
            Comment=Gestor de emuladores Android
            Exec=$quoted
            X-GNOME-Autostart-enabled=true
            """.trimIndent() + "\n",
        )
    }
}

/** Ventanas en X11 con xdotool. */
internal class XdotoolWindowControl : WindowControl {
    private fun windowIds(pid: Long): List<String> =
        Shell.run(listOf("xdotool", "search", "--onlyvisible", "--pid", pid.toString()), 3)
            .output.lines().map { it.trim() }.filter { it.isNotEmpty() && it.all(Char::isDigit) }

    private fun geometry(id: String): WindowFrame? {
        val v = Shell.run(listOf("xdotool", "getwindowgeometry", "--shell", id), 3).output.lines()
            .mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1].trim() } }
            .toMap()
        return WindowFrame(
            v["X"]?.toIntOrNull() ?: return null,
            v["Y"]?.toIntOrNull() ?: return null,
            v["WIDTH"]?.toIntOrNull() ?: return null,
            v["HEIGHT"]?.toIntOrNull() ?: return null,
        )
    }

    private fun mainWindow(pid: Long): Pair<String, WindowFrame>? =
        windowIds(pid).mapNotNull { id -> geometry(id)?.let { id to it } }
            .filter { it.second.width > 120 && it.second.height > 120 }
            .maxByOrNull { it.second.width * it.second.height }

    override fun mainWindowFrame(pid: Long) = mainWindow(pid)?.second

    override fun move(pid: Long, x: Int, y: Int): Boolean {
        val (id, _) = mainWindow(pid) ?: return false
        return Shell.run(listOf("xdotool", "windowmove", id, x.toString(), y.toString()), 3).ok
    }
}
