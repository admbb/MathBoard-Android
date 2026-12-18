package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.model.GeoGebraCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun MainActivity.geoGebraCardTapped(card: GeoGebraCard) {
    val origin = canvasView.referenceTarget()
    openCardJob?.cancel()
    geoGebraSidebar.exitCard()
    openCardJob = lifecycleScope.launch {
        try {
            val bytes = withContext(Dispatchers.IO) { repository.ggbStore.read(card.ggbFileName) }
            if (canvasView.referenceTarget() === origin && origin.geogebras.any { it === card }) {
                geoGebraSidebar.openCard(card,bytes)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Toast.makeText(this@geoGebraCardTapped,e.message,Toast.LENGTH_LONG).show()
        }
    }
}

internal fun MainActivity.saveGeoCard(update: Boolean) {
    val board = canvasView
    val page = board.referenceTarget()
    val old = if (update) geoGebraSidebar.editing.value ?: return else null
    if (board.readOnlyReferenceMode || (old != null && page.geogebras.none { it === old })) {
        Toast.makeText(this,"请回到原卡片所在的可编辑页面",Toast.LENGTH_SHORT).show()
        return
    }
    if (geoGebraSidebar.cardResponse != null) return
    geoGebraSidebar.cardResponse = response@{ tag, data ->
        if (update != (tag == "ggb_card_update") || (update && old !== geoGebraSidebar.editing.value)) return@response
        geoGebraSidebar.cardResponse = null
        lifecycleScope.launch {
            try {
                val (hash,mode,preview) = withContext(Dispatchers.IO) {
                    val o = org.json.JSONObject(data)
                    val bytes = Base64.decode(o.getString("b64"),Base64.DEFAULT)
                    val png = Base64.decode(o.getString("png"),Base64.DEFAULT)
                    Triple(repository.ggbStore.store(bytes),o.getString("mode"),repository.ggbStore.compressPreview(png))
                }
                check(board === canvasView && board.referenceTarget() === page && !board.readOnlyReferenceMode &&
                    (old == null || (old === geoGebraSidebar.editing.value && page.geogebras.any { it === old }))) { "页面已变化，请重新保存" }
                val next = (old ?: GeoGebraCard(x=0f,y=0f,title="GeoGebra.ggb",ggbFileName=hash))
                    .copy(ggbFileName=hash,appMode=mode,previewBase64=preview)
                board.putGgb(next,update)
                if (old === geoGebraSidebar.editing.value) geoGebraSidebar.editing.value = next
                Toast.makeText(this@saveGeoCard,"GGB 卡片已保存",Toast.LENGTH_SHORT).show()
            } catch (e:Exception) { Toast.makeText(this@saveGeoCard,e.message,Toast.LENGTH_LONG).show() }
        }
    }
    val pending = geoGebraSidebar.cardResponse
    lifecycleScope.launch {
        kotlinx.coroutines.delay(20000)
        if (geoGebraSidebar.cardResponse === pending) {
            geoGebraSidebar.cardResponse = null
            Toast.makeText(this@saveGeoCard,"导出超时，请重新保存",Toast.LENGTH_SHORT).show()
        }
    }
    geoGebraSidebar.exportCard(update)
}

internal fun MainActivity.importGgbFromUri(uri: Uri, asCard: Boolean = false) {
    val origin = canvasView.referenceTarget()
    lifecycleScope.launch(Dispatchers.IO) {
        try {
            val (mode,bytes,card) = repository.ggbStore.importFile(contentResolver,uri,asCard)
            if (card != null) {
                withContext(Dispatchers.Main) {
                    check(canvasView.referenceTarget() === origin && !canvasView.readOnlyReferenceMode) { "请返回原编辑页" }
                    canvasView.putGgb(card)
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                geoGebraSidebar.loadGgbBytes(bytes, mode)
                uiState.geoGebraOpen = true
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) { Toast.makeText(this@importGgbFromUri, "导入 .ggb 失败：${e.message}", Toast.LENGTH_LONG).show() }
        }
    }
}

internal fun MainActivity.exportGgbToUri(uri: Uri, base64Ggb: String) {
    lifecycleScope.launch(Dispatchers.IO) {
        try {
            contentResolver.openOutputStream(uri)?.use { out -> out.write(Base64.decode(base64Ggb, Base64.DEFAULT)); out.flush() }
            withContext(Dispatchers.Main) { Toast.makeText(this@exportGgbToUri, "已导出 .ggb 构造文件", Toast.LENGTH_SHORT).show() }
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) { Toast.makeText(this@exportGgbToUri, "导出 .ggb 失败：${e.message}", Toast.LENGTH_LONG).show() }
        }
    }
}
