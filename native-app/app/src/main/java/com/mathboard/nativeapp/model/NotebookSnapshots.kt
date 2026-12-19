package com.mathboard.nativeapp.model

// StrokePoint and the encoded media strings are immutable. Detach every mutable container.
internal fun NotebookDoc.snapshot() = copy(pages = pages.mapTo(mutableListOf(), ::snapshotPage))

internal fun snapshotPage(page: NotePage): NotePage = page.copy(
    strokes = page.strokes.mapTo(mutableListOf()) { it.copy(points = it.points.toMutableList()) },
    formulas = page.formulas.map { it.copy() }.toMutableList(),
    texts = page.texts.map { it.copy() }.toMutableList(),
    graphs = page.graphs.map { it.copy(expressions = it.expressions.toList(), markers = it.markers.toList(), colors = it.colors.toList(), hidden = it.hidden.toSet(), inputs = it.inputs.toList()) }.toMutableList(),
    videos = page.videos.map { it.copy() }.toMutableList(),
    images = page.images.map { it.copy() }.toMutableList(),
    tapes = page.tapes.toMutableList(),
    geogebras = page.geogebras.map { it.copy() }.toMutableList()
)

internal fun restorePage(page: NotePage, snapshot: NotePage) {
    page.strokes.clear(); page.strokes.addAll(snapshot.strokes)
    page.formulas.clear(); page.formulas.addAll(snapshot.formulas)
    page.texts.clear(); page.texts.addAll(snapshot.texts)
    page.graphs.clear(); page.graphs.addAll(snapshot.graphs)
    page.videos.clear(); page.videos.addAll(snapshot.videos)
    page.images.clear(); page.images.addAll(snapshot.images)
    page.tapes.clear(); page.tapes.addAll(snapshot.tapes)
    page.geogebras.clear(); page.geogebras.addAll(snapshot.geogebras)
}
