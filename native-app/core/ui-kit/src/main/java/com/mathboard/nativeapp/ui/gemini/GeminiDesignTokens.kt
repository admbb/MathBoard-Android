package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

object GeminiTokens {
    val FrameBorder: BorderStroke
        @Composable get() = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val WindowElevation = 8.dp
    val BadgeSize = 34.dp
    val SheetShape = RoundedCornerShape(24.dp)
    val CardShape = RoundedCornerShape(16.dp)
    val FieldShape = RoundedCornerShape(14.dp)
    val SheetHorizontalPadding = 20.dp
    val SectionSpacing = 12.dp
    val StatusGreen = Color(0xff169b64)
    val StatusAmber = Color(0xffd97706)
}

@Composable
fun GeminiSectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = GeminiTokens.CardShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(GeminiTokens.SectionSpacing), content = content)
    }
}

@Composable
fun GeminiSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
fun GeminiStatusDot(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun GeminiSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit,
    subtitle: String? = null, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange, enabled = enabled)
    }
}

@Composable
fun GeminiSegmentedTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, title ->
            val active = selected == i
            Box(Modifier.clip(CircleShape)
                .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                .semantics { this.selected = active }
                .clickable { onSelect(i) }.heightIn(min = 32.dp).padding(horizontal = 12.dp, vertical = 5.dp), contentAlignment = Alignment.Center) {
                Text(title, style = MaterialTheme.typography.labelMedium,
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
fun GeminiPinButton(pinned: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    IconToggleButton(checked = pinned, onCheckedChange = onChange, modifier = modifier) {
        GeminiBadge(pinned) {
            Icon(if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                if (pinned) "取消钉住" else "钉住", Modifier.size(20.dp).rotate(if (pinned) 0f else 45f))
        }
    }
}

// Keep the visual circle inside its parent's independent touch target.
@Composable
fun GeminiBadge(active: Boolean, size: Dp = GeminiTokens.BadgeSize, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(size).background(if (active) colors.primaryContainer else Color.Transparent, CircleShape),
        contentAlignment = Alignment.Center) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalContentColor provides if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
            content = content
        )
    }
}

@Composable
fun GeminiActionIcon(icon: ImageVector) {
    GeminiBadge(true) { Icon(icon, null, Modifier.size(19.dp)) }
}

@Composable
fun GeminiSwatch(ink: Color, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    val gap = if (colors.surface.luminance() < .5f) colors.surfaceContainerLow else Color.White
    Box(Modifier.size(if (active) 30.dp else 23.dp)
        .then(when {
            active -> Modifier.background(gap, CircleShape).border(2.dp, colors.primary, CircleShape).padding(4.dp)
            ink.luminance() < .08f && colors.surface.luminance() < .5f -> Modifier.border(.5.dp, Color.White.copy(alpha = .32f), CircleShape)
            ink.luminance() > .82f -> Modifier.border(.5.dp, Color.Black.copy(alpha = .12f), CircleShape)
            else -> Modifier
        }).background(ink, CircleShape))
}

@Composable
fun GeminiActionRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = GeminiTokens.CardShape,
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GeminiActionIcon(icon)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
