package com.mathboard.nativeapp.storage

import android.content.ContentResolver
import android.net.Uri
import com.mathboard.nativeapp.model.GeoGebraCard

internal data class ImportedGgb(val mode:String, val bytes:ByteArray, val card:GeoGebraCard? = null)

internal fun GgbFileStore.importFile(contentResolver:ContentResolver, uri:Uri, asCard:Boolean): ImportedGgb {
    val bytes = contentResolver.openInputStream(uri)?.use { input ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(65536)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= com.mathboard.nativeapp.storage.GgbFileStore.MAX_BYTES) { "GGB 文件不能超过 32 MB" }
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    } ?: throw IllegalStateException("无法读取 .ggb")
    // Validate ZIP entries before handing untrusted bytes to the WebView.
    val mode = validate(bytes)
    if (asCard) {
        val name = contentResolver.query(uri,arrayOf("_display_name"),null,null,null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
        require(name.endsWith(".ggb",true)) { "请选择 .ggb 文件" }
        val card = GeoGebraCard(x=0f,y=0f,title=name,appMode=mode,ggbFileName=store(bytes),
            previewBase64=previewBase64(bytes))
        return ImportedGgb(mode,bytes,card)
    }
    return ImportedGgb(mode,bytes)
}
