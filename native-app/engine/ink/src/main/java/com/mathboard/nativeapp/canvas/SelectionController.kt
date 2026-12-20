package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*

internal class SelectionController {
    val selectedLassoPoints = mutableListOf<StrokePoint>()
    val selectedStrokeIds = mutableSetOf<String>()
    val selectedFormulaIds = mutableSetOf<String>()
    val selectedTextIds = mutableSetOf<String>()
    val selectedGraphIds = mutableSetOf<String>()
    val selectedVideoIds = mutableSetOf<String>()
    val selectedImageIds = mutableSetOf<String>()
    val selectedGgbIds = mutableSetOf<String>()

    fun translate(page: NotePage, dx: Float, dy: Float, meshes: InkMeshStore?) {
        page.strokes.filter { it.id in selectedStrokeIds }.forEach { s ->
            meshes?.evict(s.id)
            for (i in s.points.indices) {
                val p = s.points[i]
                s.points[i] = p.copy(x = p.x + dx, y = p.y + dy)
            }
        }
        page.formulas.filter { it.id in selectedFormulaIds }.forEach { it.x += dx; it.y += dy }
        page.texts.filter { it.id in selectedTextIds }.forEach { it.x += dx; it.y += dy }
        page.graphs.filter { it.id in selectedGraphIds }.forEach { it.x += dx; it.y += dy }
        page.videos.filter { it.id in selectedVideoIds }.forEach { it.x += dx; it.y += dy }
        page.images.filter { it.id in selectedImageIds }.forEach { it.x += dx; it.y += dy }
        page.geogebras.filter { it.id in selectedGgbIds }.forEach { it.x += dx; it.y += dy }
        for (i in selectedLassoPoints.indices) {
            val p = selectedLassoPoints[i]
            selectedLassoPoints[i] = p.copy(x = p.x + dx, y = p.y + dy)
        }
    }
}
