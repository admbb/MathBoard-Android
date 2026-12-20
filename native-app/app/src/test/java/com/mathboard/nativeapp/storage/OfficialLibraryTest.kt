package com.mathboard.nativeapp.storage

import org.junit.Assert.*
import org.junit.Test

class OfficialLibraryTest {
    @Test fun imageAndInstallPathsAreIndependent() {
        val rows = OfficialLibrary.parse("""[
            {"name":"Math","source":"a/library.excalidrawlib","preview":"a/math.jpg","updated":"2025"},
            {"name":"Icons","source":"a/icons.excalidrawlib","preview":"a/set.png"}
        ]""")
        assertEquals("a/library.excalidrawlib", rows.first().source)
        assertEquals(listOf("a/math.jpg","a/set.png"), rows.map { it.preview })
        assertEquals("2025", rows.first().updated)
    }

    @Test fun badImagesDoNotBreakValidDownloads() {
        val rows = OfficialLibrary.parse("""[
            {"source":"../bad.excalidrawlib"},
            {"source":"no.excalidrawlib"},
            {"source":"a.excalidrawlib","preview":"https://example.com/x.png"},
            {"source":"b.excalidrawlib","preview":"../x.png"},
            {"source":"b.excalidrawlib"}
        ]""")
        assertEquals(3, rows.size)
        assertTrue(rows.all { it.preview == null })
    }
}
