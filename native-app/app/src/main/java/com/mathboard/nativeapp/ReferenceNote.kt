package com.mathboard.nativeapp

import android.graphics.*
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.*
import kotlinx.coroutines.*

internal suspend fun MainActivity.renderReferenceNote(id:String,index:Int):Bitmap {
    val live=currentDoc.takeIf { it.id==id } ?: writes.pending(id)
    val doc=live ?: withContext(Dispatchers.IO) { repository.load(id) }
    val page=if(live!=null) snapshotPage(doc.pages[index]) else doc.pages[index]
    val theme=doc.paperTheme
    val a4=doc.mode==CanvasMode.A4_PAGED
    return withContext(Dispatchers.IO) {
        val image=Bitmap.createBitmap(1240,1754,Bitmap.Config.ARGB_8888)
        val c=Canvas(image)
        if(!a4) {
            c.drawColor(theme.pageColor)
            val box=RectF()
            fun add(x:Float,y:Float,w:Float,h:Float)=box.union(x,y,x+w,y+h)
            page.strokes.forEach { s -> s.points.forEach { add(it.x,it.y,s.width,s.width) } }
            page.texts.forEach { add(it.x,it.y,it.fontSize*it.text.length,it.fontSize*2) }
            page.formulas.forEach { add(it.x,it.y,it.fontSize*it.latex.length,it.fontSize*3) }
            page.images.forEach { add(it.x,it.y,it.width,it.height) }
            page.graphs.forEach { add(it.x,it.y,it.width,it.height) }
            page.videos.forEach { add(it.x,it.y,it.width,it.height) }
            page.geogebras.forEach { add(it.x,it.y,it.width,it.height) }
            box.inset(-60f,-60f)
            c.concat(Matrix().apply { setRectToRect(box,RectF(0f,0f,1240f,1754f),Matrix.ScaleToFit.CENTER) })
        }
        MathBoardCanvasView.renderPageToCanvas(c,page,theme,if(a4) pdfEngine.background(page,1240,1754) else null,a4)
        image
    }
}
