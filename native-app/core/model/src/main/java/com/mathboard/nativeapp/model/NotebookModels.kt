package com.mathboard.nativeapp.model

import android.graphics.Color
import java.util.UUID

@kotlinx.serialization.Serializable
enum class ToolType(val label: String) {
    PEN("钢笔"),
    PENCIL("铅笔"),
    HIGHLIGHTER("荧光笔"),
    LASER("激光笔"),
    LINE("直线"),
    ARROW("箭头"),
    RECT("矩形"),
    OVAL("椭圆"),
    TRIANGLE("三角形"),
    AXES("坐标系"),
    ERASER("橡皮"),
    LASSO("套索"),
    TEXT("文本"),
    POINTER("选择"),
    HAND("抓手")
}

val ToolType.isHandwriting: Boolean
    get() = this == ToolType.PEN || this == ToolType.PENCIL || this == ToolType.HIGHLIGHTER
val ToolType.canFill: Boolean
    get() = this == ToolType.RECT || this == ToolType.OVAL || this == ToolType.TRIANGLE
val ToolType.isGeometry: Boolean
    get() = canFill || this == ToolType.ARROW || this == ToolType.LINE || this == ToolType.AXES

@kotlinx.serialization.Serializable
enum class PenNibStyle(val label: String, val desc: String) {
    FOUNTAIN("钢笔尖", "自然压感笔锋，板书顺滑"),
    BALLPOINT("圆珠笔", "均匀流畅，线条稳定"),
    CALLIGRAPHY("平头书法", "随运笔角度呈现粗细变化")
}

@kotlinx.serialization.Serializable
enum class PencilGrade(val label: String, val alpha: Int, val widthScale: Float) {
    H2("2H", 130, 0.82f),
    HB("HB", 185, 1.0f),
    B2("2B", 225, 1.22f),
    B4("4B", 248, 1.48f)
}

@kotlinx.serialization.Serializable
enum class LassoMode(val label: String) { FREE("自由套索"), RECTANGLE("长方形套索") }

@kotlinx.serialization.Serializable
enum class EraserMode(val label: String, val desc: String) {
    STROKE("整笔擦除", "触碰即整条笔迹清除"),
    PRECISION("像素局部", "按橡皮大小精细拆分擦除")
}

@kotlinx.serialization.Serializable
enum class LaserMode(val label: String) {
    TRAIL("渐隐拖尾"),
    DOT("高亮光点")
}

@kotlinx.serialization.Serializable
enum class CanvasMode(val label: String) {
    A4_PAGED("A4 笔记"),
    INFINITE("无限画布")
}

@kotlinx.serialization.Serializable
enum class DockEdge(val label: String) {
    BOTTOM("底部"),
    TOP("顶部"),
    LEFT("左侧"),
    RIGHT("右侧")
}

@kotlinx.serialization.Serializable
enum class PaperStyle(val label: String) {
    BLANK("空白"),
    LINED("横线"),
    GRID("方格"),
    DOT("点阵"),
    CORNELL("康奈尔")
}

@kotlinx.serialization.Serializable
enum class PaperTheme(
    val label: String,
    val deskColor: Int,
    val pageColor: Int,
    val ruleColor: Int,
    val isDark: Boolean
) {
    WARM_IVORY(
        "柔和米白（护眼）",
        0xFFE6E3DC.toInt(),
        0xFFFAF8F2.toInt(),
        0xFFD8D3C8.toInt(),
        false
    ),
    PURE_WHITE(
        "纯白纸张",
        0xFFE5E7EB.toInt(),
        0xFFFFFFFF.toInt(),
        0xFFD1D5DB.toInt(),
        false
    ),
    EYE_GREEN(
        "护眼浅绿",
        0xFFDCE6DD.toInt(),
        0xFFEFF6EE.toInt(),
        0xFFC2D6C4.toInt(),
        false
    ),
    DARK_SLATE(
        "暗夜深灰",
        0xFF111318.toInt(),
        0xFF1C2028.toInt(),
        0xFF2E3442.toInt(),
        true
    )
}

@kotlinx.serialization.Serializable
data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.5f,
    val tilt: Float = 0f
) {
    // Timing is carried by the Ink input batch, not part of coordinate equality.
    @kotlinx.serialization.Transient var eventTimeMs: Long = -1L
}

