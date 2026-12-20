package com.mathboard.nativeapp.storage

import android.content.Context
import com.mathboard.nativeapp.model.InkPageCodec
import com.mathboard.nativeapp.model.TapeMask
import android.net.Uri
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.FormulaCard
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.model.GeoGebraCard
import com.mathboard.nativeapp.model.ImageCard
import com.mathboard.nativeapp.model.InkStroke
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.NotebookDesign
import com.mathboard.nativeapp.model.BookCover
import com.mathboard.nativeapp.model.PenNibStyle
import com.mathboard.nativeapp.model.PaperStyle
import com.mathboard.nativeapp.model.PaperTheme
import com.mathboard.nativeapp.model.StrokePoint
import com.mathboard.nativeapp.model.TextCard
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.model.VideoCard
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Pure Native Local Bookshelf, Atomic JSON Persistence & .mathnote SAF Backup/Restore.
 */
fun interface NotebookChangeSink {
    fun changed(id: String)
}

class NotebookRepository(
    private val context: Context,
    codec: InkPageCodec,
    createSink: (NotebookRepository) -> NotebookChangeSink
) {

    val artwork = NotebookArtwork(context)
    private val dir: File = File(context.filesDir, "mathboard_notebooks").apply { mkdirs() }
    private val pdfDir: File = File(context.filesDir, "mathboard_pdfs").apply { mkdirs() }
    val ggbStore = GgbFileStore(File(context.filesDir, "mathboard_ggb"))

    val changeSink by lazy { createSink(this) }
    fun version(id:String,bytes:ByteArray) = paged.version(id,bytes)
    fun getPdfFile(name: String): File = File(pdfDir, name)

    private val media = MediaBlobStore(File(context.filesDir,"mathboard_blobs"), codec)
    private val paged = PagedStore(dir,media)
    private val index = NotebookIndex(dir,paged)
    @Synchronized fun summaries() = index.list()
    @Synchronized fun startupFallback(notify: (String) -> Unit): NotebookDoc {
        val ids = try { notebookFiles(dir).keys } catch (_: Exception) {
            notify("无法读取书架，已打开临时笔记，请检查存储空间")
            return NotebookDoc()
        }
        val restored = ids.firstNotNullOfOrNull(paged::recoverCopy)
        val doc = restored ?: NotebookDoc()
        try {
            save(doc)
        } catch (_: Exception) {
            notify("无法保存当前笔记，请检查存储空间并及时导出")
            return doc
        }
        if (restored != null) notify("已从备份打开恢复副本，原文件已保留")
        else if (ids.isNotEmpty()) notify("笔记暂时无法读取，已保留原文件并打开新笔记")
        return doc
    }

    @Synchronized fun load(id:String): NotebookDoc = paged.load(id)

    @Synchronized fun listNotebooks(): List<NotebookDoc> {
        val files = notebookFiles(dir)
        val docs = files.keys.mapNotNull { runCatching { load(it) }.getOrNull() }
            .sortedByDescending { it.updatedAt }
        if (docs.isNotEmpty()) return docs
        check(files.isEmpty()) { "笔记文件无法读取，原文件已保留，请从备份恢复" }
        return listOf(NotebookDoc().also(::save))
    }

    @Synchronized fun save(doc:NotebookDoc) {
        paged.save(doc)
        index.updated(doc)
        changeSink.changed(doc.id)
    }

    @Synchronized fun saveFrozen(doc:NotebookDoc) {
        paged.save(doc,true)
        index.updated(doc)
        changeSink.changed(doc.id)
    }

    @Synchronized
    fun pruneGgb(protected: Set<String>) {
        val keep = protected.toMutableSet()
        val files = dir.listFiles() ?: return
        for (file in files) {
            if (file.isDirectory) {
                for (revision in File(file,"pages").listFiles().orEmpty()) {
                    if (revision.extension != "json") continue
                    val cards = JSONObject(revision.readText()).optJSONArray("geogebras") ?: continue
                    for (j in 0 until cards.length()) keep.add(cards.getJSONObject(j).getString("ggbFileName"))
                }
                continue
            }
            if (file.extension !in setOf("json","previous","bak")) continue
            val pages = JSONObject(file.readText()).getJSONArray("pages")
            for (i in 0 until pages.length()) {
                val cards = pages.getJSONObject(i).optJSONArray("geogebras") ?: continue
                for (j in 0 until cards.length()) keep.add(cards.getJSONObject(j).getString("ggbFileName"))
            }
        }
        ggbStore.pruneUnreferenced(keep)
    }

    @Synchronized
    fun delete(docId: String) {
        require(docId.isNotBlank() && '/' !in docId && '\\' !in docId)
        paged.retire(docId)
        File(dir, "$docId.json").delete()
    }

    fun serializeDocToJsonString(doc: NotebookDoc): String =
        ggbStore.pack(doc, artwork.pack(doc, media.export(doc))).toString()

    fun decodeBackup(json:JSONObject) = media.import(json)

    fun importDocFromJsonString(jsonText: String): NotebookDoc {
        val imported = media.import(JSONObject(jsonText).also { artwork.restore(it); ggbStore.restore(it) })
        save(imported)
        return imported
    }

    fun exportMathNoteToUri(doc: NotebookDoc, uri: Uri) {
        val payload = serializeDocToJsonString(doc)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(payload.toByteArray(Charsets.UTF_8))
            out.flush()
        }
    }

    fun importMathNoteFromUri(uri: Uri): NotebookDoc {
        val text = context.contentResolver.openInputStream(uri)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        } ?: throw IllegalStateException("无法读取 .mathnote 文件")
        val imported = media.import(JSONObject(text).also { artwork.restore(it); ggbStore.restore(it) })
        val cloned = imported.copy(id = UUID.randomUUID().toString())
        save(cloned)
        return cloned
    }

}

