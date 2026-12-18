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
    private fun zip(name: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry(name)); it.write("test".toByteArray()); it.closeEntry() }
        return out.toByteArray()
    }

    @Test fun backupRoundTripAndValidation() {
        val source = GgbFileStore(Files.createTempDirectory("ggb-source").toFile())
        val destination = GgbFileStore(Files.createTempDirectory("ggb-dest").toFile())
        val bytes = zip("geogebra.xml")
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
