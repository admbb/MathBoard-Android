package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.network.VideoCoverResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

internal fun MainActivity.smartClipboardPaste() {
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = cm.primaryClip
    if (clip == null || clip.itemCount == 0) {
        Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show()
        return
    }
    val item = clip.getItemAt(0)
    val uri = item.uri
    if (uri != null && contentResolver.getType(uri)?.startsWith("image/") == true) {
        importImagesFromUris(listOf(uri))
        return
    }
    val text = item.coerceToText(this)?.toString()?.trim().orEmpty()
    if (text.isBlank()) {
        Toast.makeText(this, "剪贴板没有可粘贴内容", Toast.LENGTH_SHORT).show()
        return
    }
    if (VideoCoverResolver.looksLikeVideoInput(text)) {
        onInsertVideoUrl(text, "00:00")
        return
    }
    if (looksLikeLatex(text)) {
        onInsertFormulaBlocks(text)
        return
    }
    onInsertTextCenter(text)
    Toast.makeText(this, "已从剪贴板粘贴文本", Toast.LENGTH_SHORT).show()
}

internal fun MainActivity.insertVideoUrl(url: String, timestamp: String) {
    val board=canvasView
    val page=board.referenceTarget()
    Toast.makeText(this, "正在解析视频链接…", Toast.LENGTH_SHORT).show()
    lifecycleScope.launch {
        try {
            val card = videoResolver.resolveToCard(url, timestamp)
            if(board!==canvasView||page!==board.referenceTarget()||board.readOnlyReferenceMode) {
                Toast.makeText(this@insertVideoUrl,"页面已切换或只读，请重新插入",Toast.LENGTH_SHORT).show()
                return@launch
            }
            canvasView.addVideoCard(card)
            writes.request(currentDoc)
            Toast.makeText(this@insertVideoUrl, if(card.author=="抖音") "已插入抖音卡片，轻点打开原视频" else "已插入视频卡片，轻点卡片即可应用内播放", Toast.LENGTH_SHORT).show()
        } catch (e: Throwable) {
            Toast.makeText(this@insertVideoUrl, e.message ?: "视频解析失败", Toast.LENGTH_LONG).show()
        }
    }
}

internal fun MainActivity.insertVideoSnapshot(bmp: Bitmap) {
    lifecycleScope.launch(Dispatchers.IO) {
        try {
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, baos)
            val aspect = bmp.width.toFloat() / max(1, bmp.height).toFloat()
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            withContext(Dispatchers.Main) {
                canvasView.addImageCard(b64, 480f, (480f / aspect).coerceIn(180f, 600f))
                writes.request(currentDoc)
                Toast.makeText(this@insertVideoSnapshot, "已将视频画面截屏插入画布", Toast.LENGTH_SHORT).show()
            }
        } finally {
            bmp.recycle()
        }
    }
}

internal fun MainActivity.openExternalUrl(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { Toast.makeText(this, "无法打开链接：$url", Toast.LENGTH_SHORT).show() }
}
