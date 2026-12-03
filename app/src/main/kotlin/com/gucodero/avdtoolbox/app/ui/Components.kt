package com.gucodero.avdtoolbox.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Splitscreen
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gucodero.avdtoolbox.app.Banner
import com.gucodero.avdtoolbox.core.DeviceKind
import com.gucodero.avdtoolbox.core.RunState

val DeviceKind.icon: ImageVector
    get() = when (this) {
        DeviceKind.PHONE -> Icons.Outlined.PhoneAndroid
        DeviceKind.FOLDABLE -> Icons.Outlined.Splitscreen
        DeviceKind.TABLET -> Icons.Outlined.TabletAndroid
        DeviceKind.TV -> Icons.Outlined.Tv
        DeviceKind.WEAR -> Icons.Outlined.Watch
        DeviceKind.AUTOMOTIVE -> Icons.Outlined.DirectionsCar
        DeviceKind.DESKTOP -> Icons.Outlined.DesktopWindows
        DeviceKind.XR -> Icons.Outlined.ViewInAr
    }

/** Texto de ayuda al pasar el puntero. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WithTooltip(text: String, content: @Composable () -> Unit) {
    TooltipArea(
        tooltip = {
            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 2.dp) {
                Text(
                    text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        },
        delayMillis = 600,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 16.dp)),
        content = content,
    )
}

@Composable
fun IconAction(
    icon: ImageVector,
    help: String,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    WithTooltip(help) {
        Box(
            modifier
                .size(size)
                .clip(CircleShape)
                .background(if (hovered && enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f) else Color.Transparent)
                .hoverable(interaction)
                .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
                .pointerHoverIcon(PointerIcon.Hand),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, help, Modifier.size(17.dp), tint = if (enabled) tint else tint.copy(alpha = 0.35f))
        }
    }
}

/** Botón redondo principal (Iniciar / Detener). */
@Composable
fun RoundAction(icon: ImageVector, help: String, color: Color, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    WithTooltip(help) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = if (hovered) 1f else 0.85f))
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .pointerHoverIcon(PointerIcon.Hand),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, help, Modifier.size(16.dp), tint = Color.White)
        }
    }
}

@Composable
fun StatusDot(state: RunState) {
    val color = when (state) {
        RunState.RUNNING -> AndroidGreen
        RunState.STARTING, RunState.BOOTING, RunState.RESTARTING -> Amber
        RunState.STOPPING -> Color.Gray
        RunState.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    }
    val alpha = if (state.isTransient) {
        val transition = rememberInfiniteTransition()
        transition.animateFloat(1f, 0.3f, infiniteRepeatable(tween(700), RepeatMode.Reverse)).value
    } else {
        1f
    }
    Box(Modifier.size(7.dp).alpha(alpha).clip(CircleShape).background(color))
}

@Composable
fun DeviceBadge(kind: DeviceKind, active: Boolean) {
    val brush = if (active) {
        Brush.linearGradient(listOf(Color(0xFF3DDB85), Color(0xFF0D9E6B)))
    } else {
        val c = MaterialTheme.colorScheme.onSurface
        Brush.linearGradient(listOf(c.copy(alpha = 0.12f), c.copy(alpha = 0.07f)))
    }
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(brush), contentAlignment = Alignment.Center) {
        Icon(
            kind.icon, null, Modifier.size(20.dp),
            tint = if (active) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
        )
    }
}

@Composable
fun PanelHeader(title: String, onBack: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (onBack != null) IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Volver", onClick = onBack)
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun Divider() = HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))

@Composable
fun BannerView(banner: Banner, onClose: () -> Unit) {
    Row(
        Modifier
            .padding(start = 10.dp, end = 10.dp, bottom = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            if (banner.isError) Icons.Filled.Warning else Icons.Filled.CheckCircle, null,
            Modifier.size(16.dp), tint = if (banner.isError) Amber else AndroidGreen,
        )
        SelectionContainer(Modifier.weight(1f)) {
            Text(banner.text, style = MaterialTheme.typography.bodySmall)
        }
        CloseButton(onClose)
    }
}

@Composable
fun CloseButton(onClick: () -> Unit) {
    Icon(
        Icons.Filled.Close, "Cerrar",
        Modifier.size(14.dp).clip(CircleShape).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Botón de texto compacto. */
@Composable
fun SmallButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val background = when {
        destructive -> StopRed
        primary -> scheme.primary
        else -> scheme.onSurface.copy(alpha = 0.08f)
    }
    val foreground = when {
        destructive -> Color.White
        primary -> scheme.onPrimary
        else -> scheme.onSurface
    }
    Box(
        modifier
            .height(26.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = foreground, maxLines = 1)
    }
}

/** Grupo de filas con fondo, como los formularios agrupados de macOS. */
@Composable
fun FormSection(title: String? = null, footer: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (title != null) {
            Text(
                title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 2.dp),
        ) { content() }
        if (footer != null) {
            Text(
                footer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
        }
    }
}

@Composable
fun FormRow(label: String, enabled: Boolean = true, control: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 34.dp).padding(vertical = 3.dp).alpha(if (enabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp))
        control()
    }
}

@Composable
fun ValueRow(label: String, value: String) = FormRow(label) {
    Text(
        value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp),
    )
}

@Composable
fun SmallSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked, onCheckedChange = onChange, enabled = enabled,
        modifier = Modifier.scale(0.62f).height(24.dp).pointerHoverIcon(PointerIcon.Hand),
        colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
    )
}

@Composable
fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    FormRow(label, enabled) { SmallSwitch(checked, enabled, onChange) }

/** Campo de texto de una línea, compacto. */
@Composable
fun SmallTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    onDone: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(scheme.surface)
                    .border(1.dp, scheme.outline, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                inner()
            }
        },
    )
}

/** Selector desplegable compacto. */
@Composable
fun <T> Dropdown(
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier
                .height(26.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                .clickable(enabled = enabled) { open = true }
                .pointerHoverIcon(PointerIcon.Hand)
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                selected?.let(label).orEmpty(), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(2.dp))
            Icon(Icons.Filled.ExpandMore, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                MenuItem(label(option), selected = option == selected) { onSelect(option); open = false }
            }
        }
    }
}

@Composable
fun MenuItem(text: String, destructive: Boolean = false, selected: Boolean = false, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text, fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (destructive) StopRed else MaterialTheme.colorScheme.onSurface,
            )
        },
        onClick = onClick,
        modifier = Modifier.height(30.dp),
    )
}

@Composable
fun CheckRow(text: String, ok: Boolean) {
    Row(Modifier.height(28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            if (ok) Icons.Filled.CheckCircle else Icons.Outlined.Cancel, null, Modifier.size(16.dp),
            tint = if (ok) AndroidGreen else StopRed,
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
