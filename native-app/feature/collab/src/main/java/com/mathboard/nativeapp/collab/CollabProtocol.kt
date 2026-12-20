package com.mathboard.nativeapp.collab

import com.mathboard.nativeapp.model.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import kotlin.random.Random

internal val wire = Json { encodeDefaults=true; ignoreUnknownKeys=true }
internal val safeId = Regex("[A-Za-z0-9_-]{1,128}")

@Serializable
data class Stamp(val version:Long=0,val nonce:Int=0) : Comparable<Stamp> {
    override fun compareTo(other:Stamp) = compareValuesBy(this,other,Stamp::version,Stamp::nonce)
}

data class Change(val page:String,val kind:String,val value:BoardElement) {
    val key get() = "$page:$kind:${value.id}"
    val stamp get() = Stamp(value.version,value.versionNonce)
    fun encode():JsonObject {
        val body = when(value) {
            is InkStroke -> wire.encodeToJsonElement(com.mathboard.nativeapp.canvas.JetpackInkBridge.expand(value))
            is FormulaCard -> wire.encodeToJsonElement(value)
            is TextCard -> wire.encodeToJsonElement(value)
            is ImageCard -> wire.encodeToJsonElement(value)
            is VideoCard -> wire.encodeToJsonElement(value)
            is GraphCard -> wire.encodeToJsonElement(value)
            is GeoGebraCard -> wire.encodeToJsonElement(value)
            else -> error("未知元素")
        }
        return buildJsonObject { put("page",page);put("kind",kind);put("value",body) }
    }
    fun applyTo(p:NotePage) {
        fun <T:BoardElement> replace(list:MutableList<T>,v:T) {
            val index=list.indexOfFirst { it.id==v.id }
            if(v.isDeleted) { if(index>=0) list.removeAt(index) }
            else if(index<0) list.add(v) else list[index]=v
        }
        when(value) {
            is InkStroke -> replace(p.strokes,value)
            is FormulaCard -> replace(p.formulas,value)
            is TextCard -> replace(p.texts,value)
            is ImageCard -> replace(p.images,value)
            is VideoCard -> replace(p.videos,value)
            is GraphCard -> replace(p.graphs,value)
            is GeoGebraCard -> replace(p.geogebras,value)
        }
    }
    companion object {
        fun decode(json:JsonObject):Change {
            val page=json.getValue("page").jsonPrimitive.content
            val kind=json.getValue("kind").jsonPrimitive.content
            val v=json.getValue("value")
            val item:BoardElement=when(kind) {
                "strokes" -> com.mathboard.nativeapp.canvas.JetpackInkBridge.expand(wire.decodeFromJsonElement<InkStroke>(v))
                "formulas" -> wire.decodeFromJsonElement<FormulaCard>(v)
                "texts" -> wire.decodeFromJsonElement<TextCard>(v)
                "graphs" -> wire.decodeFromJsonElement<GraphCard>(v)
                "images" -> wire.decodeFromJsonElement<ImageCard>(v)
                "videos" -> wire.decodeFromJsonElement<VideoCard>(v)
                "geogebras" -> wire.decodeFromJsonElement<GeoGebraCard>(v)
                else -> error("未知元素")
            }
            require(safeId.matches(page)&&safeId.matches(item.id)&&item.version in 0..9007199254740990L)
            return Change(page,kind,item)
        }
    }
}

internal fun NotePage.eachElement(action:(Change)->Unit) {
    fun visit(kind:String,items:List<BoardElement>) = items.forEach { action(Change(id,kind,it)) }
    visit("strokes",strokes); visit("formulas",formulas); visit("texts",texts)
    visit("graphs",graphs); visit("images",images); visit("videos",videos); visit("geogebras",geogebras)
}

/** Detached values, including tombstones, live for the lifetime of one room only. */
class CollabReconciler {
    private val latest=linkedMapOf<String,Change>()
    fun vector()=latest.mapValues { it.value.stamp }
    fun missing(peer:Map<String,Stamp>)=latest.values.filter { it.stamp > (peer[it.key] ?: Stamp(-1)) }
    fun merge(c:Change):Boolean {
        if((latest[c.key]?.stamp ?: Stamp(-1))>=c.stamp) return false
        latest[c.key]=c
        return true
    }
    fun seed(page:NotePage) = snapshotPage(page).eachElement { merge(it) }
    fun appended(page:NotePage):List<Change> {
        val stroke=page.strokes.lastOrNull() ?: return emptyList()
        val c=Change(page.id,"strokes",stroke)
        if(c.key in latest) return local(page)
        stroke.version++
        stroke.versionNonce=Random.nextInt(Int.MAX_VALUE)
        val detached=c.copy(value=stroke.copy(points=stroke.points.toMutableList()))
        latest[c.key]=detached
        return listOf(detached)
    }
    fun local(page:NotePage):List<Change> {
        val changed=mutableListOf<Change>()
        val removed=latest.values.filter { it.page==page.id && !it.value.isDeleted }.associateBy { it.key }.toMutableMap()
        val live=mutableMapOf<String,BoardElement>()
        page.eachElement { live[it.key]=it.value }
        snapshotPage(page).eachElement { c ->
            removed.remove(c.key)
            val prev=latest[c.key]
            val item=c.value
            if(prev!=null) {
                item.version=prev.value.version
                item.versionNonce=prev.value.versionNonce
            }
            if(item!=prev?.value) {
                item.version++; item.versionNonce=Random.nextInt(Int.MAX_VALUE)
                live.getValue(c.key).apply { version=item.version;versionNonce=item.versionNonce }
                latest[c.key]=c
                changed.add(c)
            }
        }
        for((key,c) in removed) {
            val tomb=Change.decode(c.encode())
            tomb.value.apply { version++;versionNonce=Random.nextInt(Int.MAX_VALUE);isDeleted=true }
            latest[key]=tomb
            changed.add(tomb)
        }
        return changed
    }
}

@Serializable
internal data class ViewportSync(val page: String, val cx: Float, val cy: Float, val vw: Float, val vh: Float)

internal object ViewportMath {
    fun valid(v: ViewportSync) = safeId.matches(v.page) &&
        v.vw in .01f..1_000_000f && v.vh in .01f..1_000_000f &&
        v.cx in -10_000_000f..10_000_000f && v.cy in -10_000_000f..10_000_000f

    fun toLogicalViewport(pageId: String, viewW: Int, viewH: Int, zoom: Float,
                          offsetX: Float, offsetY: Float): ViewportSync? {
        if (viewW <= 0 || viewH <= 0 || !zoom.isFinite() || zoom <= 0f) return null
        return ViewportSync(pageId, (viewW / 2f - offsetX) / zoom, (viewH / 2f - offsetY) / zoom,
            viewW / zoom, viewH / zoom).takeIf(::valid)
    }

    fun toLocalTransform(vp: ViewportSync, viewW: Int, viewH: Int, minZoom: Float = .35f,
                         maxZoom: Float = 4f): Triple<Float, Float, Float>? {
        if (!valid(vp) || viewW <= 0 || viewH <= 0 || minZoom <= 0 ||
            !minZoom.isFinite() || !maxZoom.isFinite() || maxZoom < minZoom) return null
        val scale = minOf(viewW / vp.vw, viewH / vp.vh).coerceIn(minZoom, maxZoom)
        val x = viewW / 2f - vp.cx * scale
        val y = viewH / 2f - vp.cy * scale
        return if (x.isFinite() && y.isFinite()) Triple(scale, x, y) else null
    }
}
