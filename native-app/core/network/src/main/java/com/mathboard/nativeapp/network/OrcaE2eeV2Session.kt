package com.mathboard.nativeapp.network

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Native Kotlin implementation of stablyai/orca Mobile E2EE v2 (`orca-mobile-e2ee/v2`).
 *
 * Matches:
 * - `src/shared/remote-runtime/e2ee/mobile-e2ee-v2-contract.ts`
 * - `src/shared/remote-runtime/e2ee/mobile-e2ee-v2-framing.ts`
 * - `src/shared/remote-runtime/e2ee/node/mobile-e2ee-v2-node-key-schedule.ts`
 * - `src/main/runtime/rpc/mobile/e2ee/mobile-e2ee-v2-desktop-session.ts`
 *
 * Negotiates `xsalsa20-poly1305` (backed by audited `TweetNaClBox`) with HKDF-SHA256 key schedule,
 * transcript binding (`transcriptHashB64`), and monotonic 64-bit counter replay protection.
 */
class OrcaE2eeV2Session private constructor(
    val transcriptHashB64: String,
    private val mobileToDesktopKey: ByteArray,
    private val desktopToMobileKey: ByteArray,
    private val sessionId: ByteArray
) {
    private var outboundCounter: Long = 0L
    private var inboundCounter: Long = 0L

    @Synchronized
    fun sealText(plaintext: String): String {
        val frame = sealFrame(
            payload = plaintext.toByteArray(Charsets.UTF_8),
            key = mobileToDesktopKey,
            sessionId = sessionId,
            direction = DIR_MOBILE_TO_DESKTOP,
            payloadKind = KIND_TEXT,
            counter = outboundCounter
        )
        outboundCounter++
        return Base64.getEncoder().encodeToString(frame)
    }

    @Synchronized
    fun openText(frameB64: String): String? {
        val raw = runCatching { Base64.getDecoder().decode(frameB64.trim()) }.getOrNull() ?: return null
        val plain = openFrame(
            frame = raw,
            key = desktopToMobileKey,
            sessionId = sessionId,
            direction = DIR_DESKTOP_TO_MOBILE,
            payloadKind = KIND_TEXT,
            expectedCounter = inboundCounter
        ) ?: return null
        inboundCounter++
        return String(plain, Charsets.UTF_8)
    }

    /** Used by unit tests to verify desktop-side sealing matches mobile-side opening. */
    @Synchronized
    internal fun sealAsDesktopForTest(plaintext: String, counter: Long): String {
        val frame = sealFrame(
            payload = plaintext.toByteArray(Charsets.UTF_8),
            key = desktopToMobileKey,
            sessionId = sessionId,
            direction = DIR_DESKTOP_TO_MOBILE,
            payloadKind = KIND_TEXT,
            counter = counter
        )
        return Base64.getEncoder().encodeToString(frame)
    }

    /** Used by unit tests to verify mobile-side sealing matches desktop-side opening. */
    @Synchronized
    internal fun openAsDesktopForTest(frameB64: String, expectedCounter: Long): String? {
        val raw = runCatching { Base64.getDecoder().decode(frameB64.trim()) }.getOrNull() ?: return null
        val plain = openFrame(
            frame = raw,
            key = mobileToDesktopKey,
            sessionId = sessionId,
            direction = DIR_MOBILE_TO_DESKTOP,
            payloadKind = KIND_TEXT,
            expectedCounter = expectedCounter
        ) ?: return null
        return String(plain, Charsets.UTF_8)
    }

    companion object {
        private const val PROTOCOL = "orca-mobile-e2ee"
        private const val TRANSCRIPT_DOMAIN = "orca-mobile-e2ee/v2/transcript"
        private const val CIPHER_XSALSA = "xsalsa20-poly1305"
        private const val FRAME_VERSION: Byte = 2
        private const val DIR_MOBILE_TO_DESKTOP: Byte = 0
        private const val DIR_DESKTOP_TO_MOBILE: Byte = 1
        private const val KIND_TEXT: Byte = 0
        private const val HEADER_LENGTH = 32 + 1 + 1 + 8
        private const val NONCE_LENGTH = 24

        private val SALT_LABEL = "orca-mobile-e2ee/v2/salt\u0000".toByteArray(Charsets.UTF_8)
        private val INFO_LABEL = "orca-mobile-e2ee/v2/session\u0000".toByteArray(Charsets.UTF_8)
        private val RNG = SecureRandom()

        data class ClientHello(
            val clientKeyPair: TweetNaClBox.KeyPair,
            val clientNonce: ByteArray,
            val clientNonceB64: String,
            val helloJson: String
        )

        fun createClientHello(
            keyPair: TweetNaClBox.KeyPair = TweetNaClBox.keyPair(),
            clientNonceOverride: ByteArray? = null
        ): ClientHello {
            val clientNonce = clientNonceOverride?.copyOf() ?: ByteArray(32).also { RNG.nextBytes(it) }
            val clientPubB64 = Base64.getEncoder().encodeToString(keyPair.publicKey)
            val clientNonceB64 = Base64.getEncoder().encodeToString(clientNonce)
            val helloObj = JSONObject()
                .put("type", "e2ee_hello")
                .put("v", 2)
                .put("clientPublicKeyB64", clientPubB64)
                .put("clientNonceB64", clientNonceB64)
                .put(
                    "capabilities",
                    JSONObject()
                        .put("framing", JSONArray().put(2))
                        .put("payloadKinds", JSONArray().put("text").put("binary"))
                        .put("ciphers", JSONArray().put(CIPHER_XSALSA))
                )
                .put(
                    "context",
                    JSONObject()
                        .put("protocol", PROTOCOL)
                        .put("initiator", "mobile")
                        .put("responder", "desktop")
                        .put("transport", "direct")
                )
            return ClientHello(keyPair, clientNonce, clientNonceB64, helloObj.toString())
        }

        fun completeHandshake(
            hello: ClientHello,
            readyObj: JSONObject,
            expectedDesktopPublicKey: ByteArray
        ): OrcaE2eeV2Session {
            if (readyObj.optString("type") != "e2ee_ready" || readyObj.optInt("v", -1) != 2) {
                throw IllegalStateException("服务端未返回 E2EE v2 ready 响应")
            }
            if (readyObj.optString("clientNonceB64") != hello.clientNonceB64) {
                throw IllegalStateException("E2EE v2 clientNonce 校验不匹配")
            }
            val desktopPubB64 = readyObj.optString("desktopPublicKeyB64", "")
            val desktopPubKey = Base64.getDecoder().decode(desktopPubB64)
            if (!desktopPubKey.contentEquals(expectedDesktopPublicKey)) {
                throw IllegalStateException("服务端公钥与配对记录不匹配，请重新配对")
            }
            val desktopNonce = Base64.getDecoder().decode(readyObj.optString("desktopNonceB64", ""))
            if (desktopNonce.size != 32) {
                throw IllegalStateException("E2EE v2 desktopNonce 长度无效")
            }
            val selection = readyObj.optJSONObject("selection")
            val selectedCipher = selection?.optString("cipher", "").orEmpty().ifBlank { null }
            if (selectedCipher != null && selectedCipher != CIPHER_XSALSA) {
                throw IllegalStateException("不支持的 E2EE v2 加密套件：$selectedCipher")
            }

            val transcript = encodeDirectTranscript(
                clientPublicKey = hello.clientKeyPair.publicKey,
                clientNonce = hello.clientNonce,
                desktopPublicKey = desktopPubKey,
                desktopNonce = desktopNonce,
                offeredCiphers = listOf(CIPHER_XSALSA),
                selectedCipher = selectedCipher
            )
            val sharedSecret = TweetNaClBox.before(desktopPubKey, hello.clientKeyPair.secretKey)
            val transcriptHash = sha256(transcript)
            val salt = sha256(concat(SALT_LABEL, hello.clientNonce, desktopNonce))
            val info = concat(INFO_LABEL, transcriptHash)
            val expanded = hkdfSha256(ikm = sharedSecret, salt = salt, info = info, length = 96)

            return OrcaE2eeV2Session(
                transcriptHashB64 = Base64.getEncoder().encodeToString(transcriptHash),
                mobileToDesktopKey = expanded.copyOfRange(0, 32),
                desktopToMobileKey = expanded.copyOfRange(32, 64),
                sessionId = expanded.copyOfRange(64, 96)
            )
        }

        internal fun encodeDirectTranscript(
            clientPublicKey: ByteArray,
            clientNonce: ByteArray,
            desktopPublicKey: ByteArray,
            desktopNonce: ByteArray,
            offeredCiphers: List<String>?,
            selectedCipher: String?
        ): ByteArray {
            val out = ByteArrayOutputStream()
            fun field(name: String, value: ByteArray) {
                val n = name.toByteArray(Charsets.UTF_8)
                writeUint32(out, n.size)
                out.write(n)
                writeUint32(out, value.size)
                out.write(value)
            }
            fun utf8(s: String) = s.toByteArray(Charsets.UTF_8)
            fun contextFields(prefix: String) {
                field("$prefix.context.protocol", utf8(PROTOCOL))
                field("$prefix.context.initiator", utf8("mobile"))
                field("$prefix.context.responder", utf8("desktop"))
                field("$prefix.context.transport", utf8("direct"))
                field("$prefix.context.relay-host-id", ByteArray(0))
            }

            field("domain", utf8(TRANSCRIPT_DOMAIN))
            field("mobile-to-desktop.type", utf8("e2ee_hello"))
            field("mobile-to-desktop.version", uint32Bytes(2))
            field("mobile-to-desktop.client-public-key", clientPublicKey)
            field("mobile-to-desktop.client-nonce", clientNonce)
            field("mobile-to-desktop.capabilities.framing", encodeNumberList(listOf(2)))
            field("mobile-to-desktop.capabilities.payload-kinds", encodeStringList(listOf("text", "binary")))
            if (offeredCiphers != null) {
                field("mobile-to-desktop.capabilities.ciphers", encodeStringList(offeredCiphers))
            }
            contextFields("mobile-to-desktop")

            field("desktop-to-mobile.type", utf8("e2ee_ready"))
            field("desktop-to-mobile.version", uint32Bytes(2))
            field("desktop-to-mobile.desktop-public-key", desktopPublicKey)
            field("desktop-to-mobile.client-nonce-echo", clientNonce)
            field("desktop-to-mobile.desktop-nonce", desktopNonce)
            field("desktop-to-mobile.selection.framing", uint32Bytes(2))
            field("desktop-to-mobile.selection.payload-kinds", encodeStringList(listOf("text", "binary")))
            if (selectedCipher != null) {
                field("desktop-to-mobile.selection.cipher", utf8(selectedCipher))
            }
            contextFields("desktop-to-mobile")
            return out.toByteArray()
        }

        private fun sealFrame(
            payload: ByteArray,
            key: ByteArray,
            sessionId: ByteArray,
            direction: Byte,
            payloadKind: Byte,
            counter: Long
        ): ByteArray {
            val nonce = encodeNonce(sessionId, direction, payloadKind, counter)
            val header = encodeHeader(sessionId, direction, payloadKind, counter)
            val plaintext = ByteArray(HEADER_LENGTH + payload.size)
            System.arraycopy(header, 0, plaintext, 0, HEADER_LENGTH)
            System.arraycopy(payload, 0, plaintext, HEADER_LENGTH, payload.size)
            val ciphertext = TweetNaClBox.after(plaintext, nonce, key)
            val out = ByteArray(NONCE_LENGTH + ciphertext.size)
            System.arraycopy(nonce, 0, out, 0, NONCE_LENGTH)
            System.arraycopy(ciphertext, 0, out, NONCE_LENGTH, ciphertext.size)
            return out
        }

        private fun openFrame(
            frame: ByteArray,
            key: ByteArray,
            sessionId: ByteArray,
            direction: Byte,
            payloadKind: Byte,
            expectedCounter: Long
        ): ByteArray? {
            if (frame.size < NONCE_LENGTH + TweetNaClBox.MAC_BYTES + HEADER_LENGTH) return null
            val expectedNonce = encodeNonce(sessionId, direction, payloadKind, expectedCounter)
            for (i in 0 until NONCE_LENGTH) {
                if (frame[i] != expectedNonce[i]) return null
            }
            val ciphertext = frame.copyOfRange(NONCE_LENGTH, frame.size)
            val plaintext = TweetNaClBox.openAfter(ciphertext, expectedNonce, key) ?: return null
            if (plaintext.size < HEADER_LENGTH) return null
            val expectedHeader = encodeHeader(sessionId, direction, payloadKind, expectedCounter)
            for (i in 0 until HEADER_LENGTH) {
                if (plaintext[i] != expectedHeader[i]) return null
            }
            return plaintext.copyOfRange(HEADER_LENGTH, plaintext.size)
        }

        private fun encodeNonce(sessionId: ByteArray, direction: Byte, payloadKind: Byte, counter: Long): ByteArray {
            val nonce = ByteArray(NONCE_LENGTH)
            System.arraycopy(sessionId, 0, nonce, 0, 12)
            nonce[12] = FRAME_VERSION
            nonce[13] = direction
            nonce[14] = payloadKind
            nonce[15] = 0
            writeUint64(nonce, 16, counter)
            return nonce
        }

        private fun encodeHeader(sessionId: ByteArray, direction: Byte, payloadKind: Byte, counter: Long): ByteArray {
            val header = ByteArray(HEADER_LENGTH)
            System.arraycopy(sessionId, 0, header, 0, 32)
            header[32] = direction
            header[33] = payloadKind
            writeUint64(header, 34, counter)
            return header
        }

        private fun writeUint64(target: ByteArray, offset: Int, value: Long) {
            var v = value
            for (i in 7 downTo 0) {
                target[offset + i] = (v and 0xFFL).toByte()
                v = v ushr 8
            }
        }

        private fun uint32Bytes(value: Int): ByteArray = byteArrayOf(
            ((value ushr 24) and 0xFF).toByte(),
            ((value ushr 16) and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte(),
            (value and 0xFF).toByte()
        )

        private fun writeUint32(out: ByteArrayOutputStream, value: Int) {
            out.write(uint32Bytes(value))
        }

        private fun encodeNumberList(values: List<Int>): ByteArray {
            val out = ByteArrayOutputStream()
            writeUint32(out, values.size)
            for (v in values) writeUint32(out, v)
            return out.toByteArray()
        }

        private fun encodeStringList(values: List<String>): ByteArray {
            val out = ByteArrayOutputStream()
            writeUint32(out, values.size)
            for (s in values) {
                val b = s.toByteArray(Charsets.UTF_8)
                writeUint32(out, b.size)
                out.write(b)
            }
            return out.toByteArray()
        }

        private fun sha256(bytes: ByteArray): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(bytes)

        private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            return mac.doFinal(data)
        }

        internal fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
            val prk = hmacSha256(salt, ikm)
            val out = ByteArray(length)
            var t = ByteArray(0)
            var offset = 0
            var counter: Byte = 1
            while (offset < length) {
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(SecretKeySpec(prk, "HmacSHA256"))
                mac.update(t)
                mac.update(info)
                mac.update(counter)
                t = mac.doFinal()
                val copyLen = minOf(t.size, length - offset)
                System.arraycopy(t, 0, out, offset, copyLen)
                offset += copyLen
                counter = (counter + 1).toByte()
            }
            return out
        }

        private fun concat(vararg parts: ByteArray): ByteArray {
            val total = parts.sumOf { it.size }
            val out = ByteArray(total)
            var off = 0
            for (p in parts) {
                System.arraycopy(p, 0, out, off, p.size)
                off += p.size
            }
            return out
        }
    }
}
