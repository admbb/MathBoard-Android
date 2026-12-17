package com.mathboard.nativeapp.model

import android.graphics.Color
import java.util.UUID

enum class ToolType(val label: String) {
    PEN("钢笔"),
    PENCIL("铅笔"),
    HIGHLIGHTER("荧光笔"),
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

enum class CanvasMode(val label: String) {
    A4_PAGED("A4 笔记"),
    INFINITE("无限画布")
}

enum class DockEdge(val label: String) {
    BOTTOM("底部"),
    TOP("顶部"),
    LEFT("左侧"),
    RIGHT("右侧")
}

enum class PaperStyle(val label: String) {
    BLANK("空白"),
    LINED("横线"),
    GRID("方格"),
    DOT("点阵"),
    CORNELL("康奈尔")
}

enum class PaperTheme(
    val label: String,
    val deskColor: Int,
    val pageColor: Int,
    val ruleColor: Int,
    val isDark: Boolean
) {
    WARM_IVORY(
        "柔和米白（护眼）",
        Color.parseColor("#E6E3DC"),
        Color.parseColor("#FAF8F2"),
        Color.parseColor("#D8D3C8"),
        false
    ),
    PURE_WHITE(
        "纯白纸张",
        Color.parseColor("#E5E7EB"),
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#D1D5DB"),
        false
    ),
    EYE_GREEN(
        "护眼浅绿",
        Color.parseColor("#DCE6DD"),
        Color.parseColor("#EFF6EE"),
        Color.parseColor("#C2D6C4"),
        false
    ),
    DARK_SLATE(
        "暗夜深灰",
        Color.parseColor("#111318"),
        Color.parseColor("#1C2028"),
        Color.parseColor("#2E3442"),
        true
    )
}

data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.5f,
    val tilt: Float = 0f
)

data class InkStroke(
    val id: String = UUID.randomUUID().toString(),
    val tool: ToolType,
    val color: Int,
    val width: Float,
    val alpha: Int = 255,
    val points: MutableList<StrokePoint> = mutableListOf()
)

data class FormulaCard(
    val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var latex: String,
    var fontSize: Float = 34f
)

data class TextCard(
    val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var text: String,
    var color: Int = Color.parseColor("#0F172A"),
    var fontSize: Float = 30f
)

data class GraphCard(
    val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var width: Float = 520f,
    var height: Float = 360f,
    var expressions: List<String>,
    var xMin: Double = -6.0,
    var xMax: Double = 6.0,
    var yMin: Double = -4.0,
    var yMax: Double = 4.0,
    var title: String = "函数图像"
)

data class VideoCard(
    val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var width: Float = 440f,
    var height: Float = 270f,
    var title: String,
    var author: String = "",
    var sourceUrl: String,
    var timestampNote: String = "00:00",
    var coverBase64: String = ""
)

data class ImageCard(
    val id: String = UUID.randomUUID().toString(),
    var x: Float,
    var y: Float,
    var width: Float = 420f,
    var height: Float = 300f,
    var imageBase64: String
)

data class NotePage(
    val id: String = UUID.randomUUID().toString(),
    var paperStyle: PaperStyle = PaperStyle.GRID,
    var bookmarked: Boolean = false,
    var pdfFileName: String? = null,
    var pdfPageIndex: Int = -1,
    val strokes: MutableList<InkStroke> = mutableListOf(),
    val formulas: MutableList<FormulaCard> = mutableListOf(),
    val texts: MutableList<TextCard> = mutableListOf(),
    val graphs: MutableList<GraphCard> = mutableListOf(),
    val videos: MutableList<VideoCard> = mutableListOf(),
    val images: MutableList<ImageCard> = mutableListOf()
)

data class NotebookDoc(
    val id: String = UUID.randomUUID().toString(),
    var title: String = "数学讲义笔记",
    var subject: String = "数学",
    var mode: CanvasMode = CanvasMode.A4_PAGED,
    var paperTheme: PaperTheme = PaperTheme.WARM_IVORY,
    var activePageIndex: Int = 0,
    val pages: MutableList<NotePage> = mutableListOf(NotePage()),
    var updatedAt: Long = System.currentTimeMillis()
) {
    fun currentPage(): NotePage {
        if (pages.isEmpty()) pages.add(NotePage())
        val safeIdx = activePageIndex.coerceIn(0, pages.lastIndex)
        activePageIndex = safeIdx
        return pages[safeIdx]
    }
}
