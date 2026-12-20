package com.mathboard.nativeapp.math

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import kotlin.math.max

/**
 * Publication-Grade Pure Native LaTeX Mathematical Typesetting Renderer on Android Canvas.
 * Powered by bundled TeX/KaTeX Computer Modern TTF fonts (assets/fonts/KaTeX_*.ttf):
 *  - KaTeX_Main-Regular / Bold: digits, operators, named functions (sin/cos/ln/lim), \text{}
 *  - KaTeX_Math-Italic: mathematical variables (x, y, a, b, \theta, \alpha)
 *  - KaTeX_AMS-Regular: blackboard bold (\mathbb{R, N, Z, Q, C}) & AMS symbols
 *  - KaTeX_Caligraphic-Regular: calligraphic symbols (\mathcal{L, F})
 *  - KaTeX_Size2-Regular: display-scale integral / summation / product operators
 */
object NativeMathRenderer {

    private var tfMain: Typeface? = null
    private var tfMainBold: Typeface? = null
    private var tfMathItalic: Typeface? = null
    private var tfAms: Typeface? = null
    private var tfCal: Typeface? = null
    private var tfSize2: Typeface? = null
    private var fontsLoaded: Boolean = false

    fun initFonts(context: Context) {
        if (fontsLoaded) return
        val am = context.assets
        tfMain = runCatching { Typeface.createFromAsset(am, "fonts/KaTeX_Main-Regular.ttf") }.getOrNull()
        tfMainBold = runCatching { Typeface.createFromAsset(am, "fonts/KaTeX_Main-Bold.ttf") }.getOrNull()
        tfMathItalic = runCatching { Typeface.createFromAsset(am, "fonts/KaTeX_Math-Italic.ttf") }.getOrNull()
        tfAms = runCatching { Typeface.createFromAsset(am, "fonts/KaTeX_AMS-Regular.ttf") }.getOrNull()
        tfCal = runCatching { Typeface.createFromAsset(am, "fonts/KaTeX_Caligraphic-Regular.ttf") }.getOrNull()
        tfSize2 = runCatching { Typeface.createFromAsset(am, "fonts/KaTeX_Size2-Regular.ttf") }.getOrNull()
        fontsLoaded = tfMain != null
    }

    val isPublicationFontReady: Boolean get() = fontsLoaded

    private enum class FontStyle {
        MAIN_UPRIGHT,
        MAIN_BOLD,
        MATH_ITALIC,
        AMS_BLACKBOARD,
        CALLIGRAPHIC,
        BIG_OPERATOR
    }

    private fun resolveTypeface(style: FontStyle): Typeface = when (style) {
        FontStyle.MAIN_UPRIGHT -> tfMain ?: Typeface.SERIF
        FontStyle.MAIN_BOLD -> tfMainBold ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
        FontStyle.MATH_ITALIC -> tfMathItalic ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        FontStyle.AMS_BLACKBOARD -> tfAms ?: Typeface.SERIF
        FontStyle.CALLIGRAPHIC -> tfCal ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        FontStyle.BIG_OPERATOR -> tfSize2 ?: tfMain ?: Typeface.SERIF
    }

    private val UPRIGHT_FUNCTIONS = listOf(
        "\\arcsin" to "arcsin", "\\arccos" to "arccos", "\\arctan" to "arctan",
        "\\sinh" to "sinh", "\\cosh" to "cosh", "\\tanh" to "tanh",
        "\\sin" to "sin", "\\cos" to "cos", "\\tan" to "tan", "\\cot" to "cot",
        "\\sec" to "sec", "\\csc" to "csc", "\\ln" to "ln", "\\log" to "log",
        "\\lim" to "lim", "\\exp" to "exp", "\\max" to "max", "\\min" to "min",
        "\\det" to "det", "\\gcd" to "gcd", "\\deg" to "deg"
    )

    private val BIG_OPS = mapOf(
        "\\int" to "∫",
        "\\iint" to "∬",
        "\\oint" to "∮",
        "\\sum" to "∑",
        "\\prod" to "∏"
    )