@kotlinx.serialization.Serializable
data class InkStroke(
    override val id: String = UUID.randomUUID().toString(),
    val tool: ToolType,
    val color: Int,
    val width: Float,
    val alpha: Int = 255,
    val points: MutableList<StrokePoint> = mutableListOf(),
    val nibStyle: PenNibStyle = PenNibStyle.FOUNTAIN,
    val dashed: Boolean = false,
    val filled: Boolean = false,
    val doubleArrow: Boolean = false,
    override var version: Long = 0,
    override var versionNonce: Int = 0,
    override var isDeleted: Boolean = false,
    val inkFormatVersion: Int = 1,
    val inkInputsB64: String = "",
    val inkRecoveryB64: String = "",
    val inkMeshB64: String = "",
    val meshX: Float = 0f,
    val meshY: Float = 0f,
    val meshWidth: Float = 0f
) : BoardElement {
    val hasCustomMesh: Boolean get() = inkMeshB64.isNotEmpty()
}

@kotlinx.serialization.Serializable
data class FormulaCard(
    override val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var latex: String,
    var fontSize: Float = 34f,
    var bgColor: Int = Color.TRANSPARENT,
    override var version: Long = 0,
    override var versionNonce: Int = 0,
    override var isDeleted: Boolean = false
) : BoardElement

@kotlinx.serialization.Serializable
data class TextCard(
    override val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var text: String,
    var color: Int = 0xFF0F172A.toInt(),
    var fontSize: Float = 30f,
    override var version: Long = 0,
    override var versionNonce: Int = 0,
    override var isDeleted: Boolean = false,
    var width: Float = 0f,
    var richMarkdown: Boolean = false,
    var bgColor: Int = 0
) : BoardElement

@kotlinx.serialization.Serializable
data class GraphCard(
    override val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var width: Float = 520f,
    var height: Float = 360f,
    var expressions: List<String>,
    var xMin: Double = -6.0,
    var xMax: Double = 6.0,
    var yMin: Double = -4.0,
    var yMax: Double = 4.0,
    var title: String = "函数图像",
    val markers: List<Pair<Double, Double>> = emptyList(),
    val colors: List<Int> = emptyList(),
    val hidden: Set<Int> = emptySet(),
    val degrees: Boolean = false,
    val inputs: List<String> = emptyList(),
    override var version: Long = 0,
    override var versionNonce: Int = 0,
    override var isDeleted: Boolean = false
) : BoardElement

@kotlinx.serialization.Serializable
data class VideoCard(
    override val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var width: Float = 440f,
    var height: Float = 270f,
    var title: String,
    var author: String = "",
    var sourceUrl: String,
    var timestampNote: String = "00:00",
    @kotlinx.serialization.SerialName("blobKey") var coverBase64: String = "",
    override var version: Long = 0,
    override var versionNonce: Int = 0,
    override var isDeleted: Boolean = false
) : BoardElement

@kotlinx.serialization.Serializable
data class ImageCard(
    override val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var width: Float = 420f,
    var height: Float = 300f,
    @kotlinx.serialization.SerialName("blobKey") var imageBase64: String,
    override var version: Long = 0,
    override var versionNonce: Int = 0,
    override var isDeleted: Boolean = false
) : BoardElement

@kotlinx.serialization.Serializable
enum class BookCover(val label: String, val base: Int, val accent: Int) {
    INDIGO("靛蓝", 0xff203960.toInt(), 0xff96caff.toInt()),
    JADE("松绿", 0xff17534c.toInt(), 0xffb7e4c7.toInt()),
    CLAY("陶土", 0xff914938.toInt(), 0xffffd59b.toInt()),
    IRIS("鸢尾", 0xff514379.toInt(), 0xffd4c5ff.toInt())
}

@kotlinx.serialization.Serializable
data class NotebookDesign(
    val pullToAdd: Boolean = true,
    val useTemplate: Boolean = false,
    val style: PaperStyle = PaperStyle.GRID,
    val template: String? = null,
    val cover: String = BookCover.INDIGO.name,
    val coverPage: Boolean = false,
    val imports: List<String> = emptyList()
)

