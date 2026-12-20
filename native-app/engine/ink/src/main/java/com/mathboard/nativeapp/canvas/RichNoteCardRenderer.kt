package com.mathboard.nativeapp.canvas

import android.graphics.*
import android.text.*
import android.text.style.*
import android.util.LruCache
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.model.*
import kotlin.math.*

object RichMarkdown {
    enum class Kind { BODY, TITLE, QUOTE, LIST, CODE, DISPLAY }
    data class Block(val text:String,val kind:Kind=Kind.BODY,val level:Int=0,val prefix:String="")
    private val title=Regex("^(#{1,3})\\s+(.+)")
    private val list=Regex("""^([-*]|\d+\.)\s+(.+)""")
    val inline=Regex("""\x60([^\x60]+)\x60|\*\*(.+?)\*\*|(?<![\\$])\$(?!\$)([^$\n]+)\$(?!\$)|\\\((.+?)\\\)""")

    fun blocks(text:String):List<Block> = buildList {
        val lines=text.lines()
        var i=0
        while(i<lines.size) {
            val raw=lines[i++]
            val s=raw.trim()
            val heading=title.matchEntire(s)
            val item=list.matchEntire(s)
            val fence="\u0060\u0060\u0060"
            when {
                s.startsWith(fence) -> {
                    val start=i
                    while(i<lines.size && !lines[i].trim().startsWith(fence)) i++
                    add(Block(lines.subList(start,i).joinToString("\n"),Kind.CODE))
                    i++
                }
                s.startsWith("\$\$") || s.startsWith("\\[") -> {
                    val end=if(s.startsWith("\$\$")) "\$\$" else "\\]"
                    val formula=StringBuilder(s.drop(2))
                    var j=i
                    while(!formula.endsWith(end) && j<lines.size && formula.length<4096) {
                        formula.append(' ').append(lines[j++].trim())
                    }
                    if(formula.endsWith(end)) {
                        add(Block(formula.dropLast(2).trim().toString(),Kind.DISPLAY))
                        i=j
                    } else add(Block(raw))
                }
                heading!=null -> add(Block(heading.groupValues[2],Kind.TITLE,heading.groupValues[1].length))
                item!=null -> add(Block(item.groupValues[2],Kind.LIST,prefix=if(item.groupValues[1].length==1)"•" else item.groupValues[1]))
                s.startsWith(">") -> add(Block(s.drop(1).trimStart(),Kind.QUOTE))
                else -> add(Block(raw))
            }
        }
    }
    fun valid(src:String):Boolean {
        if(src.isBlank() || src.length>4096) return false
        var depth=0
        for(ch in src) {
            if(ch=='{') depth++
            if(ch=='}') depth--
            if(depth !in 0..32) return false
        }
        return depth==0 && !src.endsWith("\\")
    }
}

private class InlineBox(val formula:NativeMathRenderer.PreparedLine?,val maxWidth:Int,val size:Float,val tint:Int):ReplacementSpan() {
    private val scale=if(formula==null) 1f else min(1f,maxWidth/formula.width.coerceAtLeast(1f))
    override fun getSize(paint:Paint,text:CharSequence,start:Int,end:Int,fm:Paint.FontMetricsInt?):Int {
        val f=formula
        if(f==null) return ceil(paint.measureText(text,start,end)+size*.5f).toInt()
        fm?.run {
            ascent=min(ascent,-ceil(f.ascent*scale).toInt());top=min(top,ascent)
            descent=max(descent,ceil(f.descent*scale).toInt());bottom=max(bottom,descent)
        }
        return ceil(f.width*scale).toInt().coerceIn(1,maxWidth)
    }
    override fun draw(canvas:Canvas,text:CharSequence,start:Int,end:Int,x:Float,top:Int,y:Int,bottom:Int,paint:Paint) {
        val saved=canvas.save()
        try {
            val p=Paint(paint)
            if(formula!=null) {
                canvas.translate(x,y.toFloat());canvas.scale(scale,scale)
                formula.draw(canvas,0f,0f,p)
            } else {
                p.typeface=Typeface.MONOSPACE
                p.color=tint
                canvas.drawRoundRect(x,y+p.ascent()-2,x+getSize(p,text,start,end,null),y+p.descent()+2,6f,6f,p)
                p.color=paint.color
                canvas.drawText(text,start,end,x+size*.25f,y.toFloat(),p)
            }
        } finally { canvas.restoreToCount(saved) }
    }
}

