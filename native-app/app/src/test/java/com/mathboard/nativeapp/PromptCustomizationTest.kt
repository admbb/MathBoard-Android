package com.mathboard.nativeapp

import androidx.datastore.preferences.core.emptyPreferences
import com.mathboard.nativeapp.model.CustomQuickPrompt
import com.mathboard.nativeapp.model.TeachingStage
import com.mathboard.nativeapp.network.OrcaAiClient
import com.mathboard.nativeapp.storage.PreferenceBank
import com.mathboard.nativeapp.storage.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PromptCustomizationTest {
    private val stage = TeachingStage.MIDDLE

    @Test fun defaultsAndOverrides() {
        for (grade in TeachingStage.entries) {
            assertEquals(grade.systemPrompt, grade.effectiveSystemPrompt())
            assertEquals(grade.lanQuestion("题目"), grade.effectiveLanQuestion("题目", " ", ""))
            val suffix = "\n\n【教师补充要求】\n分步作答"
            assertEquals(grade.systemPrompt + suffix, grade.effectiveSystemPrompt(null, " 分步作答 "))
            assertEquals("自定义", grade.effectiveSystemPrompt(" 自定义 "))
            assertEquals("自定义$suffix", grade.effectiveSystemPrompt("自定义", "分步作答"))
            assertEquals("【本轮教学要求】\n自定义$suffix\n\n【用户问题】\n题目",
                grade.effectiveLanQuestion("题目", "自定义", "分步作答"))
        }
    }

    @Test fun systemMessageOnBothTransports() {
        for (override in listOf(null, " ", "先问思路")) {
            val expected = override?.takeIf { it.isNotBlank() } ?: stage.systemPrompt
            fun body(gemini: Boolean) = OrcaAiClient.tutorBody(
                gemini, if (gemini) "gemini" else "gpt", stage, "题目", emptyList(), emptyList(), override
            )
            assertEquals(expected, body(true).getJSONObject("systemInstruction")
                .getJSONArray("parts").getJSONObject(0).getString("text"))
            val first = body(false).getJSONArray("messages").getJSONObject(0)
            assertEquals("system", first.getString("role"))
            assertEquals(expected, first.getString("content"))
        }
    }

    @Test fun quickPromptsAndReset() = runBlocking {
        val bank = PreferenceBank(null, emptyPreferences(), this) {}
        val repo = SettingsRepository(bank)
        val reader = SettingsRepository(bank)
        val items = List(14) { CustomQuickPrompt("$it", "模板 $it", "第一行\n第二行", it % 2 == 0) }
        repo.saveCustomQuickPrompts(items)
        assertEquals(items.take(12), reader.loadCustomQuickPrompts())
        assertEquals(items.take(12), reader.quickPrompts.first())
        for (bad in listOf("not-json", "{}", "[{}]")) {
            repo.customQuickPromptsJson = bad
            assertTrue(reader.loadCustomQuickPrompts().isEmpty())
        }
        repo.stage = stage.name
        repo.extraSystemPrompt = "补充"
        repo.customOcrPrompt = "公式"
        TeachingStage.entries.forEach { repo.setCustomStagePrompt(it.name, it.label) }
        assertEquals(stage.label, reader.customStagePrompt(stage.name))
        repo.saveCustomQuickPrompts(items)
        repo.resetAllPrompts()
        assertTrue(reader.loadCustomQuickPrompts().isEmpty())
        assertEquals(stage.name, reader.stage)
        assertEquals("", reader.extraSystemPrompt)
        assertEquals("", reader.customOcrPrompt)
        TeachingStage.entries.forEach { assertEquals("", reader.customStagePrompt(it.name)) }
        bank.finish()
    }
}
