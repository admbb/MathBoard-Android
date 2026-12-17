package com.mathboard.nativeapp

import com.mathboard.nativeapp.model.TeachingStage
import com.mathboard.nativeapp.network.OrcaAiClient
import org.junit.Assert.*
import org.junit.Test

class TeachingStageTest {
    @Test fun restorePreferenceFallsBackToMiddleSchool() {
        assertEquals(TeachingStage.MIDDLE, TeachingStage.restore(null))
        assertEquals(TeachingStage.MIDDLE, TeachingStage.restore("retired"))
        for (stage in TeachingStage.entries) assertEquals(stage, TeachingStage.restore(stage.name))
    }

    @Test fun shortCardsSendDistinctInstructionsAndOnlyFirstNeedsCanvas() {
        assertEquals(12, TeachingStage.entries.flatMap { it.cards }.map { it.prompt }.distinct().size)
        for (stage in TeachingStage.entries) {
            assertEquals(4, stage.cards.size)
            assertEquals("解析画布手写题", stage.cards.first().title)
            assertEquals(stage.cards.first(), stage.cards.single { it.captureCanvas })
            for (card in stage.cards) {
                assertTrue(card.summary, card.summary.length in 16..20)
                assertEquals(2, card.twoLineSummary.lines().size)
                assertTrue(card.twoLineSummary.lines().all { it.length <= 10 })
                assertTrue(card.prompt.length > card.summary.length)
                assertFalse(card.summary.endsWith("…"))
                assertFalse(card.prompt.contains("定积分"))
            }
        }
    }

    @Test fun lanAppliesGradeRulesToCardsAndTypedQuestions() {
        assertTrue(TeachingStage.PRIMARY.systemPrompt.contains("不使用初中方程"))
        assertTrue(TeachingStage.MIDDLE.systemPrompt.contains("严禁使用高中导数、向量或洛必达法则"))
        assertTrue(TeachingStage.HIGH.systemPrompt.contains("不使用定积分"))
        for (stage in TeachingStage.entries) {
            for (question in stage.cards.map { it.prompt } + "还有其他解法吗？") {
                val body = stage.lanQuestion(question)
                assertTrue(body.contains(stage.systemPrompt))
                assertTrue(body.endsWith(question))
            }
        }
    }

    @Test fun onlineSystemInstructionsSeparateFromQuestionAndImages() {
        for (stage in TeachingStage.entries) {
            val question = stage.cards.first().prompt
            val history = listOf("user" to "问题", "assistant" to "解答")
            val gemini = OrcaAiClient.tutorBody(true, "gemini", stage, question, history, listOf("image"))
            assertEquals(stage.systemPrompt,
                gemini.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text"))
            val contents = gemini.getJSONArray("contents")
            assertEquals("model", contents.getJSONObject(1).getString("role"))
            val parts = contents.getJSONObject(2).getJSONArray("parts")
            assertEquals(question, parts.getJSONObject(0).getString("text"))
            assertEquals("image", parts.getJSONObject(1).getJSONObject("inline_data").getString("data"))
            for (model in listOf("deepseek", "doubao")) {
                val messages = OrcaAiClient.tutorBody(false, model, stage, question, history, listOf("image"))
                    .getJSONArray("messages")
                assertEquals("system", messages.getJSONObject(0).getString("role"))
                assertEquals(stage.systemPrompt, messages.getJSONObject(0).getString("content"))
                assertEquals("user", messages.getJSONObject(3).getString("role"))
                val content = messages.getJSONObject(3).getJSONArray("content")
                assertEquals(question, content.getJSONObject(0).getString("text"))
                assertEquals("image_url", content.getJSONObject(1).getString("type"))
                val typed = OrcaAiClient.tutorBody(false, model, stage, "追问", history, emptyList())
                assertEquals("追问", typed.getJSONArray("messages").getJSONObject(3).getString("content"))
            }
        }
    }
}