    private val SYMBOL_MAP = linkedMapOf(
        "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ",
        "\\epsilon" to "ϵ", "\\varepsilon" to "ε", "\\zeta" to "ζ", "\\eta" to "η",
        "\\theta" to "θ", "\\vartheta" to "ϑ", "\\iota" to "ι", "\\kappa" to "κ",
        "\\lambda" to "λ", "\\mu" to "μ", "\\nu" to "ν", "\\xi" to "ξ",
        "\\pi" to "π", "\\rho" to "ρ", "\\sigma" to "σ", "\\tau" to "τ",
        "\\phi" to "ϕ", "\\varphi" to "φ", "\\chi" to "χ", "\\psi" to "ψ", "\\omega" to "ω",
        "\\Gamma" to "Γ", "\\Delta" to "Δ", "\\Theta" to "Θ", "\\Lambda" to "Λ",
        "\\Xi" to "Ξ", "\\Pi" to "Π", "\\Sigma" to "Σ", "\\Phi" to "Φ",
        "\\Psi" to "Ψ", "\\Omega" to "Ω",
        "\\infty" to "∞", "\\pm" to "±", "\\mp" to "∓",
        "\\times" to "×", "\\cdot" to "·", "\\div" to "÷", "\\le" to "≤",
        "\\leq" to "≤", "\\ge" to "≥", "\\geq" to "≥", "\\neq" to "≠",
        "\\approx" to "≈", "\\equiv" to "≡", "\\sim" to "∼", "\\propto" to "∝",
        "\\in" to "∈", "\\notin" to "∉", "\\subset" to "⊂", "\\subseteq" to "⊆",
        "\\supset" to "⊃", "\\cup" to "∪", "\\cap" to "∩", "\\emptyset" to "∅",
        "\\forall" to "∀", "\\exists" to "∃", "\\neg" to "¬", "\\wedge" to "∧", "\\vee" to "∨",
        "\\rightarrow" to "→", "\\to" to "→", "\\Rightarrow" to "⇒",
        "\\leftarrow" to "←", "\\Leftarrow" to "⇐",
        "\\leftrightarrow" to "↔", "\\Leftrightarrow" to "⇔",
        "\\partial" to "∂", "\\nabla" to "∇", "\\dots" to "…", "\\cdots" to "⋯",
        "\\angle" to "∠", "\\perp" to "⊥", "\\parallel" to "∥", "\\triangle" to "△",
        "\\because" to "∵", "\\therefore" to "∴", "\\circ" to "∘",
        "\\left(" to "(", "\\right)" to ")", "\\left[" to "[", "\\right]" to "]",
        "\\left\\{" to "{", "\\right\\}" to "}", "\\left|" to "|", "\\right|" to "|",
        "\\{" to "{", "\\}" to "}",
        "\\," to " ", "\\;" to " ", "\\:" to " ", "\\quad" to "  ", "\\qquad" to "    "
    )

    private val ITALIC_GREEK = setOf('α', 'β', 'γ', 'δ', 'ϵ', 'ε', 'ζ', 'η', 'θ', 'ϑ', 'ι', 'κ', 'λ', 'μ', 'ν', 'ξ', 'π', 'ρ', 'σ', 'τ', 'ϕ', 'φ', 'χ', 'ψ', 'ω')

    private sealed class Box(val width: Float, val ascent: Float, val descent: Float) {
        val height: Float get() = ascent + descent
        abstract fun draw(canvas: Canvas, x: Float, baselineY: Float, paint: Paint)
    }

    private class TextBox(
        private val text: String,
        private val size: Float,
        private val fontStyle: FontStyle,
        w: Float,
        asc: Float,
        desc: Float
    ) : Box(w, asc, desc) {
        override fun draw(canvas: Canvas, x: Float, baselineY: Float, paint: Paint) {
            val prevSize = paint.textSize
            val prevTf = paint.typeface
            paint.textSize = size
            paint.typeface = resolveTypeface(fontStyle)
            canvas.drawText(text, x, baselineY, paint)
            paint.textSize = prevSize
            paint.typeface = prevTf
        }
    }

