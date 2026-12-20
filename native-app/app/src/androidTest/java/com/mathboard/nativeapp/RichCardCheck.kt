package com.mathboard.nativeapp

import android.graphics.*
import java.io.File
import android.view.MotionEvent
import com.mathboard.nativeapp.canvas.*
import com.mathboard.nativeapp.model.*

internal fun checkRichCards(host:MainActivity) {
    val board=MathBoardCanvasView(host)
    board.layout(0,0,1800,1800)
    val book=NotebookDoc()
    board.bindDocument(book)
    board.activeTool=ToolType.LASSO
    val text="# 二次函数的最小值\n## 1. 配方法\n将 **二次函数** \$f(x)=x^2+4x+5\$ 写成完全平方的形式。\n"+
        "\$\$ f(x)=(x+2)^2+1 \$\$\n- 当 \\(x=-2\\) 时，函数取得最小值 **1**。\n"+
        "- 对称轴为直线 \$x=-2\$，顶点坐标为 \u0060(-2, 1)\u0060。\n> 提示：先提出二次项系数，再配方。\n"+
        "\$\$x=\\frac{-b\\pm\\sqrt{b^2-4ac}}{2a}\$\$"
    board.insertRichNoteCard(text)
    val t=book.currentPage().texts.single()
    val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    fun height(c:TextCard)=InkDebugChecks.measureCard(c,paint).second
    check(height(t.copy(width=320f))>height(t))
    check(CardHitTester.hit(book.currentPage(),t.x+1,t.y+height(t)-1,paint)?.id==t.id)
    check(CardHitTester.hit(book.currentPage(),t.x+681,t.y+10,paint)==null)
    for(theme in listOf(PaperTheme.WARM_IVORY,PaperTheme.entries.first { it.isDark })) {
        val image=Bitmap.createBitmap(760,height(t).toInt()+81,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(image)
        canvas.drawColor(theme.pageColor)
        InkDebugChecks.drawCard(canvas,t.copy(x=40f,y=40f),theme,paint)
        host.openFileOutput("rich-"+theme.isDark+".png",0).use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
        image.recycle()
    }
    fun offset(name:String)=MathBoardCanvasView::class.java.getDeclaredField(name).apply { isAccessible=true }.getFloat(board)
    for(left in listOf(false,true)) for(top in listOf(false,true)) {
        val before=t.copy()
        val bottom=t.y+height(t)
        val x=if(left)t.x else t.x+t.width
        val y=if(top)t.y else bottom
        fun send(action:Int,dx:Float) {
            val event=MotionEvent.obtain(0,10,action,offset("offsetX")+(x+dx)*board.currentZoom,offset("offsetY")+y*board.currentZoom,0)
            try { check(board.onTouchEvent(event)) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN,0f)
        val move=if(left) 34f else -34f
        send(MotionEvent.ACTION_MOVE,move)
        send(MotionEvent.ACTION_UP,move)
        check(t.width<before.width) { "handle $left/$top did not resize" }
        check(kotlin.math.abs(if(top) t.y+height(t)-bottom else t.y-before.y)<1f)
        check(kotlin.math.abs(if(left) t.x+t.width-before.x-before.width else t.x-before.x)<1f)
    }
    board.scaleSelection(.86f)
    check(t.width<544f)
    val long=text.repeat(12)+"未闭合 $"
    board.insertRichNoteCard(long)
    val full=book.currentPage().texts.last()
    check(full.text==long && full.y+height(full)<=1754f)
    val dir=File(host.cacheDir,"rich-media-"+java.util.UUID.randomUUID())
    try {
        val media=com.mathboard.nativeapp.storage.MediaBlobStore(dir)
        check(media.import(media.export(book))==book)
        check(media.decode(media.bytes(book.currentPage()))==book.currentPage())
    } finally {dir.deleteRecursively()}
    check(height(full.copy(text="\\(\\frac{bad\\)"))>0)
}
