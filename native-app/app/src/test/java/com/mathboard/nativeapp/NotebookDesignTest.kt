package com.mathboard.nativeapp

import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.storage.NotebookJson
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NotebookDesignTest {
    @Test fun legacyBooksAndIndependentDefaults() {
        val book = NotebookJson.fromJson(JSONObject("""{"id":"old","pages":[{"id":"p","paperStyle":"DOT"}]}"""))
        assertTrue(book.design.pullToAdd)
        book.insertPage()
        assertEquals(PaperStyle.DOT, book.currentPage().paperStyle)
        book.applyDesign(book.design.copy(template = "custom", useTemplate = true, pullToAdd = false,
            imports = listOf("custom"), coverPage = true, cover = BookCover.JADE.name))
        book.insertPage()
        val restored = NotebookJson.fromJson(NotebookJson.toJson(book))
        assertEquals(book.design, restored.design)
        assertEquals(listOf("JADE", null, null, "custom"), restored.pages.map { it.artwork })
        restored.applyDesign(restored.design.copy(template = null, style = PaperStyle.CORNELL))
        restored.insertPage()
        assertNull(restored.currentPage().artwork)
        assertEquals(PaperStyle.CORNELL, restored.currentPage().paperStyle)
        assertEquals("custom", restored.pages[3].artwork)
        assertTrue(NotebookDoc().design.pullToAdd)
    }

    @Test fun coversPreserveContentAndPageIdentity() {
        val book = NotebookDoc()
        val first = book.currentPage()
        book.applyDesign(book.design.copy(coverPage = true))
        assertSame(first, book.currentPage())
        book.applyDesign(book.design.copy(cover = "image"))
        assertEquals(2, book.pages.size)
        assertEquals("image", book.pages.first().artwork)
        book.applyDesign(book.design.copy(coverPage = false))
        assertSame(first, book.pages.single())
        book.applyDesign(book.design.copy(coverPage = true))
        book.pages.first().strokes.add(InkStroke(tool = ToolType.PEN, width = 2f, color = 0))
        book.applyDesign(book.design.copy(coverPage = false))
        assertSame(first, book.currentPage())
        assertEquals(1, book.pages.first().strokes.size)
    }
}
