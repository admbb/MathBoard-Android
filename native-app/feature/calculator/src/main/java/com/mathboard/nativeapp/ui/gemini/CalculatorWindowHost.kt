package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

interface CalculatorWindowState {
    var calculatorSeed: String?
    fun plotCalc(expression: String)
    var calculatorVisible: Boolean
    var calculatorWindowMode: AiWindowMode
}

@Composable
fun CalculatorWindowHost(state: CalculatorWindowState, insert: (String) -> Unit) {
    val context = LocalContext.current
    val initial = remember {
        WindowLayoutStore.load(context, "calculator", AiWindowMode.FLOATING, 380f, 408f, 660f)
    }
    val layout = remember { mutableStateOf(initial) }
    var bounds by layout
    val mode = state.calculatorWindowMode
    val inputs = remember { CalculatorInputs() }
    val floating = AiWindowMode.FLOATING
    val mini = AiWindowMode.MINIMIZED
    val restore = remember {
        WindowLayoutStore.load(context, "calculator_expanded", floating, 380f, 408f, 660f).mode
    }
    var expanded by remember { mutableStateOf(if (initial.mode == mini) restore else initial.mode) }
    fun switch(target: AiWindowMode) {
        if (target != mini) expanded = target
        state.calculatorWindowMode = target
        bounds = bounds.copy(mode = target)
    }
    fun save() {
        with(bounds) {
            WindowLayoutStore.save(
                context,
                "calculator",
                mode,
                dockedWidthDp,
                floatingWidthDp,
                floatingHeightDp,
                floatingOffsetX,
                floatingOffsetY,
                bubbleOffsetX,
                bubbleOffsetY,
            )
        }
        if (bounds.mode == mini)
            WindowLayoutStore.save(
                context,
                "calculator_expanded",
                expanded,
                380f,
                408f,
                660f,
                -1f,
                -1f,
                -1f,
                -1f,
            )
    }
    LaunchedEffect(Unit) {
        if (state.calculatorSeed == null) state.calculatorWindowMode = initial.mode else switch(floating)
    }
    LaunchedEffect(bounds) {
        delay(250)
        save()
    }
    DisposableEffect(Unit) { onDispose { save() } }

    CalculatorLayout(state, layout, mode, inputs, insert, { switch(expanded) }, { switch(it) }, { state.calculatorVisible = false })
}

private class WindowArea(
    val w: Float, val h: Float, val density: Float, val mode: AiWindowMode,
    layout: MutableState<WindowLayoutStore.SavedBounds>, showParams: Boolean
) {
    var bounds by layout
    val docked = mode == AiWindowMode.DOCKED_RIGHT
    val bw =
        (if (docked) bounds.dockedWidthDp else bounds.floatingWidthDp).coerceIn(
            minOf(340f, w),
            w,
        )
    val normalHeight = bounds.floatingHeightDp.coerceIn(minOf(460f, h), h)
    val bh = when {
        docked -> h
        showParams -> maxOf(normalHeight, 666f).coerceAtMost(h)
        else -> normalHeight
    }
    val left =
        if (docked) w - bw
        else
            bounds.floatingOffsetX.takeIf { it >= 0 }?.coerceAtMost(w - bw)
                ?: (w - bw - 32).coerceAtLeast(0f)
    val top =
        if (docked) 0f
        else bounds.floatingOffsetY.takeIf { it >= 0 }?.coerceAtMost(h - bh) ?: (h - bh) / 2
    fun Modifier.drag(end: () -> Unit = {}, move: (Float, Float) -> Unit): Modifier =
        pointerInput(w, h, mode) {
            detectDragGestures(onDragEnd = end) { c, d ->
                c.consume()
                move(d.x / density, d.y / density)
            }
        }
}

@Composable
private fun CalculatorLayout(
    state: CalculatorWindowState,
    layout: MutableState<WindowLayoutStore.SavedBounds>, mode: AiWindowMode, inputs: CalculatorInputs,
    insert: (String) -> Unit, restore: () -> Unit, switch: (AiWindowMode) -> Unit, close: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp)) {
        val area = WindowArea(maxWidth.value, maxHeight.value, LocalDensity.current.density, mode, layout, inputs.panel.isEmpty() && inputs.calc)
        if (mode == AiWindowMode.MINIMIZED) area.Bubble(restore)
        else area.Panel(state, inputs, insert, switch, close)
    }
}

