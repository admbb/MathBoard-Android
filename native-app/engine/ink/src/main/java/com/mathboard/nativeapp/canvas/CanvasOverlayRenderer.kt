package com.mathboard.nativeapp.canvas

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.mathboard.nativeapp.model.LassoMode
import com.mathboard.nativeapp.model.StrokePoint
import kotlin.math.max
import kotlin.math.min

internal object CanvasOverlayRenderer {
    fun drawSelection(canvas: Canvas, inProgress: List<StrokePoint>, mode: LassoMode,
                      outline: List<StrokePoint>, bounds: RectF?, zoom: Float, readOnly: Boolean,
                      path: Path, fill: Paint, border: Paint, handleFill: Paint, handleStroke: Paint) {
        if (inProgress.size >= 2) {
            val a = inProgress.first(); val b = inProgress.last()
            path.rewind()
            if (mode == LassoMode.RECTANGLE) path.addRect(min(a.x,b.x),min(a.y,b.y),max(a.x,b.x),max(a.y,b.y),Path.Direction.CW)
            else {
                path.fillType = Path.FillType.EVEN_ODD
                path.moveTo(a.x,a.y)
                for (i in 1 until inProgress.size) path.lineTo(inProgress[i].x,inProgress[i].y)
                path.close()
            }
            canvas.drawPath(path,fill); canvas.drawPath(path,border)
        }
        if (bounds == null) return
        if (outline.size >= 3) {
            path.rewind(); path.moveTo(outline[0].x,outline[0].y)
            for (i in 1 until outline.size) path.lineTo(outline[i].x,outline[i].y)
            path.close()
            canvas.drawPath(path,fill); canvas.drawPath(path,border)
        } else {
            canvas.drawRoundRect(bounds,12f,12f,fill); canvas.drawRoundRect(bounds,12f,12f,border)
        }
        if (readOnly) return
        val radius = max(11f,13f/zoom)
        handleStroke.strokeWidth = max(2.5f,3f/zoom)
        fun corner(x: Float,y: Float) {
            canvas.drawCircle(x,y,radius,handleFill); canvas.drawCircle(x,y,radius,handleStroke)
        }
        corner(bounds.left,bounds.top); corner(bounds.left,bounds.bottom)
        corner(bounds.right,bounds.top); corner(bounds.right,bounds.bottom)
    }
}
