package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.model.VideoCard
import com.mathboard.nativeapp.model.snapshot
import com.mathboard.nativeapp.network.VideoCoverResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

internal fun MainActivity.importPdfFromUri(uri: Uri) {
    Toast.makeText(this, "正在导入 PDF 讲义…", Toast.LENGTH_SHORT).show()
    lifecycleScope.launch(Dispatchers.IO) {
        try {
            var name = "PDF 讲义"
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) { val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (idx >= 0) name = c.getString(idx) ?: name }
            }
            val doc = pdfEngine.importPdfIntoNotebook(uri, name)
            repository.save(doc)
            withContext(Dispatchers.Main) {
                currentDoc = doc; loadActivePageIntoCanvas(resetView = true)
                Toast.makeText(this@importPdfFromUri, "已导入 ${doc.pages.size} 页 PDF", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) { Toast.makeText(this@importPdfFromUri, "导入失败：${e.message}", Toast.LENGTH_LONG).show() }
        }
    }
}

internal fun MainActivity.exportPdfToUri(uri: Uri) {
    val exportDoc=currentDoc.snapshot()
    val maskAnswers=keepPdfTapes
    keepPdfTapes=true
    Toast.makeText(this, "正在导出批注 PDF…", Toast.LENGTH_SHORT).show()
    lifecycleScope.launch(Dispatchers.IO) {
        try {
            pdfEngine.exportNotebookToPdf(exportDoc, uri, maskAnswers)
            withContext(Dispatchers.Main) { Toast.makeText(this@exportPdfToUri, "已导出批注 PDF", Toast.LENGTH_SHORT).show() }
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) { Toast.makeText(this@exportPdfToUri, "导出失败：${e.message}", Toast.LENGTH_LONG).show() }
        }
    }
}

internal fun MainActivity.exportCurrentPagePng(uri: Uri) {
    val page = currentDoc.currentPage()
    lifecycleScope.launch {
        backgroundJob?.join()
        if (page !== currentDoc.currentPage()) return@launch
        val bmp = canvasView.exportCurrentPageBitmap()
        try {
            withContext(Dispatchers.IO) {
                requireNotNull(contentResolver.openOutputStream(uri)).use { out ->
                    check(bmp.compress(Bitmap.CompressFormat.PNG, 96, out))
                }
            }
            withContext(Dispatchers.Main) { Toast.makeText(this@exportCurrentPagePng, "已导出当前页高清 PNG", Toast.LENGTH_SHORT).show() }
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) { Toast.makeText(this@exportCurrentPagePng, "PNG 导出失败：${e.message}", Toast.LENGTH_LONG).show() }
        } finally { bmp.recycle() }
    }
}