object NotebookJson {
    fun toJson(doc: NotebookDoc): JSONObject {
        val pagesArr = JSONArray()
        for (p in doc.pages) {
            val strokesArr = JSONArray()
            for (s in p.strokes) {
                val ptsArr = JSONArray()
                for (pt in s.points) {
                    ptsArr.put(JSONArray().put(pt.x.toDouble()).put(pt.y.toDouble()).put(pt.pressure.toDouble()).put(pt.tilt.toDouble()))
                }
                strokesArr.put(
                    JSONObject()
                        .put("id", s.id)
                        .put("tool", s.tool.name)
                        .put("color", s.color)
                        .put("width", s.width.toDouble())
                        .put("alpha", s.alpha)
                        .put("nibStyle", s.nibStyle.name)
                        .put("dashed", s.dashed)
                        .put("filled", s.filled)
                        .put("doubleArrow", s.doubleArrow)
                        .put("pts", ptsArr)
                        .apply {
                            if (s.hasCustomMesh) {
                                put("inkFormatVersion", 2)
                                put("inkMeshB64", s.inkMeshB64)
                                put("meshX", s.meshX.toDouble())
                                put("meshY", s.meshY.toDouble())
                                put("meshWidth", s.meshWidth.toDouble())
                            }
                        }
                )
            }
            val formulasArr = JSONArray().apply {
                p.formulas.forEach { f ->
                    put(
                        JSONObject()
                            .put("id", f.id)
                            .put("x", f.x.toDouble())
                            .put("y", f.y.toDouble())
                            .put("latex", f.latex)
                            .put("fontSize", f.fontSize.toDouble())
                            .put("bgColor", f.bgColor)
                    )
                }
            }
            val textsArr = JSONArray().apply {
                p.texts.forEach { t ->
                    put(JSONObject().put("id", t.id).put("x", t.x.toDouble()).put("y", t.y.toDouble()).put("text", t.text).put("color", t.color).put("fontSize", t.fontSize.toDouble())
                        .put("width",t.width.toDouble()).put("richMarkdown",t.richMarkdown).put("bgColor",t.bgColor))
                }
            }
            val graphsArr = JSONArray().apply {
                p.graphs.forEach { g ->
                    put(
                        JSONObject()
                            .put("id", g.id).put("x", g.x.toDouble()).put("y", g.y.toDouble())
                            .put("width", g.width.toDouble()).put("height", g.height.toDouble())
                            .put("expressions", JSONArray(g.expressions))
                            .put("colors", JSONArray(g.colors))
                            .put("hidden", JSONArray(g.hidden.sorted()))
                            .put("degrees", g.degrees)
                            .put("inputs", JSONArray(g.inputs))
                            .put("markers", JSONArray().apply {
                                g.markers.forEach { (x, y) -> put(JSONArray().put(x).put(y)) }
                            })
                            .put("xMin", g.xMin).put("xMax", g.xMax).put("yMin", g.yMin).put("yMax", g.yMax)
                            .put("title", g.title)
                    )
                }
            }
            val videosArr = JSONArray().apply {
                p.videos.forEach { v ->
                    put(
                        JSONObject()
                            .put("id", v.id).put("x", v.x.toDouble()).put("y", v.y.toDouble())
                            .put("width", v.width.toDouble()).put("height", v.height.toDouble())
                            .put("title", v.title).put("author", v.author).put("sourceUrl", v.sourceUrl)
                            .put("timestampNote", v.timestampNote).put("coverBase64", v.coverBase64)
                    )
                }
            }
            val imagesArr = JSONArray().apply {
                p.images.forEach { im ->
                    put(
                        JSONObject()
                            .put("id", im.id).put("x", im.x.toDouble()).put("y", im.y.toDouble())
                            .put("width", im.width.toDouble()).put("height", im.height.toDouble())
                            .put("imageBase64", im.imageBase64)
                    )
                }
            }
            pagesArr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("paperStyle", p.paperStyle.name)
                    .put("artwork", p.artwork)
                    .put("bookmarked", p.bookmarked)
                    .put("pdfFileName", p.pdfFileName ?: JSONObject.NULL)
                    .put("pdfPageIndex", p.pdfPageIndex)
                    .put("strokes", strokesArr)
                    .put("formulas", formulasArr)
                    .put("texts", textsArr)
                    .put("graphs", graphsArr)
                    .put("videos", videosArr)
                    .put("images", imagesArr)
                    .put("tapes", JSONArray(kotlinx.serialization.json.Json.encodeToString(p.tapes)))
                    .put("geogebras", JSONArray().apply {
                        p.geogebras.forEach { card ->
                            put(JSONObject().put("id", card.id).put("x", card.x.toDouble())
                                .put("y", card.y.toDouble()).put("width", card.width.toDouble())
                                .put("height", card.height.toDouble()).put("title", card.title)
                                .put("ggbFileName", card.ggbFileName).put("appMode", card.appMode)
                                .put("previewBase64", card.previewBase64))
                        }
                    })
            )
        }
        return JSONObject()
            .put("id", doc.id)
            .put("title", doc.title)
            .put("subject", doc.subject)
            .put("mode", doc.mode.name)
            .put("paperTheme", doc.paperTheme.name)
            .put("activePageIndex", doc.activePageIndex)
            .put("updatedAt", doc.updatedAt)
            .put("design", with(doc.design) {
                JSONObject().put("pullToAdd", pullToAdd).put("useTemplate", useTemplate)
                    .put("style", style.name).put("template", template)
                    .put("cover", cover).put("coverPage", coverPage)
                    .put("imports", JSONArray(imports))
            })
            .put("pages", pagesArr)
    }

    fun fromJson(obj: JSONObject): NotebookDoc {
        val pages = mutableListOf<NotePage>()
        val pagesArr = obj.optJSONArray("pages") ?: JSONArray()
        for (i in 0 until pagesArr.length()) {
            val po = pagesArr.getJSONObject(i)
            val strokes = mutableListOf<InkStroke>()
            val sArr = po.optJSONArray("strokes") ?: JSONArray()
            for (j in 0 until sArr.length()) {
                val so = sArr.getJSONObject(j)
                val pts = mutableListOf<StrokePoint>()
                val pArr = so.optJSONArray("pts") ?: JSONArray()
                for (k in 0 until pArr.length()) {
                    val pa = pArr.getJSONArray(k)
                    pts.add(StrokePoint(pa.optDouble(0).toFloat(), pa.optDouble(1).toFloat(), pa.optDouble(2, 0.5).toFloat(), pa.optDouble(3, 0.0).toFloat()))
                }
                val tool = runCatching { ToolType.valueOf(so.optString("tool", "PEN")) }.getOrDefault(ToolType.PEN)
                val nib = PenNibStyle.entries.firstOrNull { it.name == so.optString("nibStyle") }
                    ?: PenNibStyle.FOUNTAIN
                strokes.add(InkStroke(so.optString("id"), tool, so.optInt("color"), so.optDouble("width", 3.0).toFloat(), so.optInt("alpha", 255), pts, nib,
                    so.optBoolean("dashed", false), so.optBoolean("filled", false), so.optBoolean("doubleArrow", false),
                    inkFormatVersion = so.optInt("inkFormatVersion", 1),
                    inkMeshB64 = so.optString("inkMeshB64", ""),
                    meshX = so.optDouble("meshX", 0.0).toFloat(),
                    meshY = so.optDouble("meshY", 0.0).toFloat(),
                    meshWidth = so.optDouble("meshWidth", 0.0).toFloat()))
            }
            val formulas = mutableListOf<FormulaCard>()
            val fArr = po.optJSONArray("formulas") ?: JSONArray()
            for (j in 0 until fArr.length()) {
                val fo = fArr.getJSONObject(j)
                formulas.add(
                    FormulaCard(
                        fo.optString("id"),
                        fo.optDouble("x", 100.0).toFloat(),
                        fo.optDouble("y", 140.0).toFloat(),
                        fo.optString("latex"),
                        fo.optDouble("fontSize", 34.0).toFloat(),
                        fo.optInt("bgColor", android.graphics.Color.TRANSPARENT)
                    )
                )
            }
            val texts = mutableListOf<TextCard>()
            val tArr = po.optJSONArray("texts") ?: JSONArray()
            for (j in 0 until tArr.length()) {
                val to = tArr.getJSONObject(j)
                texts.add(TextCard(to.optString("id"), to.optDouble("x", 100.0).toFloat(), to.optDouble("y", 140.0).toFloat(), to.optString("text"), to.optInt("color"), to.optDouble("fontSize", 30.0).toFloat(),
                    width=to.optDouble("width",0.0).toFloat(), richMarkdown=to.optBoolean("richMarkdown",false),
                    bgColor=to.optInt("bgColor",0)))
            }
            val graphs = mutableListOf<GraphCard>()
            val gArr = po.optJSONArray("graphs") ?: JSONArray()
            for (j in 0 until gArr.length()) {
                val go = gArr.getJSONObject(j)
                val exprArr = go.optJSONArray("expressions") ?: JSONArray()
                val exprs = List(exprArr.length()) { idx -> exprArr.optString(idx) }
                graphs.add(
                    GraphCard(
                        id = go.optString("id"),
                        x = go.optDouble("x", 100.0).toFloat(),
                        y = go.optDouble("y", 140.0).toFloat(),
                        width = go.optDouble("width", 520.0).toFloat(),
                        height = go.optDouble("height", 360.0).toFloat(),
                        expressions = exprs,
                        colors = go.optJSONArray("colors")?.let { array ->
                            (0 until minOf(array.length(), exprs.size)).mapNotNull { idx ->
                                if (array.isNull(idx)) null else array.optInt(idx)
                            }
                        }.orEmpty(),
                        hidden = go.optJSONArray("hidden")?.let { array ->
                            (0 until minOf(array.length(), 256)).mapNotNull { idx ->
                                val hiddenIndex = array.optInt(idx, -1)
                                hiddenIndex.takeIf { it in exprs.indices }
                            }.toSet()
                        }.orEmpty(),
                        degrees = go.optBoolean("degrees", false),
                        inputs = go.optJSONArray("inputs")?.let { array ->
                            (0 until minOf(array.length(), 64)).mapNotNull { idx ->
                                if (array.isNull(idx)) null else array.optString(idx)
                            }
                        }.orEmpty(),
                        markers = go.optJSONArray("markers")?.let { array ->
                            (0 until minOf(array.length(), 128)).mapNotNull { k ->
                                val point = array.optJSONArray(k) ?: return@mapNotNull null
                                val x = point.optDouble(0)
                                val y = point.optDouble(1)
                                if (x.isFinite() && y.isFinite()) x to y else null
                            }
                        }.orEmpty(),
                        xMin = go.optDouble("xMin", -6.0),
                        xMax = go.optDouble("xMax", 6.0),
                        yMin = go.optDouble("yMin", -4.0),
                        yMax = go.optDouble("yMax", 4.0),
                        title = go.optString("title", "函数图像")
                    )
                )
            }
            val videos = mutableListOf<VideoCard>()
            val vArr = po.optJSONArray("videos") ?: JSONArray()
            for (j in 0 until vArr.length()) {
                val vo = vArr.getJSONObject(j)
                videos.add(
                    VideoCard(
                        id = vo.optString("id"),
                        x = vo.optDouble("x", 120.0).toFloat(),
                        y = vo.optDouble("y", 160.0).toFloat(),
                        width = vo.optDouble("width", 440.0).toFloat(),
                        height = vo.optDouble("height", 270.0).toFloat(),
                        title = vo.optString("title"),
                        author = vo.optString("author"),
                        sourceUrl = vo.optString("sourceUrl"),
                        timestampNote = vo.optString("timestampNote", "00:00"),
                        coverBase64 = vo.optString("coverBase64")
                    )
                )
            }
            val images = mutableListOf<ImageCard>()
            val iArr = po.optJSONArray("images") ?: JSONArray()
            for (j in 0 until iArr.length()) {
                val io = iArr.getJSONObject(j)
                images.add(
                    ImageCard(
                        id = io.optString("id"),
                        x = io.optDouble("x", 120.0).toFloat(),
                        y = io.optDouble("y", 160.0).toFloat(),
                        width = io.optDouble("width", 420.0).toFloat(),
                        height = io.optDouble("height", 300.0).toFloat(),
                        imageBase64 = io.optString("imageBase64")
                    )
                )
            }
            val geogebras = mutableListOf<GeoGebraCard>()
            val ggbArray = po.optJSONArray("geogebras") ?: JSONArray()
            for (j in 0 until ggbArray.length()) {
                val g = ggbArray.getJSONObject(j)
                geogebras.add(GeoGebraCard(
                    id = g.optString("id").ifBlank { UUID.randomUUID().toString() },
                    x = g.optDouble("x", 120.0).toFloat(), y = g.optDouble("y", 160.0).toFloat(),
                    width = g.optDouble("width", 440.0).toFloat(), height = g.optDouble("height", 300.0).toFloat(),
                    title = g.optString("title"), ggbFileName = g.optString("ggbFileName"),
                    appMode = g.optString("appMode", "graphing"), previewBase64 = g.optString("previewBase64")
                ))
            }
            val style = runCatching { PaperStyle.valueOf(po.optString("paperStyle", "GRID")) }.getOrDefault(PaperStyle.GRID)
            val pdfName = po.optString("pdfFileName", "").takeIf { it.isNotBlank() && it != "null" }
            pages.add(
                NotePage(
                    id = po.optString("id"),
                    paperStyle = style,
                    artwork = po.optString("artwork").takeIf { it.isNotBlank() },
                    bookmarked = po.optBoolean("bookmarked", false),
                    pdfFileName = pdfName,
                    pdfPageIndex = po.optInt("pdfPageIndex", -1),
                    strokes = strokes,
                    formulas = formulas,
                    texts = texts,
                    graphs = graphs,
                    videos = videos,
                    images = images,
                    tapes = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<MutableList<TapeMask>>(po.optJSONArray("tapes")?.toString() ?: "[]"),
                    geogebras = geogebras
                )
            )
        }
        if (pages.isEmpty()) pages.add(NotePage())
        val d = obj.optJSONObject("design") ?: JSONObject()
        val imports = d.optJSONArray("imports") ?: JSONArray()
        val cover = d.optString("cover", BookCover.INDIGO.name)
        return NotebookDoc(
            design = NotebookDesign(
                pullToAdd = d.optBoolean("pullToAdd", true),
                useTemplate = d.optBoolean("useTemplate"),
                style = PaperStyle.entries.find { it.name == d.optString("style") } ?: pages.first().paperStyle,
                template = d.optString("template").takeIf { it.isNotBlank() },
                cover = cover,
                coverPage = d.optBoolean("coverPage") && pages.size > 1 && pages.first().artwork == cover,
                imports = List(imports.length()) { imports.optString(it) }.filter { it.isNotBlank() }.distinct()
            ),
            id = obj.optString("id"),
            title = obj.optString("title", "数学讲义笔记"),
            subject = obj.optString("subject", "数学"),
            mode = runCatching { CanvasMode.valueOf(obj.optString("mode", "A4_PAGED")) }.getOrDefault(CanvasMode.A4_PAGED),
            paperTheme = runCatching { PaperTheme.valueOf(obj.optString("paperTheme", "WARM_IVORY")) }.getOrDefault(PaperTheme.WARM_IVORY),
            activePageIndex = obj.optInt("activePageIndex", 0).coerceIn(0, pages.lastIndex),
            pages = pages,
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
        )
    }
}
