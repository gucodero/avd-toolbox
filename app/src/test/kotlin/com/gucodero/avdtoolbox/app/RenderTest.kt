package com.gucodero.avdtoolbox.app

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.gucodero.avdtoolbox.app.ui.AppTheme
import com.gucodero.avdtoolbox.app.ui.Route
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/** Dibuja cada pantalla con los datos reales del equipo en build/render (para revisarlas sin abrir la app). */
class RenderTest {
    @Test
    fun render() = runBlocking(Dispatchers.Swing) {
        val out = File("build/render").apply { mkdirs() }
        val store = AvdStore()
        delay(4_000) // primer escaneo
        val routes = buildList {
            add("lista" to Route.List)
            add("crear" to Route.Create)
            store.avds.firstOrNull()?.let { add("editar" to Route.Edit(it)) }
            add("ajustes" to Route.Settings)
        }
        for ((name, route) in routes) {
            val scene = ImageComposeScene(760, 1080, Density(2f)) {
                AppTheme { Panel(store, onQuit = {}, initialRoute = route) { null } }
            }
            scene.render(0)
            scene.render(1_000_000_000)
            val image = scene.render(2_000_000_000)
            File(out, "$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            scene.close()
        }
    }
}

private val Dispatchers = kotlinx.coroutines.Dispatchers
