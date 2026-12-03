package com.gucodero.avdtoolbox.app

import com.gucodero.avdtoolbox.platform.WindowFrame
import java.util.prefs.Preferences

/**
 * Ajustes de la app. `java.util.prefs` los guarda donde corresponde en cada sistema
 * (plist en macOS, registro en Windows, ~/.java en Linux).
 */
class AppPrefs(private val root: Preferences = Preferences.userRoot().node("com/gucodero/avdtoolbox")) {
    var sdkPath: String?
        get() = root.get("sdkPath", null)
        set(value) {
            if (value == null) root.remove("sdkPath") else root.put("sdkPath", value)
            root.flush()
        }

    var rememberWindowPositions: Boolean
        get() = root.getBoolean("rememberWindowPositions", true)
        set(value) {
            root.putBoolean("rememberWindowPositions", value)
            root.flush()
        }

    private val positions: Preferences get() = root.node("windowPositions")

    fun loadPositions(): Map<String, WindowFrame> = runCatching {
        positions.keys().mapNotNull { id ->
            val v = positions.get(id, "").split(',').mapNotNull { it.trim().toIntOrNull() }
            if (v.size == 4) id to WindowFrame(v[0], v[1], v[2], v[3]) else null
        }.toMap()
    }.getOrDefault(emptyMap())

    fun savePosition(avdId: String, frame: WindowFrame?) {
        if (frame == null) positions.remove(avdId) else positions.put(avdId, "${frame.x},${frame.y},${frame.width},${frame.height}")
        runCatching { positions.flush() }
    }
}
