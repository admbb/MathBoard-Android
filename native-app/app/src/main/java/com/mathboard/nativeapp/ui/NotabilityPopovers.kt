package com.mathboard.nativeapp.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.PaperStyle
import com.mathboard.nativeapp.model.PaperTheme
import com.mathboard.nativeapp.model.ToolType

/**
 * Floating Apple HIG Spatial Popover Host (20dp rounded cards, tap-outside scrim, spring open).
 */
class SpatialPopoverHost(context: Context) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private var cardView: View? = null

    init {
        visibility = View.GONE
        setBackgroundColor(Color.argb(38, 15, 23, 42))
        setOnClickListener { dismiss() }
    }

    fun showCard(content: View, gravity: Int, dark: Boolean, maxWidthDp: Int = 320, marginTopPx: Int = 0, marginBottomPx: Int = 0) {
        removeAllViews()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = NotabilityTokens.pillBg(
                fill = NotabilityTokens.surface(dark),
                stroke = NotabilityTokens.border(dark),
                radiusPx = 22f * density,
                strokePx = (1f * density).toInt().coerceAtLeast(1)
            )
            elevation = 14f * density
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            layoutParams = LayoutParams(
                dp(maxWidthDp),
                LayoutParams.WRAP_CONTENT,
                gravity
            ).apply {
                topMargin = marginTopPx + dp(14)
                bottomMargin = marginBottomPx + dp(14)
                marginStart = dp(16)
                marginEnd = dp(16)
            }
            addView(content)
        }
        cardView = card
        addView(card)
        visibility = View.VISIBLE
        bringToFront()
        card.alpha = 0f
        card.scaleX = 0.94f
        card.scaleY = 0.94f
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start()
    }

    fun dismiss() {
        visibility = View.GONE
        removeAllViews()
        cardView = null
    }

    val isShowing: Boolean get() = visibility == View.VISIBLE

    private fun dp(v: Int): Int = (v * density).toInt()
}

/**
 * Live Bezier S-curve stroke preview (mirrors BrushPaperPopover.tsx SVG preview).
 */
class StrokePreviewView(context: Context) : View(context) {
    var strokeColor: Int = Color.parseColor("#1C1C1E")
        set(value) { field = value; invalidate() }
    var strokeWidthPx: Float = 3.2f
        set(value) { field = value; invalidate() }
    var darkTheme: Boolean = false
        set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (48f * density).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        background = NotabilityTokens.pillBg(
            fill = NotabilityTokens.grouped(darkTheme),
            stroke = NotabilityTokens.border(darkTheme),
            radiusPx = 12f * density,
            strokePx = (1f * density).toInt().coerceAtLeast(1)
        )
        paint.color = strokeColor
        paint.strokeWidth = strokeWidthPx * density * 0.72f
        val pad = 16f * density
        val w = width - pad * 2f
        val h = height.toFloat()
        path.reset()
        path.moveTo(pad, h * 0.72f)
        path.cubicTo(pad + w * 0.22f, h * 0.12f, pad + w * 0.36f, h * 0.90f, pad + w * 0.56f, h * 0.45f)
        path.cubicTo(pad + w * 0.75f, h * 0.10f, pad + w * 0.86f, h * 0.65f, pad + w, h * 0.42f)
        canvas.drawPath(path, paint)
    }
}

/**
 * Notability-style Brush & Paper Floating Popover Content Builder.
 */
object NotabilityPopovers {

