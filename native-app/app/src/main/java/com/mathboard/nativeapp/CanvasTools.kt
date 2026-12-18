package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.widget.Toast
import com.mathboard.nativeapp.model.LassoMode
import com.mathboard.nativeapp.model.EraserMode
import com.mathboard.nativeapp.model.LaserMode
import com.mathboard.nativeapp.model.PenNibStyle
import com.mathboard.nativeapp.model.PencilGrade
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.model.isGeometry
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceState

internal fun MainActivity.restoreToolPreferences() = with(uiState) {
    val p = toolPrefs
    penNibStyle = PenNibStyle.entries.firstOrNull { it.name == p.getString("nib", null) } ?: penNibStyle
    penPressureSensitivity = p.getFloat("pressure", penPressureSensitivity)
    pencilGrade = PencilGrade.entries.firstOrNull { it.name == p.getString("grade", null) } ?: pencilGrade
    pencilTiltShading = p.getBoolean("tilt", pencilTiltShading)
    highlighterStraight = p.getBoolean("straight", false)
    highlighterWidth = p.getFloat("markerWidth", highlighterWidth)
    highlighterAlpha = p.getInt("markerAlpha", highlighterAlpha)
    eraserMode = EraserMode.entries.firstOrNull { it.name == p.getString("eraser", null) } ?: eraserMode
    eraserRadius = p.getFloat("radius", eraserRadius)
    eraserHighlighterOnly = p.getBoolean("markerOnly", false)
    laserMode = LaserMode.entries.firstOrNull { it.name == p.getString("laser", null) } ?: laserMode
    laserColor = p.getInt("laserColor", laserColor)
    laserRadius = p.getFloat("laserRadius", laserRadius)
    laserDurationMs = p.getInt("duration", laserDurationMs)
    autoStraighten = p.getBoolean("autoStraighten", true)
    lastShape = ToolType.entries.firstOrNull { it.name == p.getString("shape", null) && it.isGeometry } ?: ToolType.ARROW
    shapeDashed = p.getBoolean("dash", false)
    shapeFilled = p.getBoolean("fill", false)
    doubleArrow = p.getBoolean("doubleArrow", false)
    onSelectTool(ToolType.PEN)
}

private val ToolType.inkSlot get() = when {
    isGeometry -> "geometry"
    this == ToolType.PENCIL -> "pencil"
    this == ToolType.HIGHLIGHTER -> "marker"
    else -> "pen"
}

internal fun MainActivity.applyTool() = with(uiState) {
    canvasView.activeTool = activeTool
    canvasView.activeColor = activeColor
    canvasView.activeWidth = activeWidth
    canvasView.penNibStyle = penNibStyle
    canvasView.penPressureSensitivity = penPressureSensitivity
    canvasView.pencilGrade = pencilGrade
    canvasView.pencilTiltShading = pencilTiltShading
    canvasView.highlighterWidth = highlighterWidth
    canvasView.highlighterAlpha = highlighterAlpha
    canvasView.highlighterStraight = highlighterStraight
    canvasView.eraserMode = eraserMode
    canvasView.eraserRadius = eraserRadius
    canvasView.eraserHighlighterOnly = eraserHighlighterOnly
    canvasView.laserMode = laserMode
    canvasView.laserColor = laserColor
    canvasView.laserRadius = laserRadius
    canvasView.laserDurationMs = laserDurationMs
    canvasView.autoStraightenLine = autoStraighten
    canvasView.shapeDashed = shapeDashed
    canvasView.shapeFilled = shapeFilled
    canvasView.doubleArrow = doubleArrow
    canvasView.invalidate()
}

internal inline fun MainActivity.updateTool(change: GeminiWorkspaceState.() -> Unit) = with(uiState) {
    change()
    applyTool()
    toolPrefs.edit()
        .putInt(activeTool.inkSlot + "_color", activeColor)
        .putFloat(activeTool.inkSlot + "_width", activeWidth)
        .putString("nib", penNibStyle.name).putFloat("pressure", penPressureSensitivity)
        .putString("grade", pencilGrade.name).putBoolean("tilt", pencilTiltShading)
        .putBoolean("straight", highlighterStraight).putFloat("markerWidth", highlighterWidth)
        .putInt("markerAlpha", highlighterAlpha).putString("eraser", eraserMode.name)
        .putFloat("radius", eraserRadius).putBoolean("markerOnly", eraserHighlighterOnly)
        .putString("laser", laserMode.name).putInt("laserColor", laserColor)
        .putFloat("laserRadius", laserRadius).putInt("duration", laserDurationMs)
        .putBoolean("autoStraighten", autoStraighten)
        .putBoolean("dash", shapeDashed).putBoolean("fill", shapeFilled)
        .putBoolean("doubleArrow", doubleArrow).apply()
}

