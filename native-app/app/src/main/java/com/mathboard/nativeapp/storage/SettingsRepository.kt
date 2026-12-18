package com.mathboard.nativeapp.storage

import android.content.Context
import android.net.Uri

/** Keep the existing keys and persisted SAF grants across upgrades. */
internal class SettingsRepository(context: Context) {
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