    private class RowBox(private val children: List<Box>) : Box(
        width = children.sumOf { it.width.toDouble() }.toFloat(),
        ascent = children.maxOfOrNull { it.ascent } ?: 0f,
        descent = children.maxOfOrNull { it.descent } ?: 0f
    ) {
        override fun draw(canvas: Canvas, x: Float, baselineY: Float, paint: Paint) {
            var cx = x
            for (c in children) {
                c.draw(canvas, cx, baselineY, paint)
                cx += c.width
            }
        }
    }

    private class FracBox(
        private val num: Box,
        private val den: Box,
        private val barPad: Float
    ) : Box(
        width = max(num.width, den.width) + barPad * 2.4f,
        ascent = num.height + barPad * 2.4f,
        descent = den.height + barPad * 0.7f
    ) {
        override fun draw(canvas: Canvas, x: Float, baselineY: Float, paint: Paint) {
            val midY = baselineY - barPad * 1.5f
            val prevStroke = paint.strokeWidth
            paint.strokeWidth = max(1.5f, paint.textSize * 0.052f)
            canvas.drawLine(x + 2f, midY, x + width - 2f, midY, paint)
            paint.strokeWidth = prevStroke

            val numX = x + (width - num.width) / 2f
            val numBase = midY - barPad - num.descent
            num.draw(canvas, numX, numBase, paint)

            val denX = x + (width - den.width) / 2f
            val denBase = midY + barPad + den.ascent
            den.draw(canvas, denX, denBase, paint)
        }
    }

    private class StackBox(val mark:Box,val base:Box):Box(max(mark.width,base.width),base.ascent+mark.height,base.descent){
        override fun draw(canvas:Canvas,x:Float,baselineY:Float,paint:Paint){
            base.draw(canvas,x+(width-base.width)/2,baselineY,paint)
            mark.draw(canvas,x+(width-mark.width)/2,baselineY-base.ascent-mark.descent,paint)
        }
    }

    private class MatrixBox(val rows:List<List<Box>>,val kind:String,val em:Float,
        val widths:List<Float> = List(rows.maxOf{it.size}){j->rows.maxOf{it.getOrNull(j)?.width?:0f}},
        val total:Float=rows.sumOf{(it.maxOf{c->c.ascent}+it.maxOf{c->c.descent}+em*.32f).toDouble()}.toFloat()
    ):Box(widths.sum()+em*(widths.size+0.35f),total/2+em*.2f,total/2-em*.2f){
        override fun draw(canvas:Canvas,x:Float,baselineY:Float,paint:Paint){
            val top=baselineY-ascent
            var y=top
            for(row in rows){
                y+=row.maxOf{it.ascent}+em*.16f
                var left=x+em*.68f
                row.forEachIndexed{j,c->
                    c.draw(canvas,left+if(kind=="cases")0f else (widths[j]-c.width)/2,y,paint)
                    left+=widths[j]+em
                }
                y+=row.maxOf{it.descent}+em*.16f
            }
            val pen=Paint(paint).apply{style=Paint.Style.STROKE;strokeWidth=em*.06f}
            val w=em*.4f
            val h=total
            val path=android.graphics.Path().apply{
                moveTo(w,0f)
                when(kind){
                    "cases"->{
                        cubicTo(0f,0f,w,h*.46f,0f,h*.5f)
                        cubicTo(w,h*.54f,0f,h,w,h)
                    }
                    "pmatrix"->cubicTo(0f,h*.15f,0f,h*.85f,w,h)
                    else->{lineTo(0f,0f);lineTo(0f,h);lineTo(w,h)}
                }
            }
            canvas.save()
            canvas.translate(x+em*.06f,top)
            canvas.drawPath(path,pen)
            if(kind!="cases"){
                canvas.translate(width-em*.12f,0f)
                canvas.scale(-1f,1f)
                canvas.drawPath(path,pen)
            }
            canvas.restore()
        }
    }

    data class SingleLineMetrics(val width:Float,val ascent:Float,val descent:Float)
    fun measureSingleLine(src:String,size:Float,paint:Paint)=layoutSequence(src,size,paint).let{SingleLineMetrics(it.width,it.ascent,it.descent)}
    fun drawSingleLine(canvas:Canvas,src:String,x:Float,baseline:Float,size:Float,paint:Paint)=layoutSequence(src,size,paint).draw(canvas,x,baseline,paint)

