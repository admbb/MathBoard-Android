package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class WorkspaceLaunchers(private val host: MainActivity) {
    val micPermissionLauncher = with(host) { registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Toast.makeText(this, if (granted) "麦克风已授权，实时波形已启用" else "未授予麦克风权限，当前显示波形预览", Toast.LENGTH_SHORT).show()
    } }
    val importArtwork = with(host) { registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = pendingArtDoc
        pendingArtDoc = null
        val cover = pendingCover
        if (uri != null && id == currentDoc.id) lifecycleScope.launch {
            uiState.importingArt = true
            try {
                val key = withContext(Dispatchers.IO) { repository.artwork.importFile(uri) }
                if (currentDoc.id != id) return@launch
                val d = currentDoc.design
                val imports = (d.imports + key).distinct()
                onDesignChange(if (cover) d.copy(cover = key, imports = imports)
                    else d.copy(template = key, useTemplate = true, imports = imports))
            } catch (e: Exception) {
                Toast.makeText(host, "导入失败，${e.message ?: "请使用图片或单页 PDF"}", Toast.LENGTH_LONG).show()
            } finally { uiState.importingArt = false }
        }
    } }
    val importPdfLauncher = with(host) { registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importPdfFromUri(uri) } }
    val exportPdfLauncher = with(host) { registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> if (uri != null) exportPdfToUri(uri) } }
    val exportPngLauncher = with(host) { registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri -> if (uri != null) exportCurrentPagePng(uri) } }
    val importImageLauncher = with(host) { registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importImagesFromUris(uris)
    } }
    val pickLocalVideoLauncher = with(host) { registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importLocalVideoFromUri(uri)
    } }
    val replaceVideoCoverLauncher = with(host) { registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val vid = canvasView.getSelectedVideoCard()
        if (uri != null && vid != null) replaceVideoCoverFromUri(vid.id, uri)
    } }
    val exportMathNoteLauncher = with(host) { registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) exportMathNoteToUri(uri) } }
    val importMathNoteLauncher = with(host) { registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importMathNoteFromUri(uri) } }
    val importGgbLauncher = with(host) { registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importGgbFromUri(uri) } }
    val exportGgbLauncher = with(host) { registerForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.geogebra.file")) { uri ->
        val b64 = pendingExportGgbBase64
        pendingExportGgbBase64 = null
        if (uri != null && !b64.isNullOrBlank()) exportGgbToUri(uri, b64)
    } }
    val pickGgbCard = with(host) { registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) importGgbFromUri(it, true)
    } }
}
