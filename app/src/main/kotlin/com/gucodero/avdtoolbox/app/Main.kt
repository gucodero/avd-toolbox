package com.gucodero.avdtoolbox.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.application
import com.gucodero.avdtoolbox.app.ui.AppTheme
import com.gucodero.avdtoolbox.app.ui.CreateDeviceScreen
import com.gucodero.avdtoolbox.app.ui.DeviceListScreen
import com.gucodero.avdtoolbox.app.ui.EditDeviceScreen
import com.gucodero.avdtoolbox.app.ui.PlayGreen
import com.gucodero.avdtoolbox.app.ui.Route
import com.gucodero.avdtoolbox.app.ui.SettingsScreen
import com.gucodero.avdtoolbox.core.AppLog
import com.gucodero.avdtoolbox.core.Host
import com.gucodero.avdtoolbox.core.Os
import com.kdroid.composetray.tray.api.ExperimentalTrayAppApi
import com.kdroid.composetray.tray.api.TrayApp
import com.kdroid.composetray.tray.api.TrayWindowDismissMode
import com.kdroid.composetray.tray.api.rememberTrayAppState
import com.kdroid.composetray.utils.SingleInstanceManager
import com.kdroid.composetray.utils.isMenuBarInDarkMode
import kotlinx.coroutines.flow.MutableSharedFlow
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.file.Paths
import javax.swing.JFileChooser
import kotlin.system.exitProcess

/** Peticiones de otra instancia para mostrar el panel. */
private val showRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

@OptIn(ExperimentalTrayAppApi::class)
fun main() {
    // Sin ícono en el Dock: es una app de barra de menú (el .app empaquetado también lleva LSUIElement).
    System.setProperty("apple.awt.UIElement", "true")

    SingleInstanceManager.configuration = SingleInstanceManager.Configuration(lockIdentifier = "com.gucodero.avdtoolbox")
    if (!SingleInstanceManager.isSingleInstance(onRestoreRequest = { showRequests.tryEmit(Unit) })) exitProcess(0)

    Thread.setDefaultUncaughtExceptionHandler { t, e -> AppLog.write("Error no controlado en ${t.name}", e) }
    AppLog.write("Inicio de AVD Toolbox ${System.getProperty("jpackage.app-version") ?: "(desarrollo)"}")
    val store = AvdStore()
    AppLog.write("Control de ventanas: ${store.platform.windows?.javaClass?.simpleName ?: "no disponible"}")

    application {
        // AVDTOOLBOX_OPEN=1 abre el panel al iniciar (útil al desarrollar).
        val trayState = rememberTrayAppState(
            initialWindowSize = DpSize(380.dp, 540.dp),
            initiallyVisible = System.getenv("AVDTOOLBOX_OPEN") == "1",
        )
        LaunchedEffect(Unit) { showRequests.collect { trayState.show() } }

        val count = store.runningCount
        // Se consulta una sola vez aquí (la librería lo recuerda y escucha los cambios). Dentro del ícono no:
        // cada redibujo crea una escena nueva y repetiría la llamada nativa, que espera al hilo principal de
        // macOS desde el EDT y puede bloquearse con AppKit (p. ej. durante una consulta de accesibilidad).
        val menuBarDark = isMenuBarInDarkMode()
        TrayApp(
            iconContent = { TrayIcon(count, menuBarDark) },
            tooltip = if (count > 0) "AVD Toolbox · $count en ejecución" else "AVD Toolbox",
            state = trayState,
            windowSize = DpSize(380.dp, 540.dp),
            visibleOnStart = System.getenv("AVDTOOLBOX_OPEN") == "1",
            menu = {
                Item("Abrir AVD Toolbox") { trayState.show() }
                Divider()
                Item("Salir") { exitApplication() }
            },
        ) {
            AppTheme {
                Panel(store, onQuit = ::exitApplication) { current ->
                    // Mientras el diálogo está abierto el panel no debe ocultarse al perder el foco.
                    trayState.setDismissMode(TrayWindowDismissMode.MANUAL)
                    try {
                        chooseDirectory(current)
                    } finally {
                        trayState.setDismissMode(TrayWindowDismissMode.AUTO)
                        trayState.show()
                    }
                }
            }
        }
    }
}

/** Ícono de la bandeja: un teléfono y, si hay emuladores abiertos, cuántos. */
@Composable
private fun TrayIcon(count: Int, menuBarDark: Boolean) {
    val color = if (menuBarDark) Color.White else Color.Black
    Box(Modifier.fillMaxSize()) {
        Image(
            Icons.Outlined.PhoneAndroid, null,
            Modifier.fillMaxSize().padding(if (count > 0) 6.dp else 2.dp),
            colorFilter = ColorFilter.tint(color),
        )
        if (count > 0) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(52.dp).clip(CircleShape).background(PlayGreen),
                contentAlignment = Alignment.Center,
            ) {
                Text("$count", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun Panel(
    store: AvdStore,
    onQuit: () -> Unit,
    initialRoute: Route = Route.List,
    pickDirectory: (String) -> String?,
) {
    var route by remember { mutableStateOf(initialRoute) }
    Surface(
        Modifier.fillMaxSize().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        AnimatedContent(route, transitionSpec = { fadeIn() togetherWith fadeOut() }) { r ->
            when (r) {
                Route.List -> DeviceListScreen(store, { route = it }, onQuit)
                Route.Create -> CreateDeviceScreen(store) { route = it }
                is Route.Edit -> EditDeviceScreen(store, r.avd) { route = it }
                Route.Settings -> SettingsScreen(store, { route = it }, pickDirectory)
            }
        }
    }
}

/** Selector de carpetas nativo en macOS; en Windows y Linux, el de Swing. */
private fun chooseDirectory(current: String): String? {
    if (Host.os == Os.MAC) {
        System.setProperty("apple.awt.fileDialogForDirectories", "true")
        try {
            val dialog = FileDialog(null as Frame?, "Carpeta del Android SDK", FileDialog.LOAD)
            dialog.directory = current
            dialog.isVisible = true
            val dir = dialog.directory ?: return null
            val file = dialog.file ?: return null
            return Paths.get(dir, file).toString()
        } finally {
            System.setProperty("apple.awt.fileDialogForDirectories", "false")
        }
    }
    val chooser = JFileChooser(File(current)).apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        dialogTitle = "Carpeta del Android SDK"
        approveButtonText = "Usar esta carpeta"
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.path else null
}
