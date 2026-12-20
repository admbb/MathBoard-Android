package com.mathboard.nativeapp.storage

import com.mathboard.nativeapp.model.GeoGebraCard
import com.mathboard.nativeapp.model.NotebookDoc
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class GgbFileStoreTest {
    private fun zip(name: String, content: String = "test"): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use {
            if (name == "geogebra_thumbnail.png") { it.putNextEntry(ZipEntry("geogebra.xml")); it.write("<geogebra/>".toByteArray()); it.closeEntry() }
            it.putNextEntry(ZipEntry(name)); it.write(content.toByteArray()); it.closeEntry() }
        return out.toByteArray()
    }

    @Test fun rejectImpostorConstruction() {
        val dir = Files.createTempDirectory("ggb-invalid").toFile()
        try {
            val store = GgbFileStore(dir)
            for (invalid in listOf("test", "<geogebraFake/>", "<other><geogebra/></other>", "<geogebra")) {
                assertThrows(IllegalArgumentException::class.java) { store.store(zip("geogebra.xml", invalid)) }
            }
            assertTrue(dir.listFiles()!!.isEmpty())
            assertEquals("classic", store.validate(zip("geogebra.xml", "\uFEFF<!-- export -->\n<geogebra app='classic'/>")))
        } finally { dir.deleteRecursively() }
    }

    @Test fun sizeModeAndPruning() {
        val dir = Files.createTempDirectory("ggb-cleanup").toFile()
        try {
            val store = GgbFileStore(dir)
            assertThrows(IllegalArgumentException::class.java) { store.validate(ByteArray(GgbFileStore.MAX_BYTES+1)) }
            for (mode in listOf("geometry", "3d", "graphing")) {
                val bytes = zip("geogebra.xml", """<?xml version="1.0"?><geogebra app="$mode"/>""")
                assertEquals(mode,store.validate(bytes))
                val key = store.store(bytes)
                store.pruneUnreferenced(emptySet())
                assertArrayEquals(bytes,store.read(key))
                val later = System.currentTimeMillis()+48L*3600000
                store.pruneUnreferenced(setOf(key),later)
                assertArrayEquals(bytes,store.read(key))
                store.pruneUnreferenced(emptySet(),later)
                assertFalse(dir.resolve(key).exists())
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun backupRoundTripAndValidation() {
        val source = GgbFileStore(Files.createTempDirectory("ggb-source").toFile())
        val destination = GgbFileStore(Files.createTempDirectory("ggb-dest").toFile())
        val bytes = zip("geogebra.xml", "<geogebra/>")
        assertTrue(runCatching { source.store(zip("random.txt")) }.isFailure)
        assertNull(source.thumbnailBytes(bytes))
        assertArrayEquals("test".toByteArray(), source.thumbnailBytes(zip("geogebra_thumbnail.png")))
        val key = source.store(bytes)
        assertEquals(key, source.store(bytes))
        val doc = NotebookDoc()
        val card = GeoGebraCard(x = 1f, y = 2f, title = "图形", ggbFileName = key)
        doc.currentPage().geogebras.add(card)
        val json = source.pack(doc, NotebookJson.toJson(doc))
        destination.restore(json)
        assertArrayEquals(bytes, destination.read(key))
        assertEquals(card, NotebookJson.fromJson(json).currentPage().geogebras.single())
        assertTrue(runCatching { destination.restore(NotebookJson.toJson(doc)) }.isFailure)
        assertTrue(runCatching { destination.restore(NotebookJson.toJson(doc).put("ggb_blobs", JSONObject())) }.isFailure)
        assertTrue(NotebookJson.fromJson(JSONObject("""{"pages":[{"id":"old"}]}""")).currentPage().geogebras.isEmpty())
        assertTrue(runCatching { source.store(zip("../escape")) }.isFailure)
        assertTrue(runCatching { source.thumbnailBytes(zip("../escape")) }.isFailure)
        assertTrue(runCatching { destination.restore(JSONObject().put("ggb_blobs", JSONObject().put(key, "YWJj"))) }.isFailure)
    }
}
