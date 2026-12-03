package com.gucodero.avdtoolbox.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.onClick
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WebAsset
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gucodero.avdtoolbox.app.AvdStore
import com.gucodero.avdtoolbox.app.LaunchMode
import com.gucodero.avdtoolbox.core.Avd
import com.gucodero.avdtoolbox.core.RunState
import java.text.Collator

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeviceListScreen(store: AvdStore, navigate: (Route) -> Unit, onQuit: () -> Unit) {
    val collator = remember { Collator.getInstance().apply { strength = Collator.SECONDARY } }
    val sorted = store.avds.sortedWith(
        compareByDescending<Avd> { store.state(it).isActive }.thenComparator { a, b -> collator.compare(a.displayName, b.displayName) },
    )

    Column(Modifier.fillMaxSize()) {
        PanelHeader("Emuladores Android") {
            IconAction(Icons.Outlined.Add, "Nuevo dispositivo") { navigate(Route.Create) }
            IconAction(Icons.Outlined.Refresh, "Actualizar") { store.refresh() }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconAction(Icons.Outlined.Settings, "Ajustes") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MenuItem("Ajustes…") { menu = false; navigate(Route.Settings) }
                    MenuItem("Abrir carpeta de AVDs") { menu = false; store.openAvdFolder() }
                    HorizontalDivider()
                    MenuItem("Salir de AVD Toolbox") { menu = false; onQuit() }
                }
            }
        }

        store.banner?.let { BannerView(it) { store.banner = null } }
        if (store.needsPermission) PermissionBanner(store) { store.needsPermission = false }

        Divider()

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                !store.hasEmulator -> EmptyState(
                    Icons.Outlined.WarningAmber, "No se encontró el Android SDK",
                    "Indica la ruta del SDK (la carpeta que contiene “emulator” y “platform-tools”).",
                    "Abrir ajustes",
                ) { navigate(Route.Settings) }
                store.loaded && store.avds.isEmpty() -> EmptyState(
                    Icons.Outlined.Smartphone, "No hay dispositivos",
                    "Crea tu primer dispositivo virtual.", "Nuevo dispositivo",
                ) { navigate(Route.Create) }
                else -> LazyColumn(
                    contentPadding = PaddingValues(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(sorted, key = { it.id }) { avd -> DeviceRow(store, avd, navigate) }
                }
            }
        }

        Divider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val count = store.avds.size
            val running = store.runningCount
            Text(
                "$count dispositivo${if (count == 1) "" else "s"}" + if (running > 0) " · $running en ejecución" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Salir", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.onClick(onClick = onQuit),
            )
        }
    }
}

@Composable
private fun PermissionBanner(store: AvdStore, onClose: () -> Unit) {
    Row(
        Modifier
            .padding(start = 10.dp, end = 10.dp, bottom = 6.dp)
            .fillMaxWidth()
            .background(Color(0xFF2F80ED).copy(alpha = 0.10f), RoundedCornerShape(8.dp))
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.WebAsset, null, Modifier.size(16.dp), tint = Color(0xFF2F80ED))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Para devolver cada emulador a su pantalla y posición, AVD Toolbox necesita permiso de Accesibilidad.",
                style = MaterialTheme.typography.bodySmall,
            )
            SmallButton("Conceder acceso…") { store.platform.windows?.requestTrust() }
        }
        CloseButton(onClose)
    }
}

@Composable
private fun EmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, button: String, action: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        SmallButton(button, primary = true, onClick = action)
    }
}

