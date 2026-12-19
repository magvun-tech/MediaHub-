package ru.proektor.mediahub.ui.background

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import ru.proektor.mediahub.data.BackgroundTheme
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal class SceneBackdrop {

    private companion object {
        const val W = SceneRenderer.W
        const val H = SceneRenderer.H
        const val HORIZON = 116
        const val SEA_BOTTOM = 164
        const val PI_F = 3.1415927f
        const val MOON_BODY = 0xFFFCE0A8.toInt()
        const val MOON_CRATER = 0xFFAC7C00.toInt()
        const val MOON_HIGHLIGHT = 0xFFF8F8F8.toInt()
        const val MOON_GLOW = 0xFF9878F8.toInt()
        const val MOON_SHADOW = 0xFF281060.toInt()
        const val SUN_LAYER_X = 90
        const val SUN_LAYER_Y = 96
        const val SUN_LAYER_W = 241
        const val SUN_LAYER_H = 20
        const val MOON_HALO = SceneRenderer.MOON_R + 7
        const val MOON_LAYER_SIZE = MOON_HALO * 2 + 1
        const val MOON_LAYER_X = SceneRenderer.MOON_X - MOON_HALO
        const val MOON_LAYER_Y = SceneRenderer.MOON_Y - MOON_HALO
        const val MOON_PATH_X = SceneRenderer.MOON_X - 18
        const val MOON_PATH_Y = 118
        const val MOON_PATH_W = 37
        const val MOON_PATH_H = SEA_BOTTOM - MOON_PATH_Y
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

    private val frondPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        strokeCap = Paint.Cap.BUTT
        isAntiAlias = false
        isDither = false
    }

    data class Layer(val bitmap: Bitmap, val x: Int, val y: Int)

    data class MoonLayers(val moon: Layer, val path: Layer)

    private val cache = HashMap<BackgroundTheme, Bitmap>()
    private val sunLayers = HashMap<BackgroundTheme, Layer>()
    private var moonStep = -1
    private var moonLayers: MoonLayers? = null

    private var palmMask: BooleanArray? = null

    fun palmsMask(): BooleanArray {
        palmMask?.let { return it }
        val layer = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        drawPalms(Canvas(layer), SceneColors.of(BackgroundTheme.DANDY_DAY))
        val pixels = IntArray(W * H)
        layer.getPixels(pixels, 0, W, 0, 0, W, H)
        val mask = BooleanArray(W * H) { (pixels[it] ushr 24) != 0 }
        palmMask = mask
        return mask
    }

    fun bitmap(theme: BackgroundTheme): Bitmap {
        cache[theme]?.let { return it }

        val scene = if (theme == BackgroundTheme.DANDY_DAWN ||
            theme == BackgroundTheme.DANDY_DAY ||
            theme == BackgroundTheme.DANDY_SUNSET ||
            theme == BackgroundTheme.DANDY_NIGHT
        ) {
            theme
        } else {
            BackgroundTheme.DANDY_DAY
        }
        val colors = SceneColors.of(scene)
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawSky(canvas, scene, colors)
        drawSea(canvas, colors)
        drawBeach(canvas, colors)
        drawPalms(canvas, colors)
        cache[theme] = bitmap
        return bitmap
    }

    fun sunLayer(theme: BackgroundTheme): Layer? {
        if (theme != BackgroundTheme.DANDY_DAWN && theme != BackgroundTheme.DANDY_SUNSET) {
            return null
        }
        sunLayers[theme]?.let { return it }
        val bitmap = Bitmap.createBitmap(SUN_LAYER_W, SUN_LAYER_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(-SUN_LAYER_X.toFloat(), -SUN_LAYER_Y.toFloat())
        drawSunsetGlow(canvas, SceneColors.of(theme))
        maskPalms(bitmap, SUN_LAYER_X, SUN_LAYER_Y)
        return Layer(bitmap, SUN_LAYER_X, SUN_LAYER_Y).also { sunLayers[theme] = it }
    }

    fun moonLayers(phase: Float): MoonLayers {
        val step = MoonPhase.step(phase)
        if (step != moonStep || moonLayers == null) {
            moonStep = step
            moonLayers = MoonLayers(buildMoonLayer(phase), buildMoonPathLayer(phase))
        }
        return moonLayers!!
    }

    private fun buildMoonLayer(phase: Float): Layer {
        val bitmap = Bitmap.createBitmap(MOON_LAYER_SIZE, MOON_LAYER_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(-MOON_LAYER_X.toFloat(), -MOON_LAYER_Y.toFloat())
        drawMoon(canvas, phase)
        maskPalms(bitmap, MOON_LAYER_X, MOON_LAYER_Y)
        return Layer(bitmap, MOON_LAYER_X, MOON_LAYER_Y)
    }

    private fun buildMoonPathLayer(phase: Float): Layer {
        val bitmap = Bitmap.createBitmap(MOON_PATH_W, MOON_PATH_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(-MOON_PATH_X.toFloat(), -MOON_PATH_Y.toFloat())
        drawMoonPath(canvas, phase)
        maskPalms(bitmap, MOON_PATH_X, MOON_PATH_Y)
        return Layer(bitmap, MOON_PATH_X, MOON_PATH_Y)
    }

    private fun maskPalms(bitmap: Bitmap, left: Int, top: Int) {
        val mask = palmsMask()
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        var changed = false
        for (row in 0 until height) {
            val gy = top + row
            if (gy !in 0 until H) continue
            val maskRow = gy * W
            val rowStart = row * width
            for (col in 0 until width) {
                val gx = left + col
                if (gx in 0 until W && mask[maskRow + gx]) {
                    pixels[rowStart + col] = 0
                    changed = true
                }
            }
        }
        if (changed) bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    private fun drawSky(
        canvas: Canvas,
        theme: BackgroundTheme,
        colors: SceneColors
    ) {
        if (theme == BackgroundTheme.DANDY_DAY) {
            rect(canvas, 0, 0, W, HORIZON, colors.skyTop)
            for (y in HORIZON - 2 until HORIZON) {
                for (x in 0 until W) {
                    if (((x + y) and 1) == 0) {
                        px(canvas, x, y, colors.skyLow)
                    }
                }
            }
        } else {
            drawBandedGradient(
                canvas, 0, 0, W, HORIZON,
                intArrayOf(
                    colors.skyTop, colors.skyTop,
                    colors.skyMid, colors.skyMid,
                    colors.skyLow, colors.skyLow
                )
            )
        }
    }

    private fun drawMoon(canvas: Canvas, phase: Float) {
        val cx = SceneRenderer.MOON_X
        val cy = SceneRenderer.MOON_Y
        val radius = SceneRenderer.MOON_R
        val halo = radius + 7
        val k = cos(phase * 2f * PI_F)
        val illuminated = (1f - k) * 0.5f
        val waxing = phase < 0.5f
        val glow = 0.15f + illuminated * 0.45f

        for (dy in -halo..halo) {
            for (dx in -halo..halo) {
                val distance = sqrt((dx * dx + dy * dy).toFloat())
                val threshold = BAYER[((dx + cx) and 3) * 4 + ((dy + cy) and 3)] / 16f
                if (distance > radius) {
                    val fall = 1f - (distance - radius) / (halo - radius)
                    if (fall > 0f && threshold < fall * glow) {
                        px(canvas, cx + dx, cy + dy, MOON_GLOW)
                    }
                    continue
                }

                val half = sqrt((radius * radius - dy * dy).toFloat())
                val lit = if (waxing) dx >= k * half else dx <= -k * half
                when {
                    lit -> {
                        if (distance > radius - 1.5f && threshold >= 0.6f) continue
                        px(canvas, cx + dx, cy + dy, moonDetail(dx, dy))
                    }
                    threshold < 0.45f -> px(canvas, cx + dx, cy + dy, MOON_SHADOW)
                }
            }
        }
    }

    private fun moonDetail(dx: Int, dy: Int): Int = when {
        dx in -6..-5 && dy == -6 -> MOON_HIGHLIGHT
        dx == -7 && dy == -5 -> MOON_HIGHLIGHT
        dx in -5..-3 && dy in -3..-2 -> MOON_CRATER
        dx in 2..3 && dy in 1..3 -> MOON_CRATER
        dx in -2..-1 && dy == 5 -> MOON_CRATER
        dx == 4 && dy == -4 -> MOON_CRATER
        dx == -6 && dy == 1 -> MOON_CRATER
        else -> MOON_BODY
    }

    private fun drawMoonPath(canvas: Canvas, phase: Float) {
        val cx = SceneRenderer.MOON_X
        val k = cos(phase * 2f * PI_F)
        val strength = 0.25f + (1f - k) * 0.5f * 0.75f
        val top = 118
        val bottom = SEA_BOTTOM - 1

        for (y in top..bottom) {
            if (rowNoise(y) > strength) continue
            val depth = (y - top).toFloat() / (bottom - top)
            val spread = 2 + (depth * 11f).toInt()
            val sway = (sin(y * 0.9f) * depth * 3f).toInt()
            for (dx in -spread..spread) {
                val fall = 1f - abs(dx).toFloat() / (spread + 1f)
                val threshold = BAYER[((dx + y) and 3) * 4 + ((y + cx) and 3)] / 16f
                if (fall <= threshold) continue
                val color = when {
                    abs(dx) <= 1 -> MOON_HIGHLIGHT
                    abs(dx) <= 3 -> MOON_BODY
                    else -> MOON_GLOW
                }
                px(canvas, cx + dx + sway, y, color)
            }
        }
    }

    private fun rowNoise(y: Int): Float {
        var value = y * 1103515245 + 12345
        value = value xor (value ushr 16)
        return ((value ushr 8) and 0xFF) / 255f
    }

    private fun drawSunsetGlow(canvas: Canvas, colors: SceneColors) {
        val cx = 210
        val cy = HORIZON - 2
        val rx = 40
        val ry = 18

        for (y in (cy - ry).coerceAtLeast(0)..(HORIZON - 1)) {
            val dy = (y - cy).toFloat() / ry
            val inside = 1f - dy * dy
            if (inside <= 0f) continue
            val half = rx * sqrt(inside)
            val inner = half * 0.42f
            rect(
                canvas,
                (cx - inner).toInt(),
                y,
                (inner * 2f).toInt().coerceAtLeast(1),
                1,
                colors.glow
            )
            var x = (cx - half).toInt()
            val end = (cx + half).toInt()
            while (x <= end) {
                if (kotlin.math.abs(x - cx).toFloat() > inner && ((x + y) and 1) == 0) {
                    px(canvas, x, y, colors.glowSoft)
                }
                x++
            }
        }

        val x0 = (cx - 120).coerceAtLeast(0)
        val x1 = (cx + 120).coerceAtMost(W - 1)
        for (y in HORIZON - 7 until HORIZON) {
            val strength = (HORIZON - y) / 7f * 0.65f
            for (x in x0..x1) {
                val fall = 1f - kotlin.math.abs(x - cx).toFloat() / 120f
                if (fall <= 0f) continue
                val threshold = BAYER[(y and 3) * 4 + (x and 3)] / 16f
                if (strength * fall > threshold) {
                    px(canvas, x, y, colors.glowSoft)
                }
            }
        }
    }

    private fun drawSea(canvas: Canvas, colors: SceneColors) {
        drawBandedGradient(
            canvas, 0, HORIZON, W, SEA_BOTTOM - HORIZON,
            intArrayOf(
                colors.seaTop, colors.seaTop,
                colors.seaMid, colors.seaMid,
                colors.seaLow, colors.seaLow
            )
        )

        for (y in HORIZON until HORIZON + 8) {
            for (x in 0 until W) {
                if (((x + y) and 1) == 0) {
                    px(canvas, x, y, colors.seaShadow)
                }
            }
        }

        speckles(canvas, 17, 190, 0, W, HORIZON + 4, SEA_BOTTOM, colors.seaShadow, 1)
        speckles(canvas, 91, 140, 0, W, HORIZON + 4, SEA_BOTTOM, colors.seaLight, 1)

        for (y in intArrayOf(126, 134, 143, 152, 159)) {
            var x = (y * 7) % 30
            while (x < W) {
                val color = if ((y / 5) % 2 == 0) colors.seaLight else colors.seaShadow
                rect(canvas, x, y, 6, 1, color)
                x += 34
            }
        }

        rect(canvas, 0, HORIZON, W, 1, colors.seaShadow)
    }

    private fun drawBeach(canvas: Canvas, colors: SceneColors) {
        rect(canvas, 0, SEA_BOTTOM, W, H - SEA_BOTTOM, colors.sandDark)

        for (x in 0 until W) {
            val front = 182 +
                (sin(x * 0.035f + 0.8f) * 3f).toInt() +
                (sin(x * 0.017f) * 5f).toInt()
            rect(canvas, x, front, 1, H - front, colors.sand)
            rect(canvas, x, front, 1, 1 + (x and 1), colors.sandShadow)
        }

        for (x in 0 until W) {
            val back = 170 +
                (sin(x * 0.045f) * 4f).toInt() +
                (sin(x * 0.011f + 1.7f) * 6f).toInt()
            px(canvas, x, back.coerceIn(SEA_BOTTOM, H - 1), colors.sandShadow)
        }

        for (x in 0 until W) {
            val y = SEA_BOTTOM + (sin(x * 0.09f) * 2f).toInt()
            if ((x + y) % 3 != 0) {
                px(canvas, x, y, colors.wave)
            }
            px(canvas, x, y + 1, colors.sandShadow)
        }

        speckles(canvas, 33, 210, 0, W, 168, 214, colors.sandShadow, 2)
        speckles(canvas, 71, 90, 0, W, 168, 214, colors.sandDark, 2)

        for (x in 0 until W) {
            val top = 210 + (sin(x * 0.05f + 2.1f) * 2f).toInt()
            rect(canvas, x, top, 1, H - top, colors.silhouette)
        }
    }

    private fun drawPalms(canvas: Canvas, colors: SceneColors) {
        drawPalm(canvas, colors, 0, 198, 42, 8, false, true)
        drawPalm(canvas, colors, 8, 214, 74, 12, false, true)
        drawPalm(canvas, colors, 36, 216, 96, 7, false, false)

        drawPalm(canvas, colors, W, 198, 44, -8, true, true)
        drawPalm(canvas, colors, W - 8, 214, 78, -12, true, true)
        drawPalm(canvas, colors, 348, 216, 104, -7, true, false)
    }

    private fun drawPalm(
        canvas: Canvas,
        colors: SceneColors,
        baseX: Int,
        baseY: Int,
        height: Int,
        lean: Int,
        flip: Boolean,
        back: Boolean
    ) {
        val crownX = baseX + lean
        val crownY = baseY - height
        val frondColor = colors.silhouette
        val trunkHighlight = if (back) colors.sandShadow else colors.trunk

        val steps = height.coerceAtLeast(1)
        val ctrlX = baseX + lean * 0.15f
        val ctrlY = baseY - height * 0.55f

        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val mt = 1f - t
            val x = mt * mt * baseX + 2f * mt * t * ctrlX + t * t * crownX
            val y = mt * mt * baseY + 2f * mt * t * ctrlY + t * t * crownY
            rect(canvas, x.toInt(), y.toInt(), 2, 2, colors.silhouette)
            if (i % 3 == 0) {
                px(canvas, x.toInt() + 1, y.toInt(), trunkHighlight)
            }
        }

        val angles = floatArrayOf(190f, 212f, 235f, 258f, 281f, 304f, 328f, 350f)
        val lengthBase = height * 0.4f
        frondPaint.color = frondColor

        angles.forEachIndexed { index, angle ->
            val a = (angle + if (back) 4f else 0f) * PI_F / 180f
            var dx = cos(a)
            val dy = sin(a)
            if (flip) dx = -dx

            val length = lengthBase * (0.78f + (index % 3) * 0.1f)
            val tipX = crownX + dx * length
            val tipY = crownY + dy * length * 0.55f + 10f
            val curveX = crownX + dx * length * 0.6f
            val curveY = crownY + dy * length * 0.35f - 5f

            for (step in 0..30) {
                val t = step / 30f
                val mt = 1f - t
                val x = mt * mt * crownX + 2f * mt * t * curveX + t * t * tipX
                val y = mt * mt * crownY + 2f * mt * t * curveY + t * t * tipY

                val tangentX = 2f * mt * (curveX - crownX) + 2f * t * (tipX - curveX)
                val tangentY = 2f * mt * (curveY - crownY) + 2f * t * (tipY - curveY)
                val norm = sqrt(tangentX * tangentX + tangentY * tangentY)
                if (norm > 0f) {
                    val nx = -tangentY / norm
                    val ny = tangentX / norm
                    val half = 0.5f + 2.7f * sin(PI_F * t)
                    canvas.drawLine(
                        x + nx * half,
                        y + ny * half,
                        x - nx * half,
                        y - ny * half,
                        frondPaint
                    )
                }
            }
        }

        px(canvas, crownX - 2, crownY + 1, colors.silhouette, 2, 2)
        px(canvas, crownX + 1, crownY + 2, colors.silhouette, 2, 2)
    }

    private fun drawBandedGradient(
        canvas: Canvas,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        stops: IntArray
    ) {
        if (width <= 0 || height <= 0 || stops.isEmpty()) return
        if (stops.size == 1) {
            rect(canvas, x, y, width, height, stops[0])
            return
        }

        var previous = bandColor(0, height, stops)
        for (row in 0 until height) {
            val color = bandColor(row, height, stops)
            if (row > 0 && color != previous) {
                for (column in 0 until width) {
                    fill.color = if (((column + row) and 1) == 0) previous else color
                    canvas.drawRect(
                        (x + column).toFloat(),
                        (y + row).toFloat(),
                        (x + column + 1).toFloat(),
                        (y + row + 1).toFloat(),
                        fill
                    )
                }
            } else {
                fill.color = color
                canvas.drawRect(
                    x.toFloat(),
                    (y + row).toFloat(),
                    (x + width).toFloat(),
                    (y + row + 1).toFloat(),
                    fill
                )
            }
            previous = color
        }
    }

    private fun bandColor(row: Int, height: Int, stops: IntArray): Int {
        val index = (row * stops.size / height).coerceAtMost(stops.size - 1)
        return stops[index]
    }

    private fun speckles(
        canvas: Canvas,
        seed: Int,
        count: Int,
        x0: Int,
        x1: Int,
        y0: Int,
        y1: Int,
        color: Int,
        maxWidth: Int
    ) {
        if (x1 <= x0 || y1 <= y0) return
        var state = seed
        repeat(count) {
            state = state * 1664525 + 1013904223
            val x = x0 + ((state ushr 8) % (x1 - x0))
            state = state * 1664525 + 1013904223
            val y = y0 + ((state ushr 8) % (y1 - y0))
            val width = 1 + ((state ushr 16) % maxWidth.coerceAtLeast(1))
            px(canvas, x, y, color, width, 1)
        }
    }

    private fun px(canvas: Canvas, x: Int, y: Int, color: Int, width: Int = 1, height: Int = 1) {
        rect(canvas, x, y, width, height, color)
    }

    private fun rect(canvas: Canvas, x: Int, y: Int, width: Int, height: Int, color: Int) {
        if (width <= 0 || height <= 0) return
        if (x >= W || y >= H || x + width <= 0 || y + height <= 0) return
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
