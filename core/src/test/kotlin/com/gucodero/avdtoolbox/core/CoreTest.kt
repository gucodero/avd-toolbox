package com.gucodero.avdtoolbox.core

import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoreTest {
    @Test
    fun `makeId quita acentos y simbolos y no repite`() {
        assertEquals("Pixel_9_API_37", AvdFiles.makeId("Pixel 9 API 37", emptySet()))
        assertEquals("Telefono_de_prueba", AvdFiles.makeId("Teléfono de prueba!", emptySet()))
        assertEquals("AVD", AvdFiles.makeId("¿?", emptySet()))
        assertEquals("Pixel_9_2", AvdFiles.makeId("Pixel 9", setOf("pixel_9")))
    }

    @Test
    fun `IniFile conserva orden y lineas desconocidas`() {
        val dir = Files.createTempDirectory("ini")
        val file = dir.resolve("config.ini")
        file.writeText("a=1\n# comentario\nb = 2\n")
        val ini = IniFile.read(file)
        assertEquals("2", ini["b"])
        ini["a"] = "3"
        ini["b"] = null
        ini["c"] = "4"
        ini.write(file)
        assertEquals("a=3\n# comentario\nc=4\n", file.readText())
    }

    @Test
    fun `datos del AVD a partir de config`() {
        val avd = Avd(
            "Pixel_9_API_37", "Pixel 9", Files.createTempDirectory("avd"),
            mapOf(
                "image.sysdir.1" to "system-images/android-37.1/google_apis_playstore/arm64-v8a/",
                "hw.ramSize" to "4096M",
                "disk.dataPartition.size" to "6144M",
                "hw.device.name" to "pixel_9",
            ),
            0,
        )
        assertEquals("37.1", avd.apiLevel)
        assertEquals("Android 17", avd.androidName)
        assertEquals(4096, avd.ramMB)
        assertEquals(6, avd.storageGB)
        assertEquals("Pixel 9", avd.deviceLabel)
        assertEquals(DeviceKind.PHONE, avd.kind)
    }

    @Test
    fun `tipo de dispositivo por densidad`() {
        assertEquals(DeviceKind.TABLET, DeviceKind.detect("", "", 2560, 1600, 320))
        assertEquals(DeviceKind.TV, DeviceKind.detect("android-tv", "", 1920, 1080, 320))
    }

    @Test
    fun `resolucion del skin`() {
        val skin = Files.createTempDirectory("skin")
        skin.resolve("layout").writeText("parts {\n  device {\n    display {\n      width   1080\n      height  2424\n    }\n  }\n}\n")
        assertEquals(1080 to 2424, AvdFiles.skinResolution(skin))
        assertNull(AvdFiles.skinResolution(Files.createTempDirectory("vacio")))
    }

    @Test
    fun `crear, leer, editar y eliminar un AVD`() {
        val root = Files.createTempDirectory("sdk")
        val sdk = root.resolve("sdk")
        val imageDir = sdk.resolve("system-images/android-36/google_apis/${Host.abi}").createDirectories()
        imageDir.resolve("system.img").writeText("")
        imageDir.resolve("source.properties").writeText(
            "AndroidVersion.ApiLevel=36\nSystemImage.TagId=google_apis\nSystemImage.TagDisplay=Google APIs\nSystemImage.Abi=${Host.abi}\n",
        )
        val paths = SdkPaths(sdk, root.resolve("avd"))
        val image = Scanner.scanImages(paths).single()
        assertEquals("36", image.api)
        assertTrue(image.supportedOnHost)

        val spec = NewAvdSpec("Mi Pixel", DeviceProfile.all.first { it.id == "pixel_9" }, image, 3072, 8, 4, true)
        val id = AvdFiles.create(spec, paths, emptySet())
        val avd = Scanner.scanAvds(paths.avdHome).single()
        assertEquals(id, avd.id)
        assertEquals("Mi Pixel", avd.displayName)
        assertEquals("36", avd.apiLevel)
        assertEquals(3072, avd.ramMB)
        assertEquals(8, avd.storageGB)
        assertEquals(false, avd.showsFrame) // no hay skin en este SDK de prueba

        AvdFiles.update(avd, AvdEdit("Otro nombre", 2048, 16, 2, false))
        val edited = Scanner.scanAvds(paths.avdHome).single()
        assertEquals("Otro nombre", edited.displayName)
        assertEquals(16, edited.storageGB)

        AvdFiles.delete(edited, paths.avdHome)
        assertTrue(Scanner.scanAvds(paths.avdHome).isEmpty())
    }
}
