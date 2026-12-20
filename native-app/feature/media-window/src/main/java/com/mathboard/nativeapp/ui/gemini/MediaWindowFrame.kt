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
        modifier = modifier.fillMaxSize()
            .geminiAuroraBorder(active = true, cornerRadius = 24.dp, strokeWidth = if (docked) 1.4.dp else 1.6.dp)
            .clip(GeminiTokens.SheetShape),
        tonalElevation = if (docked) 6.dp else 8.dp,
        shadowElevation = if (docked) 16.dp else 22.dp,
        content = content
    )
}
