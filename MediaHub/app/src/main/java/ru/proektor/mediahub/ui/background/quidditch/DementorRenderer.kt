package ru.proektor.mediahub.ui.background.quidditch

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.roundToInt
import kotlin.math.sin

internal class DementorRenderer {

    private companion object {
        const val CX = 13
        const val OUTLINE = 0x06090F
        const val ROBE = 0x232C3B
        const val SHADOW = 0x141B26
        const val RIM = 0x46566C
        const val VOID = 0x03050A
        const val BONE = 0x9AA9B7
        const val BONE_HI = 0xC9D6DE

        val HOOD_HALF = intArrayOf(
            1, 2, 3, 4, 5, 6, 7, 7, 8, 8, 8, 8, 8, 8, 8, 8, 7, 6, 5
        )
        val OPENING_HALF = intArrayOf(
            0, 0, 0, 0, 0, 0, 2, 3, 4, 4, 4, 4, 4, 4, 4, 3, 2, 0, 0
        )
        val BODY_HALF = intArrayOf(
            6, 7, 8, 9, 10, 9, 8, 8, 7, 7, 7, 8,
            8, 9, 9, 10, 10, 10, 10, 10, 10, 9, 9
        )
    }

    private val fill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isDither = false
    }

    fun draw(canvas: Canvas, centerX: Int, topY: Int, t: Float, phase: Float, alpha: Int) {
        fill.alpha = alpha.coerceIn(0, 255)
        drawHood(canvas, centerX, topY, t, phase)
        drawBody(canvas, centerX, topY, t, phase)
        drawHands(canvas, centerX, topY, t, phase)
        drawFolds(canvas, centerX, topY, t, phase)
        drawHem(canvas, centerX, topY, t, phase)
        fill.alpha = 255
    }

    private fun drawHood(canvas: Canvas, centerX: Int, topY: Int, t: Float, phase: Float) {
        val sway = (sin(t * 0.7f + phase) * 0.4f).roundToInt()
        HOOD_HALF.forEachIndexed { row, half ->
            val left = centerX - half + sway
            val right = centerX + half + sway
            val opening = OPENING_HALF[row]
            fillSpan(canvas, left + 1, right - 1, topY + row, ROBE)
            if (opening > 0) {
                fillSpan(canvas, centerX - opening + sway, centerX + opening + sway, topY + row, VOID)
            }
            px(canvas, left, topY + row, OUTLINE)
            px(canvas, right, topY + row, OUTLINE)
            if (row in 4..7) px(canvas, left + 1, topY + row, RIM)
            if (row in 5..7) px(canvas, centerX + 3 + sway, topY + row, SHADOW)
        }
    }

    private fun drawBody(canvas: Canvas, centerX: Int, topY: Int, t: Float, phase: Float) {
        BODY_HALF.forEachIndexed { index, half ->
            val row = 18 + index
            val sway = bodySway(t, phase, row)
            val left = centerX - half + sway
            val right = centerX + half + sway
            fillSpan(canvas, left + 1, right - 1, topY + row, ROBE)
            px(canvas, left, topY + row, OUTLINE)
            px(canvas, right, topY + row, OUTLINE)
            if (row in 20..24) px(canvas, left + 1, topY + row, RIM)
        }
    }

    private fun drawHands(canvas: Canvas, centerX: Int, topY: Int, t: Float, phase: Float) {
        for (row in 29..33) {
            val sway = bodySway(t, phase, row)
            when (row) {
                29, 30 -> {
                    handSpan(canvas, centerX, topY, row, sway, -11, -9)
                    handSpan(canvas, centerX, topY, row, sway, 9, 11)
                }
                31, 32 -> {
                    handSpan(canvas, centerX, topY, row, sway, -11, -11)
                    handSpan(canvas, centerX, topY, row, sway, -9, -9)
                    handSpan(canvas, centerX, topY, row, sway, 9, 9)
                    handSpan(canvas, centerX, topY, row, sway, 11, 11)
                }
                else -> {
                    handSpan(canvas, centerX, topY, row, sway, -10, -10)
                    handSpan(canvas, centerX, topY, row, sway, 10, 10)
                }
            }
        }
    }

    private fun handSpan(
        canvas: Canvas,
        centerX: Int,
        topY: Int,
        row: Int,
        sway: Int,
        from: Int,
        to: Int
    ) {
        for (x in centerX + from + sway..centerX + to + sway) {
            px(canvas, x, topY + row, if ((x + row) % 4 == 0) BONE_HI else BONE)
        }
    }

    private fun drawFolds(canvas: Canvas, centerX: Int, topY: Int, t: Float, phase: Float) {
        for (row in 23..40) {
            val half = BODY_HALF[row - 18]
            val sway = bodySway(t, phase, row)
            val leftFold = CX - half + 3
            if (hash(leftFold, row, 11) % 3 != 0) {
                px(canvas, centerX + leftFold - CX + sway, topY + row, RIM)
            }
            if (hash(CX + 1, row, 11) % 3 != 0) {
                px(canvas, centerX + 1 + sway, topY + row, RIM)
            }
        }
    }

    private fun drawHem(canvas: Canvas, centerX: Int, topY: Int, t: Float, phase: Float) {
        val sway = bodySway(t, phase, 40)
        for (local in CX - 10..CX + 10) {
            val end = 41 + hash(local, 1, 17) % 7
            val x = centerX + local - CX + sway
            fillColumn(canvas, x, topY + 41, topY + end, SHADOW)
            for (row in 41..end) {
                if (hash(local, row, 19) % 5 == 0) px(canvas, x, topY + row, OUTLINE)
            }
        }
        for (i in 0 until 5) {
            val local = CX - 9 + hash(i, 2, 21) % 19
            val row = 44 + hash(i, 3, 23) % 6
            val drift = sin(t + i.toFloat()).toInt()
            px(canvas, centerX + local - CX + sway + drift, topY + row, SHADOW)
        }
    }

    private fun bodySway(t: Float, phase: Float, row: Int): Int {
        val amount = (row - 18) / 22f
        return (sin(t * 1.1f + phase + row * 0.06f) * amount * 2f).roundToInt()
    }

    private fun fillSpan(canvas: Canvas, from: Int, to: Int, y: Int, color: Int) {
        if (to < from) return
        fill.color = color
        canvas.drawRect(from.toFloat(), y.toFloat(), (to + 1).toFloat(), (y + 1).toFloat(), fill)
    }

    private fun fillColumn(canvas: Canvas, x: Int, fromY: Int, toY: Int, color: Int) {
        if (toY < fromY) return
        fill.color = color
        canvas.drawRect(x.toFloat(), fromY.toFloat(), (x + 1).toFloat(), (toY + 1).toFloat(), fill)
    }

    private fun px(canvas: Canvas, x: Int, y: Int, color: Int) {
        fill.color = color
        canvas.drawRect(x.toFloat(), y.toFloat(), (x + 1).toFloat(), (y + 1).toFloat(), fill)
    }

    private fun hash(a: Int, b: Int, salt: Int): Int {
        var n = a * 73856093 xor b * 19349663 xor salt * 83492791
        n = (n xor (n ushr 13)) * 1274126177
        return (n xor (n ushr 16)) and 0x7FFFFFFF
    }
}
