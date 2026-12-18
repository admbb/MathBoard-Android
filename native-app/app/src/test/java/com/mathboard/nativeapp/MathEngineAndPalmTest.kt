package com.mathboard.nativeapp

import android.view.MotionEvent
import com.mathboard.nativeapp.ink.PalmRejectionController
import com.mathboard.nativeapp.ink.SmartShapeRecognizer
import com.mathboard.nativeapp.math.MathExpressionEngine
import com.mathboard.nativeapp.model.StrokePoint
import com.mathboard.nativeapp.network.LocalFormulaOcrEngine
import com.mathboard.nativeapp.network.OrcaE2eeV2Session
import com.mathboard.nativeapp.network.OrcaLanRpcClient
import com.mathboard.nativeapp.network.TweetNaClBox
import com.mathboard.nativeapp.network.VideoCoverResolver
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathEngineAndPalmTest {
    @Test fun rejectsUnsupportedCharacters() {
        assertTrue(runCatching { MathExpressionEngine.parse("2=x") }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun parseAndEvaluateWithImplicitMultiplication() {
        val expr = MathExpressionEngine.parse("2x^2 + 3x - 5")
        assertEquals(9.0, MathExpressionEngine.evaluate(expr, 2.0), 1e-6)
        assertEquals(-5.0, MathExpressionEngine.evaluate(expr, 0.0), 1e-6)
    }

    @Test
    fun symbolicDerivativeSimplifiesPolynomial() {
        val expr = MathExpressionEngine.parse("x^3 + 2x")
        val deriv = MathExpressionEngine.derivative(expr, "x")
        assertEquals(14.0, MathExpressionEngine.evaluate(deriv, 2.0), 1e-6)
        assertEquals(2.0, MathExpressionEngine.evaluate(deriv, 0.0), 1e-6)
    }

    @Test
    fun definiteIntegralSimpsonAccuracy() {
        val expr = MathExpressionEngine.parse("x^2")
        val integral = MathExpressionEngine.definiteIntegral(expr, 0.0, 3.0)
        assertEquals(9.0, integral, 1e-5)
    }

    @Test
    fun solveRootsFindsQuadraticSolutions() {
        val roots = MathExpressionEngine.solveRoots("x^2 - 4 = 0")
        assertEquals(2, roots.size)
        assertEquals(-2.0, roots[0], 1e-4)
        assertEquals(2.0, roots[1], 1e-4)
    }

    @Test
    fun palmRejectionBlocksSingleFingerAllowsTwoFingerPinch() {
        val ctrl = PalmRejectionController(postStylusGraceMs = 380L)
        ctrl.stylusOnlyWriting = false

        // S Pen enters hover
        ctrl.onHoverEvent(MotionEvent.ACTION_HOVER_ENTER, MotionEvent.TOOL_TYPE_STYLUS, 1000L)
        // Single-finger palm contact during hover must be rejected
        assertTrue(ctrl.shouldRejectFingerDraw(MotionEvent.TOOL_TYPE_FINGER, pointerCount = 1, eventTimeMs = 1050L))
        // Two-finger pinch zoom must always pass through
        assertFalse(ctrl.shouldRejectFingerDraw(MotionEvent.TOOL_TYPE_FINGER, pointerCount = 2, eventTimeMs = 1050L))

        // S Pen exits hover; within 380ms grace period single-finger still rejected
        ctrl.onHoverEvent(MotionEvent.ACTION_HOVER_EXIT, MotionEvent.TOOL_TYPE_STYLUS, 1100L)
        assertTrue(ctrl.shouldRejectFingerDraw(MotionEvent.TOOL_TYPE_FINGER, pointerCount = 1, eventTimeMs = 1300L))
        // After grace period, single-finger allowed when stylusOnlyWriting = false
        assertFalse(ctrl.shouldRejectFingerDraw(MotionEvent.TOOL_TYPE_FINGER, pointerCount = 1, eventTimeMs = 1600L))

        // Stylus side-button detection
        assertTrue(PalmRejectionController.isSideButtonErase(MotionEvent.BUTTON_STYLUS_PRIMARY, MotionEvent.TOOL_TYPE_STYLUS))
        assertFalse(PalmRejectionController.isSideButtonErase(0, MotionEvent.TOOL_TYPE_STYLUS))
    }

    @Test
    fun videoResolverNormalizesAndBuildsEmbedPlayers() {
        val rawBili = "bilibili.com/video/BV1dACuz5ENn/?trackid=web_pegasus_0&p=2&t=125"
        assertTrue(VideoCoverResolver.looksLikeVideoInput(rawBili))
        val norm = VideoCoverResolver.normalizeUrl(rawBili)
        assertTrue(norm.startsWith("https://bilibili.com/video/BV1dACuz5ENn/"))

        val biliSpec = VideoCoverResolver.buildEmbedSpec(rawBili, "02:05")
        assertEquals("B站播放器", biliSpec.platformLabel)
        assertTrue(biliSpec.embedUrl.contains("bvid=BV1dACuz5ENn"))
        assertTrue(biliSpec.embedUrl.contains("page=2"))
        assertTrue(biliSpec.embedUrl.contains("t=125"))

        val ytSpec = VideoCoverResolver.buildEmbedSpec("https://youtu.be/dQw4w9WgXcQ?t=45", "00:00")
        assertEquals("YouTube", ytSpec.platformLabel)
        assertTrue(ytSpec.embedUrl.contains("/embed/dQw4w9WgXcQ"))
        assertTrue(ytSpec.embedUrl.contains("start=45"))

        val mp4Spec = VideoCoverResolver.buildEmbedSpec("https://cdn.example.com/lesson.mp4")
        assertTrue(mp4Spec.isDirectVideo)

        assertTrue(VideoCoverResolver.isBlockedHost("127.0.0.1"))
        assertTrue(VideoCoverResolver.isBlockedHost("localhost"))
        assertTrue(VideoCoverResolver.isAllowedCoverHost("https://i0.hdslb.com/bfs/archive/test.jpg"))
        assertFalse(VideoCoverResolver.isAllowedCoverHost("http://i0.hdslb.com/bfs/archive/test.jpg"))
    }

    @Test
    fun smartShapeRecognizerDetectsLineCircleAndRectangle() {
        // 1. Nearly horizontal line
        val linePts = (0..20).map { i -> StrokePoint(100f + i * 15f, 200f + (i % 2) * 1.5f) }
        val lineRes = SmartShapeRecognizer.recognize(linePts)
        assertEquals("直线", lineRes?.kind)
        assertEquals(2, lineRes?.points?.size)

        // 2. Circle
        val circlePts = (0..40).map { i ->
            val t = 2.0 * PI * i / 40.0
            StrokePoint(300f + (80f * cos(t)).toFloat(), 300f + (80f * sin(t)).toFloat())
        }
        val circleRes = SmartShapeRecognizer.recognize(circlePts)
        assertEquals("圆形", circleRes?.kind)

        // 3. Rectangle
        val rectPts = mutableListOf<StrokePoint>()
        for (i in 0..10) rectPts.add(StrokePoint(100f + i * 20f, 100f))
        for (i in 0..10) rectPts.add(StrokePoint(300f, 100f + i * 12f))
        for (i in 0..10) rectPts.add(StrokePoint(300f - i * 20f, 220f))
        for (i in 0..10) rectPts.add(StrokePoint(100f, 220f - i * 12f))
        val rectRes = SmartShapeRecognizer.recognize(rectPts)
        assertEquals("矩形", rectRes?.kind)

        // 4. Local OCR allowlist security
        assertTrue(LocalFormulaOcrEngine.isAllowedHost("hf-mirror.com"))
        assertTrue(LocalFormulaOcrEngine.isAllowedHost("huggingface.co"))
        assertFalse(LocalFormulaOcrEngine.isAllowedHost("evil.example.com"))
    }

    @Test
    fun pix2TextByteLevelDecodeAndLoopGuard() {
        val raw = "\\frac{1}{2}Ġ+Ġx^2Ċ=Ġ0"
        val decoded = LocalFormulaOcrEngine.byteLevelDecode(raw)
        assertEquals("\\frac{1}{2} + x^2\n= 0", decoded)

        assertEquals(
            "\\int_0^1 x^2 dx",
            LocalFormulaOcrEngine.cleanDecodedLatex("  \$\$  \\int_0^1   x^2 dx  \$\$ ")
        )

        val nonLoop = listOf(2L, 10L, 20L, 30L, 40L, 50L, 60L, 70L, 80L, 90L, 100L, 110L, 120L, 130L, 140L)
        assertFalse(LocalFormulaOcrEngine.hasTrailingRepetitionLoop(nonLoop))

        val singleLoop = listOf(2L, 10L, 20L, 30L, 40L) + List(10) { 99L }
        assertTrue(LocalFormulaOcrEngine.hasTrailingRepetitionLoop(singleLoop))

        val pairLoop = listOf(2L, 10L, 20L, 30L, 40L, 50L, 60L) + listOf(7L, 8L, 7L, 8L, 7L, 8L, 7L, 8L)
        assertTrue(LocalFormulaOcrEngine.hasTrailingRepetitionLoop(pairLoop))
    }

    @Test
    fun tweetNaClBoxAndOrcaPairingCodec() {
        // 1. Key exchange symmetry & encrypt/decrypt round-trip
        val alice = TweetNaClBox.keyPair()
        val bob = TweetNaClBox.keyPair()
        val sharedAB = TweetNaClBox.before(bob.publicKey, alice.secretKey)
        val sharedBA = TweetNaClBox.before(alice.publicKey, bob.secretKey)
        assertTrue(sharedAB.contentEquals(sharedBA))

        val payload = """{"type":"e2ee_auth","deviceToken":"deadbeef1234"}"""
        val frame = OrcaLanRpcClient.encryptFrame(payload, sharedAB)
        assertEquals(payload, OrcaLanRpcClient.decryptFrame(frame, sharedBA))

        // Tampered ciphertext must fail authentication (returns null)
        val tampered = frame.substring(0, frame.length - 4) + "AAAA"
        assertEquals(null, OrcaLanRpcClient.decryptFrame(tampered, sharedBA))

        // 2. Official NaCl box known-answer test vector (Curve25519 + HSalsa20 + XSalsa20-Poly1305)
        fun hex(s: String): ByteArray = ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        val aliceSk = hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val bobPk = hex("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f")
        val expectedAlicePk = hex("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a")
        val derivedAlice = TweetNaClBox.keyPairFromSecretKey(aliceSk)
        assertTrue(expectedAlicePk.contentEquals(derivedAlice.publicKey))

        val nonce = hex("69696ee955b62b73cd62bda875fc73d68219e0036b7a0b37")
        val msg = hex("be075fc53c81f2d5cf141316ebeb0c7b5228c52a4c62cbd44b66849b64244ffce5ecbaaf33bd751a1ac728d45e6c61296cdc3c01233561f41db66cce314adb310e3be8250c46f06dceea3a7fa1348057e2f6556ad6b1318a024a838f21af1fde048977eb48f59ffd4924ca1c60902e52f0a089bc76897040e082f937763848645e0705")
        val expectedCipher = hex("f3ffc7703f9400e52a7dfb4b3d3305d98e993b9f48681273c29650ba32fc76ce48332ea7164d96a4476fb8c531a1186ac0dfc17c98dce87b4da7f011ec48c97271d2c20f9b928fe2270d6fb863d51738b48eeee314a7cc8ab932164548e526ae90224368517acfeabd6bb3732bc0e9da99832b61ca01b6de56244a9e88d5f9b37973f622a43d14a6599b1f654cb45a74e355a5")
        val sharedK = TweetNaClBox.before(bobPk, aliceSk)
        val actualCipher = TweetNaClBox.after(msg, nonce, sharedK)
        assertTrue(expectedCipher.contentEquals(actualCipher))
        assertTrue(msg.contentEquals(TweetNaClBox.openAfter(actualCipher, nonce, sharedK)))

        // 3. Pairing offer URL parsing (`orca://pair?code=<base64url>`)
        val offerJson = """{"v":2,"endpoint":"ws://192.168.100.40:6768","deviceToken":"tok_abc123","publicKeyB64":"${java.util.Base64.getEncoder().encodeToString(bob.publicKey)}","scope":"mobile"}"""
        val b64url = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(offerJson.toByteArray(Charsets.UTF_8))
        val parsed = OrcaLanRpcClient.parsePairingOffer("orca://pair?code=$b64url")
        assertEquals("192.168.100.40", parsed?.host)
        assertEquals(6768, parsed?.port)
        assertEquals("tok_abc123", parsed?.deviceToken)
        assertEquals(null, OrcaLanRpcClient.parsePairingOffer("https://evil.example.com"))
    }

    @Test
    fun orcaE2eeV2HandshakeAndMonotonicFraming() {
        val serverKp = TweetNaClBox.keyPair()
        val clientKp = TweetNaClBox.keyPair()
        val clientNonce = ByteArray(32) { (it + 1).toByte() }
        val desktopNonce = ByteArray(32) { (it + 65).toByte() }

        val hello = OrcaE2eeV2Session.createClientHello(clientKp, clientNonce)
        val ready = org.json.JSONObject()
            .put("type", "e2ee_ready")
            .put("v", 2)
            .put("desktopPublicKeyB64", java.util.Base64.getEncoder().encodeToString(serverKp.publicKey))
            .put("clientNonceB64", hello.clientNonceB64)
            .put("desktopNonceB64", java.util.Base64.getEncoder().encodeToString(desktopNonce))
            .put(
                "selection",
                org.json.JSONObject()
                    .put("framing", 2)
                    .put("payloadKinds", org.json.JSONArray().put("text").put("binary"))
                    .put("cipher", "xsalsa20-poly1305")
            )
            .put(
                "context",
                org.json.JSONObject()
                    .put("protocol", "orca-mobile-e2ee")
                    .put("initiator", "mobile")
                    .put("responder", "desktop")
                    .put("transport", "direct")
            )

        val session = OrcaE2eeV2Session.completeHandshake(hello, ready, serverKp.publicKey)
        assertTrue(session.transcriptHashB64.length == 44)

        // Mobile -> Desktop counter 0 & 1
        val authPlain = """{"type":"e2ee_auth","v":2,"deviceToken":"tok","transcriptHashB64":"${session.transcriptHashB64}"}"""
        val frame0 = session.sealText(authPlain)
        assertEquals(authPlain, session.openAsDesktopForTest(frame0, 0L))
        // Wrong counter must fail replay check
        assertEquals(null, session.openAsDesktopForTest(frame0, 1L))

        val rpcPlain = """{"id":"1","method":"status.get","params":{}}"""
        val frame1 = session.sealText(rpcPlain)
        assertEquals(rpcPlain, session.openAsDesktopForTest(frame1, 1L))

        // Desktop -> Mobile counter 0 & 1
        val srvFrame0 = session.sealAsDesktopForTest("""{"type":"e2ee_authenticated","v":2}""", 0L)
        assertEquals("""{"type":"e2ee_authenticated","v":2}""", session.openText(srvFrame0))
        // Replaying frame 0 after counter moved to 1 must fail
        assertEquals(null, session.openText(srvFrame0))

        val srvFrame1 = session.sealAsDesktopForTest("""{"id":"1","ok":true,"result":{}}""", 1L)
        assertEquals("""{"id":"1","ok":true,"result":{}}""", session.openText(srvFrame1))
    }
}