    private fun lines(src:String):List<String>{
        if(!src.contains("\\begin{"))return src.split("\\\\")
        val out=mutableListOf<String>()
        var depth=0
        var start=0
        Regex("""\\begin\{|\\end\{|\\\\""").findAll(src).forEach{
            when(it.value){
                "\\begin{"->depth++
                "\\end{"->depth=(depth-1).coerceAtLeast(0)
                else->if(depth==0){out.add(src.substring(start,it.range.first));start=it.range.last+1}
            }
        }
        return out+src.substring(start)
    }

    private class SqrtBox(
        private val inner: Box,
        private val pad: Float,
        private val index:Box?=null,
        private val prefix:Float=index?.width?:0f
    ) : Box(
        width = prefix + inner.width + pad * 2.9f,
        ascent = inner.ascent + pad * 1.35f + (index?.height?:0f)*.4f,
        descent = inner.descent + pad * 0.4f
    ) {
        override fun draw(canvas: Canvas, x: Float, baselineY: Float, paint: Paint) {
            index?.draw(canvas,x,baselineY-inner.ascent*.75f,paint)
            val x = x + prefix
            val topY = baselineY - inner.ascent - pad*1.35f + 2f
            val botY = baselineY + inner.descent
            val prevStroke = paint.strokeWidth
            paint.strokeWidth = max(1.6f, paint.textSize * 0.055f)
            canvas.drawLine(x + 2f, baselineY - inner.ascent * 0.35f, x + pad * 0.85f, botY, paint)
            canvas.drawLine(x + pad * 0.85f, botY, x + pad * 1.85f, topY, paint)
            canvas.drawLine(x + pad * 1.85f, topY, x + width - prefix - 2f, topY, paint)
            paint.strokeWidth = prevStroke
            inner.draw(canvas, x + pad * 2.15f, baselineY, paint)
        }
    }

    private class ScriptBox(
        private val base: Box,
        private val sup: Box?,
        private val sub: Box?
    ) : Box(
        width = base.width + max(sup?.width ?: 0f, sub?.width ?: 0f) + 2f,
        ascent = max(base.ascent, (sup?.let { base.ascent * 0.62f + it.height } ?: 0f)),
        descent = max(base.descent, (sub?.let { base.descent + it.height * 0.72f } ?: 0f))
    ) {
        override fun draw(canvas: Canvas, x: Float, baselineY: Float, paint: Paint) {
            base.draw(canvas, x, baselineY, paint)
            val sx = x + base.width + 1.5f
            sup?.draw(canvas, sx, baselineY - base.ascent * 0.56f, paint)
            sub?.draw(canvas, sx, baselineY + sub.ascent * 0.64f, paint)
        }
    }

