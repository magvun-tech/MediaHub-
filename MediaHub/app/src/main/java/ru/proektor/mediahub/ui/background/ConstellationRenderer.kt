package ru.proektor.mediahub.ui.background

import android.graphics.Canvas
import android.graphics.Paint

internal class ConstellationRenderer {

    private val fill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isDither = false
    }

    private val linePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        strokeCap = Paint.Cap.BUTT
        isAntiAlias = false
        isDither = false
    }

    fun draw(canvas: Canvas, frame: ConstellationFrame?, colors: SceneColors, weight: Float = 1f) {
        if (frame == null) return
        val alpha = (frame.alpha * weight * 255f).toInt().coerceIn(0, 255)
        if (alpha <= 0) return

        val stars = frame.constellation.stars
        linePaint.color = alphaColor(colors.starDim, alpha * 45 / 100)
        frame.constellation.links.forEach { (from, to) ->
            val a = stars[from]
            val b = stars[to]
            canvas.drawLine(
                (frame.x + a.x).toFloat(),
                (frame.y + a.y).toFloat(),
                (frame.x + b.x).toFloat(),
                (frame.y + b.y).toFloat(),
                linePaint
            )
        }

        fill.color = alphaColor(colors.star, alpha)
        stars.forEach { star ->
            canvas.drawRect(
                (frame.x + star.x).toFloat(),
                (frame.y + star.y).toFloat(),
                (frame.x + star.x + star.size).toFloat(),
                (frame.y + star.y + star.size).toFloat(),
                fill
            )
        }
    }

    private fun alphaColor(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
}
