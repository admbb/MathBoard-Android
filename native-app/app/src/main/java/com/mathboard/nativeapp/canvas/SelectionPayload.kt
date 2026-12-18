package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*
import java.util.UUID

/** An immutable-coordinate copy of selected content, relative to its selection centre. */
internal data class SelectionPayload(
    val bounds: Bounds,
    val strokes: List<InkStroke>,
    val formulas: List<FormulaCard>,
    val texts: List<TextCard>,
    val graphs: List<GraphCard>,
    val videos: List<VideoCard>,
    val images: List<ImageCard>,
    val geogebras: List<GeoGebraCard>
) {
    data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        init { require(listOf(left, top, right, bottom).all { it.isFinite() } && right >= left && bottom >= top) }
        val centerX get() = (left + right) / 2f
        val centerY get() = (top + bottom) / 2f
    }

    /** Creates fresh identities on each paste and keeps the entire selection inside A4 when it fits. */
    fun place(centerX: Float, centerY: Float, pageWidth: Float? = null, pageHeight: Float? = null): NotePage {
        require(centerX.isFinite() && centerY.isFinite())
        fun axis(target: Float, low: Float, high: Float, extent: Float?): Float {
            if (extent == null) return target
            require(extent.isFinite() && extent > 0f)
            return if (high - low <= extent) target.coerceIn(-low, extent - high)
                else extent / 2f - (low + high) / 2f
        }
        val dx = axis(centerX, bounds.left, bounds.right, pageWidth)
        val dy = axis(centerY, bounds.top, bounds.bottom, pageHeight)
        fun id() = UUID.randomUUID().toString()
        return NotePage(
            strokes = strokes.map { s -> s.copy(id = id(), points = s.points.map { it.copy(x = it.x + dx, y = it.y + dy) }.toMutableList()) }.toMutableList(),
            formulas = formulas.map { it.copy(id = id(), x = it.x + dx, y = it.y + dy) }.toMutableList(),
            texts = texts.map { it.copy(id = id(), x = it.x + dx, y = it.y + dy) }.toMutableList(),
            graphs = graphs.map { it.copy(id = id(), x = it.x + dx, y = it.y + dy, expressions = it.expressions.toList(), markers = it.markers.toList(), colors = it.colors.toList(), hidden = it.hidden.toSet(), inputs = it.inputs.toList()) }.toMutableList(),
            videos = videos.map { it.copy(id = id(), x = it.x + dx, y = it.y + dy) }.toMutableList(),
            images = images.map { it.copy(id = id(), x = it.x + dx, y = it.y + dy) }.toMutableList(),
            geogebras = geogebras.map { it.copy(id = id(), x = it.x + dx, y = it.y + dy) }.toMutableList()
        )
    }

    companion object {
        fun fromPage(page: NotePage, bounds: Bounds): SelectionPayload {
            val x = bounds.centerX
            val y = bounds.centerY
            return SelectionPayload(Bounds(bounds.left-x, bounds.top-y, bounds.right-x, bounds.bottom-y),
                page.strokes.map { s -> s.copy(points = s.points.map { it.copy(x = it.x-x, y = it.y-y) }.toMutableList()) },
                page.formulas.map { it.copy(x = it.x-x, y = it.y-y) },
                page.texts.map { it.copy(x = it.x-x, y = it.y-y) },
                page.graphs.map { it.copy(x = it.x-x, y = it.y-y, expressions = it.expressions.toList(), markers = it.markers.toList(), colors = it.colors.toList(), hidden = it.hidden.toSet(), inputs = it.inputs.toList()) },
                page.videos.map { it.copy(x = it.x-x, y = it.y-y) },
                page.images.map { it.copy(x = it.x-x, y = it.y-y) },
                page.geogebras.map { it.copy(x = it.x-x, y = it.y-y) })
        }
    }
}
