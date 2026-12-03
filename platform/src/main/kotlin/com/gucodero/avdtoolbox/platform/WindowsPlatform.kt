package com.gucodero.avdtoolbox.platform

import com.gucodero.avdtoolbox.core.AppLog
import com.gucodero.avdtoolbox.core.Shell
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinReg
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import java.awt.Desktop
import java.nio.file.Path

internal class WindowsPlatform : DesktopPlatform {
    override val revealLabel = "Mostrar en el Explorador"

    override fun reveal(path: Path) {
        Shell.spawn("explorer.exe", "/select,$path")
    }

    override fun open(path: Path) {
        val ok = runCatching { Desktop.getDesktop().open(path.toFile()); true }.getOrDefault(false)
        if (!ok) Shell.spawn("explorer.exe", path.toString())
    }

    override val autostart: Autostart? by lazy {
        DesktopPlatform.installedExecutable?.let { WindowsRunKey(it) }
    }

    override val windows: WindowControl? by lazy {
        runCatching { WindowsWindowControl() }.onFailure { AppLog.write("No se pudo cargar el control de ventanas", it) }.getOrNull()
    }

    override val windowsUnavailableReason: String? get() = if (windows == null) "No se pudo cargar user32." else null
}

/** Inicio de sesión con un valor en HKCU\...\Run. */
private class WindowsRunKey(private val exe: Path) : Autostart {
    private val key = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    private val name = "AVD Toolbox"

    override fun isEnabled(): Boolean =
        runCatching { Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, key, name) }.getOrDefault(false)

    override fun setEnabled(enabled: Boolean) {
        if (enabled) {
            Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, key, name, "\"$exe\"")
        } else if (isEnabled()) {
            Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, key, name)
        }
    }
}

/**
 * Ventanas con Win32. Leer y mover usan las mismas coordenadas (píxeles físicos, porque la JVM es
 * consciente del DPI), así que no hace falta convertirlas.
 */
internal class WindowsWindowControl : WindowControl {
    private val user32 = User32.INSTANCE

    private fun mainWindow(pid: Long): Pair<WinDef.HWND, WindowFrame>? {
        var best: Pair<WinDef.HWND, WindowFrame>? = null
        user32.EnumWindows({ hwnd, _ ->
            val owner = IntByReference()
            user32.GetWindowThreadProcessId(hwnd, owner)
            if (owner.value.toLong() == pid && user32.IsWindowVisible(hwnd)) {
                val r = WinDef.RECT()
                if (user32.GetWindowRect(hwnd, r)) {
                    val frame = WindowFrame(r.left, r.top, r.right - r.left, r.bottom - r.top)
                    val current = best
                    if (frame.width > 120 && frame.height > 120 &&
                        (current == null || frame.width * frame.height > current.second.width * current.second.height)
                    ) {
                        best = hwnd to frame
                    }
                }
            }
            true
        }, null)
        return best
    }

    override fun mainWindowFrame(pid: Long): WindowFrame? = mainWindow(pid)?.second

    override fun move(pid: Long, x: Int, y: Int): Boolean {
        val (hwnd, _) = mainWindow(pid) ?: return false
        return user32.SetWindowPos(
            hwnd, null, x, y, 0, 0,
            WinUser.SWP_NOSIZE or WinUser.SWP_NOZORDER or SWP_NOACTIVATE,
        )
    }

    override fun isVisibleOnSomeScreen(frame: WindowFrame): Boolean {
        val top = WinDef.RECT().apply {
            left = frame.x + 40; right = frame.x + frame.width - 40
            this.top = frame.y; bottom = frame.y + 40
        }
        return user32.MonitorFromRect(top, MONITOR_DEFAULTTONULL) != null
    }

    private companion object {
        const val SWP_NOACTIVATE = 0x0010
        const val MONITOR_DEFAULTTONULL = 0
    }
}
