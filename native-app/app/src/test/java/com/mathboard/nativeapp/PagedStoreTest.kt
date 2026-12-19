package com.mathboard.nativeapp

import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.storage.*
import java.io.File
import java.nio.file.Files
import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject

class PagedStoreTest {
    private fun fixture(block:(File,MediaBlobStore,PagedStore)->Unit) {
        val dir = Files.createTempDirectory("paged").toFile()
        try {
            val media = MediaBlobStore(File(dir,"media"))
            block(dir,media,PagedStore(dir,media))
        } finally { dir.deleteRecursively() }
    }

    @Test fun brokenCurrentRevisionRecoversToIndependentBook() = fixture { dir,_,store ->
        val book = NotebookDoc()
        store.save(book)
        assertNull(store.recoverCopy(book.id))
        store.save(book.copy(title = "new"))
        val meta = File(dir, book.id + "/meta.json")
        meta.writeText("{")
        assertTrue(runCatching { store.load(book.id) }.isFailure)
        val copy = requireNotNull(store.recoverCopy(book.id))
        assertNotEquals(book.id, copy.id)
        assertEquals(book.pages, copy.pages)
        store.save(copy)
        assertEquals(copy, store.load(copy.id))
        assertEquals("{", meta.readText())
        assertEquals(book, store.load(book.id, true))
    }

    @Test fun legacyRollbackAndMediaIntegrity() = fixture { dir,media,store ->
        val book = NotebookDoc()
        book.currentPage().images.add(ImageCard(x=1f,y=2f,imageBase64="AQID"))
        val legacy = File(dir,book.id+".json")
        legacy.writeText(NotebookJson.toJson(book).toString())
        val original = store.load(book.id)
        store.save(original)
        assertEquals(original,store.load(book.id))
        assertEquals(original,NotebookJson.fromJson(JSONObject(File(dir,book.id+".legacy.bak").readText())))
        val next = original.snapshot().apply { currentPage().bookmarked=true }
        store.save(next)
        assertEquals(original,store.load(book.id,true))
        assertEquals(next,store.load(book.id))
        val backup = media.export(next)
        assertFalse(backup.getJSONArray("pages").toString().contains("AQID"))
        assertEquals(next,media.import(backup))
        val blobs = backup.getJSONObject("media_blobs")
        blobs.put(blobs.keys().next(),"AAAB")
        assertTrue(runCatching { media.import(backup) }.isFailure)
        assertTrue(runCatching { store.save(next.copy(id="..")) }.isFailure)
    }

    @Test fun longNotebookReusesFiftyNinePages() = fixture { dir,_,store ->
        val book = NotebookDoc(pages=MutableList(60) { n ->
            NotePage(strokes=MutableList(200) {
                InkStroke(tool=ToolType.PEN,color=1,width=2f,points=mutableListOf(StrokePoint(1f,2f)))
            }).apply { if(n%2==0) images.add(ImageCard(x=0f,y=0f,imageBase64="AQID")) }
        })
        store.save(book,true)
        val copy = book.snapshot()
        copy.currentPage().bookmarked = true
        val t = System.nanoTime()
        store.save(copy,true)
        val saved = System.nanoTime()
        assertEquals(60, NotebookIndex(dir,store).list().single().count)
        println("incrementalMs="+(saved-t)/1e6+" indexMs="+(System.nanoTime()-saved)/1e6)
        assertEquals(61,File(dir,book.id+"/pages").listFiles()!!.size)
        assertEquals(1,File(dir,"media").listFiles()!!.size)
        assertEquals(copy,store.load(book.id))
        val times = List(9) {
            val newer = copy.copy(pages=copy.pages.toMutableList())
            newer.pages[0] = copy.pages.first().copy(bookmarked=it%2==0,
                texts=mutableListOf(TextCard(x=1f,y=2f,text=it.toString())))
            val start = System.nanoTime()
            store.save(newer,true)
            (System.nanoTime()-start)/1e6
        }.sorted()
        println("warmMedianMs="+times[4]+" maxMs="+times.last())
        assertEquals("8", store.load(book.id).currentPage().texts.single().text)
        assertEquals("7", store.load(book.id,true).currentPage().texts.single().text)
    }
}
