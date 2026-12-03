package com.gucodero.avdtoolbox.platform

import com.gucodero.avdtoolbox.core.Host
import com.gucodero.avdtoolbox.core.Os
import java.nio.file.Path
import java.nio.file.Paths

/** Lo que depende del sistema operativo. Cada sistema tiene su implementación. */
interface DesktopPlatform {
    /** Texto de la acción "mostrar en el gestor de archivos" ("Mostrar en Finder"…). */
    val revealLabel: String

    /** Abre el gestor de archivos con el archivo o carpeta seleccionado. */
    fun reveal(path: Path)

    /** Abre un archivo o carpeta con la aplicación predeterminada. */
    fun open(path: Path)

    /** Abrir al iniciar sesión; `null` si no se puede (p. ej. al ejecutar desde Gradle, sin instalar). */
    val autostart: Autostart?

    /** Control de las ventanas de otros procesos; `null` si el sistema no lo permite. */
    val windows: WindowControl?

    /** Por qué no hay control de ventanas en este sistema (para mostrarlo en Ajustes). */
    val windowsUnavailableReason: String?

    companion object {
        val current: DesktopPlatform by lazy {
            when (Host.os) {
                Os.MAC -> MacPlatform()
                Os.WINDOWS -> WindowsPlatform()
                Os.LINUX -> LinuxPlatform()
            }
        }

        /**
         * Ejecutable de la app instalada. jpackage define `jpackage.app-path` en el lanzador nativo
         * (p. ej. `/Applications/AVD Toolbox.app/Contents/MacOS/AVD Toolbox`).
         */
        val installedExecutable: Path?
            get() = System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }?.let { Paths.get(it) }
    }
}

interface Autostart {
    fun isEnabled(): Boolean
    fun setEnabled(enabled: Boolean)
}

/** Marco de una ventana en coordenadas globales del escritorio (origen arriba a la izquierda). */
data class WindowFrame(val x: Int, val y: Int, val width: Int, val height: Int)

interface WindowControl {
    /** Si mover ventanas requiere un permiso del sistema (Accesibilidad en macOS). */
    val needsPermission: Boolean get() = false
    fun isTrusted(): Boolean = true

    /** Pide el permiso y abre la pantalla de ajustes correspondiente. */
    fun requestTrust() {}

    /** La ventana más grande del proceso, si está visible. */
    fun mainWindowFrame(pid: Long): WindowFrame?

    fun move(pid: Long, x: Int, y: Int): Boolean

    /** Si la barra de título de una ventana con ese marco quedaría dentro de alguna pantalla. */
    fun isVisibleOnSomeScreen(frame: WindowFrame): Boolean = AwtScreens.isVisible(frame)
}

/** Pantallas según AWT. En macOS y en X11 coinciden con las coordenadas de las ventanas. */
internal object AwtScreens {
    fun isVisible(frame: WindowFrame): Boolean {
        val top = java.awt.Rectangle(frame.x, frame.y, frame.width, 40)
        return runCatching {
            java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { device ->
                device.defaultConfiguration.bounds.intersection(top).let { !it.isEmpty && it.width >= 80 }
            }
        }.getOrDefault(true)
    }
}
