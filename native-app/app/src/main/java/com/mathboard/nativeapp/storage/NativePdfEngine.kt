package com.mathboard.nativeapp.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.PaperStyle
import java.io.File
import java.util.UUID

/**
 * Pure Native Android PDF Import (PdfRenderer) & Annotated PDF Export (PdfDocument).
 */
class NativePdfEngine(
    private val context: Context,
    private val repository: NotebookRepository
) {
    fun importPdfIntoNotebook(uri: Uri, title: String): NotebookDoc {
        val localName = "pdf_${UUID.randomUUID()}.pdf"
        val destFile = repository.getPdfFile(localName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { out -> input.copyTo(out) }
        } ?: throw IllegalStateException("无法读取所选 PDF 文件")

        val pageCount = ParcelFileDescriptor.open(destFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer -> renderer.pageCount }
        }
        require(pageCount > 0) { "PDF 文件不包含有效页面" }

        val pages = MutableList(pageCount) { idx ->
            NotePage(
                paperStyle = PaperStyle.BLANK,
                pdfFileName = localName,
                pdfPageIndex = idx
            )
        }
        return NotebookDoc(
            title = title.removeSuffix(".pdf").ifBlank { "PDF 讲义" },
            pages = pages
        )
    }

    fun renderPdfPageBitmap(pdfFileName: String, pageIndex: Int, widthPx: Int, heightPx: Int): Bitmap? {
        val file: File = repository.getPdfFile(pdfFileName)
        if (!file.exists()) return null
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return@use null
                    renderer.openPage(pageIndex).use { page ->
                        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    fun background(page: NotePage, width: Int, height: Int): Bitmap? =
        page.pdfFileName?.let { renderPdfPageBitmap(it, page.pdfPageIndex, width, height) }
            ?: page.artwork?.let { repository.artwork.load(it, width) }

    fun exportNotebookToPdf(doc: NotebookDoc, outputUri: Uri, keepMasks:Boolean=true) {
        val pdfDoc = PdfDocument()
        try {
            val pageW = MathBoardCanvasView.A4_WIDTH.toInt()
            val pageH = MathBoardCanvasView.A4_HEIGHT.toInt()
            doc.pages.forEachIndexed { idx, page ->
                val info = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                val pdfPage = pdfDoc.startPage(info)
                // Flatten masked pages so a PDF editor cannot remove an overlay to reveal answers.
                val masks=if(keepMasks) page.tapes.filterNot { it.isDeleted }.mapTo(mutableListOf()) { it.copy(revealed=false) } else mutableListOf()
                val raster=if(masks.isEmpty()) null else Bitmap.createBitmap(pageW,pageH,Bitmap.Config.ARGB_8888)
                val canvas=raster?.let { Canvas(it) } ?: pdfPage.canvas
                val bg = background(page, pageW, pageH)
                MathBoardCanvasView.renderPageToCanvas(
                    canvas = canvas,
                    page = com.mathboard.nativeapp.canvas.JetpackInkBridge.expand(page.copy(tapes=masks)),
                    theme = doc.paperTheme,
                    pdfBg = bg,
                    drawA4Bounds = true
                )
                if(raster!=null) {
                    pdfPage.canvas.drawBitmap(raster,null,android.graphics.Rect(0,0,pageW,pageH),null)
                    raster.recycle()
                }
                bg?.recycle()
                pdfDoc.finishPage(pdfPage)
            }
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                pdfDoc.writeTo(out)
                out.flush()
            }
        } finally {
            pdfDoc.close()
        }
    }
}
