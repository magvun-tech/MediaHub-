package ru.proektor.mediahub.ui.background

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.BeachActivity
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal class SceneRenderer(
    private val backdrop: SceneBackdrop = SceneBackdrop()
) {

    companion object {
        const val W = 384
        const val H = 216
        const val MOON_X = 306
        const val MOON_Y = 58
        const val MOON_R = 12
        private const val HORIZON = 116
        private const val STAR_COUNT = 120
    }

    private data class Cloud(
        val sprite: PixelSprite,
        val startX: Int,
        val y: Int,
        val speed: Float
    )

    private val fill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isDither = false
    }

    private val bitmapPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }

    private val blendPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }

    private val bodyPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }

    private val cloudPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }

    private val path = Path()
    private val couple = DandyCoupleRenderer()
    private val eggs = EasterEggDirector()
    private val eggArt = EasterEggRenderer()
    private val nightEggs = NightEventDirector()
    private val nightArt = NightEventRenderer()
    private val constellations = ConstellationDirector()
    private val constellationArt = ConstellationRenderer()
    private var theme: BackgroundTheme = BackgroundTheme.DARK
    private var colors: SceneColors = SceneColors.of(BackgroundTheme.DANDY_DAY)
    private var light = SceneLight(
        BackgroundTheme.DARK,
        BackgroundTheme.DARK,
        0f
    )
    private var baseFrom: Bitmap? = null
    private var baseTo: Bitmap? = null
    private var blend = 0f
    private var baseFromTheme = BackgroundTheme.DARK
    private var baseToTheme = BackgroundTheme.DARK
    private var sprites: SceneSprites? = null
    private var clouds: List<Cloud> = emptyList()
    private var palms: BooleanArray? = null
    private var moonPhase = 0f
    private val stars = IntArray(STAR_COUNT * 3)

    init {
        buildStars()
    }

    fun setLight(next: SceneLight) {
        light = next
    }

    fun prepare(theme: BackgroundTheme) {
        eggs.prepare(theme)
        nightEggs.prepare(theme)
        constellations.prepare(theme)
        if (theme == BackgroundTheme.DARK) {
            this.theme = theme
            baseFrom = null
            baseTo = null
            sprites = null
            clouds = emptyList()
            return
        }

        val from = if (light.from == BackgroundTheme.DARK) theme else light.from
        val to = if (light.to == BackgroundTheme.DARK) theme else light.to
        blend = if (from == to) 0f else light.amount.coerceIn(0f, 1f)

        moonPhase = MoonPhase.fraction(System.currentTimeMillis())
        if (theme == this.theme && baseFrom != null &&
            from == baseFromTheme && to == baseToTheme
        ) {
            return
        }

        this.theme = theme
        baseFromTheme = from
        baseToTheme = to
        colors = SceneColors.of(theme)

        val fromBitmap = backdrop.bitmap(from)
        baseFrom = fromBitmap
        baseTo = if (to == from) fromBitmap else backdrop.bitmap(to)
        palms = backdrop.palmsMask()

        val bank = SceneSprites(colors)
        sprites = bank
        clouds = listOf(
            Cloud(bank.cloudHuge, 24, 18, 1.7f),
            Cloud(bank.cloudSmall, 150, 48, 4.2f),
            Cloud(bank.cloudBig, 250, 66, 1.5f),
            Cloud(bank.cloudHuge, 300, 38, 2.2f)
        )
    }

    fun render(
        canvas: Canvas,
        theme: BackgroundTheme,
        activity: BeachActivity,
        timeMs: Long,
        clockMs: Long,
        allowEggs: Boolean = true
    ) {
        prepare(theme)
        if (theme == BackgroundTheme.DARK) return
        val bitmap = baseFrom ?: return
        canvas.drawBitmap(bitmap, 0f, 0f, bitmapPaint)
        val target = baseTo
        if (target != null && target !== bitmap && blend > 0f) {
            blendPaint.alpha = (blend * 255f).toInt().coerceIn(0, 255)
            canvas.drawBitmap(target, 0f, 0f, blendPaint)
        }

        val from = if (light.from == BackgroundTheme.DARK) theme else light.from
        val to = if (light.to == BackgroundTheme.DARK) theme else light.to
        val amount = if (from == to) 0f else light.amount.coerceIn(0f, 1f)
        val (sunAlpha, moonAlpha) = bodyAlphas(from, to, amount)
        if (sunAlpha > 0f) drawSun(canvas, from, to, sunAlpha)
        if (moonAlpha > 0f) drawMoon(canvas, moonAlpha)

        val bank = sprites ?: return
        val time = timeMs / 1000f
        val nightWeight = light.nightWeight()
        val isNight = theme == BackgroundTheme.DANDY_NIGHT
        val egg = if (allowEggs && !isNight) eggs.frame(clockMs, activity) else null
        val night = if (allowEggs && isNight) nightEggs.frame(clockMs, activity) else null
        val constellation = if (allowEggs && isNight) constellations.frame(clockMs, activity) else null

        if (nightWeight < 1f) drawClouds(canvas, time, 1f - nightWeight)
        eggArt.draw(canvas, egg, EggLayer.SKY, colors, bank)
        drawBirds(canvas, bank, time)
        if (nightWeight > 0f) drawStars(canvas, time, nightWeight)
        if (isNight) {
            constellationArt.draw(canvas, constellation, colors, nightWeight)
            nightArt.draw(canvas, night, EggLayer.SKY, colors)
        }
        drawSeaShimmer(canvas, timeMs, time)
        if (moonAlpha > 0f) drawMoonSparkles(canvas, timeMs, time, moonAlpha)
        eggArt.draw(canvas, egg, EggLayer.SEA, colors, bank)
        nightArt.draw(canvas, night, EggLayer.SEA, colors)
        if (!isNight) drawBoat(canvas, bank, time)
        eggArt.draw(canvas, egg, EggLayer.BACK, colors, bank)
        nightArt.draw(canvas, night, EggLayer.BACK, colors)

        if (nightWeight > 0f) {
            drawTent(canvas, 118, DandyCoupleRenderer.GROUND, nightWeight)
        }
        couple.draw(canvas, activity, time, colors, bank)

        eggArt.draw(canvas, egg, EggLayer.FRONT, colors, bank)
        nightArt.draw(canvas, night, EggLayer.FRONT, colors)
        if (nightWeight > 0f) drawFireflies(canvas, time, nightWeight)
    }

    private fun bodyAlphas(
        from: BackgroundTheme,
        to: BackgroundTheme,
        amount: Float
    ): Pair<Float, Float> {
        if (from == to) {
            val sun = if (isSunScene(from)) 1f else 0f
            val moon = if (from == BackgroundTheme.DANDY_NIGHT) 1f else 0f
            return sun to moon
        }
        val sunFrom = isSunScene(from)
        val sunTo = isSunScene(to)
        val moonFrom = from == BackgroundTheme.DANDY_NIGHT
        val moonTo = to == BackgroundTheme.DANDY_NIGHT
        if (sunFrom && moonTo) {
            return (1f - 2f * amount).coerceAtLeast(0f) to
                (2f * amount - 1f).coerceAtLeast(0f)
        }
        if (moonFrom && sunTo) {
            return (2f * amount - 1f).coerceAtLeast(0f) to
                (1f - 2f * amount).coerceAtLeast(0f)
        }
        val sun = when {
            sunFrom && sunTo -> 1f
            sunFrom -> 1f - amount
            sunTo -> amount
            else -> 0f
        }
        val moon = when {
            moonFrom && moonTo -> 1f
            moonFrom -> 1f - amount
            moonTo -> amount
            else -> 0f
        }
        return sun to moon
    }

    private fun isSunScene(theme: BackgroundTheme): Boolean =
        theme == BackgroundTheme.DANDY_DAWN || theme == BackgroundTheme.DANDY_SUNSET

    private fun drawSun(
        canvas: Canvas,
        from: BackgroundTheme,
        to: BackgroundTheme,
        alpha: Float
    ) {
        val theme = if (isSunScene(from)) from else to
        val layer = backdrop.sunLayer(theme) ?: return
        bodyPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawBitmap(layer.bitmap, layer.x.toFloat(), layer.y.toFloat(), bodyPaint)
        bodyPaint.alpha = 255
    }

    private fun drawMoon(canvas: Canvas, alpha: Float) {
        val layers = backdrop.moonLayers(moonPhase)
        bodyPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawBitmap(layers.path.bitmap, layers.path.x.toFloat(), layers.path.y.toFloat(), bodyPaint)
        canvas.drawBitmap(layers.moon.bitmap, layers.moon.x.toFloat(), layers.moon.y.toFloat(), bodyPaint)
        bodyPaint.alpha = 255
    }

    private fun drawClouds(canvas: Canvas, time: Float, alpha: Float) {
        if (alpha <= 0f) return
        cloudPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        clouds.forEach { cloud ->
            val span = (W + cloud.sprite.width).toFloat()
            val x = ((cloud.startX + time * cloud.speed) % span) - cloud.sprite.width
            if (x < W) {
                cloud.sprite.draw(canvas, x.toInt(), cloud.y, cloudPaint)
            }
        }
    }

    private fun drawBirds(canvas: Canvas, bank: SceneSprites, time: Float) {
        drawBird(canvas, bank, time, 24f, 0f, 34)
        drawBird(canvas, bank, time, 33f, 12f, 52)
    }

    private fun drawBird(
        canvas: Canvas,
        bank: SceneSprites,
        time: Float,
        period: Float,
        offset: Float,
        y: Int
    ) {
        val phase = (time + offset) % period
        val duration = 12f
        if (phase > duration) return
        val x = -18f + phase / duration * (W + 36f)
        val frame = ((time * 1000f / 180f).toInt() % 2)
        val sprite = if (frame == 0) bank.bird1 else bank.bird2
        val bob = (sin(time * 1.6f + offset) * 2f).toInt()
        sprite.draw(canvas, x.toInt(), y + bob)
    }

    private fun drawBoat(canvas: Canvas, bank: SceneSprites, time: Float) {
        val bob = (sin(time * 0.8f) * 1.4f).toInt()
        bank.boat.draw(canvas, 96, 102 + bob)
    }

    private fun drawSeaShimmer(canvas: Canvas, timeMs: Long, time: Float) {
        val rows = intArrayOf(122, 129, 137, 146, 155, 160)
        val travelled = timeMs * 9L / 1000L

        rows.forEachIndexed { index, y ->
            val color = if (index % 2 == 0) colors.seaLight else colors.wave
            val spacing = 42 + index * 5
            val length = 5 + (index % 3) * 3
            val shift = ((travelled + index * 11L) % spacing).toInt()
            var x = shift - spacing
            while (x < W) {
                drawWaterDash(canvas, x, y, length, color)
                x += spacing
            }
        }

        if (theme == BackgroundTheme.DANDY_SUNSET || theme == BackgroundTheme.DANDY_DAWN) {
            for (y in 118..158 step 3) {
                val shift = (sin(time * 2f + y * 0.2f) * 4f).toInt()
                val length = 4 + y % 5
                rect(canvas, 206 + shift - length / 2, y, length, 1, colors.glow)
            }
        }
    }

    private fun drawWaterDash(canvas: Canvas, x: Int, y: Int, length: Int, color: Int) {
        val mask = palms
        if (mask == null) {
            rect(canvas, x, y, length, 1, color)
            return
        }
        for (i in 0 until length) {
            val px = x + i
            if (px < 0 || px >= W || mask[y * W + px]) continue
            rect(canvas, px, y, 1, 1, color)
        }
    }

    private fun drawMoonSparkles(canvas: Canvas, timeMs: Long, time: Float, weight: Float) {
        val cx = MOON_X
        val alpha = (weight * 255f).toInt().coerceIn(0, 255)
        for (i in 0 until 8) {
            val y = 122 + (i * 5) % 40
            if ((timeMs / 220L + i) % 4L != 0L) continue
            val drift = sin(time * 1.3f + i * 1.9f) * (1.5f + i * 0.4f)
            val width = if (i % 3 == 0) 3 else 2
            drawWaterDash(canvas, cx + drift.toInt(), y, width, alphaColor(colors.star, alpha))
        }
    }

    private fun drawStars(canvas: Canvas, time: Float, alpha: Float) {
        if (alpha <= 0f) return
        val strength = (alpha * 255f).toInt().coerceIn(0, 255)
        val phase = ((time * 1000f).toLong() / 700L % 3L).toInt()
        for (i in 0 until STAR_COUNT) {
            val group = stars[i * 3 + 2]
            if (group != 0 && group != phase + 1) continue
            val color = if (group == 0 && i % 3 != 0) colors.starDim else colors.star
            val size = if (group == 0 && i % 7 != 0) 1 else 2
            px(canvas, stars[i * 3], stars[i * 3 + 1], alphaColor(color, strength), size, 1)
        }
    }

    private fun drawFireflies(canvas: Canvas, time: Float, weight: Float) {
        val alpha = (weight * 255f).toInt().coerceIn(0, 255)
        for (i in 0 until 6) {
            val baseX = 140 + (i * 41) % 150
            val baseY = 168 + (i * 17) % 32
            val x = baseX + (sin(time * 0.6f + i) * 7f).toInt()
            val y = baseY + (cos(time * 0.45f + i * 1.7f) * 4f).toInt()
            if (((time * 2f).toInt() + i) % 4 != 0) {
                px(canvas, x, y, alphaColor(colors.fireHot, alpha), if (i % 2 == 0) 2 else 1, 1)
            }
        }
    }

    private fun drawTent(canvas: Canvas, x: Int, baseY: Int, weight: Float) {
        val alpha = (weight * 255f).toInt().coerceIn(0, 255)
        path.reset()
        path.moveTo(x.toFloat(), baseY.toFloat())
        path.lineTo((x + 14).toFloat(), (baseY - 18).toFloat())
        path.lineTo((x + 28).toFloat(), baseY.toFloat())
        path.close()
        fill.color = alphaColor(colors.silhouette, alpha)
        canvas.drawPath(path, fill)

        path.reset()
        path.moveTo((x + 10).toFloat(), baseY.toFloat())
        path.lineTo((x + 14).toFloat(), (baseY - 10).toFloat())
        path.lineTo((x + 18).toFloat(), baseY.toFloat())
        path.close()
        fill.color = alphaColor(colors.sandDark, alpha)
        canvas.drawPath(path, fill)
    }

    private fun buildStars() {
        var seed = 0x51ED
        for (i in 0 until STAR_COUNT) {
            var x: Int
            var y: Int
            do {
                seed = seed * 1664525 + 1013904223
                x = 8 + ((seed ushr 8) % (W - 16))
                seed = seed * 1664525 + 1013904223
                y = 8 + ((seed ushr 8) % (HORIZON - 28))
            } while (nearMoon(x, y))
            stars[i * 3] = x
            stars[i * 3 + 1] = y
            stars[i * 3 + 2] = i and 3
        }
    }

    private fun nearMoon(x: Int, y: Int): Boolean =
        abs(x - MOON_X) <= MOON_R + 6 && abs(y - MOON_Y) <= MOON_R + 6

    private fun alphaColor(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)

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
