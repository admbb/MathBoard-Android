package com.mathboard.nativeapp.network

/** Tokenizer and download validation shared with legacy model tests. */
object LocalFormulaOcrEngine {
    private val ALLOWED_HOSTS = listOf("hf-mirror.com", "huggingface.co", "hf.co", "modelscope.cn", "aliyuncs.com")

    fun isAllowedHost(host: String): Boolean {
        val h = host.lowercase()
        return ALLOWED_HOSTS.any { h == it || h.endsWith(".$it") }
    }

    /** Standard GPT-2 / RoBERTa / TrOCR ByteLevel BPE reverse character-to-byte table. */
    private val BYTE_DECODER: Map<Char, Byte> by lazy {
        val bs = ArrayList<Int>(256)
        for (b in 33..126) bs.add(b)
        for (b in 161..172) bs.add(b)
        for (b in 174..255) bs.add(b)
        val cs = ArrayList<Int>(bs)
        var n = 0
        for (b in 0..255) {
            if (b !in bs) {
                bs.add(b)
                cs.add(256 + n)
                n++
            }
        }
        val map = HashMap<Char, Byte>(256)
        for (i in bs.indices) {
            map[cs[i].toChar()] = bs[i].toByte()
        }
        map
    }

    internal fun byteLevelDecode(raw: String): String {
        if (raw.isEmpty()) return ""
        val bytes = ByteArray(raw.length * 3)
        var outLen = 0
        for (ch in raw) {
            val b = BYTE_DECODER[ch]
            if (b != null) {
                bytes[outLen++] = b
            } else {
                val utf8 = ch.toString().toByteArray(Charsets.UTF_8)
                System.arraycopy(utf8, 0, bytes, outLen, utf8.size)
                outLen += utf8.size
            }
        }
        return String(bytes, 0, outLen, Charsets.UTF_8)
    }

    internal fun cleanDecodedLatex(raw: String): String {
        return raw.trim()
            .replace(Regex("^\\$\\$|\\$\\$$"), "")
            .replace(Regex("^\\\\\\[|\\\\\\]$"), "")
            .replace(Regex("[ \\t]{2,}"), " ")
            .trim()
    }

    internal fun hasTrailingRepetitionLoop(tokens: List<Long>): Boolean {
        val n = tokens.size
        if (n < 14) return false
        for (period in 1..4) {
            val repeatsNeeded = if (period == 1) 10 else 4
            val span = period * repeatsNeeded
            if (n <= span) continue
            var allMatch = true
            for (i in 0 until span) {
                if (tokens[n - 1 - i] != tokens[n - 1 - (i % period)]) {
                    allMatch = false
                    break
                }
            }
            if (allMatch) return true
        }
        return false
    }
}
