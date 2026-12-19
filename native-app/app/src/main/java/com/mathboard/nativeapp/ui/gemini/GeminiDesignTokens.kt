package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.background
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

internal object GeminiTokens {
    val SheetShape = RoundedCornerShape(24.dp)
    val CardShape = RoundedCornerShape(16.dp)
    val FieldShape = RoundedCornerShape(14.dp)
    val SheetHorizontalPadding = 20.dp
    val SectionSpacing = 12.dp
    val StatusGreen = Color(0xff169b64)
    val StatusAmber = Color(0xffd97706)
}

@Composable
internal fun GeminiSectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = GeminiTokens.CardShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(GeminiTokens.SectionSpacing), content = content)
    }
}

@Composable
internal fun GeminiSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun GeminiStatusDot(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun GeminiSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit,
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
internal fun GeminiSegmentedTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, title ->
            val active = selected == i
            Box(Modifier.background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                .clickable { onSelect(i) }.padding(horizontal = 12.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
                Text(title, style = MaterialTheme.typography.labelMedium,
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun GeminiPinButton(pinned: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    IconToggleButton(checked = pinned, onCheckedChange = onChange, modifier = modifier) {
        Icon(if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
            if (pinned) "取消钉住" else "钉住", Modifier.size(20.dp).rotate(if (pinned) 0f else 45f),
            tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