@kotlinx.serialization.Serializable
data class GeoGebraCard(
    override val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var width: Float = 440f,
    var height: Float = 300f,
    var title: String,
    var ggbFileName: String,
    var appMode: String = "graphing",
    @kotlinx.serialization.SerialName("blobKey") var previewBase64: String = "",
    override var version: Long = 0,
    override var versionNonce: Int = 0,
    override var isDeleted: Boolean = false
) : BoardElement

@kotlinx.serialization.Serializable
data class TapeMask(
    val id:String = UUID.randomUUID().toString(),
    val x:Float, val y:Float, val width:Float, val height:Float,
    val color:Int=0xff6366f1.toInt(), val striped:Boolean=true, val label:String="",
    val revealed:Boolean=false, val isDeleted:Boolean=false
)

@kotlinx.serialization.Serializable
data class NotePage(
    override val id: String = UUID.randomUUID().toString(),
    var paperStyle: PaperStyle = PaperStyle.GRID,
    var bookmarked: Boolean = false,
    var pdfFileName: String? = null,
    var pdfPageIndex: Int = -1,
    val strokes: MutableList<InkStroke> = mutableListOf(),
    val formulas: MutableList<FormulaCard> = mutableListOf(),
    val texts: MutableList<TextCard> = mutableListOf(),
    val graphs: MutableList<GraphCard> = mutableListOf(),
    val videos: MutableList<VideoCard> = mutableListOf(),
    val images: MutableList<ImageCard> = mutableListOf(),
    var artwork: String? = null,
    val geogebras: MutableList<GeoGebraCard> = mutableListOf(),
    val tapes: MutableList<TapeMask> = mutableListOf(),
    override var version: Long = 0,
    override var versionNonce: Int = 0,
    override var isDeleted: Boolean = false
) : BoardElement

@kotlinx.serialization.Serializable
data class NotebookDoc(
    val id: String = UUID.randomUUID().toString(),
    var title: String = "数学讲义笔记",
    var subject: String = "数学",
    var mode: CanvasMode = CanvasMode.A4_PAGED,
    var paperTheme: PaperTheme = PaperTheme.WARM_IVORY,
    var activePageIndex: Int = 0,
    val pages: MutableList<NotePage> = mutableListOf(NotePage()),
    var updatedAt: Long = System.currentTimeMillis(),
    var design: NotebookDesign = NotebookDesign()
) {
    fun insertPage() {
        val useDefault = mode == CanvasMode.A4_PAGED && design.useTemplate
        val fallback = if (design.coverPage && activePageIndex == 0)
            pages.getOrNull(1)?.paperStyle ?: PaperStyle.GRID else currentPage().paperStyle
        val page = NotePage(
            paperStyle = if (useDefault) design.style else fallback,
            artwork = if (useDefault) design.template else null
        )
        pages.add(++activePageIndex, page)
    }

    fun applyDesign(next: NotebookDesign) {
        if (next.coverPage && !design.coverPage) {
            pages.add(0, NotePage(paperStyle = PaperStyle.BLANK, artwork = next.cover))
            activePageIndex++
        } else if (design.coverPage && !next.coverPage) {
            // A written-on cover becomes an ordinary page. Never discard user content.
            val first = pages.first()
            if (!first.bookmarked && first.pdfFileName == null && first.strokes.isEmpty() &&
                first.images.isEmpty() && first.graphs.isEmpty() && first.texts.isEmpty() &&
                first.videos.isEmpty() && first.formulas.isEmpty() && first.geogebras.isEmpty() && pages.size > 1) {
                pages.removeAt(0)
                activePageIndex = (activePageIndex - 1).coerceAtLeast(0)
            }
        }
        if (next.coverPage) pages.first().artwork = next.cover
        design = next
    }

    fun currentPage(): NotePage {
        if (pages.isEmpty()) pages.add(NotePage())
        val safeIdx = activePageIndex.coerceIn(0, pages.lastIndex)
        activePageIndex = safeIdx
        return pages[safeIdx]
    }
}

interface BoardElement {
    val id: String
    var version: Long
    var versionNonce: Int
    var isDeleted: Boolean
}
