package com.mathboard.nativeapp.ui

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt
/**
 * Custom Canvas-drawn Sleek Apple/Notability Slider (Zero legacy Android SeekBar).
 */
class SleekSliderView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    var minVal: Float = 0f
    var maxVal: Float = 100f
    var value: Float = 50f
        set(v) {
            field = v.coerceIn(minVal, maxVal)
            invalidate()
        }
    var darkTheme: Boolean = false
        set(value) { field = value; invalidate() }
    var onValueChanged: ((Float) -> Unit)? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(4f * density, 0f, 1.5f * density, Color.argb(56, 0, 0, 0))
    }
    private val thumbBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.8f * density
        color = Color.argb(30, 0, 0, 0)
    }
    private val trackRect = RectF()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (36f * density).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val pad = 14f * density
        val trackH = 5.5f * density
        val cy = height / 2f
        val left = pad
        val right = width - pad
        val span = (right - left).coerceAtLeast(1f)
        val ratio = ((value - minVal) / (maxVal - minVal).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        val thumbX = left + span * ratio

        trackPaint.color = if (darkTheme) Color.parseColor("#3A3A3C") else Color.parseColor("#E5E5EA")
        trackRect.set(left, cy - trackH / 2f, right, cy + trackH / 2f)
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, trackPaint)

        activePaint.color = NotabilityTokens.accent(darkTheme)
        trackRect.set(left, cy - trackH / 2f, thumbX, cy + trackH / 2f)
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, activePaint)

        val thumbR = 11f * density
        canvas.drawCircle(thumbX, cy, thumbR, thumbPaint)
        canvas.drawCircle(thumbX, cy, thumbR, thumbBorderPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val pad = 14f * density
                val span = (width - pad * 2f).coerceAtLeast(1f)
                val ratio = ((event.x - pad) / span).coerceIn(0f, 1f)
                value = minVal + (maxVal - minVal) * ratio
                onValueChanged?.invoke(value)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

/**
 * Modern iOS 18 Segmented Control Pill (replaces legacy Android RadioGroup/RadioButton).
 */
class IosSegmentedControl(
    context: Context,
    private val options: List<String>,
    private val dark: Boolean,
    initialIndex: Int = 0,
    private val onSelect: (Int) -> Unit
) : LinearLayout(context) {
    private val d = context.resources.displayMetrics.density
    private var selectedIndex = initialIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
    private val tabs = mutableListOf<TextView>()

    init {
        orientation = HORIZONTAL
        setPadding(dp(3), dp(3), dp(3), dp(3))
        background = NotabilityTokens.pillBg(
            fill = NotabilityTokens.grouped(dark),
            stroke = NotabilityTokens.border(dark),
            radiusPx = 12f * d,
            strokePx = (1f * d).toInt().coerceAtLeast(1)
        )
        options.forEachIndexed { idx, label ->
            val tv = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    if (selectedIndex != idx) {
                        selectedIndex = idx
                        refreshStyles()
                        onSelect(idx)
                    }
                }
            }
            tabs.add(tv)
            addView(tv)
        }
        refreshStyles()
    }

    fun getSelectedIndex(): Int = selectedIndex

    private fun refreshStyles() {
        tabs.forEachIndexed { idx, tv ->
            val active = idx == selectedIndex
            tv.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
            tv.setTextColor(if (active) NotabilityTokens.label(dark) else NotabilityTokens.label2(dark))
            tv.background = if (active) {
                NotabilityTokens.pillBg(
                    fill = if (dark) Color.parseColor("#3A3A3C") else Color.WHITE,
                    stroke = NotabilityTokens.border(dark),
                    radiusPx = 9f * d,
                    strokePx = (0.8f * d).toInt().coerceAtLeast(1)
                )
            } else null
            tv.elevation = if (active) 2f * d else 0f
        }
    }

    private fun dp(v: Int): Int = (v * d).toInt()
}

/**
 * Modern iOS 18 / Notability Floating Modal Sheet & Form Control Factory.
 * Completely eliminates stock Android AlertDialog, Holo EditText underlines, and legacy widgets.
 */
object NotabilityModals {

    data class SelectionItem(
        val title: String,
        val subtitle: String? = null,
        val badge: String? = null,
        val selected: Boolean = false
    )

    fun showModal(
        context: Context,
        dark: Boolean,
        title: String,
        subtitle: String? = null,
        widthDp: Int = 520,
        bodyBuilder: (dialog: Dialog, body: LinearLayout) -> Unit,
        actionsBuilder: ((dialog: Dialog, actionBar: LinearLayout) -> Unit)? = null
    ): Dialog {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(if (dark) 0.56f else 0.34f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        val screenW = context.resources.displayMetrics.widthPixels
        val cardW = minOf(dp(widthDp), (screenW * 0.90f).toInt())

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = NotabilityTokens.pillBg(
                fill = NotabilityTokens.surface(dark),
                stroke = NotabilityTokens.border(dark),
                radiusPx = 24f * d,
                strokePx = (1f * d).toInt().coerceAtLeast(1)
            )
            elevation = 20f * d
            setPadding(dp(22), dp(18), dp(22), dp(18))
            layoutParams = FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        // Header row: Title + Subtitle + Circular Close Button
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(context).apply {
            text = title
            setTextColor(NotabilityTokens.label(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f)
            setTypeface(null, Typeface.BOLD)
        })
        if (!subtitle.isNullOrBlank()) {
            titleCol.addView(TextView(context).apply {
                text = subtitle
                setTextColor(NotabilityTokens.label2(dark))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(2), 0, 0)
            })
        }
        header.addView(titleCol)
        header.addView(TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(NotabilityTokens.label2(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(null, Typeface.BOLD)
            background = NotabilityTokens.pillBg(
                fill = NotabilityTokens.grouped(dark),
                stroke = Color.TRANSPARENT,
                radiusPx = 16f * d,
                strokePx = 0
            )
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginStart = dp(10) }
            setOnClickListener { dialog.dismiss() }
        })
        card.addView(header)

        // Hairline divider
        card.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1))
            setBackgroundColor(NotabilityTokens.border(dark))
        })

        // Scrollable Body
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(12)
                bottomMargin = dp(10)
            }
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        bodyBuilder(dialog, body)
        scroll.addView(body)
        card.addView(scroll)

        // Bottom Pill Action Bar
        if (actionsBuilder != null) {
            val actionBar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, 0)
            }
            actionsBuilder(dialog, actionBar)
            card.addView(actionBar)
        }

        val rootWrap = FrameLayout(context).apply {
            addView(card)
        }
        dialog.setContentView(rootWrap)
        dialog.window?.setLayout(cardW, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
        return dialog
    }

    fun createPrimaryButton(context: Context, label: String, onClick: () -> Unit): TextView {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = NotabilityTokens.pillBg(Color.parseColor("#0071EC"), Color.TRANSPARENT, 14f * d, 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            }
            setOnClickListener { onClick() }
        }
    }

    fun createSecondaryButton(context: Context, dark: Boolean, label: String, onClick: () -> Unit): TextView {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(NotabilityTokens.label(dark))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = NotabilityTokens.pillBg(
                fill = NotabilityTokens.grouped(dark),
                stroke = NotabilityTokens.border(dark),
                radiusPx = 14f * d,
                strokePx = (1f * d).toInt().coerceAtLeast(1)
            )
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            }
            setOnClickListener { onClick() }
        }
    }

}
