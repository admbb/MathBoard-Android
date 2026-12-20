package com.mathboard.nativeapp.ui.gemini

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

internal data class CourseDeck(val title: String, val address: String) {
    val offline get() = address.startsWith("deck:")
    val lan get() = address.startsWith("http://")
    val root get() = address.substringAfter("deck:").substringBefore('/')
    val origin get() = when {
        offline -> "https://$root.offline.mathboard.invalid"
        lan -> "https://$lanKey.lan.mathboard.invalid"
        else -> ""
    }
    private val lanKey get() = address.substringAfter("://").substringBefore('/').replace(':', '-').replace('.', '-')
    val url get() = when {
        offline -> "$origin/"
        lan -> origin + "/" + address.substringAfter("://").substringAfter('/', "")
        else -> address
    }

    companion object {
        fun parse(raw: String, title: String = ""): CourseDeck {
            if (raw.matches(Regex("deck:[a-f0-9-]{36}"))) return CourseDeck(title, raw)
            val url = requireNotNull(raw.trim().toHttpUrlOrNull()) { "请输入完整的 https:// 或局域网 http:// 地址" }
            require(url.username.isEmpty() && url.password.isEmpty() && !url.host.endsWith(".invalid"))
            if (!url.isHttps) {
                val ip = url.host.split('.').mapNotNull(String::toIntOrNull)
                require(ip.size == 4 && ip.joinToString(".") == url.host && ip.all { it in 0..255 } &&
                    (ip[0] == 10 || ip[0] == 192 && ip[1] == 168 || ip[0] == 172 && ip[1] in 16..31)) {
                    "HTTP 仅支持局域网 IPv4 地址，公网请使用 HTTPS"
                }
            }
            return CourseDeck(title.ifBlank { url.host }.take(100), url.toString())
        }
    }
}

/** Extract into a fresh directory, never expose a partial package to the WebView. */
internal class CoursePackages(private val dir: File) {
    fun install(stream: InputStream, title: String): CourseDeck {
        val id = UUID.randomUUID().toString()
        val temp = File(dir, "$id.part")
        check(temp.mkdirs())
        try {
            ZipInputStream(stream.buffered()).use { extract(it, temp) }
            val index = temp.walkTopDown().filter { it.isFile && it.name == "index.html" }
                .minByOrNull { it.relativeTo(temp).path.length }
            require(index != null && index.length() > 0) { "ZIP 中未找到 index.html，请导入构建后的 dist 目录" }
            check(requireNotNull(index.parentFile).renameTo(File(dir, id))) { "课件保存失败" }
            return CourseDeck("离线 · " + title.removeSuffix(".zip").take(70), "deck:$id")
        } finally {
            if (temp.exists()) temp.deleteRecursively()
        }
    }

    private fun extract(zip: ZipInputStream, temp: File) {
        val buffer = ByteArray(32768)
        var remaining = 256L * 1024 * 1024
        var count = 0
        while (true) {
            val entry = zip.nextEntry ?: break
            val segments = entry.name.replace('\\', '/').removePrefix("./").removeSuffix("/").split('/')
            require(++count <= 6000 && segments.size <= 24) { "课件文件过多或目录层级过深" }
            require(segments.none { it.isEmpty() || it == ".." || it == "." || ':' in it || '\u0000' in it }) {
                "课件包含非法路径"
            }
            val target = File(temp, segments.joinToString("/"))
            if (!entry.isDirectory) {
                target.parentFile?.mkdirs()
                require(target.createNewFile()) { "课件文件名重复" }
            }
            val output = if (entry.isDirectory) null else target.outputStream()
            output.use {
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    remaining -= n
                    require(remaining >= 0) { "解压后不能超过 256 MB" }
                    it?.write(buffer, 0, n)
                }
            }
        }
    }

    fun resource(deck: CourseDeck, path: String): File? {
        if (!deck.offline || !deck.root.matches(Regex("[a-f0-9-]{36}"))) return null
        val base = File(dir, deck.root)
        if (path.startsWith('/') || path.split('/').any { it == ".." || '\\' in it }) return null
        val file = File(base, path)
        return when {
            file.isFile -> file
            File(file, "index.html").isFile -> File(file, "index.html")
            '.' !in file.name -> File(base, "index.html").takeIf { it.isFile }
            else -> null
        }
    }

    fun delete(deck: CourseDeck) {
        require(deck.offline && deck.root.matches(Regex("[a-f0-9-]{36}")))
        check(File(dir, deck.root).deleteRecursively())
    }
}