    fun buildBrushPaperCard(
        context: Context,
        dark: Boolean,
        activeColor: Int,
        activeWidth: Float,
        autoStraighten: Boolean,
        stylusOnly: Boolean,
        paperStyle: PaperStyle,
        paperTheme: PaperTheme,
        onSelectColor: (Int) -> Unit,
        onChangeWidth: (Float) -> Unit,
        onToggleStraighten: (Boolean) -> Unit,
        onToggleStylusOnly: (Boolean) -> Unit,
        onSelectPaperStyle: (PaperStyle) -> Unit,
        onSelectPaperTheme: (PaperTheme) -> Unit
    ): View {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        fun sectionHeader(title: String) = TextView(context).apply {
            text = title
            setTextColor(NotabilityTokens.label2(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(8), 0, dp(6))
        }

        // 1. Curated Notability Ink Swatches (2 rows x 5)
        root.addView(sectionHeader("笔色"))
        val preview = StrokePreviewView(context).apply {
            strokeColor = activeColor
            strokeWidthPx = activeWidth
            darkTheme = dark
        }
        val swatchViews = mutableListOf<InkSlotView>()
        for (rowIdx in 0..1) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, dp(3))
            }
            for (colIdx in 0..4) {
                val c = NotabilityTokens.curatedSwatches[rowIdx * 5 + colIdx]
                val dot = InkSlotView(context, c).apply {
                    isSlotActive = (c == activeColor)
                    darkTheme = dark
                    layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                        marginStart = dp(6); marginEnd = dp(6)
                    }
                    setOnClickListener {
                        swatchViews.forEach { it.isSlotActive = (it.inkColor == c) }
                        preview.strokeColor = c
                        onSelectColor(c)
                    }
                }
                swatchViews.add(dot)
                row.addView(dot)
            }
            root.addView(row)
        }

        // 2. Live Stroke Preview + Width Slider + 4 Presets
        root.addView(sectionHeader("笔触粗细"))
        root.addView(preview)
        val widthValText = TextView(context).apply {
            text = "${"%.1f".format(activeWidth)} px"
            setTextColor(NotabilityTokens.label(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.END
            setPadding(0, dp(4), 0, dp(2))
        }
        root.addView(widthValText)

        val seek = SleekSliderView(context).apply {
            minVal = 1f
            maxVal = 16f
            value = activeWidth.coerceIn(1f, 16f)
            darkTheme = dark
            onValueChanged = { w ->
                widthValText.text = "${"%.1f".format(w)} px"
                preview.strokeWidthPx = w
                onChangeWidth(w)
            }
        }
        root.addView(seek)

        val presetRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        }
        for (pw in listOf(1.5f, 2.5f, 4.0f, 6.0f)) {
            presetRow.addView(TextView(context).apply {
                text = "${pw}"
                setTextColor(NotabilityTokens.label(dark))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(6), dp(14), dp(6))
                background = NotabilityTokens.pillBg(
                    NotabilityTokens.grouped(dark),
                    NotabilityTokens.border(dark),
                    10f * d,
                    (1f * d).toInt().coerceAtLeast(1)
                )
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(3); marginEnd = dp(3)
                }
                setOnClickListener {
                    seek.value = pw
                    preview.strokeWidthPx = pw
                    widthValText.text = "${"%.1f".format(pw)} px"
                    onChangeWidth(pw)
                }
            })
        }
        root.addView(presetRow)

        // 3. Writing Assist Switches (Modern iOS 18 Capsule Toggle)
        root.addView(sectionHeader("书写辅助"))
        root.addView(NotabilityModals.createSwitchRow(context, dark, "Rust 自动拉直直线", autoStraighten, onToggleStraighten))
        root.addView(NotabilityModals.createSwitchRow(context, dark, "S Pen 专用防误触", stylusOnly, onToggleStylusOnly))

        // 4. Paper Style Selector
        root.addView(sectionHeader("纸张模板"))
        val paperRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (ps in PaperStyle.values()) {
            val active = ps == paperStyle
            paperRow.addView(TextView(context).apply {
                text = ps.label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (active) NotabilityTokens.accent(dark) else NotabilityTokens.label(dark))
                setPadding(dp(6), dp(8), dp(6), dp(8))
                background = NotabilityTokens.pillBg(
                    if (active) NotabilityTokens.accentTint(dark) else NotabilityTokens.grouped(dark),
                    if (active) NotabilityTokens.accent(dark) else NotabilityTokens.border(dark),
                    10f * d,
                    (1f * d).toInt().coerceAtLeast(1)
                )
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(2); marginEnd = dp(2)
                }
                setOnClickListener { onSelectPaperStyle(ps) }
            })
        }
        root.addView(paperRow)

        // 5. IPS Eye-Care Theme Swatches
        root.addView(sectionHeader("IPS 护眼纸色（自动同步明暗界面）"))
        val themeRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (pt in PaperTheme.values()) {
            val active = pt == paperTheme
            themeRow.addView(TextView(context).apply {
                text = pt.label.substringBefore("（")
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (pt.isDark) Color.WHITE else Color.parseColor("#1C1C1E"))
                setPadding(dp(4), dp(9), dp(4), dp(9))
                background = NotabilityTokens.pillBg(
                    pt.pageColor,
                    if (active) NotabilityTokens.accent(dark) else NotabilityTokens.border(dark),
                    10f * d,
                    if (active) (2f * d).toInt() else (1f * d).toInt().coerceAtLeast(1)
                )
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(3); marginEnd = dp(3)
                }
                setOnClickListener { onSelectPaperTheme(pt) }
            })
        }
        root.addView(themeRow)

        scroll.addView(root)
        return scroll
    }

    fun buildShapesCard(
        context: Context,
        dark: Boolean,
        activeTool: ToolType,
        onSelectTool: (ToolType) -> Unit
    ): View {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(TextView(context).apply {
            text = "几何图形与坐标系"
            setTextColor(NotabilityTokens.label2(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        })
        val shapes = listOf(
            ToolType.LINE to IconGlyph.LINE,
            ToolType.ARROW to IconGlyph.ARROW,
            ToolType.RECT to IconGlyph.RECT,
            ToolType.OVAL to IconGlyph.OVAL,
            ToolType.TRIANGLE to IconGlyph.TRIANGLE,
            ToolType.AXES to IconGlyph.AXES
        )
        for (rowIdx in 0..1) {
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (colIdx in 0..2) {
                val (tool, glyph) = shapes[rowIdx * 3 + colIdx]
                val active = tool == activeTool
                val cell = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(10), dp(8), dp(10))
                    background = NotabilityTokens.pillBg(
                        if (active) NotabilityTokens.accentTint(dark) else NotabilityTokens.grouped(dark),
                        if (active) NotabilityTokens.accent(dark) else NotabilityTokens.border(dark),
                        12f * d,
                        (1f * d).toInt().coerceAtLeast(1)
                    )
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = dp(4); marginEnd = dp(4); topMargin = dp(4); bottomMargin = dp(4)
                    }
                    addView(VectorIconButton(context, glyph, iconSizeDp = 20f, buttonSizeDp = 28f).apply {
                        isClickable = false
                        darkTheme = dark
                        isSelectedState = active
                    })
                    addView(TextView(context).apply {
                        text = tool.label
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setTextColor(if (active) NotabilityTokens.accent(dark) else NotabilityTokens.label(dark))
                        setPadding(0, dp(4), 0, 0)
                    })
                    setOnClickListener { onSelectTool(tool) }
                }
                row.addView(cell)
            }
            root.addView(row)
        }
        return root
    }

    fun buildMenuCard(
        context: Context,
        dark: Boolean,
        title: String,
        items: List<Pair<String, () -> Unit>>
    ): View {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(TextView(context).apply {
            text = title
            setTextColor(NotabilityTokens.label2(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(6), 0, dp(6), dp(6))
        })
        for ((label, action) in items) {
            root.addView(TextView(context).apply {
                text = label
                setTextColor(NotabilityTokens.label(dark))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(dp(10), dp(11), dp(10), dp(11))
                background = NotabilityTokens.pillBg(Color.TRANSPARENT, Color.TRANSPARENT, 10f * d, 0)
                setOnClickListener { action() }
            })
        }
        return root
    }
}

