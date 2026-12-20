package com.mathboard.nativeapp.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import com.mathboard.nativeapp.canvas.JetpackInkBridge
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.PaperTheme
import java.io.File

// Compose platform adapters here so the persistence library never loads a View.
internal fun NotebookRepository(context: Context) =
    context.applicationContext.let { app ->
        NotebookRepository(app, JetpackInkBridge) { repository ->
            WebDavBackupManager(app, repository, com.mathboard.nativeapp.network.SharedHttpClient.base) {
                com.mathboard.nativeapp.network.SecureCredentialStore.open(app).section("webdav")
            }
        }
    }

internal val NotebookRepository.backups: WebDavBackupManager
    get() = changeSink as WebDavBackupManager

internal fun MediaBlobStore(root: File) = MediaBlobStore(root, JetpackInkBridge)

internal fun NativePdfEngine(context: Context, repository: NotebookRepository) =
    NativePdfEngine(context, repository, WorkspacePagePainter)

private object WorkspacePagePainter : PdfPagePainter {
    override val width = MathBoardCanvasView.A4_WIDTH.toInt()
    override val height = MathBoardCanvasView.A4_HEIGHT.toInt()
    override fun draw(canvas: Canvas, page: NotePage, theme: PaperTheme, background: Bitmap?) {
        MathBoardCanvasView.renderPageToCanvas(
            canvas = canvas, page = JetpackInkBridge.expand(page), theme = theme,
            pdfBg = background, drawA4Bounds = true
        )
    }
}
