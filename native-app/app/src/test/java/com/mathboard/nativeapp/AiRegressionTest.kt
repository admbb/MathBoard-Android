package com.mathboard.nativeapp

import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.network.OrcaAiClient
import com.mathboard.nativeapp.ui.gemini.GeminiChatMessage
import com.mathboard.nativeapp.ui.gemini.historyFor
import org.junit.Assert.*
import org.junit.Test

class AiRegressionTest {
    @Test fun visionCapabilities() {
        assertTrue(OnlineOcrClient.supportsImages("deepseek", OnlineOcrClient.defaultModelFor("deepseek")))
        assertFalse(OnlineOcrClient.supportsImages("deepseek", "deepseek-v4-pro"))
        assertFalse(OnlineOcrClient.supportsImages("deepseek", "deepseek-reasoner"))
        assertTrue(OnlineOcrClient.supportsImages("gemini", "gemini-2.5-flash"))
    }

    @Test fun streamHandlesNullsAndReasoning() {
        val start = """{"choices":[{"delta":{"reasoning_content":"reason","content":null}}]}"""
        assertEquals(true to "", OrcaAiClient.parseDelta(start, false))
        val answer = """{"choices":[{"delta":{"reasoning_content":null,"content":"答案"}}]}"""
        assertEquals(false to "答案", OrcaAiClient.parseDelta(answer, false))
        val gemini = """{"candidates":[{"content":{"parts":[{"thought":true,"text":"reason"},{"text":"a"},{"text":"b"}]}}]}"""
        assertEquals(false to "ab", OrcaAiClient.parseDelta(gemini, true))
        assertTrue(runCatching { OrcaAiClient.parseDelta("""{"error":{"code":429}}""", false) }.isFailure)
    }

    @Test fun onlyCompleteTurnsFromThisProvider() {
        val messages = (1..7).flatMap { i ->
            listOf(GeminiChatMessage(isUser = true, text = "q$i"),
                GeminiChatMessage(isUser = false, text = "a$i", provider = if (i == 6) "orca_lan" else "deepseek",
                    complete = i != 7))
        }
        assertEquals(listOf("q3","a3","q4","a4","q5","a5"), historyFor(messages, "deepseek").map { it.second })
        assertTrue(historyFor(messages,"doubao").isEmpty())
    }
}
