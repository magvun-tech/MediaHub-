package ru.proektor.mediahub.ui.background

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

internal class EveningEventRenderer {

    private companion object {
        const val HORIZON = 116
        const val SEA_BOTTOM = 164
        const val MOON_X = SceneRenderer.MOON_X
        const val MOON_Y = SceneRenderer.MOON_Y
        const val PI_F = 3.1415927f
        const val INK = 0xFF140E0C.toInt()
        const val WHITE = 0xFFF8F8F8.toInt()
        const val CREAM = 0xFFFCE0A8.toInt()
        const val GOLD = 0xFFF8B800.toInt()
        const val GREEN = 0xFF58D854.toInt()
        const val MINT = 0xFF00E436.toInt()
        const val CYAN = 0xFF3CF8F8.toInt()

        val LEAF = PixelSprite.build(
            listOf(
                ".###.",
                "#####",
                ".###."
            ),
            mapOf('#' to 0xFF000000.toInt())
        )

        val TURTLE = PixelSprite.build(
            listOf(
                "..##..",
                ".####.",
                "######",
                ".#..#."
            ),
            mapOf('#' to 0xFF000000.toInt())
        )

        val CONSTELLATION_X = intArrayOf(168, 178, 188, 202, 214, 222, 232)
        val CONSTELLATION_Y = intArrayOf(150, 148, 154, 152, 158, 146, 144)
        val PERCH_X = intArrayOf(10, 48, 370, 332)
        val PERCH_Y = intArrayOf(132, 112, 128, 104)
    }