/**
 * Notability-style Left Page Thumbnail Navigator Drawer.
 */
class PageThumbnailDrawer(
    private val context: Context,
    private val onSelectPage: (Int) -> Unit,
    private val onToggleBookmark: (Int) -> Unit,
    private val onAddPage: () -> Unit,
    private val onDeletePage: (Int) -> Unit
) {
    private val density = context.resources.displayMetrics.density
    private var drawerView: LinearLayout? = null
    private var listContainer: LinearLayout? = null
    private var headerTitle: TextView? = null

    val isVisible: Boolean get() = drawerView?.visibility == View.VISIBLE

    fun attachTo(root: FrameLayout) {
        if (drawerView != null) return
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = 12f * density
            layoutParams = FrameLayout.LayoutParams(
                dp(236),
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.START
            )
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(10), dp(10))
        }
        val title = TextView(context).apply {
            text = "页面导览"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerTitle = title
        val closeBtn = TextView(context).apply {
            text = "✕"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { hide() }
        }
        header.addView(title)
        header.addView(closeBtn)
        panel.addView(header)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(12))
        }
        scroll.addView(list)
        panel.addView(scroll)

        val addBtn = TextView(context).apply {
            text = "＋ 新增一页"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = NotabilityTokens.pillBg(Color.parseColor("#0071EC"), Color.TRANSPARENT, 14f * density, 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(12), dp(8), dp(12), dp(12))
            }
            setOnClickListener { onAddPage() }
        }
        panel.addView(addBtn)

        drawerView = panel
        listContainer = list
        root.addView(panel)
    }

    fun applyInsets(topInset: Int, bottomInset: Int) {
        drawerView?.setPadding(0, topInset, 0, bottomInset)
    }

    fun show(doc: NotebookDoc) {
        refresh(doc)
        drawerView?.visibility = View.VISIBLE
        drawerView?.bringToFront()
    }

    fun hide() {
        drawerView?.visibility = View.GONE
    }

    fun toggle(doc: NotebookDoc) {
        if (isVisible) hide() else show(doc)
    }

    fun refresh(doc: NotebookDoc) {
        val dark = doc.paperTheme.isDark
        drawerView?.background = NotabilityTokens.pillBg(
            fill = NotabilityTokens.surface(dark),
            stroke = NotabilityTokens.border(dark),
            radiusPx = 0f,
            strokePx = (1f * density).toInt().coerceAtLeast(1)
        )
        headerTitle?.setTextColor(NotabilityTokens.label(dark))
        headerTitle?.text = "页面导览（${doc.pages.size} 页）"

        val list = listContainer ?: return
        list.removeAllViews()
        doc.pages.forEachIndexed { idx, page ->
            val isCurrent = idx == doc.activePageIndex
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = NotabilityTokens.pillBg(
                    fill = if (isCurrent) NotabilityTokens.accentTint(dark) else NotabilityTokens.grouped(dark),
                    stroke = if (isCurrent) NotabilityTokens.accent(dark) else NotabilityTokens.border(dark),
                    radiusPx = 14f * density,
                    strokePx = if (isCurrent) (2f * density).toInt() else (1f * density).toInt().coerceAtLeast(1)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                setOnClickListener { onSelectPage(idx) }
            }

            // Live miniature page preview bitmap
            val thumbW = 180
            val thumbH = 254
            val bmp = Bitmap.createBitmap(thumbW, thumbH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.scale(thumbW / MathBoardCanvasView.A4_WIDTH, thumbH / MathBoardCanvasView.A4_HEIGHT)
            MathBoardCanvasView.renderPageToCanvas(c, page, doc.paperTheme, null, drawA4Bounds = true)

            val img = ImageView(context).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(160)
                )
            }
            card.addView(img)

            val footer = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(6), dp(4), 0)
            }
            footer.addView(TextView(context).apply {
                text = "第 ${idx + 1} 页"
                setTextColor(if (isCurrent) NotabilityTokens.accent(dark) else NotabilityTokens.label(dark))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, if (isCurrent) Typeface.BOLD else Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            footer.addView(TextView(context).apply {
                text = if (page.bookmarked) "★" else "☆"
                setTextColor(if (page.bookmarked) Color.parseColor("#D97706") else NotabilityTokens.label2(dark))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setPadding(dp(6), dp(2), dp(6), dp(2))
                setOnClickListener { onToggleBookmark(idx) }
            })
            if (doc.pages.size > 1) {
                footer.addView(TextView(context).apply {
                    text = "删"
                    setTextColor(NotabilityTokens.danger(dark))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setPadding(dp(6), dp(2), dp(4), dp(2))
                    setOnClickListener { onDeletePage(idx) }
                })
            }
            card.addView(footer)
            list.addView(card)
        }
    }

    private fun dp(v: Int): Int = (v * density).toInt()
}
