package com.mathboard.nativeapp.feature.presentation

import kotlin.math.min

internal enum class ViewportPolicy { LOCK_FULL_PAGE, FIT_WIDTH, FOLLOW_PRESENTER }

internal data class ProjectionTransform(val scale: Float, val translateX: Float, val translateY: Float)

/** Maps document coordinates to output pixels. Presenter offsets are document-space centres. */
internal fun projectionTransform(pageWidth: Float, pageHeight: Float, targetWidth: Float, targetHeight: Float,
    policy: ViewportPolicy, presenterCenterX: Float = pageWidth / 2f, presenterCenterY: Float = pageHeight / 2f,
    presenterScale: Float = 1f): ProjectionTransform {
    require(listOf(pageWidth, pageHeight, targetWidth, targetHeight, presenterScale).all { it.isFinite() && it > 0f })
    require(presenterCenterX.isFinite() && presenterCenterY.isFinite())
    val scale = when (policy) {
        ViewportPolicy.LOCK_FULL_PAGE -> min(targetWidth / pageWidth, targetHeight / pageHeight)
        ViewportPolicy.FIT_WIDTH -> targetWidth / pageWidth
        ViewportPolicy.FOLLOW_PRESENTER -> presenterScale
    }
    val centerX = if (policy == ViewportPolicy.FOLLOW_PRESENTER) presenterCenterX else pageWidth / 2f
    val centerY = if (policy == ViewportPolicy.LOCK_FULL_PAGE) pageHeight / 2f else presenterCenterY
    return ProjectionTransform(scale, targetWidth / 2f - centerX * scale, targetHeight / 2f - centerY * scale)
}
