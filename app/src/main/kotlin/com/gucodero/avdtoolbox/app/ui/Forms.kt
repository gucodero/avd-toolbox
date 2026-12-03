package com.gucodero.avdtoolbox.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gucodero.avdtoolbox.app.AvdStore
import com.gucodero.avdtoolbox.core.Avd
import com.gucodero.avdtoolbox.core.AvdEdit
import com.gucodero.avdtoolbox.core.DeviceKind
import com.gucodero.avdtoolbox.core.DeviceProfile
import com.gucodero.avdtoolbox.core.Host
import com.gucodero.avdtoolbox.core.NewAvdSpec
import com.gucodero.avdtoolbox.core.Os
import com.gucodero.avdtoolbox.core.SdkPaths
import kotlinx.coroutines.delay
import java.nio.file.Files

sealed interface Route {
    data object List : Route
    data object Create : Route
    data class Edit(val avd: Avd) : Route
    data object Settings : Route
}

private val ramOptions = listOf(1024, 1536, 2048, 3072, 4096, 6144, 8192, 12288, 16384)
private val storageOptions = listOf(2, 4, 6, 8, 16, 32, 64, 128)
private val maxCores = Host.cores.coerceIn(1, 16)

private fun ramLabel(mb: Int) = if (mb % 1024 == 0) "${mb / 1024} GB" else "%.1f GB".format(mb / 1024.0)

@Composable
private fun FormScaffold(
    title: String,
    onBack: () -> Unit,
    footer: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        PanelHeader(title, onBack = onBack)
        Divider()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            content()
        }
        Divider()
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) { footer() }
    }
}

@Composable
private fun Stepper(value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconAction(Icons.Filled.Remove, "Menos", size = 24.dp, enabled = value > range.first) { onChange(value - 1) }
        Text("$value", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(24.dp), textAlign = TextAlign.Center)
        IconAction(Icons.Filled.Add, "Más", size = 24.dp, enabled = value < range.last) { onChange(value + 1) }
    }
}

// Crear

