package com.gucodero.avdtoolbox.platform

import com.gucodero.avdtoolbox.core.Host
import com.gucodero.avdtoolbox.core.AppLog
import com.gucodero.avdtoolbox.core.Shell
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.nio.file.Files
import java.nio.file.Path

internal class MacPlatform : DesktopPlatform {
    override val revealLabel = "Mostrar en Finder"

    override fun reveal(path: Path) {
        Shell.spawn("/usr/bin/open", "-R", path.toString())
    }

    override fun open(path: Path) {
        Shell.spawn("/usr/bin/open", path.toString())
    }

    override val autostart: Autostart? by lazy {
        val exe = DesktopPlatform.installedExecutable ?: return@lazy null
        // .../AVD Toolbox.app/Contents/MacOS/AVD Toolbox → .../AVD Toolbox.app
        val bundle = generateSequence(exe) { it.parent }.firstOrNull { it.fileName?.toString()?.endsWith(".app") == true }
        MacLaunchAgent(bundle ?: exe)
    }

    override val windows: WindowControl? by lazy {
        runCatching { MacWindowControl() }.onFailure { AppLog.write("No se pudo cargar el control de ventanas", it) }.getOrNull()
    }

    override val windowsUnavailableReason: String? get() = if (windows == null) "No se pudo cargar la API de ventanas de macOS." else null
}

/** Inicio de sesión con un LaunchAgent del usuario que abre la app. */
private class MacLaunchAgent(private val app: Path) : Autostart {
    private val plist = Host.home.resolve("Library/LaunchAgents/com.gucodero.avdtoolbox.plist")

    override fun isEnabled() = Files.exists(plist)

