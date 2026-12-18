package com.mathboard.nativeapp.collab

import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.*
import kotlinx.serialization.Serializable

@Serializable
internal data class Live(val page:String,val stroke:InkStroke,val laser:Boolean=false)

internal class RemoteInk(private val view:MathBoardCanvasView) {
    private data class Trail(val live:Live,val name:String,val time:Long)
    private val trails=mutableMapOf<String,Trail>()
    private val label=Paint(Paint.ANTI_ALIAS_FLAG)
    fun append(id:String,name:String,live:Live) {
        val now=SystemClock.uptimeMillis()
        val old=trails[id]?.live
        val s=live.stroke
        if(old!=null && old.page==live.page && old.stroke.id==s.id) {
            s.points.addAll(0,old.stroke.points.takeLast(if(live.laser) 18 else 3000))
        }
        trails[id]=Trail(live,name,now)
        view.invalidate()
    }
    fun finish(id:String) { trails.entries.removeAll { it.value.live.stroke.id==id };view.invalidate() }
    fun draw(c:Canvas,page:String,zoom:Float) {
        val now=SystemClock.uptimeMillis()
        trails.entries.removeAll { now-it.value.time>=3000 }
        for((live,name,time) in trails.values) {
            if(live.page!=page) continue
            val s=live.stroke
            val tip=s.points.lastOrNull() ?: continue
            val fade=((3000+time-now)/650f).coerceIn(0f,1f)
            if(s.points.size>1) MathBoardCanvasView.drawSingleStroke(c,s.copy(alpha=(s.alpha*fade).toInt()),null)
            label.color=s.color
            label.alpha=(fade*220).toInt()
            label.textSize=14*view.resources.displayMetrics.density/zoom
            c.drawCircle(tip.x,tip.y,label.textSize*.28f,label)
            c.drawText(name,tip.x+label.textSize*.5f,tip.y-label.textSize*.5f,label)
            view.postInvalidateDelayed(if(fade==1f) 250 else 30)
        }
    }
}
