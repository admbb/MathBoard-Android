package com.mathboard.nativeapp.storage

import android.content.Context
import android.net.Uri

/** Keep the existing keys and persisted SAF grants across upgrades. */
internal class SettingsRepository(context: Context) {
    val sync = context.getSharedPreferences("mathboard_lan_sync", Context.MODE_PRIVATE)
    val general = context.getSharedPreferences("mathboard_prefs", Context.MODE_PRIVATE)
    val tools = context.getSharedPreferences("canvas_tools", Context.MODE_PRIVATE)
    val windows = context.getSharedPreferences("mathboard_window_layouts_v1", Context.MODE_PRIVATE)
    private val teaching = context.getSharedPreferences("assistant_teaching", Context.MODE_PRIVATE)

    var stage: String?
        get() = teaching.getString("stage", null)
        set(value) { teaching.edit().putString("stage", value).apply() }
    var dockEdge: String?
        get() = tools.getString("dock_edge", null)
        set(value) { tools.edit().putString("dock_edge", value).apply() }
    var brushPinned: Boolean
        get() = tools.getBoolean("wheel_pinned", false)
        set(value) { tools.edit().putBoolean("wheel_pinned", value).apply() }
    var quickPinned: Boolean
        get() = tools.getBoolean("quick_wheel_pinned", false)
        set(value) { tools.edit().putBoolean("quick_wheel_pinned", value).apply() }
    var quickLabels: Boolean
        get() = tools.getBoolean("quick_wheel_labels", true)
        set(value) { tools.edit().putBoolean("quick_wheel_labels", value).apply() }

    private val references = context.getSharedPreferences("references", Context.MODE_PRIVATE)

    var folder: Boolean
        get() = references.getBoolean("folder", false)
        set(value) { references.edit().putBoolean("folder", value).apply() }

    var clean: Boolean
        get() = references.getBoolean("clean", true)
        set(value) { references.edit().putBoolean("clean", value).apply() }

    fun recent(folder: Boolean): Uri? =
        references.getString(if (folder) "tree" else "pdf", null)?.let(Uri::parse)

    fun rememberSource(folder: Boolean, uri: Uri) {
        references.edit().putString(if (folder) "tree" else "pdf", uri.toString()).apply()
    }
}