    override fun setEnabled(enabled: Boolean) {
        if (!enabled) {
            Files.deleteIfExists(plist)
            return
        }
        Files.createDirectories(plist.parent)
        val target = app.toString().replace("&", "&amp;").replace("<", "&lt;")
        Files.writeString(
            plist,
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
              <key>Label</key><string>com.gucodero.avdtoolbox</string>
              <key>ProgramArguments</key>
              <array>
                <string>/usr/bin/open</string>
                <string>-a</string>
                <string>$target</string>
              </array>
              <key>RunAtLoad</key><true/>
              <key>LimitLoadToSessionType</key><string>Aqua</string>
            </dict>
            </plist>
            """.trimIndent() + "\n",
        )
    }
}

// MARK: Ventanas (CoreGraphics para leer, Accesibilidad para mover)

@Suppress("FunctionName")
private interface CoreFoundation : Library {
    fun CFStringCreateWithCString(alloc: Pointer?, str: String, encoding: Int): Pointer
    fun CFArrayGetCount(array: Pointer): Long
    fun CFArrayGetValueAtIndex(array: Pointer, index: Long): Pointer?
    fun CFDictionaryGetValue(dict: Pointer, key: Pointer): Pointer?
    fun CFNumberGetValue(number: Pointer, type: Long, out: Pointer): Byte
    fun CFDictionaryCreate(
        alloc: Pointer?, keys: Array<Pointer>, values: Array<Pointer>, count: Long, keyCallBacks: Pointer?, valueCallBacks: Pointer?,
    ): Pointer
    fun CFRelease(ref: Pointer)
}

@Suppress("FunctionName")
private interface CoreGraphics : Library {
    fun CGWindowListCopyWindowInfo(option: Int, relativeToWindow: Int): Pointer?
}

@Suppress("FunctionName")
private interface ApplicationServices : Library {
    fun AXIsProcessTrusted(): Byte
    fun AXIsProcessTrustedWithOptions(options: Pointer?): Byte
    fun AXUIElementCreateApplication(pid: Int): Pointer?
    fun AXUIElementCopyAttributeValue(element: Pointer, attribute: Pointer, value: PointerByReference): Int
    fun AXUIElementSetAttributeValue(element: Pointer, attribute: Pointer, value: Pointer): Int
    fun AXValueCreate(type: Int, value: Pointer): Pointer?
    fun AXValueGetValue(value: Pointer, type: Int, out: Pointer): Byte
}

internal class MacWindowControl : WindowControl {
    private val cf = Native.load("CoreFoundation", CoreFoundation::class.java)
    private val cg = Native.load("CoreGraphics", CoreGraphics::class.java)
    private val ax = Native.load("ApplicationServices", ApplicationServices::class.java)
    private val cfLib = NativeLibrary.getInstance("CoreFoundation")

    private val keys = HashMap<String, Pointer>()

    /** CFString constante (se cachea y no se libera). */
    private fun str(s: String): Pointer = synchronized(keys) {
        keys.getOrPut(s) { cf.CFStringCreateWithCString(null, s, UTF8) }
    }

    override val needsPermission = true

    override fun isTrusted() = ax.AXIsProcessTrusted().toInt() != 0

    override fun requestTrust() {
        runCatching {
            val trueRef = cfLib.getGlobalVariableAddress("kCFBooleanTrue").getPointer(0)
            val dict = cf.CFDictionaryCreate(
                null, arrayOf(str("AXTrustedCheckOptionPrompt")), arrayOf(trueRef), 1,
                cfLib.getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks"),
                cfLib.getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks"),
            )
            ax.AXIsProcessTrustedWithOptions(dict)
            cf.CFRelease(dict)
        }
        Shell.spawn("/usr/bin/open", "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility")
    }

    private fun number(dict: Pointer, key: String): Double? {
        val value = cf.CFDictionaryGetValue(dict, str(key)) ?: return null
        val out = Memory(8)
        if (cf.CFNumberGetValue(value, K_CF_NUMBER_DOUBLE, out).toInt() == 0) return null
        return out.getDouble(0)
    }

    override fun mainWindowFrame(pid: Long): WindowFrame? {
        val list = cg.CGWindowListCopyWindowInfo(ON_SCREEN_ONLY or EXCLUDE_DESKTOP, 0) ?: return null
        try {
            var best: WindowFrame? = null
            for (i in 0 until cf.CFArrayGetCount(list)) {
                val info = cf.CFArrayGetValueAtIndex(list, i) ?: continue
                if (number(info, "kCGWindowOwnerPID")?.toLong() != pid) continue
                if (number(info, "kCGWindowLayer")?.toInt() != 0) continue
                val bounds = cf.CFDictionaryGetValue(info, str("kCGWindowBounds")) ?: continue
                val frame = WindowFrame(
                    x = number(bounds, "X")?.toInt() ?: continue,
                    y = number(bounds, "Y")?.toInt() ?: continue,
                    width = number(bounds, "Width")?.toInt() ?: continue,
                    height = number(bounds, "Height")?.toInt() ?: continue,
                )
                if (frame.width <= 120 || frame.height <= 120) continue
                if (best == null || frame.width * frame.height > best.width * best.height) best = frame
            }
            return best
        } finally {
            cf.CFRelease(list)
        }
    }

    /** Mueve la ventana más grande del proceso usando Accesibilidad. */
    override fun move(pid: Long, x: Int, y: Int): Boolean {
        val app = ax.AXUIElementCreateApplication(pid.toInt()) ?: return false
        try {
            val ref = PointerByReference()
            if (ax.AXUIElementCopyAttributeValue(app, str("AXWindows"), ref) != 0) return false
            val windows = ref.value ?: return false
            try {
                var best: Pointer? = null
                var bestArea = -1.0
                for (i in 0 until cf.CFArrayGetCount(windows)) {
                    val window = cf.CFArrayGetValueAtIndex(windows, i) ?: continue
                    val sizeRef = PointerByReference()
                    var area = 0.0
                    if (ax.AXUIElementCopyAttributeValue(window, str("AXSize"), sizeRef) == 0 && sizeRef.value != null) {
                        val size = Memory(16)
                        if (ax.AXValueGetValue(sizeRef.value, AX_VALUE_CGSIZE, size).toInt() != 0) {
                            area = size.getDouble(0) * size.getDouble(8)
                        }
                        cf.CFRelease(sizeRef.value)
                    }
                    if (area > bestArea) { best = window; bestArea = area }
                }
                val window = best ?: return false
                val point = Memory(16).apply { setDouble(0, x.toDouble()); setDouble(8, y.toDouble()) }
                val value = ax.AXValueCreate(AX_VALUE_CGPOINT, point) ?: return false
                val result = ax.AXUIElementSetAttributeValue(window, str("AXPosition"), value)
                cf.CFRelease(value)
                return result == 0
            } finally {
                cf.CFRelease(windows)
            }
        } finally {
            cf.CFRelease(app)
        }
    }

    private companion object {
        const val UTF8 = 0x08000100
        const val K_CF_NUMBER_DOUBLE = 13L
        const val ON_SCREEN_ONLY = 1
        const val EXCLUDE_DESKTOP = 1 shl 4
        const val AX_VALUE_CGPOINT = 1
        const val AX_VALUE_CGSIZE = 2
    }
}
