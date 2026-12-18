package com.mathboard.nativeapp

import android.app.Instrumentation
import com.mathboard.nativeapp.model.*
import java.io.File

/** Two different debug application IDs, no access to the production sandbox. */
internal fun Instrumentation.roomCheck(url:String,join:String):String {
    check(targetContext.packageName.endsWith(if(join.isEmpty()) ".debug.inktest" else ".debug.roompeer"))
    val intent=android.content.Intent(targetContext,MainActivity::class.java)
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    val a=startActivitySync(intent) as MainActivity
    val room=requireNotNull(a.uiState.room)
    fun awaitState(test:()->Boolean) {
        repeat(600) {
            var ok=false
            runOnMainSync { ok=test() }
            if(ok) return
            Thread.sleep(100)
        }
        error("Timeout: ${room.status} / ${room.members.size} / ${a.currentDoc.currentPage().texts.size}")
    }
    try {
        fun writeTen(color:Int) {
            runOnMainSync {
                repeat(10) {
                    a.currentDoc.currentPage().strokes.add(InkStroke(tool=ToolType.PEN,color=color,width=2f,
                        points=mutableListOf(StrokePoint(it.toFloat(),50f))))
                    a.onStrokeAppended()
                }
            }
        }
        if(join.isEmpty()) {
            val cache=targetContext.cacheDir
            val key=a.repository.ggbStore.store(File(cache,"compare.ggb").readBytes())
            val pdf="fixture-${java.util.UUID.randomUUID()}.pdf"
            File(cache,"art.pdf").copyTo(a.repository.getPdfFile(pdf))
            val p=NotePage(pdfFileName=pdf,pdfPageIndex=0)
            p.geogebras.add(GeoGebraCard(x=8f,y=9f,title="A",ggbFileName=key,previewBase64=File(cache,"compare.preview").readText()))
            p.formulas.add(FormulaCard(x=5f,y=100f,latex="x^2"))
            p.graphs.add(GraphCard(x=5f,y=200f,expressions=listOf("x^2")))
            runOnMainSync {
                a.selectNotebook(NotebookDoc(title="Room fixture",pages=mutableListOf(p,NotePage())))
                room.start(url,"","host","")
            }
            awaitState { room.code.isNotBlank() }
            File(cache,"room.code").writeText(room.code)
            awaitState { room.members.size==2 }
            awaitState { room.members.any { it.second.startsWith("ready") } }
            runOnMainSync { room.policy(true,true) }
            awaitState { p.texts.any { it.text=="peer" } }
            runOnMainSync { a.jumpToPage(1) }
            awaitState { room.members.size==1 }
            writeTen(-2)
            awaitState { a.currentDoc.pages[1].strokes.size==20 }
            awaitState { a.currentDoc.pages[1].texts.any { it.text=="done" } }
            return "Host: peer text, page sync, reconnect and 20 strokes OK"
        }
        runOnMainSync { a.selectNotebook(NotebookDoc());room.start(url,join,"peer","") }
        awaitState { a.currentDoc.title.contains("Room fixture")&&a.currentDoc.currentPage().geogebras.size==1 }
        val p=a.currentDoc.currentPage()
        check(p.formulas.single().latex=="x^2"&&p.graphs.single().expressions==listOf("x^2"))
        check(a.repository.getPdfFile(requireNotNull(p.pdfFileName)).isFile)
        check(a.repository.ggbStore.read(p.geogebras.single().ggbFileName).isNotEmpty())
        check(p.geogebras.single().previewBase64.isNotEmpty())
        check(a.canvasView.readOnlyReferenceMode)
        runOnMainSync {room.stop();room.start(url,join,"ready","")}
        awaitState { room.edit&&!a.canvasView.readOnlyReferenceMode&&a.currentDoc.currentPage()!==p&&a.currentDoc.currentPage().geogebras.size==1 }
        runOnMainSync {
            a.currentDoc.currentPage().texts.add(TextCard(x=90f,y=330f,text="peer"))
            a.onDocumentMutated()
        }
        awaitState { a.currentDoc.activePageIndex==1 }
        runOnMainSync {room.reconnect()}
        awaitState { room.status.contains("重连") }
        writeTen(-3)
        awaitState { a.currentDoc.currentPage().strokes.size==20 }
        runOnMainSync {
            val p2=a.currentDoc.currentPage()
            check(p2.strokes.count { it.color==-2 }==10 && p2.strokes.count { it.color==-3 }==10)
            p2.texts.add(TextCard(x=50f,y=100f,text="done"))
            a.onDocumentMutated()
        }
        awaitState { room.members.size==1 }
        return "Peer: read-only, PDF, GGB, thumbnail, formula, graph, edit and follow OK"
    } finally { runOnMainSync { room.stop();a.finish() } }
}
