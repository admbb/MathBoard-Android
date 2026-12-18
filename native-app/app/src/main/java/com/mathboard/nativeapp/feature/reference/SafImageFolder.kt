package com.mathboard.nativeapp.feature.reference

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ReferenceImage(val uri: Uri, val name: String, val modified: Long)

/** Scans the selected directory only; the caller must obtain and retain SAF permission. */
internal suspend fun scanReferenceFolder(resolver: ContentResolver, tree: Uri): List<ReferenceImage> =
    withContext(Dispatchers.IO) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        val result = ArrayList<ReferenceImage>()
        val cursor = resolver.query(children, columns, null, null, null)
            ?: error("无法读取文件夹，请重新选择或授权")
        cursor.use {
            val id = it.getColumnIndexOrThrow(columns[0]); val name = it.getColumnIndexOrThrow(columns[1])
            val mime = it.getColumnIndexOrThrow(columns[2]); val modified = it.getColumnIndexOrThrow(columns[3])
            while (it.moveToNext()) {
                val type = it.getString(mime) ?: continue
                if (type !in setOf("image/png", "image/jpeg", "image/webp")) continue
                val documentId = it.getString(id) ?: continue
                result.add(ReferenceImage(DocumentsContract.buildDocumentUriUsingTree(tree, documentId),
                    it.getString(name) ?: documentId, if (it.isNull(modified)) 0L else it.getLong(modified)))
            }
        }
        result.sortWith { a, b -> NaturalFilenameComparator.compare(a.name, b.name) }
        result
    }
