package com.mathboard.nativeapp.storage

import com.mathboard.nativeapp.model.NotebookDoc
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipInputStream

/** Content-addressed immutable GeoGebra documents. */
internal class GgbFileStore(private val directory: File) {
    companion object {
        const val MAX_BYTES = 32 * 1024 * 1024
        private const val MAX_UNPACKED = 128L * 1024 * 1024
        private val keyPattern = Regex("[a-f0-9]{64}")
        private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) }
    }

    fun store(bytes: ByteArray): String {
        require(bytes.size in 1..MAX_BYTES) { "GGB 文件大小超出限制" }
        validateZip(bytes)
        val key = digest(bytes)
        check(directory.isDirectory || directory.mkdirs()) { "无法创建 GGB 存储目录" }
        val target = File(directory, key)
        if (target.exists()) {
            require(digest(target.readBytes()) == key) { "已有 GGB 文件校验失败" }
            return key
        }
        val temp = File.createTempFile("ggb-", ".tmp", directory)
        try {
            temp.outputStream().use { it.write(bytes); it.fd.sync() }
            check(temp.renameTo(target) || (target.exists() && digest(target.readBytes()) == key)) { "GGB 文件保存失败" }
        } finally { temp.delete() }
        return key
    }

    fun read(key: String): ByteArray {
        require(keyPattern.matches(key)) { "无效的 GGB 文件标识" }
        val file = File(directory, key)
        require(file.isFile && file.length() in 1..MAX_BYTES.toLong()) { "GGB 文件不存在或过大" }
        val bytes = file.readBytes()
        require(digest(bytes) == key) { "GGB 文件校验失败" }
        return bytes
    }

    fun pack(doc: NotebookDoc, json: JSONObject): JSONObject {
        val blobs = JSONObject()
        doc.pages.flatMap { it.geogebras }.map { it.ggbFileName }.toSet().forEach { key ->
            blobs.put(key, Base64.getEncoder().encodeToString(read(key)))
        }
        return json.put("ggb_blobs", blobs)
    }

    fun restore(json: JSONObject) {
        val blobs = json.optJSONObject("ggb_blobs") ?: return
        val keys = blobs.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            require(keyPattern.matches(key)) { "无效的 GGB 文件标识" }
            val encoded = blobs.getString(key)
            require(encoded.length <= ((MAX_BYTES + 2) / 3) * 4) { "GGB 文件过大" }
            val bytes = Base64.getDecoder().decode(encoded)
            require(digest(bytes) == key) { "GGB 文件校验失败" }
            require(store(bytes) == key)
        }
    }

    private fun validateZip(bytes: ByteArray) {
        require(bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte()) { "无效的 GGB 文件" }
        var count = 0
        var unpacked = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                require(!name.startsWith("/") && !name.split('/').contains("..") && !name.contains(':')) { "GGB 包含无效路径" }
                require(++count <= 4096) { "GGB 条目过多" }
                val buffer = ByteArray(8192)
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    unpacked += n
                    require(unpacked <= MAX_UNPACKED) { "GGB 解压后过大" }
                }
                zip.closeEntry()
            }
        }
        require(count > 0) { "GGB 文件为空" }
    }
}
