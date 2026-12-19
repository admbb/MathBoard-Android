package com.mathboard.nativeapp.canvas

import android.graphics.*
import com.mathboard.nativeapp.ink.PalmRejectionController
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.runtime.mutableStateOf
import com.mathboard.nativeapp.model.*
import kotlin.math.*

internal class StudyTape(private val view:MathBoardCanvasView,private val page:()->NotePage,
    private val mutate:(()->Unit)->Unit) {
    val drawing=mutableStateOf(false)
    val editing=mutableStateOf<TapeMask?>(null)
    private var swallow=false
    private var target:TapeMask?=null
    private var origin:NotePage?=null
    private var startX=0f
    private var startY=0f
    private var resizing=false
    private var draft:TapeMask?=null
    private var animationId:String?=null
    private var started=0L
    private val slop=ViewConfiguration.get(view.context).scaledTouchSlop
    private val longPress=Runnable {
        swallow=true
        editing.value=target
        reset()
    }
    fun reset() {
        view.removeCallbacks(longPress)
        target=null;origin=null;draft=null
        view.invalidate()
    }
    fun stop() { drawing.value=false;editing.value=null;reset() }
    fun add(r:RectF) {
        val b=RectF(r)
        b.sort()
        if(!view.infiniteTape && !b.intersect(0f,0f,MathBoardCanvasView.A4_WIDTH,MathBoardCanvasView.A4_HEIGHT)) return
        if(b.width()<2 || b.height()<2) return
        mutate { page().tapes.add(TapeMask(x=b.left,y=b.top,width=b.width(),height=b.height())) }
    }
    fun update(mask:TapeMask,replace:TapeMask?) {
        val list=page().tapes
        val i=list.indexOf(mask)
        if(i>=0) mutate { if(replace==null) list.removeAt(i) else list[i]=replace }
        editing.value=null
    }
    fun all(reveal:Boolean?) {
        val list=page().tapes
        if(list.isNotEmpty()) mutate { if(reveal==null) list.clear() else list.replaceAll { it.copy(revealed=reveal) } }
    }
    fun touch(e:MotionEvent,x:Float,y:Float,zoom:Float):Boolean {
        if(e.actionMasked==MotionEvent.ACTION_DOWN) swallow=false
        if(swallow) return true
        if(e.actionMasked==MotionEvent.ACTION_DOWN) {
            if(origin!=null) reset()
            if(page().tapes.isEmpty() && !drawing.value) return false
            if(view.readOnlyReferenceMode || (!drawing.value && view.activeTool==ToolType.ERASER) ||
                PalmRejectionController.isSideButtonErase(e.buttonState,e.getToolType(0))) return false
            target=page().tapes.lastOrNull { !it.isDeleted && x in it.x..it.x+it.width && y in it.y..it.y+it.height }
            if(target==null && !drawing.value) return false
            view.listener?.onCanvasContact()
            origin=page();startX=x;startY=y
            target?.let {
                resizing=x>it.x+it.width-min(24f/zoom,it.width/3) && y>it.y+it.height-min(24f/zoom,it.height/2)
                view.postDelayed(longPress,ViewConfiguration.getLongPressTimeout().toLong())
            }
            return true
        }
        if(origin==null) return false
        if(page()!==origin || e.pointerCount>1 || e.actionMasked==MotionEvent.ACTION_CANCEL || view.readOnlyReferenceMode) {
            swallow=true;reset();return true
        }
        val dx=x-startX;val dy=y-startY
        val mask=target
        if(hypot(dx,dy)*zoom>slop || draft!=null) {
            view.removeCallbacks(longPress)
            val w=if(view.infiniteTape) Float.MAX_VALUE else MathBoardCanvasView.A4_WIDTH
            val h=if(view.infiniteTape) Float.MAX_VALUE else MathBoardCanvasView.A4_HEIGHT
            val low=if(view.infiniteTape) -Float.MAX_VALUE else 0f
            draft=when {
                mask==null->TapeMask(x=min(startX,x),y=min(startY,y),width=abs(dx),height=max(32f/zoom,abs(dy)))
                resizing->mask.copy(width=(mask.width+dx).coerceAtLeast(8f).coerceAtMost(w-mask.x),
                    height=(mask.height+dy).coerceAtLeast(8f).coerceAtMost(h-mask.y))
                else->mask.copy(x=(mask.x+dx).coerceAtLeast(low).coerceAtMost(w-mask.width),
                    y=(mask.y+dy).coerceAtLeast(low).coerceAtMost(h-mask.height))
            }
            view.invalidate()
        }
        if(e.actionMasked==MotionEvent.ACTION_UP) {
            val d=draft
            if(e.flags and MotionEvent.FLAG_CANCELED==0) {
                if(mask!=null && d==null) {
                    animationId=mask.id;started=android.os.SystemClock.uptimeMillis()
                    update(mask,mask.copy(revealed=!mask.revealed))
                } else if(mask!=null) update(mask,d)
                else if(d!=null) add(RectF(d.x,d.y,d.x+d.width,d.y+d.height))
            }
            reset()
        }
        return true
    }
    fun draw(c:Canvas) {
        if(page().tapes.isEmpty() && draft==null) return
        val progress=((android.os.SystemClock.uptimeMillis()-started)/180f).coerceIn(0f,1f)
        if(progress<1) view.postInvalidateOnAnimation()
        for(mask in page().tapes) if(mask!==target || draft==null) drawTape(c,mask,if(mask.id==animationId) progress else 1f)
        draft?.let { drawTape(c,it) }
    }
}

internal fun drawTape(c:Canvas,m:TapeMask,progress:Float=1f) {
    if(m.isDeleted || m.width<=0 || m.height<=0) return
    val r=RectF(m.x,m.y,m.x+m.width,m.y+m.height)
    if(!r.right.isFinite() || !r.bottom.isFinite() || m.width+m.height>200000f) return
    val p=Paint(Paint.ANTI_ALIAS_FLAG)
    val saved=c.save()
    try {
        val radius=min(8f,m.height/4)
        val path=Path().apply { addRoundRect(r,radius,radius,Path.Direction.CW) }
        c.clipPath(path)
        val opacity=if(m.revealed) 1f-progress else progress
        p.color=m.color;p.alpha=(46+209*opacity).roundToInt()
        c.drawRect(r,p)
        if(m.revealed) {
            p.style=Paint.Style.STROKE;p.strokeWidth=3f;p.alpha=186
            p.pathEffect=DashPathEffect(floatArrayOf(8f,6f),0f)
            c.drawPath(path,p)
            return
        }
        p.color=Color.WHITE
        if(m.striped) {
            p.alpha=35;p.strokeWidth=5f
            for(i in 0..((m.width+m.height)/18f).toInt()) {
                val x=r.left-m.height+i*18f
                c.drawLine(x,r.bottom,x+m.height,r.top,p)
            }
        }
        p.alpha=255;p.textSize=min(26f,r.height()*.6f)
        c.drawText(m.label,r.left+12,r.centerY()+p.textSize*.35f,p)
        val x=r.right-18f;val y=r.centerY()
        if(m.width>40 && m.height>18) {
            p.style=Paint.Style.STROKE;p.strokeWidth=2f
            c.drawOval(x-10,y-6,x+10,y+6,p);p.style=Paint.Style.FILL;c.drawCircle(x,y,3f,p)
        }
    } finally {c.restoreToCount(saved)}
}