@Composable
private fun WindowArea.Bubble(restore: () -> Unit) {
    val edge = (w - 56).coerceAtLeast(0f)
    val bottom = (h - 56).coerceAtLeast(0f)
    val x = bounds.bubbleOffsetX.takeIf { it >= 0 }?.coerceAtMost(edge) ?: edge
    val y = bounds.bubbleOffsetY.takeIf { it >= 0 }?.coerceAtMost(bottom) ?: bottom * .3f
    Surface(
        onClick = restore,
        shape = CircleShape,
        shadowElevation = 6.dp,
        modifier =
            Modifier.offset(x.dp, y.dp).size(56.dp).geminiAuroraBorder(true).drag({
                bounds =
                    bounds.copy(
                        bubbleOffsetX = if (bounds.bubbleOffsetX > edge / 2) edge else 0f
                    )
            }) { dx, dy ->
                bounds =
                    bounds.copy(
                        bubbleOffsetX =
                            ((bounds.bubbleOffsetX.takeIf { it >= 0 } ?: x) + dx).coerceIn(
                                0f,
                                edge,
                            ),
                        bubbleOffsetY =
                            ((bounds.bubbleOffsetY.takeIf { it >= 0 } ?: y) + dy).coerceIn(
                                0f,
                                bottom,
                            ),
                    )
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Calculate, "恢复计算器", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun WindowArea.Panel(state: CalculatorWindowState, inputs: CalculatorInputs, insert: (String) -> Unit, switch: (AiWindowMode) -> Unit, close: () -> Unit) {
    FloatingWindowScaffold(
        modifier =
            Modifier.offset(left.dp, top.dp).size(bw.dp, bh.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow, border = GeminiTokens.FrameBorder,
        shadowElevation = GeminiTokens.WindowElevation,
    ) {
        Box {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
                TitleBar(switch, close)
                CalculatorSheet(inputs, insert, bh - 580f, state)
            }
            if (docked) {
                Icon(
                    Icons.Rounded.DragIndicator,
                    "调整宽度",
                    Modifier.align(Alignment.CenterStart).width(18.dp).height(80.dp).drag {
                        dx,
                        _ ->
                        bounds =
                            bounds.copy(
                                dockedWidthDp =
                                    (bounds.dockedWidthDp - dx).coerceIn(minOf(w, 340f), w)
                            )
                    },
                    tint = MaterialTheme.colorScheme.outline,
                )
            } else {
                Icon(
                    Icons.Rounded.SignalCellular4Bar,
                    "调整大小",
                    Modifier.align(Alignment.BottomEnd)
                        .size(28.dp)
                        .drag { dx, dy ->
                            bounds =
                                bounds.copy(
                                    floatingOffsetX = left,
                                    floatingOffsetY = top,
                                    floatingWidthDp =
                                        (bounds.floatingWidthDp + dx).coerceIn(
                                            minOf(340f, w - left),
                                            w - left,
                                        ),
                                    floatingHeightDp =
                                        (bounds.floatingHeightDp + dy).coerceIn(
                                            minOf(460f, h - top),
                                            h - top,
                                        ),
                                )
                        }
                        .padding(7.dp),
                    tint = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}

@Composable
private fun WindowArea.TitleBar(switch: (AiWindowMode) -> Unit, close: () -> Unit) {
    val floating = AiWindowMode.FLOATING
    val dock = AiWindowMode.DOCKED_RIGHT
    val mini = AiWindowMode.MINIMIZED
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f)
                .height(40.dp)
                .then(
                    if (docked) Modifier
                    else
                        Modifier.drag { dx, dy ->
                            val x =
                                bounds.floatingOffsetX
                                    .takeIf { it >= 0 }
                                    ?.coerceAtMost(w - bw) ?: left
                            val y =
                                bounds.floatingOffsetY
                                    .takeIf { it >= 0 }
                                    ?.coerceAtMost(h - bh) ?: top
                            bounds =
                                bounds.copy(
                                    floatingOffsetX = (x + dx).coerceIn(0f, w - bw),
                                    floatingOffsetY = (y + dy).coerceIn(0f, h - bh),
                                )
                        }
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Calculate,
                null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "科学计算器",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        IconButton(
            { switch(if (docked) floating else dock) },
            Modifier.size(38.dp),
        ) {
            Icon(
                if (docked) Icons.Rounded.OpenInNew
                else Icons.Rounded.VerticalSplit,
                if (docked) "悬浮" else "靠右停靠",
            )
        }
        IconButton({ switch(mini) }, Modifier.size(38.dp)) {
            Icon(Icons.Rounded.Remove, "最小化")
        }
        IconButton(close, Modifier.size(38.dp)) {
            Icon(Icons.Rounded.Close, "关闭计算器")
        }
    }
}
