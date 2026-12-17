package com.mathboard.nativeapp

import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.network.OrcaAiClient
import com.mathboard.nativeapp.network.OrcaLanRpcClient
import com.mathboard.nativeapp.ui.gemini.GeminiChatMessage
import com.mathboard.nativeapp.ui.gemini.historyFor
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AiRegressionTest {
    @Test fun fingerprintMatchesDesktopEvenForFractions() {
        val fields = JSONObject("""{"body":{"kind":"message","role":"user","blocks":[{"type":"text","text":"36/4"}]}}""")
        assertEquals("cdb6875dbc4c2fddda04cdc4ed9c67f25f6879b8e1b281a65ee275c529015437",
            OrcaLanRpcClient.structuredPayloadFingerprint("agentSession.send", "test", fields))
        assertEquals("\"1/2\\n\\\\frac{1}{2} 👋\"", OrcaLanRpcClient.canonicalizeJson("1/2\n\\frac{1}{2} 👋"))
    }

    @Test fun distinguishRpcAndAgentSuccess() {
        val refused = JSONObject("""{"ok":true,"result":{"ok":false,"refusal":{"message":"bad fingerprint"}}}""")
        val error = runCatching { OrcaLanRpcClient.checkedResult(refused) }.exceptionOrNull()
        assertTrue(error?.message?.contains("bad fingerprint") == true)
        val created = JSONObject("""{"ok":true,"result":{"ok":true,"value":{"fence":5}}}""")
        assertEquals(5, OrcaLanRpcClient.checkedResult(created).getInt("fence"))
    }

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

    @Test fun attachmentProtocol() = runBlocking {
        val data = ByteArray(513000) { it.toByte() }
        val out = ByteArrayOutputStream()
        var chunks = 0
        val path = OrcaLanRpcClient.uploadAttachment("session", data) { name, params ->
            when (name) {
                "agentSessionAttachment.uploadStart" -> {
                    assertEquals("session", params.getString("sessionId"))
                    assertEquals(data.size, params.getInt("byteLength"))
                    JSONObject().put("uploadId","id")
                }
                "agentSessionAttachment.uploadAppend" -> {
                    assertEquals("id", params.getString("uploadId"))
                    assertEquals(out.size(), params.getInt("offset"))
                    val chunk = params.getString("contentBase64")
                    assertTrue(chunk.length <= 524288)
                    out.write(Base64.getDecoder().decode(chunk))
                    chunks++
                    JSONObject().put("receivedBytes", out.size())
                }
                "agentSessionAttachment.uploadCommit" -> JSONObject().put("path","image.png").put("byteLength",out.size())
                else -> error(name)
            }
        }
        assertEquals("image.png", path)
        assertEquals(3, chunks)
        assertArrayEquals(data, out.toByteArray())
    }

    @Test fun incompleteUploadAborts() = runBlocking {
        val calls = mutableListOf<String>()
        val result = runCatching {
            OrcaLanRpcClient.uploadAttachment("session", ByteArray(10)) { name, _ ->
                calls.add(name.substringAfter("upload"))
                JSONObject().put("uploadId","id").put("receivedBytes", 9)
            }
        }
        assertTrue(result.isFailure)
        assertEquals(listOf("Start","Append","Abort"), calls)
    }

    @Test fun noLegacyResendAfterTimeoutOrAuthFailure() {
        assertFalse(OrcaLanRpcClient.isMissingMethod("send timed out"))
        assertFalse(OrcaLanRpcClient.isMissingMethod("permission_denied"))
        assertTrue(OrcaLanRpcClient.isMissingMethod("[method_not_found]"))
    }
}
