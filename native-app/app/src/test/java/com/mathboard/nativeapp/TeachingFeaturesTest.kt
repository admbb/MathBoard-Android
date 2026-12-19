package com.mathboard.nativeapp

import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.storage.*
import com.mathboard.nativeapp.canvas.*
import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import org.json.*

class TeachingFeaturesTest {
    @Test fun rollbackAndMedia() {
        val dir=Files.createTempDirectory("history").toFile()
        try {
            val media=MediaBlobStore(File(dir,"assets"))
            val store=PagedStore(dir,media)
            val book=NotebookDoc(pages=MutableList(50){NotePage()})
            val root=File(dir,book.id)
            val history=VersionHistoryStore(root)
            val first=book.currentPage()
            first.images.add(ImageCard(x=2f,y=4f,imageBase64="AQID"))
            first.tapes.add(TapeMask(x=0f,y=0f,width=20f,height=30f,label="答案"))
            val original=book.snapshot()
            store.save(book)
            assertEquals(book,media.import(media.export(book)))
            assertEquals(first.tapes,NotebookJson.fromJson(NotebookJson.toJson(book)).currentPage().tapes)
            val before=File(root,"pages").listFiles()!!.toSet()
            first.tapes[0]=first.tapes.first().copy(revealed=true)
            store.save(book)
            assertEquals(1,(File(root,"pages").listFiles()!!.toSet()-before).size)
            book.pages.removeAt(0)
            store.save(book)
            val recovered=store.version(book.id,history.list().last().readBytes())
            assertEquals(original,recovered)
            history.record(true)
            store.save(recovered)
            assertEquals(book,store.version(book.id,history.list().first { "_before_" in it.name }.readBytes()))
            repeat(23) {
                recovered.currentPage().tapes[0]=first.tapes.first().copy(label="步骤 $it")
                store.save(recovered)
            }
            assertEquals(15,history.list().size)
            history.list().forEach { store.version(book.id,it.readBytes()) }
            assertTrue(File(root,"pages").listFiles()!!.size<=65)
        } finally {dir.deleteRecursively()}
    }

    @Test fun libraryShapesAndPersonalExport() {
        val items=ExcalidrawLibStore.parse(File("src/main/assets/excalidraw_libs/math.excalidrawlib").readText())
        assertTrue(items.size>=8)
        items.forEach {
            val item=ExcalidrawCanvasConverter.convert(it.elements)
            assertTrue(item.strokes.isNotEmpty())
            assertTrue(item.bounds.right-item.bounds.left<=341)
        }
        val old="""[[{"type":"rectangle","width":30,"height":50,"angle":0.5,"strokeStyle":"dashed"},{"type":"text","text":"ABC","x":-20,"y":8}]]"""
        for(input in listOf(old,"""{"version":1,"library":$old}""")) {
            val p=ExcalidrawCanvasConverter.convert(ExcalidrawLibStore.parse(input).single().elements)
            assertEquals(4,p.strokes.size)
            assertTrue(p.strokes.all {it.dashed})
            val copy=ExcalidrawCanvasConverter.convert(ExcalidrawCanvasConverter.encode(p))
            assertEquals("ABC",copy.texts.single().text)
            assertEquals(4,copy.strokes.size)
        }
    }

    @Test fun signatureChangesOnTransformAndRestyle() {
        val s=InkStroke(tool=ToolType.PEN,width=3f,color=1,points=MutableList(3001){StrokePoint(it.toFloat(),0f)})
        val before=strokeSignature(s)
        assertNotEquals(before,strokeSignature(s.copy(width=4f)))
        assertNotEquals(before,strokeSignature(s.copy(color=2)))
        s.points[1500]=StrokePoint(0f,3f)
        assertNotEquals(before,strokeSignature(s))
    }
}