    fun measureFormula(latex: String, baseSize: Float, paint: Paint): Pair<Float, Float> {
        val lines = lines(latex).map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(latex) }
        var maxW = 0f
        var totalH = 0f
        for (line in lines) {
            val b = layoutSequence(line, baseSize, paint)
            maxW = max(maxW, b.width)
            totalH += b.height + baseSize * 0.36f
        }
        return Pair(maxW, (totalH-baseSize*.36f).coerceAtLeast(0f))
    }

    fun drawFormula(canvas: Canvas, latex: String, left: Float, top: Float, baseSize: Float, paint: Paint) {
        val lines = lines(latex).map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(latex) }
        var y = top
        for (line in lines) {
            val box = layoutSequence(line, baseSize, paint)
            val baseline = y + box.ascent
            box.draw(canvas, left, baseline, paint)
            y += box.height + baseSize * 0.36f
        }
    }

    // Reuse the same glyph boxes for baseline measurement and every card replay.
    class PreparedLine(val width:Float,val ascent:Float,val descent:Float,
        val draw:(Canvas,Float,Float,Paint)->Unit)

    fun prepareLine(src:String,size:Float,paint:Paint):PreparedLine {
        val box=layoutSequence(src,size,paint)
        return PreparedLine(box.width,box.ascent,box.descent,box::draw)
    }

    private fun layoutSequence(src: String, size: Float, paint: Paint): Box {
        val boxes = mutableListOf<Box>()
        var i = 0
        while (i < src.length) {
            val c = src[i]
            when {
                src.startsWith("\\begin{",i) && listOf("cases","bmatrix","pmatrix").any{src.startsWith("\\begin{$it}",i)&&src.indexOf("\\end{$it}",i)>i}->{
                    val name=src.substring(i+7,src.indexOf('}',i))
                    val end="\\end{$name}"
                    val stop=src.indexOf(end,i)
                    val body=src.substring(i+name.length+8,stop)
                    val rows=lines(body).map{row->row.split('&').map{layoutSequence(it.trim(),size,paint)}}
                    boxes.add(MatrixBox(rows,name,size))
                    i=stop+end.length
                }
                src.startsWith("\\stackrel",i)->{
                    val (mark,j)=readGroup(src,i+9)
                    val (base,k)=readGroup(src,j)
                    boxes.add(StackBox(layoutSequence(mark,size*.58f,paint),layoutSequence(base,size,paint)))
                    i=k
                }
                src.startsWith("\\frac", i) -> {
                    i += 5
                    val (numStr, next1) = readGroup(src, i)
                    val (denStr, next2) = readGroup(src, next1)
                    i = next2
                    val numBox = layoutSequence(numStr, size * 0.80f, paint)
                    val denBox = layoutSequence(denStr, size * 0.80f, paint)
                    boxes.add(FracBox(numBox, denBox, size * 0.18f))
                }
                src.startsWith("\\sqrt", i) -> {
                    i += 5
                    val stop=if(src.getOrNull(i)=='[')src.indexOf(']',i) else -1
                    val index=if(stop>i)layoutSequence(src.substring(i+1,stop),size*.52f,paint) else null
                    if(stop>i)i=stop+1
                    val (innerStr, nextIdx) = readGroup(src, i)
                    i = nextIdx
                    val inner = layoutSequence(innerStr, size * 0.92f, paint)
                    boxes.add(SqrtBox(inner, size * 0.24f,index))
                }
                src.startsWith("\\mathbb", i) -> {
                    i += 7
                    val (grp, nextIdx) = readGroup(src, i)
                    i = nextIdx
                    boxes.add(makeTextBox(grp, size, FontStyle.AMS_BLACKBOARD, paint))
                }
                src.startsWith("\\mathcal", i) -> {
                    i += 8
                    val (grp, nextIdx) = readGroup(src, i)
                    i = nextIdx
                    boxes.add(makeTextBox(grp, size, FontStyle.CALLIGRAPHIC, paint))
                }
                src.startsWith("\\mathbf", i) || src.startsWith("\\boldsymbol", i) -> {
                    i += if (src.startsWith("\\mathbf", i)) 7 else 11
                    val (grp, nextIdx) = readGroup(src, i)
                    i = nextIdx
                    boxes.add(makeTextBox(grp, size, FontStyle.MAIN_BOLD, paint))
                }
                src.startsWith("\\text", i) || src.startsWith("\\mathrm", i) -> {
                    i += if (src.startsWith("\\text", i)) 5 else 7
                    val (grp, nextIdx) = readGroup(src, i)
                    i = nextIdx
                    boxes.add(makeTextBox(grp, size, FontStyle.MAIN_UPRIGHT, paint))
                }
                c == '\\' -> {
                    val matchedFn = UPRIGHT_FUNCTIONS.firstOrNull { src.startsWith(it.first, i) }
                    if (matchedFn != null) {
                        i += matchedFn.first.length
                        boxes.add(makeTextBox(matchedFn.second, size, FontStyle.MAIN_UPRIGHT, paint))
                        continue
                    }
                    val matchedBig = BIG_OPS.entries.firstOrNull { src.startsWith(it.key, i) }
                    if (matchedBig != null) {
                        i += matchedBig.key.length
                        boxes.add(makeTextBox(matchedBig.value, size * 1.28f, FontStyle.BIG_OPERATOR, paint))
                        continue
                    }
                    val matchedSym = SYMBOL_MAP.entries.firstOrNull { src.startsWith(it.key, i) }
                    if (matchedSym != null) {
                        i += matchedSym.key.length
                        val sym = matchedSym.value
                        val style = if (sym.length == 1 && sym[0] in ITALIC_GREEK) FontStyle.MATH_ITALIC else FontStyle.MAIN_UPRIGHT
                        boxes.add(makeTextBox(sym, size, style, paint))
                        continue
                    }
                    // Unknown command: skip backslash
                    i++
                }
                c == '^' || c == '_' -> {
                    val base = if (boxes.isNotEmpty()) boxes.removeAt(boxes.lastIndex) else makeTextBox("", size, FontStyle.MAIN_UPRIGHT, paint)
                    var sup: Box? = null
                    var sub: Box? = null
                    while (i < src.length && (src[i] == '^' || src[i] == '_')) {
                        val isSup = src[i] == '^'
                        i++
                        val (grp, nextIdx) = readGroup(src, i)
                        i = nextIdx
                        val sb = layoutSequence(grp, size * 0.66f, paint)
                        if (isSup) sup = sb else sub = sb
                    }
                    boxes.add(ScriptBox(base, sup, sub))
                }
                c == '{' -> {
                    val (grp, nextIdx) = readGroup(src, i)
                    i = nextIdx
                    boxes.add(layoutSequence(grp, size, paint))
                }
                else -> {
                    val style = when {
                        c in 'a'..'z' || c in 'A'..'Z' || c in ITALIC_GREEK -> FontStyle.MATH_ITALIC
                        else -> FontStyle.MAIN_UPRIGHT
                    }
                    boxes.add(makeTextBox(c.toString(), size, style, paint))
                    i++
                }
            }
        }
        return RowBox(boxes)
    }

    private fun readGroup(src: String, startIndex: Int): Pair<String, Int> {
        var i = startIndex
        while (i < src.length && src[i] == ' ') i++
        if (i >= src.length) return Pair("", i)
        if (src[i] != '{') return Pair(src[i].toString(), i + 1)
        var depth = 0
        val begin = i + 1
        while (i < src.length) {
            if (src[i] == '{') depth++
            else if (src[i] == '}') {
                depth--
                if (depth == 0) {
                    return Pair(src.substring(begin, i), i + 1)
                }
            }
            i++
        }
        return Pair(src.substring(begin), src.length)
    }

    private fun makeTextBox(text: String, size: Float, style: FontStyle, paint: Paint): TextBox {
        val prevSize = paint.textSize
        val prevTf = paint.typeface
        paint.textSize = size
        paint.typeface = resolveTypeface(style)
        val w = paint.measureText(text)
        val fm = paint.fontMetrics
        paint.textSize = prevSize
        paint.typeface = prevTf
        return TextBox(text, size, style, w, -fm.ascent, fm.descent)
    }
}

/**
 * Real-time KaTeX-font live preview view used inside the modern Formula Editor modal.
 */
class LiveLatexPreviewView(context: Context) : View(context) {
    var latex: String = ""
        set(value) { field = value; invalidate() }
    var textColor: Int = Color.parseColor("#1C1C1E")
        set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (92f * density).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val clean = latex.trim().trim('$').ifEmpty { "f(x) = \\frac{1}{2}x^2" }
        paint.color = textColor
        val baseSize = 22f * density
        val (fw, fh) = NativeMathRenderer.measureFormula(clean, baseSize, paint)
        val scale = if (fw > width - 32f * density && fw > 1f) {
            ((width - 32f * density) / fw).coerceIn(0.45f, 1f)
        } else 1f
        canvas.save()
        val drawX = (width - fw * scale) / 2f
        val drawY = (height - fh * scale) / 2f
        canvas.translate(drawX, drawY)
        canvas.scale(scale, scale)
        NativeMathRenderer.drawFormula(canvas, clean, 0f, 0f, baseSize, paint)
        canvas.restore()
    }
}
