package com.mathboard.nativeapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.mathboard.nativeapp.storage.*
import com.mathboard.nativeapp.model.*
import java.io.File

internal object NotebookArtworkCheck {
    fun run(context: Context) {
        val repo = NotebookRepository(context)
        val art = repo.artwork
        val file = File(context.cacheDir, "import.png")
        val png = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
        png.eraseColor(Color.RED)
        file.outputStream().use { png.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val key = art.importFile(Uri.fromFile(file))
        check(key == art.importFile(Uri.fromFile(file)))
        val image = checkNotNull(art.load(key))
        check(Color.red(image.getPixel(610, 870)) > 245 && Color.blue(image.getPixel(610, 870)) < 10)
        check(image.getPixel(610, 110) == Color.WHITE)
        val pdf = File(context.cacheDir, "art.pdf")
        fun writePdf(count: Int) {
            val doc = PdfDocument()
            try {
                repeat(count) {
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(300, 450, it + 1).create())
                    page.canvas.drawColor(Color.BLUE)
                    doc.finishPage(page)
                }
                pdf.outputStream().use(doc::writeTo)
            } finally { doc.close() }
        }
        writePdf(2)
        check(runCatching { art.importFile(Uri.fromFile(pdf)) }.exceptionOrNull() is IllegalArgumentException)
        writePdf(1)
        val blue = art.importFile(Uri.fromFile(pdf))
        val doc = NotebookDoc()
        doc.applyDesign(doc.design.copy(template = key, useTemplate = true, imports = listOf(key, blue),
            cover = blue, coverPage = true))
        doc.insertPage()
        val note = Uri.fromFile(File(context.cacheDir, "sample.mathnote"))
        repo.exportMathNoteToUri(doc, note)
        val restored = repo.importMathNoteFromUri(note)
        check(restored.id != doc.id && restored.design == doc.design)
        check(restored.currentPage().artwork == key)
        val engine = NativePdfEngine(context, repo)
        engine.exportNotebookToPdf(restored, Uri.fromFile(repo.getPdfFile("test-result.pdf")))
        val first = checkNotNull(engine.renderPdfPageBitmap("test-result.pdf", 0, 124, 175)).getPixel(62, 87)
        val last = checkNotNull(engine.renderPdfPageBitmap("test-result.pdf", 2, 124, 175)).getPixel(62, 87)
        check(Color.blue(first) > 245 && Color.red(first) < 10)
        check(Color.red(last) > 245 && Color.blue(last) < 10)
        repo.delete(restored.id)
    }
}
