package ru.proektor.mediahub.ui.background

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal class NightEventRenderer {

    private companion object {
        const val WHITE = 0xFFF8F8F8.toInt()
        const val SILVER = 0xFFD8E4F0.toInt()
        const val INK = 0xFF140E0C.toInt()
        const val CREAM = 0xFFFCE0A8.toInt()
        const val GOLD = 0xFFF8B800.toInt()
        const val CORAL = 0xFFFF8A6A.toInt()
        const val RED = 0xFFD82800.toInt()
        const val GREEN = 0xFF58D854.toInt()
        const val BLUE = 0xFF3CBCFC.toInt()
        const val PURPLE = 0xFF8C5AD8.toInt()
        const val DARK_GRAY = 0xFF4A4E58.toInt()
        const val GRAY = 0xFF9AA0A8.toInt()
        const val PI_F = 3.1415927f
        val BAYER = intArrayOf(
            0, 8, 2, 10,
            12, 4, 14, 6,
            3, 11, 1, 9,
            15, 7, 13, 5
        )
    }

    private val fill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isDither = false
    }

    private val evening = EveningEventRenderer()

    fun draw(canvas: Canvas, frame: NightEventFrame?, layer: EggLayer, colors: SceneColors) {
        if (frame == null || frame.event.layer != layer) return
        val t = frame.seconds
        when (frame.event) {
            NightEvent.METEOR -> meteor(canvas, t, colors)
            NightEvent.METEOR_SHOWER -> meteorShower(canvas, t, colors)
            NightEvent.SATELLITE -> satellite(canvas, t)
            NightEvent.MUSK_CAR -> muskCar(canvas, t)
            NightEvent.COMET -> comet(canvas, t, colors)
            NightEvent.UFO -> ufo(canvas, t)
            NightEvent.FIREFLY_HEART -> fireflyHeart(canvas, t, colors)
            NightEvent.DREAM_BUBBLE -> dreamBubble(canvas, t, colors)
            NightEvent.SPARKS_DRAGON -> sparksDragon(canvas, t, colors)
            NightEvent.SKY_LANTERN -> skyLantern(canvas, t, colors)
            NightEvent.PALM_FIREFLIES,
            NightEvent.PALM_STAR,
            NightEvent.ECLIPSE,
            NightEvent.MOON_FISH,
            NightEvent.MOONBOW,
            NightEvent.MILKY_WAY,
            NightEvent.MOON_PATH_WAVE,
            NightEvent.TURTLES,
            NightEvent.PLANKTON,
            NightEvent.SPARK_CONSTELLATION -> evening.drawNight(canvas, frame.event, t, colors)
        }
    }

    private fun meteor(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.METEOR.seconds).coerceIn(0f, 1f)
        val x = (40f + p * 300f).toInt()
        val y = (26f + p * 44f + sin(p * 5f) * 4f).toInt()
        val fade = when {
            p < 0.15f -> (p / 0.15f * 255f).toInt()
            p > 0.8f -> ((1f - p) / 0.2f * 255f).toInt()
            else -> 255
        }
        meteorAt(canvas, x, y, 16, colors, fade.coerceIn(0, 255))
    }

    private fun meteorShower(canvas: Canvas, t: Float, colors: SceneColors) {
        for (i in 0..3) {
            val p = (t - i * 1.25f) / 3.6f
            if (p < 0f || p > 1f) continue
            val x = (24 + i * 72 + p * 170f).toInt()
            val y = (16 + i * 17 + p * 28f).toInt()
            meteorAt(canvas, x, y, 12, colors, 210)
        }
    }

    private fun meteorAt(canvas: Canvas, x: Int, y: Int, length: Int, colors: SceneColors, alpha: Int) {
        for (i in 0 until length) {
            val tx = x - (i * 0.8f).toInt()
            val ty = y - (i * 0.45f).toInt()
            val color = when {
                i < 3 -> colors.star
                i < length / 2 -> colors.glow
                else -> colors.starDim
            }
            px(canvas, tx, ty, alphaColor(color, (alpha - i * 13).coerceAtLeast(0)))
        }
        px(canvas, x, y, colors.star, 2, 2)
        px(canvas, x + 1, y, alphaColor(colors.glow, 120))
        ditherDisc(canvas, x, y, 5, colors.glow, 45)
    }

    private fun satellite(canvas: Canvas, t: Float) {
        val p = (t / NightEvent.SATELLITE.seconds).coerceIn(0f, 1f)
        val x = (-12f + p * 408f).toInt()
        val y = (34f + sin(p * 6f) * 6f).toInt()

        rect(canvas, x - 5, y, 5, 1, SILVER)
        rect(canvas, x, y, 2, 2, SILVER)
        rect(canvas, x + 3, y, 5, 1, SILVER)
        if ((t * 3f).toInt() % 2 == 0) {
            px(canvas, x, y - 1, WHITE, 2, 1)
        }
    }

    private fun muskCar(canvas: Canvas, t: Float) {
        val p = (t / NightEvent.MUSK_CAR.seconds).coerceIn(0f, 1f)
        val x = (-30f + p * 450f).toInt()
        val y = (42f + sin(p * 8f) * 6f).toInt()

        for (i in 0..7) {
            px(
                canvas,
                x - 2 - i,
                y + 2 + (i % 2),
                alphaColor(GOLD, (180 - i * 20).coerceAtLeast(0))
            )
        }

        rect(canvas, x, y, 14, 5, CORAL)
        rect(canvas, x + 3, y - 2, 7, 2, CORAL)
        px(canvas, x + 6, y - 1, WHITE, 2, 2)
        rect(canvas, x + 2, y + 5, 3, 2, INK)
        rect(canvas, x + 9, y + 5, 3, 2, INK)
        px(canvas, x + 13, y + 1, CREAM)
    }

    private fun comet(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.COMET.seconds).coerceIn(0f, 1f)
        val x = (330f - p * 280f).toInt()
        val y = (40f + sin(p * 5f) * 8f).toInt()

        for (i in 0..24) {
            val tx = x + (i * 0.9f).toInt()
            val ty = y - (i * 0.35f).toInt() + (sin(i * 0.4f + p * 4f) * 1f).toInt()
            val color = when {
                i < 8 -> WHITE
                i < 16 -> SILVER
                else -> PURPLE
            }
            px(canvas, tx, ty, alphaColor(color, (150 - i * 5).coerceAtLeast(0)))
        }
        ditherDisc(canvas, x, y, 4, colors.glow, 70)
        px(canvas, x, y, CREAM, 2, 2)
    }

    private fun ufo(canvas: Canvas, t: Float) {
        val p = (t / NightEvent.UFO.seconds).coerceIn(0f, 1f)
        val hover = 140f + sin(p * 2f * PI_F) * 50f
        val x = if (p < 0.7f) hover else hover + ((p - 0.7f) / 0.3f) * 230f
        val y = 48f + sin(p * 4f * PI_F) * 3f
        val ix = x.toInt()
        val iy = y.toInt()

        rect(canvas, ix - 3, iy - 3, 7, 3, BLUE)
        px(canvas, ix - 1, iy - 2, WHITE, 2, 1)
        rect(canvas, ix - 7, iy, 15, 3, SILVER)
        rect(canvas, ix - 9, iy + 2, 19, 1, GRAY)
        rect(canvas, ix - 4, iy + 3, 9, 1, DARK_GRAY)
        if ((t * 3f).toInt() % 2 == 0) {
            px(canvas, ix - 6, iy + 1, RED)
            px(canvas, ix, iy + 1, GREEN)
            px(canvas, ix + 6, iy + 1, GOLD)
        }
    }

    private fun fireflyHeart(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.FIREFLY_HEART.seconds).coerceIn(0f, 1f)
        val points = 12
        for (i in 0 until points) {
            val a = i * 2f * PI_F / points
            val hx = 16f * sin(a) * sin(a) * sin(a)
            val hy = -(13f * cos(a) - 5f * cos(2f * a) - 2f * cos(3f * a) - cos(4f * a))
            val x = 196 + (hx * 1.3f).toInt()
            val y = 176 + (hy * 1.1f).toInt() + (sin(t * 2f + i) * 1.4f).toInt()
            if (i > p * points * 1.3f) continue
            if (((t * 3f).toInt() + i) % 4 == 0) continue
            px(canvas, x, y, alphaColor(colors.glowSoft, 40), 3, 3)
            px(canvas, x, y, colors.glow, 2, 1)
        }
    }

    private fun dreamBubble(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.DREAM_BUBBLE.seconds).coerceIn(0f, 1f)
        val cx = 190
        val cy = (184f - p * 7f).toInt()
        val alpha = when {
            p < 0.15f -> (p / 0.15f * 255f).toInt()
            p > 0.85f -> ((1f - p) / 0.15f * 255f).toInt()
            else -> 255
        }.coerceIn(0, 255)

        ring(canvas, cx, cy, 11, colors.star, alpha)
        if (alpha > 90) {
            rect(canvas, cx - 4, cy - 2, 7, 4, alphaColor(colors.star, alpha))
            px(canvas, cx + 3, cy - 3, alphaColor(colors.star, alpha), 3, 3)
            px(canvas, cx - 3, cy + 2, alphaColor(colors.starDim, alpha))
            px(canvas, cx + 2, cy + 2, alphaColor(colors.starDim, alpha))
            px(canvas, cx + 4, cy - 2, alphaColor(INK, alpha))
        }
        px(canvas, cx - 12, cy + 8, alphaColor(colors.star, alpha / 2), 2, 2)
        px(canvas, cx - 9, cy + 11, alphaColor(colors.star, alpha / 3), 2, 2)
    }

    private fun sparksDragon(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.SPARKS_DRAGON.seconds).coerceIn(0f, 1f)
        for (i in 0..13) {
            val u = i / 13f
            if (u > p * 1.35f) continue
            val x = (204f + u * 26f + sin(u * 7f + t * 4f) * 2f).toInt()
            val y = (200f - u * 24f + sin(u * 4f + t * 3f) * 2f).toInt()
            px(
                canvas,
                x,
                y,
                if (i % 3 == 0) colors.glow else colors.glowSoft,
                2,
                1
            )
            if (i == 8) {
                px(canvas, x - 2, y - 2, colors.glowSoft)
                px(canvas, x + 2, y - 2, colors.glowSoft)
            }
        }
    }

    private fun skyLantern(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.SKY_LANTERN.seconds).coerceIn(0f, 1f)
        val x = (250f + sin(p * 4f) * 8f).toInt()
        val y = (204f - p * 142f).toInt()

        ditherDisc(canvas, x, y, 8, colors.glow, 45)
        rect(canvas, x - 2, y - 3, 5, 7, CREAM)
        rect(canvas, x - 2, y - 3, 5, 1, GOLD)
        rect(canvas, x - 2, y + 3, 5, 1, GOLD)
        px(canvas, x, y, WHITE, 2, 3)
        px(canvas, x, y + 4, alphaColor(colors.glow, 120))
    }

    private fun ring(canvas: Canvas, cx: Int, cy: Int, radius: Int, color: Int, alpha: Int) {
        for (dy in -radius..radius) {
            for (dx in -radius..radius) {
                val distance = sqrt((dx * dx + dy * dy).toFloat())
                if (distance < radius - 1f || distance > radius) continue
                val threshold = BAYER[((dx + cx) and 3) * 4 + ((dy + cy) and 3)] / 16f
                if (threshold < 0.85f) {
                    px(canvas, cx + dx, cy + dy, alphaColor(color, alpha))
                }
            }
        }
    }

    private fun ditherDisc(canvas: Canvas, cx: Int, cy: Int, radius: Int, color: Int, alpha: Int) {
        for (dy in -radius..radius) {
            for (dx in -radius..radius) {
                if (dx * dx + dy * dy > radius * radius) continue
                val threshold = BAYER[((dx + cx) and 3) * 4 + ((dy + cy) and 3)] / 16f
                if (threshold < 0.7f) {
                    px(canvas, cx + dx, cy + dy, alphaColor(color, alpha))
                }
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
