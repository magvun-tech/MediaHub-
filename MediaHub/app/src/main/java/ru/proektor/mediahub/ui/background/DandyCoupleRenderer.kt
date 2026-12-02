package ru.proektor.mediahub.ui.background

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

internal class DandyCoupleRenderer {

    private companion object {
        const val GROUND = 212
        const val LOG_TOP = 204
        const val FIRE_X = 210
        const val FIRE_Y = 204
        const val BOY_X = 184
        const val GIRL_X = 196
        val BAYER = intArrayOf(
            0, 8, 2, 10,
            12, 4, 14, 6,
            3, 11, 1, 9,
            15, 7, 13, 5
        )
    }

    private val characters = CoupleCharacters()
    private val props = CoupleProps()

    private val fill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isDither = false
    }

    private val alphaPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }

    fun drawDay(canvas: Canvas, time: Float) {
        val loop = time % 48f
        val kiteX = 150 + (sin(time * 0.6f) * 14f).toInt()
        val kiteY = 58 + (sin(time * 0.85f) * 5f).toInt()
        val boyX = BOY_X
        val girlX = GIRL_X
        val boyPose = when {
            loop < 8f -> if ((loop * 3f).toInt() % 2 == 0) ActorPose.RUN_A else ActorPose.RUN_B
            loop < 16f -> ActorPose.LOOK_UP
            loop < 24f -> ActorPose.STAND
            loop < 32f -> ActorPose.LOOK_UP
            else -> ActorPose.LOOK_UP
        }
        val girlPose = when {
            loop < 8f -> ActorPose.LAUGH
            loop < 16f -> ActorPose.LOOK_UP
            loop < 24f -> ActorPose.POINT_LEFT
            loop < 32f -> ActorPose.LAUGH
            else -> ActorPose.POINT_LEFT
        }

        props.kite.draw(canvas, kiteX, kiteY)
        pixelLine(
            canvas,
            boyX + 7,
            GROUND - 14,
            kiteX + 4,
            kiteY + 12,
            CoupleProps.CREAM
        )

        characters.draw(canvas, boyX, GROUND, false, boyPose, false)
        characters.draw(canvas, girlX, GROUND, true, girlPose, false)

        if (loop in 8f..16f) {
            pixelLine(canvas, boyX + 6, GROUND - 14, girlX + 2, GROUND - 14, CoupleProps.DARK)
        }
        if (loop in 20f..24f) {
            props.heart.draw(canvas, 188, 150 - ((loop - 20f) * 1.5f).toInt())
        }
    }

    fun drawSunset(canvas: Canvas, time: Float) {
        val loop = time % 40f
        val sway = (sin(time * 0.45f) * 1.2f).toInt()
        val boyX = BOY_X + sway
        val girlX = GIRL_X + sway
        val boyPose = if (loop in 10f..30f) ActorPose.SIT_ARM else ActorPose.SIT
        val girlPose = if (loop in 10f..30f) ActorPose.SIT_LEAN else ActorPose.SIT

        props.log.draw(canvas, 176, LOG_TOP)
        props.flower.draw(canvas, girlX + 7, LOG_TOP - 12)

        characters.draw(canvas, boyX, LOG_TOP, false, boyPose, false)
        characters.draw(canvas, girlX, LOG_TOP, true, girlPose, false)

        if (loop in 20f..26f) {
            props.heart.draw(canvas, 190, 148 - ((loop - 20f) * 1.4f).toInt())
        }
    }

    fun drawNight(canvas: Canvas, time: Float, colors: SceneColors, bank: SceneSprites) {
        val loop = time % 60f
        val burnt = loop in 20f..30f
        val cuddle = loop in 34f..44f

        drawFireGlow(canvas, colors, 1f)
        drawFireLogs(canvas)
        drawFire(canvas, time, bank)
        props.blanket.draw(canvas, 174, 206)
        drawLapBlanket(canvas)

        val boyPose = if (cuddle) ActorPose.SIT_ARM else ActorPose.SIT_ROAST
        val girlPose = if (cuddle || burnt) ActorPose.SIT_LEAN else ActorPose.SIT_ROAST

        if (!cuddle) {
            drawSkewer(canvas, BOY_X + 7, GROUND - 12, FIRE_X - 2, FIRE_Y - 4, burnt)
            drawSkewer(canvas, GIRL_X + 6, GROUND - 12, FIRE_X - 4, FIRE_Y - 3, false)
        }

        characters.draw(canvas, BOY_X, GROUND, false, boyPose, true)
        characters.draw(canvas, GIRL_X, GROUND, true, girlPose, true)

        if (burnt) {
            drawSmoke(canvas, FIRE_X - 3, FIRE_Y - 10, loop.toInt())
        }
        if (cuddle) {
            props.heart.draw(canvas, 190, 146 - ((loop - 34f) * 1.2f).toInt())
        }
        if (loop in 46f..49f) {
            val k = (loop - 46f) / 3f
            val x = (258 - k * 54f).toInt()
            val y = (28 + k * 20f).toInt()
            rect(canvas, x, y, 5, 1, colors.star)
            px(canvas, x - 2, y + 1, colors.starDim)
            px(canvas, x - 4, y + 2, colors.starDim)
        }
    }

    private fun drawFireLogs(canvas: Canvas) {
        rect(canvas, FIRE_X - 7, FIRE_Y + 4, 14, 2, CoupleProps.BROWN)
        rect(canvas, FIRE_X - 5, FIRE_Y + 2, 10, 2, CoupleProps.DARK)
        rect(canvas, FIRE_X - 3, FIRE_Y + 5, 6, 2, CoupleProps.DARK)
    }

    private fun drawFire(canvas: Canvas, time: Float, bank: SceneSprites) {
        val frame = ((time * 1000f / 120f).toInt()) % bank.fire.size
        bank.fire[frame].draw(canvas, FIRE_X - 4, FIRE_Y - 3)
    }

    private fun drawFireGlow(canvas: Canvas, colors: SceneColors, intensity: Float) {
        val cx = FIRE_X
        val cy = FIRE_Y
        val rx = 13
        val ry = 8
        val phase = (cy * 3 + cx) and 3
        for (dy in -ry..ry) {
            for (dx in -rx..rx) {
                val nx = dx.toFloat() / rx
                val ny = dy.toFloat() / ry
                val distance = sqrt(nx * nx + ny * ny)
                if (distance >= 1f) continue
                val threshold = BAYER[((dx + phase) and 3) * 4 + ((dy + phase) and 3)] / 16f
                val alpha = ((1f - distance) * intensity * 255f).toInt().coerceIn(0, 255)
                if (distance < 0.35f) {
                    px(canvas, cx + dx, cy + dy, alphaColor(colors.glowSoft, alpha))
                } else if (threshold < (1f - distance) * intensity) {
                    px(canvas, cx + dx, cy + dy, alphaColor(colors.glow, alpha))
                }
            }
        }
    }

    private fun drawSkewer(
        canvas: Canvas,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        burnt: Boolean
    ) {
        pixelLine(canvas, x0, y0, x1, y1, CoupleProps.CREAM)
        val m = if (burnt) props.burntMarshmallow else props.marshmallow
        m.draw(canvas, x1 - 1, y1 - 1)
    }

    private fun drawLapBlanket(canvas: Canvas) {
        for (i in 0 until 11) {
            val color = if (i % 2 == 0) CoupleProps.CORAL else CoupleProps.CREAM
            rect(canvas, 181 + i * 2, 203, 2, 3, color)
        }
    }

    private fun drawSmoke(canvas: Canvas, x: Int, y: Int, step: Int) {
        val drift = (step / 3) % 4
        props.smoke.draw(canvas, x + drift, y - drift)
        props.smoke.draw(canvas, x + 3 + drift, y - 3 - drift)
        props.smoke.draw(canvas, x - 3 - drift, y - 6 - drift)
    }

    private fun pixelLine(canvas: Canvas, x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
        var x = x0
        var y = y0
        val dx = abs(x1 - x0)
        val sx = if (x0 < x1) 1 else -1
        val dy = -abs(y1 - y0)
        val sy = if (y0 < y1) 1 else -1
        var error = dx + dy
        while (true) {
            px(canvas, x, y, color)
            if (x == x1 && y == y1) break
            val e2 = 2 * error
            if (e2 >= dy) {
                error += dy
                x += sx
            }
            if (e2 <= dx) {
                error += dx
                y += sy
            }
        }
    }

    private fun alphaColor(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)

    private fun px(canvas: Canvas, x: Int, y: Int, color: Int, width: Int = 1, height: Int = 1) {
        rect(canvas, x, y, width, height, color)
    }

    private fun rect(canvas: Canvas, x: Int, y: Int, width: Int, height: Int, color: Int) {
        if (width <= 0 || height <= 0) return
        fill.color = color
        canvas.drawRect(
            x.toFloat(),
            y.toFloat(),
            (x + width).toFloat(),
            (y + height).toFloat(),
            fill
        )
    }
}