    private val fill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isDither = false
    }

    private val spritePaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }

    fun drawDay(
        canvas: Canvas,
        egg: EasterEgg,
        t: Float,
        colors: SceneColors,
        sprites: SceneSprites
    ) {
        when (egg) {
            EasterEgg.GUST -> gust(canvas, t, colors)
            EasterEgg.LEAF_FALL -> leafFall(canvas, t)
            EasterEgg.BIRDS_ROOST -> birdsRoost(canvas, t, sprites)
            EasterEgg.GREEN_FLASH -> greenFlash(canvas, t)
            EasterEgg.CLOUD_RAYS -> cloudRays(canvas, t, colors, sprites)
            EasterEgg.SUN_GLINT -> sunGlint(canvas, t, colors)
            EasterEgg.SUN_PATH -> sunPath(canvas, t, colors)
            EasterEgg.BOAT_LANTERN -> boatLantern(canvas, t)
            EasterEgg.POLLEN -> pollen(canvas, t, colors)
            EasterEgg.LIGHTHOUSE -> lighthouse(canvas, t, colors)
            else -> Unit
        }
    }

    fun drawNight(canvas: Canvas, event: NightEvent, t: Float, colors: SceneColors) {
        when (event) {
            NightEvent.PALM_FIREFLIES -> palmFireflies(canvas, t, colors)
            NightEvent.PALM_STAR -> palmStar(canvas, t, colors)
            NightEvent.ECLIPSE -> eclipse(canvas, t, colors)
            NightEvent.MOON_FISH -> moonFish(canvas, t, colors)
            NightEvent.MOONBOW -> moonbow(canvas, t, colors)
            NightEvent.MILKY_WAY -> milkyWay(canvas, t, colors)
            NightEvent.MOON_PATH_WAVE -> moonPathWave(canvas, t, colors)
            NightEvent.TURTLES -> turtles(canvas, t)
            NightEvent.PLANKTON -> plankton(canvas, t)
            NightEvent.SPARK_CONSTELLATION -> sparkConstellation(canvas, t, colors)
            else -> Unit
        }
    }

    private fun gust(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / EasterEgg.GUST.seconds).coerceIn(0f, 1f)
        val strength = sin(p * PI_F)

        for (i in 0..7) {
            val startX = 70 + (i * 47) % 240
            val startY = 170 + (i * 13) % 24
            val x = startX + (p * 54f).toInt() + (sin(p * 5f + i) * 3f).toInt()
            val y = startY + (sin(p * 4f + i * 1.7f) * 2f).toInt()
            val color = if (i % 2 == 0) colors.sandDark else colors.sand
            px(canvas, x, y, tint(color, strength * 0.7f), if (i % 3 == 0) 2 else 1, 1)
        }

        leafDash(
            canvas,
            20 + (p * 70f).toInt(),
            140 + (p * 36f).toInt() + (sin(p * 6f) * 5f).toInt(),
            colors.silhouette,
            strength
        )
        leafDash(
            canvas,
            364 + (p * 20f).toInt(),
            136 + (p * 44f).toInt() + (sin(p * 5f + 1f) * 5f).toInt(),
            colors.silhouette,
            strength
        )
    }

    private fun leafDash(canvas: Canvas, x: Int, y: Int, color: Int, alpha: Float) {
        px(canvas, x, y, tint(color, alpha), 3, 1)
        px(canvas, x + 1, y + 1, tint(color, alpha * 0.8f), 2, 1)
    }

    private fun leafFall(canvas: Canvas, t: Float) {
        val p = (t / EasterEgg.LEAF_FALL.seconds).coerceIn(0f, 1f)
        val x = (338f - p * 16f + sin(p * 7f) * 5f).toInt()
        val y = (112f + p * 82f).toInt()
        LEAF.draw(canvas, x, y)

        if (p > 0.2f) {
            val q = (p - 0.2f) / 0.8f
            val leftX = (43f + q * 12f + sin(q * 6f) * 4f).toInt()
            val leftY = (120f + q * 76f).toInt()
            LEAF.draw(canvas, leftX, leftY)
        }
    }

    private fun birdsRoost(canvas: Canvas, t: Float, sprites: SceneSprites) {
        val p = (t / EasterEgg.BIRDS_ROOST.seconds).coerceIn(0f, 1f)
        val flyOut = ((p - 0.8f) / 0.2f).coerceIn(0f, 1f)

        for (i in 0..3) {
            val q = ((p - i * 0.1f) / 0.28f).coerceIn(0f, 1f)
            val x = (PERCH_X[i] - 36f * (1f - q) - flyOut * 30f).toInt()
            val y = (PERCH_Y[i] - 24f * (1f - q) - flyOut * 26f + sin(q * 8f + i) * 1f).toInt()
            val sprite = if (((t * 7f).toInt() + i) % 2 == 0) sprites.bird1 else sprites.bird2
            spritePaint.alpha = ((1f - flyOut * 0.6f) * 255f).toInt()
            sprite.draw(canvas, x, y, spritePaint)
        }
        spritePaint.alpha = 255
    }

    private fun greenFlash(canvas: Canvas, t: Float) {
        val p = (t / EasterEgg.GREEN_FLASH.seconds).coerceIn(0f, 1f)
        val alpha = when {
            p < 0.2f -> p / 0.2f
            p < 0.55f -> 1f
            p < 0.8f -> 1f - (p - 0.55f) / 0.25f
            else -> 0f
        }
        if (alpha <= 0f) return

        for (dx in -30..30 step 2) {
            val u = dx / 40f
            val y = HORIZON - 2 - (18f * sqrt(1f - u * u)).toInt()
            px(canvas, 210 + dx, y, tint(GREEN, alpha * 0.9f))
            px(canvas, 210 + dx, y - 1, tint(MINT, alpha * 0.45f))
        }
        rect(canvas, 182, HORIZON - 3, 58, 1, tint(GREEN, alpha * 0.35f))
    }

    private fun cloudRays(canvas: Canvas, t: Float, colors: SceneColors, sprites: SceneSprites) {
        val p = (t / EasterEgg.CLOUD_RAYS.seconds).coerceIn(0f, 1f)
        val cloudX = (150f + p * 94f).toInt()
        val occlusion = (1f - abs(cloudX + 8 - 210) / 42f).coerceIn(0f, 1f)
        val alpha = sin(p * PI_F) * occlusion

        if (alpha > 0.03f) {
            for (i in 0..7) {
                val angle = (200f + i * 20f) * PI_F / 180f
                val dx = cos(angle)
                val dy = sin(angle)
                for (step in 0..5) {
                    val r = 18f + step * 4f
                    px(
                        canvas,
                        (210f + dx * r).toInt(),
                        (112f + dy * r).toInt(),
                        tint(colors.glow, alpha * (0.7f - step * 0.1f)),
                        if (step < 2) 2 else 1,
                        1
                    )
                }
            }
        }
        sprites.cloudSmall.draw(canvas, cloudX, 98)
    }

    private fun sunGlint(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / EasterEgg.SUN_GLINT.seconds).coerceIn(0f, 1f)
        val alpha = sin(p * PI_F)
        val x = (206f + sin(p * 9f) * 7f).toInt()
        val y = (124f + p * 30f).toInt()

        px(canvas, x, y, tint(WHITE, alpha), 2, 1)
        for (i in -3..3) {
            val dx = i * 3
            val tone = if (i % 2 == 0) CREAM else colors.glow
            px(canvas, x + dx, y, tint(tone, alpha * (0.7f - abs(i) * 0.12f)))
        }
        px(canvas, x, y - 1, tint(WHITE, alpha * 0.8f))
        px(canvas, x, y - 2, tint(colors.glow, alpha * 0.4f))
    }

    private fun sunPath(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / EasterEgg.SUN_PATH.seconds).coerceIn(0f, 1f)
        val alpha = fade(p, 0.2f, 0.3f)

        for (y in 118..158 step 4) {
            val depth = (y - 118) / 40f
            val spread = 2 + (depth * 8f).toInt()
            val shift = (sin(t * 2.2f + y * 0.25f) * 2f).toInt()
            val center = 206 + shift
            for (i in -spread..spread step 3) {
                if ((i + y) % 2 != 0) continue
                val tone = if ((i / 3) % 2 == 0) WHITE else colors.glow
                px(canvas, center + i, y, tint(tone, alpha * 0.8f), 2, 1)
            }
        }
    }

    private fun boatLantern(canvas: Canvas, t: Float) {
        val p = (t / EasterEgg.BOAT_LANTERN.seconds).coerceIn(0f, 1f)
        val alpha = when {
            p < 0.1f -> p / 0.1f
            p < 0.8f -> 1f
            else -> (1f - p) / 0.2f
        }
        val flicker = if ((t * 6f).toInt() % 3 == 0) 0.7f else 1f

        px(canvas, 103, 104, tint(GOLD, alpha * flicker), 2, 2)
        px(canvas, 103, 103, tint(CREAM, alpha * flicker))
        px(canvas, 104, 105, tint(WHITE, alpha))

        for (i in 0..5) {
            val x = 96 - i * 5 - (p * 10f).toInt()
            val y = 111 + (i % 2)
            px(canvas, x, y, tint(GOLD, alpha * (1f - i * 0.16f)), 2, 1)
        }
    }

    private fun pollen(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / EasterEgg.POLLEN.seconds).coerceIn(0f, 1f)
        val alpha = fade(p, 0.15f, 0.25f)

        for (i in 0..11) {
            val startX = (i * 53 + 17) % SceneRenderer.W
            val startY = 55 + (i * 37) % 120
            val x = startX + (p * 26f).toInt() + (sin(p * 5f + i) * 4f).toInt()
            val y = startY + (p * 6f).toInt() + (sin(p * 4f + i * 1.9f) * 5f).toInt()
            val tone = if (i % 3 == 0) colors.glow else CREAM
            val strength = alpha * (0.5f + 0.5f * hash(i))
            px(canvas, x, y, tint(tone, strength), if (i % 4 == 0) 2 else 1, 1)
        }
    }

    private fun lighthouse(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / EasterEgg.LIGHTHOUSE.seconds).coerceIn(0f, 1f)
        val alpha = fade(p, 0.1f, 0.2f)

        rect(canvas, 274, 107, 2, HORIZON - 107, colors.silhouette)
        px(canvas, 273, 106, colors.silhouette, 4, 1)
        px(canvas, 274, 105, tint(GOLD, alpha), 2, 1)

        val q = ((p - 0.15f) / 0.7f).coerceIn(0f, 1f)
        val angle = (1f - q) * PI_F
        val dx = cos(angle)
        val dy = sin(angle) * 0.25f
        for (step in 0..8) {
            val r = 4f + step * 3f
            px(
                canvas,
                (275f + dx * r).toInt(),
                (106f + dy * r).toInt(),
                tint(CREAM, alpha * 0.5f * (1f - step * 0.1f)),
                if (step < 2) 2 else 1,
                1
            )
        }
    }

    private fun palmFireflies(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.PALM_FIREFLIES.seconds).coerceIn(0f, 1f)
        val alpha = fade(p, 0.1f, 0.2f)
        val gather = (p / 0.45f).coerceIn(0f, 1f)
        val scatter = ((p - 0.7f) / 0.3f).coerceIn(0f, 1f)
        val radius = 16f * (1f - gather) + 4f + scatter * 14f

        for (i in 0..11) {
            val angle = i * 2f * PI_F / 12f + t * 0.3f
            val localRadius = radius + sin(t * 3f + i) * 1.5f
            val x = 20 + (cos(angle) * localRadius).toInt()
            val y = 140 + (sin(angle) * localRadius * 0.6f).toInt()
            val blink = 0.55f + 0.45f * sin(t * 6f + i * 1.3f)
            val strength = alpha * blink.coerceAtLeast(0f)
            val tone = if (i % 3 == 0) colors.glow else colors.fireHot
            if (i % 4 == 0) {
                px(canvas, x - 1, y - 1, tint(tone, strength * 0.35f), 3, 3)
            }
            px(canvas, x, y, tint(tone, strength), if (i % 3 == 0) 2 else 1, 1)
        }
    }

    private fun palmStar(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.PALM_STAR.seconds).coerceIn(0f, 1f)

        if (p < 0.4f) {
            val q = p / 0.4f
            val x = (300f + q * 41f).toInt()
            val y = (18f + q * 92f).toInt()
            for (i in 0..8) {
                val tone = if (i < 3) WHITE else colors.glow
                px(canvas, x - i, y - i * 2, tint(tone, (1f - i / 9f) * 0.8f))
            }
            px(canvas, x, y, tint(WHITE, 1f), 2, 2)
            return
        }

        val alpha = when {
            p < 0.8f -> 1f
            else -> (1f - p) / 0.2f
        }
        val blink = if ((t * 5f).toInt() % 2 == 0) 1f else 0.6f
        px(canvas, 341, 110, tint(WHITE, alpha * blink), 2, 2)
        px(canvas, 340, 110, tint(colors.glow, alpha * 0.4f), 4, 1)
        px(canvas, 341, 109, tint(colors.glow, alpha * 0.4f), 1, 3)
    }

    private fun eclipse(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.ECLIPSE.seconds).coerceIn(0f, 1f)
        val shadowX = (280f + p * 52f).toInt()

        for (dy in -13..13) {
            val half = sqrt((169 - dy * dy).toFloat()).toInt()
            val left = max(MOON_X - half, shadowX - half)
            val right = minOf(MOON_X + half, shadowX + half)
            if (right < left) continue
            rect(canvas, left, MOON_Y + dy, right - left + 1, 1, colors.skyMid)
        }
    }

    private fun moonFish(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.MOON_FISH.seconds).coerceIn(0f, 1f)
        val x = (292f + p * 32f).toInt()
        val y = (150f - sin(p * PI_F) * 18f).toInt()

        rect(canvas, x, y, 5, 2, colors.star)
        px(canvas, x + 5, y - 1, colors.star)
        px(canvas, x + 5, y + 2, colors.starDim)
        rect(canvas, x - 2, y + 1, 2, 2, colors.starDim)
        px(canvas, x + 4, y, INK)

        if (p < 0.15f || p > 0.85f) {
            px(canvas, x - 3, 150, colors.star)
            px(canvas, x + 2, 149, colors.starDim)
            px(canvas, x + 6, 150, colors.star)
        }
    }

    private fun moonbow(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.MOONBOW.seconds).coerceIn(0f, 1f)
        val alpha = fade(p, 0.2f, 0.25f)

        for (i in 0..16) {
            val u = i / 16f
            val x = (40f + u * 160f).toInt()
            val y = (140f - sin(u * PI_F) * 52f).toInt()
            px(canvas, x, y, tint(colors.star, alpha * 0.55f))
            px(canvas, x, y - 1, tint(colors.seaMid, alpha * 0.3f))
        }
    }

    private fun milkyWay(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.MILKY_WAY.seconds).coerceIn(0f, 1f)
        val alpha = fade(p, 0.2f, 0.25f)

        for (i in 0..59) {
            val u = i / 59f
            val spread = (hash(i) - 0.5f) * 16f
            val x = (20f + u * 340f + spread * 0.26f + (hash(i + 100) - 0.5f) * 6f).toInt()
            val y = (112f - u * 90f + spread * 0.96f + (hash(i + 200) - 0.5f) * 4f).toInt()
            val tone = if (i % 5 == 0) colors.star else colors.starDim
            val strength = alpha * (0.4f + 0.5f * hash(i + 300))
            px(canvas, x, y, tint(tone, strength), if (i % 7 == 0) 2 else 1, 1)
        }
    }

    private fun moonPathWave(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.MOON_PATH_WAVE.seconds).coerceIn(0f, 1f)
        val alpha = fade(p, 0.1f, 0.25f)
        val front = 118 + p * 42f

        for (row in 0..2) {
            val y = (front + row * 2f).toInt()
            if (y > SEA_BOTTOM) continue
            val spread = 3 + ((y - 118) / 3f).toInt()
            for (i in 0..4) {
                val dx = -spread + i * spread * 2 / 4
                val width = 2 + (i % 2)
                px(canvas, MOON_X + dx, y, tint(colors.seaMid, alpha * 0.8f), width, 1)
                px(canvas, MOON_X + dx, y + 1, tint(colors.seaLow, alpha * 0.5f), width, 1)
            }
        }
    }

    private fun turtles(canvas: Canvas, t: Float) {
        val p = (t / NightEvent.TURTLES.seconds).coerceIn(0f, 1f)
        val alpha = fade(p, 0.1f, 0.25f)
        spritePaint.alpha = (alpha * 255f).toInt()

        for (i in 0..5) {
            val q = ((p - i * 0.05f) / 0.6f).coerceIn(0f, 1f)
            val x = (268f + i * 9f - q * 7f).toInt()
            val y = (202f - q * 34f).toInt()
            TURTLE.draw(canvas, x, y, spritePaint)
            px(canvas, x - 2, y + 3, tint(0xFF000000.toInt(), alpha * 0.3f), 3, 1)
        }
        spritePaint.alpha = 255
    }

    private fun plankton(canvas: Canvas, t: Float) {
        val p = (t / NightEvent.PLANKTON.seconds).coerceIn(0f, 1f)
        val alpha = fade(p, 0.15f, 0.25f)

        for (i in 0..29) {
            val x = (i * 37 + 13) % SceneRenderer.W
            val y = 158 + (i * 5) % 8
            val blink = 0.55f + 0.45f * sin(p * 7f + i * 0.9f)
            val strength = alpha * (0.45f + 0.55f * blink.coerceAtLeast(0f))
            px(canvas, x, y, tint(CYAN, strength), 2 + (i % 4), 1)
            if (i % 3 == 0) px(canvas, x + 1, y + 2, tint(CYAN, strength * 0.45f), 2, 1)
        }
    }

    private fun sparkConstellation(canvas: Canvas, t: Float, colors: SceneColors) {
        val p = (t / NightEvent.SPARK_CONSTELLATION.seconds).coerceIn(0f, 1f)
        val rise = (p / 0.4f).coerceIn(0f, 1f)
        val fadeOut = ((p - 0.75f) / 0.25f).coerceIn(0f, 1f)
        val alpha = 1f - fadeOut

        for (i in 0..6) {
            val x = (210f + (CONSTELLATION_X[i] - 210f) * rise).toInt()
            val y = (186f + (CONSTELLATION_Y[i] - 186f) * rise + sin(rise * PI_F + i) * 3f).toInt()
            val tone = if (i % 2 == 0) colors.fireHot else colors.glow
            px(canvas, x, y, tint(tone, alpha * if (rise < 1f) 0.8f else 1f), 2, 1)
        }

        if (p > 0.4f) {
            for (i in 0 until 6) {
                dotted(
                    canvas,
                    CONSTELLATION_X[i], CONSTELLATION_Y[i],
                    CONSTELLATION_X[i + 1], CONSTELLATION_Y[i + 1],
                    tint(colors.glow, alpha * 0.35f)
                )
            }
        }
    }

    private fun dotted(
        canvas: Canvas,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        color: Int
    ) {
        val steps = max(abs(x1 - x0), abs(y1 - y0))
        if (steps == 0) {
            px(canvas, x0, y0, color)
            return
        }
        for (step in 0..steps step 2) {
            val t = step / steps.toFloat()
            px(
                canvas,
                (x0 + (x1 - x0) * t).toInt(),
                (y0 + (y1 - y0) * t).toInt(),
                color
            )
        }
    }

    private fun fade(p: Float, inFraction: Float, outFraction: Float): Float = when {
        p < inFraction -> p / inFraction
        p > 1f - outFraction -> (1f - p) / outFraction
        else -> 1f
    }.coerceIn(0f, 1f)

    private fun hash(value: Int): Float {
        var mixed = value * 1103515245 + 12345
        mixed = mixed xor (mixed ushr 16)
        return ((mixed ushr 8) and 0xFF) / 255f
    }

    private fun tint(color: Int, alpha: Float): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255f).toInt() shl 24)

    private fun px(canvas: Canvas, x: Int, y: Int, color: Int, width: Int = 1, height: Int = 1) {
        rect(canvas, x, y, width, height, color)
    }

    private fun rect(canvas: Canvas, x: Int, y: Int, width: Int, height: Int, color: Int) {
        if (width <= 0 || height <= 0 || (color ushr 24) == 0) return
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
