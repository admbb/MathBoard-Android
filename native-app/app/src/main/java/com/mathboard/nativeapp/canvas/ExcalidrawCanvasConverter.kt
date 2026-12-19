package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*
import org.json.*
import java.util.UUID
import kotlin.math.*

internal object ExcalidrawCanvasConverter {
    private fun color(raw:String):Int {
        val hex=raw.removePrefix("#")
        val full=if(hex.length==3) hex.map { "$it$it" }.joinToString("") else hex.take(6)
        return 0xff000000.toInt() or (full.toIntOrNull(16) ?: 0x29344d)
    }
    fun convert(elements:JSONArray):SelectionPayload {
        val page=NotePage()
        var left=Float.POSITIVE_INFINITY
        var top=left
        var right=-left
        var bottom=right
        fun include(p:StrokePoint) {
            require(abs(p.x)<1e8 && abs(p.y)<1e8)
            left=min(left,p.x);right=max(right,p.x)
            top=min(top,p.y);bottom=max(bottom,p.y)
        }
        require(elements.length()<=3000)
        for(i in 0 until elements.length()) {
            val e=elements.optJSONObject(i) ?: continue
            if(e.optBoolean("isDeleted")) continue
            fun num(key:String,d:Double=0.0)=e.optDouble(key,d).toFloat().also { require(it.isFinite()) }
            val type=e.optString("type")
            val x=num("x");val y=num("y");val w=num("width");val h=num("height")
            val a=num("angle")
            val c=color(e.optString("strokeColor"))
            val width=num("strokeWidth",2.0).coerceIn(.2f,100f)
            val dash=e.optString("strokeStyle","solid") in setOf("dashed","dotted")
            fun point(px:Float,py:Float):StrokePoint {
                val dx=px-w/2;val dy=py-h/2
                return StrokePoint(x+w/2+dx*cos(a)-dy*sin(a),y+h/2+dx*sin(a)+dy*cos(a))
            }
            fun line(points:List<StrokePoint>,dashed:Boolean=dash) {
                if(points.isEmpty()) return
                points.forEach(::include)
                fun stroke(path:List<StrokePoint>,tool:ToolType) {
                    page.strokes.add(InkStroke(tool=tool,color=c,width=width,points=path.toMutableList(),
                        nibStyle=PenNibStyle.BALLPOINT,dashed=dashed,alpha=(num("opacity",100.0)*2.55f).roundToInt().coerceIn(0,255)))
                }
                if(dashed || type=="line" || type=="arrow" || type=="rectangle" || type=="diamond")
                    points.zipWithNext().forEach { (p,q)->stroke(listOf(p,q),ToolType.LINE) }
                else stroke(points,ToolType.PEN)
            }
            when(type) {
                "rectangle" -> line(listOf(point(0f,0f),point(w,0f),point(w,h),point(0f,h),point(0f,0f)))
                "diamond" -> line(listOf(point(w/2,0f),point(w,h/2),point(w/2,h),point(0f,h/2),point(w/2,0f)))
                "ellipse" -> line((0..80).map { val t=it*PI/40;point(w*(1+cos(t).toFloat())/2,h*(1+sin(t).toFloat())/2) })
                "line","arrow","freedraw","draw" -> {
                    val data=e.optJSONArray("points") ?: continue
                    require(data.length()<=50000)
                    val path=List(data.length()){j->data.getJSONArray(j).let { point(it.getDouble(0).toFloat(),it.getDouble(1).toFloat()) }}
                    line(path)
                    fun cap(p:StrokePoint,q:StrokePoint) {
                        val angle=atan2(q.y-p.y,q.x-p.x)
                        val length=min(10f+width*2,hypot(q.x-p.x,q.y-p.y)*.45f)
                        for(d in listOf(-.45f,.45f)) line(listOf(p,StrokePoint(p.x+length*cos(angle+d),p.y+length*sin(angle+d))),false)
                    }
                    if(type=="arrow" && path.size>1) {
                        if(!e.has("endArrowhead") || !e.isNull("endArrowhead")) cap(path.last(),path[path.lastIndex-1])
                        if(!e.isNull("startArrowhead")) cap(path.first(),path[1])
                    }
                }
                "text" -> {
                    val size=num("fontSize",20.0).coerceIn(1f,1000f)
                    val text=e.optString("text").take(4096)
                    include(StrokePoint(x,y));include(StrokePoint(x+max(w,size*text.length*.5f),y+max(h,size)))
                    page.texts.add(TextCard(x=x,y=y,text=text,color=c,fontSize=size))
                }
            }
        }
        require(left.isFinite()) { "元件没有可用矢量图形" }
        val scale=340f/max(1f,max(right-left,bottom-top))
        page.strokes.replaceAll { s->s.copy(width=(scale*s.width).coerceIn(.7f,24f),
            points=s.points.mapTo(mutableListOf()){it.copy(x=(it.x-left)*scale,y=(it.y-top)*scale)}) }
        page.texts.forEach { it.x=(it.x-left)*scale;it.y=(it.y-top)*scale;it.fontSize*=scale }
        return SelectionPayload.fromPage(page,SelectionPayload.Bounds(0f,0f,(right-left)*scale,(bottom-top)*scale))
    }

    fun encode(p:SelectionPayload):JSONArray {
        val elements=JSONArray()
        val paths=p.strokes.flatMap { s->s.outlines().map { s to it } }.filter { it.second.isNotEmpty() }
        val pts=paths.flatMap { it.second }+p.texts.map { StrokePoint(it.x,it.y) }
        require(pts.isNotEmpty()) { "请选择手写图形或文本" }
        val left=pts.minOf { it.x };val top=pts.minOf { it.y }
        fun base(type:String,x:Float,y:Float,w:Float,h:Float,color:Int):JSONObject {
            val id=UUID.randomUUID().toString()
            return JSONObject().put("type",type).put("id",id).put("x",x-left).put("y",y-top)
                .put("width",w).put("height",h).put("strokeColor","#%06x".format(color and 0xffffff))
                .put("angle",0).put("backgroundColor","transparent").put("fillStyle","solid")
                .put("strokeWidth",1).put("strokeStyle","solid").put("roughness",0).put("opacity",100)
                .put("groupIds",JSONArray()).put("seed",id.hashCode()).put("version",1).put("versionNonce",1)
                .put("isDeleted",false).put("locked",false).put("updated",System.currentTimeMillis())
        }
        paths.forEach { (s,path)->
            val o=path.first()
            val coords=JSONArray()
            val pressures=JSONArray()
            path.forEach { coords.put(JSONArray().put(it.x-o.x).put(it.y-o.y));pressures.put(it.pressure) }
            elements.put(base("freedraw",o.x,o.y,path.maxOf{it.x}-path.minOf{it.x},path.maxOf{it.y}-path.minOf{it.y},s.color)
                .put("strokeWidth",s.width).put("points",coords).put("pressures",pressures).put("simulatePressure",false)
                .put("opacity",s.alpha*100/255).put("strokeStyle",if(s.dashed)"dashed" else "solid"))
        }
        p.texts.forEach { t->
            elements.put(base("text",t.x,t.y,t.fontSize*t.text.length,t.fontSize*1.25f,t.color)
                .put("fontSize",t.fontSize).put("fontFamily",2).put("text",t.text).put("originalText",t.text)
                .put("textAlign","left").put("verticalAlign","top").put("lineHeight",1.25))
        }
        return elements
    }
}