internal object RichNoteCardRenderer {
    private data class Key(val id:String,val text:String,val width:Float,val size:Float,val rich:Boolean,val dark:Boolean,val color:Int,val fit:Boolean)
    private data class Row(val layout:StaticLayout,val x:Float,val y:Float,val block:RichMarkdown.Block)
    private class MeasuredRichCard(val dimensions:Pair<Float,Float>,val rows:List<Row>,val scale:Float=1f)
    private val cache by lazy { object:LruCache<Key,MeasuredRichCard>(180_000) {
        override fun sizeOf(key:Key,value:MeasuredRichCard)=key.text.length+value.rows.size*120+400
    } }
    // Width changes invalidate line wrapping, but not the Markdown block boundaries.
    private val parsed by lazy { object:LruCache<String,List<RichMarkdown.Block>>(120000) {
        override fun sizeOf(key:String,value:List<RichMarkdown.Block>)=key.length+value.size*32
    } }
    private fun styled(block:RichMarkdown.Block,p:TextPaint,width:Int,tint:Int):CharSequence {
        val value=block.text
        val out=SpannableStringBuilder()
        fun span(text:String,style:Any) {
            val start=out.length
            out.append(text)
            out.setSpan(style,start,out.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        fun math(src:String,raw:String) {
            val line=if(RichMarkdown.valid(src)) try {
                NativeMathRenderer.prepareLine(src,p.textSize,Paint(p))
            } catch(_:RuntimeException) { null } else null
            if(line==null) out.append(raw) else span("\ufffc",InlineBox(line,width,p.textSize,tint))
        }
        if(block.kind==RichMarkdown.Kind.DISPLAY) {
            math(value,value)
            return out
        }
        if(block.kind==RichMarkdown.Kind.CODE) return value
        var cursor=0
        for(m in RichMarkdown.inline.findAll(value)) {
            out.append(value,cursor,m.range.first)
            val groups=m.groupValues
            when {
                groups[1].isNotEmpty() -> {
                    val mono=Paint(p).apply { typeface=Typeface.MONOSPACE }
                    val start=out.length
                    if(mono.measureText(groups[1])+p.textSize*.5f<=width) span(groups[1],InlineBox(null,width,p.textSize,tint))
                    else span(groups[1],BackgroundColorSpan(tint))
                    out.setSpan(TypefaceSpan("monospace"),start,out.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                groups[2].isNotEmpty() -> {
                    val start=out.length
                    out.append(styled(block.copy(text=groups[2]),p,width,tint))
                    out.setSpan(StyleSpan(Typeface.BOLD),start,out.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                else -> math(groups[3].ifEmpty { groups[4] },m.value)
            }
            cursor=m.range.last+1
        }
        out.append(value,cursor,value.length)
        return out
    }
    private fun layout(t:TextCard,dark:Boolean,fit:Boolean=true):MeasuredRichCard {
        val key=Key(t.id,t.text,t.width,t.fontSize,t.richMarkdown,dark,t.color,fit)
        cache.get(key)?.let { return it }
        val width=t.width.takeIf { it>0 } ?: 680f
        val rows=ArrayList<Row>()
        var y=20f
        val blocks=if(t.richMarkdown) parsed.get(t.text) ?: RichMarkdown.blocks(t.text).also {
            parsed.put(t.text,it)
        } else listOf(RichMarkdown.Block(t.text))
        val tint=if(dark) 0xff364154.toInt() else 0xffe8eef6.toInt()
        for(b in blocks) {
            val size=t.fontSize*when(b.level){1->1.35f;2->1.22f;3->1.12f;else->1f}
            val p=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize=size
                color=if(dark) 0xffedf2ff.toInt() else t.color
                typeface=when(b.kind) {
                    RichMarkdown.Kind.CODE -> Typeface.MONOSPACE
                    RichMarkdown.Kind.TITLE -> Typeface.DEFAULT_BOLD
                    else -> Typeface.DEFAULT
                }
            }
            val inset=when(b.kind){
                RichMarkdown.Kind.LIST -> p.measureText(b.prefix)+size*.48f
                RichMarkdown.Kind.CODE,RichMarkdown.Kind.QUOTE -> 14f
                else -> 0f
            }
            val inner=(width-48-inset-(if(b.kind==RichMarkdown.Kind.CODE)14 else 0)).toInt().coerceAtLeast(1)
            val value=if(t.richMarkdown) styled(b,p,inner,tint) else b.text
            val l=StaticLayout.Builder.obtain(value,0,value.length,p,inner)
                .setAlignment(if(b.kind==RichMarkdown.Kind.DISPLAY) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false).setLineSpacing(0f,1.25f).build()
            if(b.level>0 && rows.isNotEmpty()) y+=size*.35f
            if(b.kind==RichMarkdown.Kind.CODE || b.kind==RichMarkdown.Kind.QUOTE) y+=8f
            rows.add(Row(l,24f+inset,y,b))
            y+=if(value.isEmpty()) size*.45f else l.height+size*.34f
            if(b.kind==RichMarkdown.Kind.CODE || b.kind==RichMarkdown.Kind.QUOTE) y+=8f
        }
        val natural=MeasuredRichCard(width to y+20f,rows)
        // Keep the complete source and both lower handles reachable even for very long answers.
        val limit=MathBoardCanvasView.A4_HEIGHT-48f
        val result=if(fit && natural.dimensions.second>limit) {
            val expanded=layout(t.copy(width=width*sqrt(natural.dimensions.second/limit)),dark,false)
            val scale=min(width/expanded.dimensions.first,limit/expanded.dimensions.second)
            MeasuredRichCard(width to expanded.dimensions.second*scale,expanded.rows,scale)
        } else natural
        cache.put(key,result)
        return result
    }
    fun measureCard(card:TextCard,paint:Paint):Pair<Float,Float> {
        if(card.richMarkdown || card.width>0) return layout(card,false).dimensions
        paint.textSize=card.fontSize
        val lines=card.text.lines()
        return lines.maxOf { paint.measureText(it) } to lines.size*card.fontSize*1.35f
    }
    fun drawCard(canvas:Canvas,card:TextCard,theme:PaperTheme,paint:Paint) {
        val dark=theme.isDark
        val layout=layout(card,dark)
        val (w,h)=layout.dimensions
        val saved=canvas.save()
        try {
            canvas.translate(card.x,card.y)
            canvas.clipRect(0f,0f,w,h)
            paint.color=when {
                dark && card.richMarkdown -> 0xf5212939.toInt()
                card.bgColor!=0 -> card.bgColor
                card.richMarkdown -> 0xf5f8fafc.toInt()
                else -> Color.TRANSPARENT
            }
            canvas.drawRoundRect(0f,0f,w,h,16f,16f,paint)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=1f
            paint.color=if(dark) 0x556c82aa else 0x33456aa0
            canvas.drawRoundRect(.5f,.5f,w-.5f,h-.5f,16f,16f,paint)
            paint.style=Paint.Style.FILL
            canvas.scale(layout.scale,layout.scale)
            synchronized(layout.rows) {
                for((l,x,y,b) in layout.rows) {
                    if(b.kind==RichMarkdown.Kind.CODE || b.kind==RichMarkdown.Kind.QUOTE) {
                        paint.color=if(dark) 0xff303c50.toInt() else 0xffeaf0f8.toInt()
                        canvas.drawRoundRect(24f,y-6,w/layout.scale-24,y+l.height+6,9f,9f,paint)
                        if(b.kind==RichMarkdown.Kind.QUOTE) {
                            paint.color=0xff6084d8.toInt()
                            canvas.drawRoundRect(24f,y-6,28f,y+l.height+6,2f,2f,paint)
                        }
                    }
                    if(b.prefix.isNotEmpty()) canvas.drawText(b.prefix,24f,y+l.getLineBaseline(0),l.paint)
                    val mark=canvas.save()
                    canvas.translate(x,y)
                    try { l.draw(canvas) } finally { canvas.restoreToCount(mark) }
                }
            }
        } finally { canvas.restoreToCount(saved) }
    }
}

// Drag coordinates are always relative to DOWN, never to the last reflowed line.
class RichResize(private val x:Float,private val y:Float,private val w:Float,private val h:Float,
    private val size:Float,private val left:Boolean,private val top:Boolean,private val downX:Float,private val downY:Float) {
    fun apply(card:TextCard,px:Float,py:Float,paged:Boolean,height:(TextCard)->Float) {
        val dx=(px-downX)*(if(left) -1 else 1)
        val dy=(py-downY)*(if(top) -1 else 1)
        val pivotX=if(left) x+w else x
        val pivotY=if(top) y+h else y
        val pageW=MathBoardCanvasView.A4_WIDTH
        val pageH=MathBoardCanvasView.A4_HEIGHT
        val room=if(!paged) 12000f else if(left) pivotX else pageW-pivotX
        val maxWidth=if(paged) room.coerceIn(260f,pageW) else 12000f
        card.width=(w+dx).coerceIn(260f,maxWidth)
        val horizontal=dx/w.coerceAtLeast(1f)
        val vertical=dy/h.coerceAtLeast(1f)
        val trend=if(horizontal*vertical>0f) (horizontal+vertical)*.45f else
            vertical*(1f-abs(horizontal)*8f).coerceIn(0f,1f)*.55f
        card.fontSize=(size*(1+trend)).coerceIn(18f,64f)
        var newH=height(card)
        val available=if(top) pivotY else pageH-pivotY
        if(paged && newH>available && card.fontSize>18f) {
            card.fontSize=(card.fontSize*available/newH).coerceAtLeast(18f)
            newH=height(card)
        }
        card.x=if(left) pivotX-card.width else pivotX
        card.y=if(top) pivotY-newH else pivotY
        if(paged) {
            card.x=card.x.coerceIn(0f,max(0f,pageW-card.width))
            card.y=card.y.coerceIn(0f,max(0f,pageH-newH))
        }
    }
}
