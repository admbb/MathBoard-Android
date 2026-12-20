package com.mathboard.nativeapp.network

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalFormulaOcrMirrorTest {
    @get:Rule val folder = TemporaryFolder()
    private val ocr = ModelMirrors
    private val encoder = ocr.legacyAssets.single { it.name == "encoder_model.onnx" }

    @Test fun onlyAcceptExactRemainingRange() {
        ocr.checkRange("bytes 40-99/100", 40, 100)
        for (value in listOf(null, "bytes 0-99/100", "bytes 40-99/101", "bytes 40-90/100")) {
            assertTrue(runCatching { ocr.checkRange(value, 40, 100) }.isFailure)
        }
    }

    @Test fun rootAndSubpath() {
        val root = "https://my-hf.example.com"
        for (raw in listOf(root, "  $root/ ")) {
            assertEquals("$root/breezedeus/pix2text-mfr/resolve/main/", ocr.normalizeCustomMirrorUrl(raw).getOrThrow())
        }
        assertEquals("$root/proxy/mfr/", ocr.normalizeCustomMirrorUrl("$root/proxy/mfr").getOrThrow())
        assertTrue(ocr.normalizeCustomMirrorUrl("https://192.168.1.20:8443/files").isSuccess)
    }

    @Test fun rejectInsecureMirrors() {
        for (raw in listOf("not a URL","http://hf-mirror.com","https://127.0.0.1/mfr","https://169.254.169.254/mfr",
            "https://localhost/mfr","https://user:pass@mirror.example.com","https://[::1]/","https://[fe90::1]",
            "https://127.1","https://localhost./","https://[::ffff:127.0.0.1]/","https://a.test/?key=secret")) {
            assertTrue(raw, ocr.normalizeCustomMirrorUrl(raw).isFailure)
        }
    }

    @Test fun validateRedirectsForEverySource() {
        for (custom in listOf(true,false)) {
            for (url in listOf("http://hf-mirror.com","https://169.254.1.2","https://[::1]")) {
                assertTrue(runCatching { ocr.checkTarget(url.toHttpUrl(), custom) }.isFailure)
            }
        }
        val custom = "https://school.example.org".toHttpUrl()
        ocr.checkTarget(custom,true)
        assertTrue(runCatching { ocr.checkTarget(custom,false) }.isFailure)
    }

    @Test fun fallbackOrderAndActiveModelPath() {
        val defaults = listOf("hf-mirror.com","huggingface.co")
        assertEquals("",ocr.normalizeCustomMirrorUrl("  ").getOrThrow())
        for (raw in listOf("", "  ", "http://127.0.0.1"))
            assertEquals(defaults,ocr.candidates(raw,encoder).map { it.url.host })
        val asset = encoder.copy(uri = "owner/cache/resolve/rev/encoder_model.onnx")
        val choices = ocr.candidates("https://school.test",asset)
        assertEquals(listOf("school.test")+defaults,choices.map { it.url.host })
        assertEquals(listOf(true,false,false),choices.map { it.isCustom })
        assertTrue(choices.all { it.url.encodedPath == "/" + asset.uri })
        assertEquals("/local/encoder_model.onnx",ocr.candidates("https://school.test/local",asset).first().url.encodedPath)
    }

    @Test fun resumeAndRemoveCorruptFiles() {
        val sample = Artifact("test","a/b",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        val file = folder.newFile("test.tmp")
        file.writeText("ab")
        val digest = ocr.digestOf(file)
        file.appendText("c")
        digest.update("c".toByteArray())
        assertTrue(ocr.retainVerified(file,sample,digest))
        assertTrue(ocr.valid(file,sample))
        file.writeText("abd")
        assertFalse(ocr.retainVerified(file,sample))
        assertFalse(file.exists())
        val partial = folder.newFile(encoder.name)
        partial.writeBytes(ByteArray(2048))
        assertFalse(ocr.retainVerified(partial,encoder))
        assertFalse(partial.exists())
    }
    @Test fun corruptMirrorFallsBackAndPausePreservesPartial() = kotlinx.coroutines.runBlocking {
        val sample = Artifact("test","a/b",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        val file = folder.newFile("test.part")
        val attempts = mutableListOf<String>()
        assertTrue(ocr.fetchVerified("https://school.test",sample,file) { candidate ->
            attempts += candidate.url.host
            if (!candidate.isCustom) assertFalse(file.exists())
            file.writeText(if (candidate.isCustom) "bad" else "abc")
            ocr.digestOf(file)
        })
        assertEquals(listOf("school.test","hf-mirror.com"),attempts)
        assertEquals("abc",file.readText())
        file.writeText("a")
        assertFalse(ocr.fetchVerified("",sample,file) { null })
        assertEquals("a",file.readText())
        val failure = runCatching {
            ocr.fetchVerified("https://school.test",sample,file) {
                file.writeText("bad")
                ocr.digestOf(file)
            }
        }.exceptionOrNull()
        for (fragment in listOf("school.test","hf-mirror.com","huggingface.co","SHA-256"))
            assertTrue(failure?.message.orEmpty().contains(fragment))
        assertFalse(file.exists())
    }
}
