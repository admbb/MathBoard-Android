package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ScrollOwner { SHELL, CONTENT }

/** Each sheet has its own scroll position. Lazy content keeps bounded constraints. */
@Composable
fun WorkspaceSheetContainer(
    sheet: Any,
    owner: ScrollOwner,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    key(sheet) {
        val container = when (owner) {
            ScrollOwner.SHELL -> modifier.verticalScroll(rememberScrollState())
            ScrollOwner.CONTENT -> modifier
        }
        Box(container) { content() }
    }
}

/** Only the visible window owns a surface. The host supplies bounds and drag handles. */
@Composable
fun FloatingWindowScaffold(
    modifier: Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 10.dp,
    border: BorderStroke? = null,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = GeminiTokens.SheetShape,
        color = color,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        content = content
    )
}