internal fun MainActivity.importImagesFromUris(uris: List<Uri>) {
    lifecycleScope.launch(Dispatchers.IO) {
        var count = 0
        for (uri in uris) {
            try {
                val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: continue
                val orig = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: continue
                val maxSide = 1600f
                val scale = if (max(orig.width, orig.height) > maxSide) maxSide / max(orig.width, orig.height) else 1f
                val scaled = if (scale < 1f) Bitmap.createScaledBitmap(orig, (orig.width * scale).roundToInt(), (orig.height * scale).roundToInt(), true).also { orig.recycle() } else orig
                val baos = ByteArrayOutputStream()
                val fmt = if (scaled.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                scaled.compress(fmt, 88, baos)
                val aspect = scaled.width.toFloat() / max(1, scaled.height).toFloat()
                scaled.recycle()
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                withContext(Dispatchers.Main) {
                    canvasView.addImageCard(b64, 460f, (460f / aspect).coerceIn(180f, 640f))
                    count++
                }
            } catch (_: Throwable) {
            }
        }
        withContext(Dispatchers.Main) {
            if (count > 0) {
                writes.request(currentDoc)
                Toast.makeText(this@importImagesFromUris, "已插入 $count 张高清图片（移动模式可拖动/缩放）", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@importImagesFromUris, "图片格式不支持或读取失败", Toast.LENGTH_LONG).show()
            }
        }
    }
}

internal fun MainActivity.importLocalVideoFromUri(uri: Uri) {
    Toast.makeText(this, "正在导入本地视频…", Toast.LENGTH_SHORT).show()
    runCatching {
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    lifecycleScope.launch(Dispatchers.IO) {
        try {
            var displayName = "本地视频"
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) displayName = c.getString(idx) ?: displayName
                }
            }
            var durationLabel = "本地视频"
            var coverB64 = ""
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(this@importLocalVideoFromUri, uri)
                val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                if (durMs > 0L) {
                    durationLabel = "本地视频 · ${VideoCoverResolver.formatSeconds((durMs / 1000L).toInt())}"
                }
                val frame = mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: mmr.getFrameAtTime(0L)
                if (frame != null) {
                    val scale = if (max(frame.width, frame.height) > 720f) 720f / max(frame.width, frame.height) else 1f
                    val thumb = if (scale < 1f) {
                        Bitmap.createScaledBitmap(frame, (frame.width * scale).roundToInt(), (frame.height * scale).roundToInt(), true)
                            .also { frame.recycle() }
                    } else frame
                    val baos = ByteArrayOutputStream()
                    thumb.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                    thumb.recycle()
                    coverB64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                }
            } finally {
                runCatching { mmr.release() }
            }
            val card = VideoCard(
                x = 120f,
                y = 160f,
                title = displayName,
                author = durationLabel,
                sourceUrl = uri.toString(),
                timestampNote = "00:00",
                coverBase64 = coverB64
            )
            withContext(Dispatchers.Main) {
                canvasView.addVideoCard(card)
                writes.request(currentDoc)
                Toast.makeText(this@importLocalVideoFromUri, "已插入本地视频卡片，轻点即可原生播放", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) {
                Toast.makeText(this@importLocalVideoFromUri, "本地视频导入失败：${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
}

internal fun MainActivity.replaceVideoCoverFromUri(videoId: String, uri: Uri) {
    lifecycleScope.launch(Dispatchers.IO) {
        try {
            val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@launch
            val orig = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@launch
            val scale = if (max(orig.width, orig.height) > 960f) 960f / max(orig.width, orig.height) else 1f
            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(orig, (orig.width * scale).roundToInt(), (orig.height * scale).roundToInt(), true).also { orig.recycle() } else orig
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
            scaled.recycle()
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            withContext(Dispatchers.Main) {
                canvasView.updateVideoCover(videoId, b64)
                Toast.makeText(this@replaceVideoCoverFromUri, "已更换视频卡片封面", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) { Toast.makeText(this@replaceVideoCoverFromUri, "更换封面失败：${e.message}", Toast.LENGTH_LONG).show() }
        }
    }
}

internal fun MainActivity.exportMathNoteToUri(uri: Uri) {
    lifecycleScope.launch(Dispatchers.IO) {
        try {
            repository.exportMathNoteToUri(currentDoc, uri)
            withContext(Dispatchers.Main) { Toast.makeText(this@exportMathNoteToUri, "已导出 .mathnote 完整备份", Toast.LENGTH_SHORT).show() }
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) { Toast.makeText(this@exportMathNoteToUri, "备份失败：${e.message}", Toast.LENGTH_LONG).show() }
        }
    }
}

internal fun MainActivity.importMathNoteFromUri(uri: Uri) {
    lifecycleScope.launch(Dispatchers.IO) {
        try {
            val imported = repository.importMathNoteFromUri(uri)
            withContext(Dispatchers.Main) {
                currentDoc = imported; loadActivePageIntoCanvas(resetView = true)
                Toast.makeText(this@importMathNoteFromUri, "已恢复：${imported.title}", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) { Toast.makeText(this@importMathNoteFromUri, "恢复失败：${e.message}", Toast.LENGTH_LONG).show() }
        }
    }
}
