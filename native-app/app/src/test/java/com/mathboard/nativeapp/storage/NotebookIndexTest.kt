package com.mathboard.nativeapp.storage

import com.mathboard.nativeapp.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NotebookIndexTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun rebuildAfterDamageAndReflectRemoval() {
        val dir = temp.root
        val doc = NotebookDoc(title="中文",mode=CanvasMode.INFINITE)
        val file = dir.resolve(doc.id+".json")
        file.writeText(NotebookJson.toJson(doc).toString())
        val first = NotebookIndex(dir).list()
        assertEquals(doc.summary(),first.single())
        val meta = dir.resolve("metadata/index.json")
        assertTrue(meta.isFile)
        meta.writeText("{")
        assertEquals(first,NotebookIndex(dir).list())
        assertEquals(first,NotebookIndex(dir).list())
        assertTrue(file.delete())
        assertTrue(NotebookIndex(dir).list().isEmpty())
    }

    @Test(timeout = 10000) fun concurrentReadAndUpdatesPreserveEverySummary() {
        val index = NotebookIndex(temp.root)
        val docs = List(12) { NotebookDoc(title="book-$it") }
        for (doc in docs) temp.root.resolve(doc.id+".json").writeText(NotebookJson.toJson(doc).toString())
        index.list()
        val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
        try {
            val tasks = docs.map { doc ->
                pool.submit {
                    repeat(4) {
                        doc.title = "revision-$it"
                        index.updated(doc)
                        assertEquals(docs.size, index.list().size)
                    }
                }
            }
            tasks.forEach { it.get() }
            assertEquals(docs.map { it.summary() }.toSet(), NotebookIndex(temp.root).list().toSet())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun updateSameLengthAndTimestamp() {
        val doc = NotebookDoc(title="abc")
        val index = NotebookIndex(temp.root)
        val file = temp.root.resolve(doc.id+".json")
        file.writeText(NotebookJson.toJson(doc).toString())
        val stamp = file.lastModified()
        assertEquals("abc",index.list().single().title)
        doc.title = "xyz"
        file.writeText(NotebookJson.toJson(doc).toString())
        file.setLastModified(stamp)
        index.updated(doc)
        assertEquals("xyz",index.list().single().title)
        assertEquals("xyz",NotebookIndex(temp.root).list().single().title)
    }
}