@Composable
fun CreateDeviceScreen(store: AvdStore, navigate: (Route) -> Unit) {
    var name by remember { mutableStateOf("") }
    var nameEdited by remember { mutableStateOf(false) }
    var profileId by remember { mutableStateOf("pixel_9") }
    var imageId by remember { mutableStateOf("") }
    var ramMB by remember { mutableIntStateOf(2048) }
    var storageGB by remember { mutableIntStateOf(8) }
    var cores by remember { mutableIntStateOf(minOf(4, maxCores)) }
    var showFrame by remember { mutableStateOf(true) }
    var launchAfter by remember { mutableStateOf(true) }
    var customWidth by remember { mutableStateOf("1080") }
    var customHeight by remember { mutableStateOf("2400") }
    var customDensity by remember { mutableStateOf("420") }

    val usableImages = store.images.filter { it.supportedOnHost }
    val image = usableImages.firstOrNull { it.id == imageId } ?: usableImages.firstOrNull()
    val isCustom = profileId == DeviceProfile.custom.id
    val profile = if (isCustom) {
        DeviceProfile.custom.copy(
            width = customWidth.toIntOrNull() ?: 0,
            height = customHeight.toIntOrNull() ?: 0,
            density = customDensity.toIntOrNull() ?: 0,
        )
    } else {
        DeviceProfile.all.firstOrNull { it.id == profileId } ?: DeviceProfile.all.first()
    }
    val skinAvailable = profile.skin?.let { Files.exists(store.paths.skins.resolve(it).resolve("layout")) } ?: false
    val suggestedName = image?.let { "${profile.name} API ${it.api}" } ?: profile.name
    val finalName = (if (nameEdited) name else suggestedName).trim()
    val validSize = profile.width > 0 && profile.height > 0 && profile.density > 0

    LaunchedEffect(profileId) {
        if (profile.kind == DeviceKind.TABLET && ramMB < 3072) ramMB = 4096
    }

    if (usableImages.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            PanelHeader("Nuevo dispositivo", onBack = { navigate(Route.List) })
            Divider()
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Outlined.Inventory2, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text("No hay imágenes de sistema instaladas", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Descarga una system image (${Host.abi}) con Android Studio o sdkmanager y vuelve a intentarlo.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    FormScaffold(
        "Nuevo dispositivo",
        onBack = { navigate(Route.List) },
        footer = {
            if (image?.playStore == true) {
                Text("Google Play", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            SmallButton("Cancelar") { navigate(Route.List) }
            SmallButton("Crear", primary = true, enabled = image != null && finalName.isNotEmpty() && validSize) {
                val img = image ?: return@SmallButton
                val spec = NewAvdSpec(finalName, profile, img, ramMB, storageGB, cores, showFrame && skinAvailable)
                if (store.create(spec, launchAfter)) navigate(Route.List)
            }
        },
    ) {
        FormSection {
            FormRow("Nombre") {
                SmallTextField(
                    if (nameEdited) name else suggestedName,
                    { name = it; nameEdited = true },
                    Modifier.width(210.dp),
                )
            }
            val profiles = DeviceProfile.all + DeviceProfile.custom
            FormRow("Dispositivo") {
                Dropdown(
                    profiles, profiles.firstOrNull { it.id == profileId },
                    { if (it.id == DeviceProfile.custom.id) "Personalizado…" else "${it.name} · ${it.width}×${it.height}" },
                    { profileId = it.id }, Modifier.widthIn(max = 210.dp),
                )
            }
            if (isCustom) {
                FormRow("Pantalla (ancho × alto, dpi)") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SmallTextField(customWidth, { customWidth = it.filter(Char::isDigit) }, Modifier.width(52.dp))
                        Text("×", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SmallTextField(customHeight, { customHeight = it.filter(Char::isDigit) }, Modifier.width(52.dp))
                        SmallTextField(customDensity, { customDensity = it.filter(Char::isDigit) }, Modifier.width(44.dp))
                    }
                }
            }
            FormRow("Sistema") {
                Dropdown(usableImages, image, { it.label }, { imageId = it.id }, Modifier.widthIn(max = 240.dp))
            }
        }
        FormSection("Hardware") {
            FormRow("Memoria RAM") { Dropdown(ramOptions, ramMB, ::ramLabel, { ramMB = it }) }
            FormRow("Almacenamiento") { Dropdown(storageOptions, storageGB, { "$it GB" }, { storageGB = it }) }
            FormRow("Núcleos de CPU") { Stepper(cores, 1..maxCores) { cores = it } }
            SwitchRow("Mostrar marco del dispositivo", showFrame && skinAvailable, enabled = skinAvailable) { showFrame = it }
        }
        FormSection {
            SwitchRow("Iniciar al crear", launchAfter) { launchAfter = it }
        }
    }
}

// Editar

@Composable
fun EditDeviceScreen(store: AvdStore, avd: Avd, navigate: (Route) -> Unit) {
    var name by remember(avd.id) { mutableStateOf(avd.displayName) }
    var ramMB by remember(avd.id) { mutableIntStateOf(avd.ramMB) }
    var storageGB by remember(avd.id) { mutableIntStateOf(avd.storageGB) }
    var cores by remember(avd.id) { mutableIntStateOf(avd.cores) }
    var showFrame by remember(avd.id) { mutableStateOf(avd.showsFrame) }
    val isRunning = store.running[avd.id] != null

    FormScaffold(
        "Editar dispositivo",
        onBack = { navigate(Route.List) },
        footer = {
            SmallButton(store.platform.revealLabel) { store.reveal(avd) }
            Spacer(Modifier.weight(1f))
            SmallButton("Cancelar") { navigate(Route.List) }
            SmallButton("Guardar", primary = true, enabled = name.isNotBlank() && !isRunning) {
                if (store.update(avd, AvdEdit(name.trim(), ramMB, storageGB, cores, showFrame))) navigate(Route.List)
            }
        },
    ) {
        FormSection {
            FormRow("Nombre") { SmallTextField(name, { name = it }, Modifier.width(210.dp)) }
            ValueRow("Dispositivo", avd.deviceLabel)
            ValueRow("Sistema", "${avd.androidName} · API ${avd.apiLevel}")
            ValueRow("ABI", avd.abi)
            ValueRow("Pantalla", "${avd.width}×${avd.height} · ${avd.density} dpi")
            ValueRow("ID", avd.id)
        }
        FormSection(
            "Hardware",
            footer = when {
                isRunning -> "Detén el emulador para guardar cambios."
                storageGB != avd.storageGB -> "Si el nuevo almacenamiento no se aplica, usa “Borrar datos” o un arranque en frío."
                else -> null
            },
        ) {
            FormRow("Memoria RAM") { Dropdown((ramOptions + avd.ramMB).distinct().sorted(), ramMB, ::ramLabel, { ramMB = it }) }
            FormRow("Almacenamiento") {
                Dropdown(
                    (storageOptions + avd.storageGB).distinct().sorted().filter { it >= avd.storageGB },
                    storageGB, { "$it GB" }, { storageGB = it },
                )
            }
            FormRow("Núcleos de CPU") { Stepper(cores, 1..maxOf(maxCores, avd.cores)) { cores = it } }
            SwitchRow("Mostrar marco del dispositivo", showFrame && avd.hasSkin, enabled = avd.hasSkin) { showFrame = it }
        }
    }
}

// Ajustes

@Composable
fun SettingsScreen(store: AvdStore, navigate: (Route) -> Unit, pickDirectory: (String) -> String?) {
    var path by remember { mutableStateOf(store.sdkPath) }
    val windows = store.platform.windows
    var trusted by remember { mutableStateOf(windows?.isTrusted() ?: false) }

    if (windows?.needsPermission == true) {
        LaunchedEffect(Unit) {
            while (true) {
                trusted = windows.isTrusted()
                delay(1_500)
            }
        }
    }

    FormScaffold(
        "Ajustes",
        onBack = { store.updateSdkPath(path); navigate(Route.List) },
        footer = {
            SmallButton("Detectar automáticamente") {
                path = SdkPaths.defaultSdk.toString()
                store.updateSdkPath(path)
            }
            Spacer(Modifier.weight(1f))
            SmallButton("Listo", primary = true) {
                store.updateSdkPath(path)
                navigate(Route.List)
            }
        },
    ) {
        FormSection("Android SDK") {
            Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallTextField(path, { path = it }, Modifier.weight(1f), onDone = { store.updateSdkPath(path) })
                SmallButton("Elegir…") {
                    pickDirectory(path)?.let {
                        path = it
                        store.updateSdkPath(it)
                    }
                }
            }
            CheckRow("emulator", store.hasEmulator)
            CheckRow("adb (platform-tools)", store.hasAdb)
            CheckRow("${store.images.size} imagen(es) de sistema", store.images.isNotEmpty())
            ValueRow("Carpeta de AVDs", store.paths.avdHome.toString())
        }

        FormSection(
            "Ventanas",
            footer = store.platform.windowsUnavailableReason
                ?: "Al abrir un emulador se mueve a la pantalla y posición donde lo dejaste la última vez.",
        ) {
            SwitchRow(
                "Recordar pantalla y posición de cada emulador",
                store.rememberPositions && windows != null, enabled = windows != null,
            ) { store.updateRememberPositions(it) }
            if (windows?.needsPermission == true && store.rememberPositions) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        CheckRow(if (trusted) "Permiso de Accesibilidad concedido" else "Falta permiso de Accesibilidad", trusted)
                    }
                    if (!trusted) SmallButton("Conceder…") { windows.requestTrust() }
                }
            }
        }

        FormSection(
            "General",
            footer = buildString {
                if (!store.autostartAvailable) append("Disponible en la app instalada (no al ejecutarla desde Gradle).\n")
                // jpackage define la versión en el lanzador nativo.
                append("AVD Toolbox ${System.getProperty("jpackage.app-version") ?: "(desarrollo)"}")
            },
        ) {
            SwitchRow(
                if (Host.os == Os.MAC) "Abrir al iniciar sesión" else "Abrir al iniciar el sistema",
                store.launchAtLogin, enabled = store.autostartAvailable,
            ) { store.updateLaunchAtLogin(it) }
        }
    }
}