internal fun MainActivity.selectTool(tool: ToolType) = with(uiState) {
    activeTool = tool
    if (tool.isGeometry && lastShape != tool) {
        lastShape = tool
        toolPrefs.edit().putString("shape", tool.name).apply()
    }
    val defaultColor = if (tool == ToolType.HIGHLIGHTER) 0xFFFFD600.toInt() else 0xFF1C1C1E.toInt()
    activeColor = toolPrefs.getInt(tool.inkSlot + "_color", defaultColor)
    activeWidth = toolPrefs.getFloat(tool.inkSlot + "_width", 3.2f)
    applyTool()
}

internal fun MainActivity.selectColor(color: Int) = updateTool { activeColor = color }

internal fun MainActivity.lassoMode(mode: LassoMode) {
    uiState.lassoMode = mode
    canvasView.lassoMode = mode
    canvasView.clearSelection()
    settings.general.edit().putString("lasso_mode", mode.name).apply()
}

internal fun MainActivity.changeWidth(width: Float) = updateTool { activeWidth = width }
internal fun MainActivity.changePenNibStyle(style: PenNibStyle) = updateTool { penNibStyle = style }
internal fun MainActivity.changePenPressure(sensitivity: Float) = updateTool { penPressureSensitivity = sensitivity }
internal fun MainActivity.changePencilGrade(grade: PencilGrade) = updateTool { pencilGrade = grade }
internal fun MainActivity.togglePencilTilt(enabled: Boolean) = updateTool { pencilTiltShading = enabled }
internal fun MainActivity.changeHighlighterWidth(width: Float) = updateTool { highlighterWidth = width }
internal fun MainActivity.changeHighlighterAlpha(alpha: Int) = updateTool { highlighterAlpha = alpha }
internal fun MainActivity.straightHighlighter(enabled: Boolean) = updateTool { highlighterStraight = enabled }
internal fun MainActivity.changeEraserMode(mode: EraserMode) = updateTool { eraserMode = mode }
internal fun MainActivity.changeEraserRadius(radius: Float) = updateTool { eraserRadius = radius }
internal fun MainActivity.toggleEraserHighlighterOnly(enabled: Boolean) = updateTool { eraserHighlighterOnly = enabled }
internal fun MainActivity.changeLaserMode(mode: LaserMode) = updateTool { laserMode = mode }
internal fun MainActivity.changeLaserColor(color: Int) = updateTool { laserColor = color }
internal fun MainActivity.changeLaserRadius(radius: Float) = updateTool { laserRadius = radius }
internal fun MainActivity.changeLaserDuration(durationMs: Int) = updateTool { laserDurationMs = durationMs }
internal fun MainActivity.toggleAutoStraighten(enabled: Boolean) = updateTool { autoStraighten = enabled }
internal fun MainActivity.shapeStyle(dashed: Boolean, filled: Boolean, doubleArrow: Boolean) = updateTool {
    shapeDashed = dashed
    shapeFilled = filled
    this.doubleArrow = doubleArrow
}

internal fun MainActivity.clearPageHandwriting() {
    if (canvasView.clearPageHandwriting()) {
        Toast.makeText(this, "已清除本页手写，可撤销", Toast.LENGTH_SHORT).show()
    }
}

internal fun MainActivity.toggleStylusOnly(enabled: Boolean) {
    uiState.stylusOnly = enabled
    canvasView.palmRejection.stylusOnlyWriting = enabled
    settings.general
        .edit()
        .putBoolean("stylus_only", enabled)
        .apply()
    Toast.makeText(
        this,
        if (enabled) "Pencil 模式已开启：S Pen 书写，手指滑动平移画布" else "Pencil 模式已关闭：手指与 S Pen 均可书写",
        Toast.LENGTH_SHORT
    ).show()
}

internal fun MainActivity.addQuickColor(color: Int) {
    if (!uiState.quickColors.contains(color) && uiState.quickColors.size < 10) {
        uiState.quickColors.add(color)
        saveQuickColors()
    }
}

internal fun MainActivity.removeQuickColor(color: Int) {
    if (uiState.quickColors.size > 1) {
        uiState.quickColors.remove(color)
        saveQuickColors()
    }
}

internal fun MainActivity.loadQuickColors() {
    val saved = settings.general.getString("quick_colors", null)
    if (!saved.isNullOrBlank()) {
        val parsed = saved.split(",").mapNotNull { it.toIntOrNull() }
        if (parsed.isNotEmpty()) {
            uiState.quickColors.clear()
            uiState.quickColors.addAll(parsed.take(10))
        }
    }
}

internal fun MainActivity.saveQuickColors() {
    settings.general
        .edit()
        .putString("quick_colors", uiState.quickColors.joinToString(","))
        .apply()
}
