package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@Composable
internal fun MediaWindowFrame(
    docked: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    FloatingWindowScaffold(
        modifier = modifier.fillMaxSize().clip(GeminiTokens.SheetShape),
        color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
        border = GeminiTokens.FrameBorder,
        tonalElevation = if (docked) 0.dp else 2.dp,
        shadowElevation = GeminiTokens.WindowElevation,
        content = content
    )
}
