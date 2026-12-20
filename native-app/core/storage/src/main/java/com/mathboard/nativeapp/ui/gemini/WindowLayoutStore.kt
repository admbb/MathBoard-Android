package com.mathboard.nativeapp.ui.gemini

import android.content.Context

enum class AiWindowMode {
    DOCKED_RIGHT,
    FLOATING,
    FULLSCREEN,
    MINIMIZED
}

/**
 * Persists last window mode, docked width, floating position/size, and minimized bubble position
 * for Orca AI, GeoGebra, and the Video Player windows so they reopen exactly where left off.
 */
object WindowLayoutStore {

    data class SavedBounds(
        val mode: AiWindowMode,
        val dockedWidthDp: Float,
        val floatingWidthDp: Float,
        val floatingHeightDp: Float,
        val floatingOffsetX: Float,
        val floatingOffsetY: Float,
        val bubbleOffsetX: Float,
        val bubbleOffsetY: Float
    )

    fun load(
        context: Context,
        key: String,
        defaultMode: AiWindowMode,
        defaultDockedW: Float,
        defaultFloatW: Float,
        defaultFloatH: Float
    ): SavedBounds {
        val sp = com.mathboard.nativeapp.storage.SettingsRepository(context).windows
        val modeName = sp.getString("${key}_mode", defaultMode.name) ?: defaultMode.name
        val mode = runCatching { AiWindowMode.valueOf(modeName) }.getOrDefault(defaultMode)
        return SavedBounds(
            mode = mode,
            dockedWidthDp = sp.getFloat("${key}_dock_w", defaultDockedW),
            floatingWidthDp = sp.getFloat("${key}_float_w", defaultFloatW),
            floatingHeightDp = sp.getFloat("${key}_float_h", defaultFloatH),
            floatingOffsetX = sp.getFloat("${key}_float_x", -1f),
            floatingOffsetY = sp.getFloat("${key}_float_y", -1f),
            bubbleOffsetX = sp.getFloat("${key}_bubble_x", -1f),
            bubbleOffsetY = sp.getFloat("${key}_bubble_y", -1f)
        )
    }

    fun save(
        context: Context,
        key: String,
        mode: AiWindowMode,
        dockedWidthDp: Float,
        floatingWidthDp: Float,
        floatingHeightDp: Float,
        floatingOffsetX: Float,
        floatingOffsetY: Float,
        bubbleOffsetX: Float,
        bubbleOffsetY: Float
    ) {
        com.mathboard.nativeapp.storage.SettingsRepository(context).windows.edit()
            .putString("${key}_mode", mode.name)
            .putFloat("${key}_dock_w", dockedWidthDp)
            .putFloat("${key}_float_w", floatingWidthDp)
            .putFloat("${key}_float_h", floatingHeightDp)
            .putFloat("${key}_float_x", floatingOffsetX)
            .putFloat("${key}_float_y", floatingOffsetY)
            .putFloat("${key}_bubble_x", bubbleOffsetX)
            .putFloat("${key}_bubble_y", bubbleOffsetY)
            .apply()
    }
}