private enum class Confirm { DELETE, WIPE }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeviceRow(store: AvdStore, avd: Avd, navigate: (Route) -> Unit) {
    val state = store.state(avd)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var menu by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.onSurface.copy(alpha = if (hovered || confirm != null) 0.06f else 0f),
                RoundedCornerShape(9.dp),
            )
            .hoverable(interaction)
            .onClick(onDoubleClick = { if (state == RunState.STOPPED) store.start(avd) }) {}
            .onClick(matcher = androidx.compose.foundation.PointerMatcher.mouse(PointerButton.Secondary)) { menu = true }
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        val current = confirm
        if (current != null) {
            Confirmation(avd, current, onCancel = { confirm = null }) {
                if (current == Confirm.DELETE) store.delete(avd) else store.wipeData(avd)
                confirm = null
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DeviceBadge(avd.kind, active = state == RunState.RUNNING)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        avd.displayName, style = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${avd.androidName} · API ${avd.apiLevel} · ${avd.deviceLabel}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        StatusDot(state)
                        Text(
                            statusText(store, avd, state), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (state) {
                        RunState.STOPPED -> RoundAction(Icons.Filled.PlayArrow, "Iniciar", PlayGreen) { store.start(avd) }
                        RunState.RUNNING, RunState.BOOTING -> {
                            IconAction(Icons.Outlined.RestartAlt, "Reiniciar") { store.restart(avd) }
                            RoundAction(Icons.Filled.Stop, "Detener", StopRed) { store.stop(avd) }
                        }
                        else -> Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        }
                    }
                    Box {
                        IconAction(Icons.Outlined.MoreHoriz, "Más acciones", size = 24.dp) { menu = true }
                        DeviceMenu(store, avd, state, menu, onDismiss = { menu = false }, navigate = navigate) { confirm = it }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceMenu(
    store: AvdStore,
    avd: Avd,
    state: RunState,
    expanded: Boolean,
    onDismiss: () -> Unit,
    navigate: (Route) -> Unit,
    onConfirm: (Confirm) -> Unit,
) {
    @Composable
    fun Action(text: String, destructive: Boolean = false, action: () -> Unit) =
        MenuItem(text, destructive) { onDismiss(); action() }

    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (state == RunState.STOPPED) {
            Action("Iniciar") { store.start(avd) }
            Action("Arranque en frío") { store.start(avd, LaunchMode.COLD_BOOT) }
            Action("Iniciar sin ventana") { store.start(avd, LaunchMode.HEADLESS) }
            HorizontalDivider()
            Action("Editar…") { navigate(Route.Edit(avd)) }
            Action("Borrar datos…") { onConfirm(Confirm.WIPE) }
        } else {
            Action("Reiniciar Android") { store.restart(avd) }
            Action("Reinicio en frío") { store.coldRestart(avd) }
            Action("Detener") { store.stop(avd) }
            Action("Forzar detención") { store.stop(avd, force = true) }
        }
        HorizontalDivider()
        Action(store.platform.revealLabel) { store.reveal(avd) }
        Action("Ver registro del emulador") { store.openLog(avd) }
        if (state == RunState.STOPPED) {
            HorizontalDivider()
            Action("Eliminar…", destructive = true) { onConfirm(Confirm.DELETE) }
        }
    }
}

private fun statusText(store: AvdStore, avd: Avd, state: RunState): String = when (state) {
    RunState.STOPPED -> if (avd.sizeOnDisk > 0) "Detenido · ${formatBytes(avd.sizeOnDisk)}" else "Detenido"
    RunState.RUNNING, RunState.BOOTING -> store.running[avd.id]?.serial?.let { "${state.label} · $it" } ?: state.label
    else -> state.label
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1000) return "$bytes bytes"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = -1
    while (value >= 1000 && unit < units.lastIndex) { value /= 1000; unit++ }
    return if (value >= 100 || unit == 0) "%.0f %s".format(value, units[unit]) else "%.1f %s".format(value, units[unit])
}

@Composable
private fun Confirmation(avd: Avd, kind: Confirm, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(if (kind == Confirm.DELETE) Icons.Outlined.Delete else Icons.Outlined.CleaningServices, null, Modifier.size(20.dp), tint = StopRed)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (kind == Confirm.DELETE) "¿Eliminar “${avd.displayName}”?" else "¿Borrar datos de “${avd.displayName}”?",
                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (kind == Confirm.DELETE) "Se borrará el dispositivo y todo su contenido."
                else "Volverá al estado de fábrica (apps, datos y snapshots).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SmallButton("Cancelar", onClick = onCancel)
        SmallButton(if (kind == Confirm.DELETE) "Eliminar" else "Borrar", destructive = true, onClick = onConfirm)
    }
}
