package com.mathboard.nativeapp.storage

import android.content.Context
import android.net.Uri
import com.mathboard.nativeapp.model.CustomQuickPrompt
import com.mathboard.nativeapp.model.TeachingStage
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Keep the existing keys and persisted SAF grants across upgrades. */
class SettingsRepository(private val bank: PreferenceBank) {
    constructor(context: Context) : this(PreferenceStores.ordinary(context))
    val state get() = bank.state
    val sync = bank.section("mathboard_lan_sync")
    val general = bank.section("mathboard_prefs")
    val tools = bank.section("canvas_tools")
    val windows = bank.section("mathboard_window_layouts_v1")
    private val teaching = bank.section("assistant_teaching")

    companion object {
        const val MAX_QUICK_PROMPTS = 12
        private const val EXTRA = "extra_system_prompt"
        private const val OCR = "custom_ocr_prompt"
        private const val QUICK = "custom_quick_prompts_v1"
        private val json = Json { ignoreUnknownKeys = true }
    }

    private fun stageKey(name: String) = "stage_prompt_${name.lowercase()}"
    var extraSystemPrompt: String
        get() = teaching.getString(EXTRA, "").orEmpty()
        set(value) { teaching.edit().putString(EXTRA, value).apply() }

    fun customStagePrompt(stageName: String) = teaching.getString(stageKey(stageName), "").orEmpty()
    fun setCustomStagePrompt(stageName: String, value: String) {
        teaching.edit().putString(stageKey(stageName), value).apply()
    }

    var customOcrPrompt: String
        get() = teaching.getString(OCR, "").orEmpty()
        set(value) { teaching.edit().putString(OCR, value).apply() }

    var customQuickPromptsJson: String
        get() = teaching.getString(QUICK, "[]") ?: "[]"
        set(value) { teaching.edit().putString(QUICK, value).apply() }

    private fun decodeQuickPrompts(raw: String): List<CustomQuickPrompt> = try {
        json.decodeFromString<List<CustomQuickPrompt>>(raw)
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && it.prompt.isNotBlank() }
            .distinctBy { it.id }.take(MAX_QUICK_PROMPTS)
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    val quickPrompts = state.map { customQuickPromptsJson }.distinctUntilChanged().map(::decodeQuickPrompts)
    fun loadCustomQuickPrompts() = decodeQuickPrompts(customQuickPromptsJson)
    fun saveCustomQuickPrompts(items: List<CustomQuickPrompt>) {
        customQuickPromptsJson = json.encodeToString(items.take(MAX_QUICK_PROMPTS))
    }

    fun resetAllPrompts() {
        val edit = teaching.edit().putString(EXTRA, null).putString(OCR, null).putString(QUICK, null)
        TeachingStage.entries.forEach { edit.putString(stageKey(it.name), null) }
        edit.apply()
    }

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

    private val references = bank.section("references")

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
