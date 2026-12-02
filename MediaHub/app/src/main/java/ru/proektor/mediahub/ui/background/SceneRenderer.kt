package ru.proektor.mediahub.ui.background

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.BeachActivity
import kotlin.math.cos
import kotlin.math.sin

internal class SceneRenderer(
    private val backdrop: SceneBackdrop = SceneBackdrop()
) {

    companion object {
        const val W = 384
        const val H = 216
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

    private val path = Path()
    private val couple = DandyCoupleRenderer()
    private val eggs = EasterEggDirector()
    private val eggArt = EasterEggRenderer()
    private val nightEggs = NightEventDirector()
    private val nightArt = NightEventRenderer()
    private var theme: BackgroundTheme = BackgroundTheme.DARK
    private var colors: SceneColors = SceneColors.of(BackgroundTheme.DANDY_DAY)
    private var base: Bitmap? = null
    private var sprites: SceneSprites? = null
    private var clouds: List<Cloud> = emptyList()
    private val stars = IntArray(STAR_COUNT * 3)

    init {
        buildStars()
    }

    fun prepare(theme: BackgroundTheme) {
        eggs.prepare(theme)
        nightEggs.prepare(theme)
        if (theme == BackgroundTheme.DARK) {
            this.theme = theme
            base = null
            sprites = null
            clouds = emptyList()
            return
        }
        if (theme == this.theme && base != null) return

        this.theme = theme
        colors = SceneColors.of(theme)

        base = backdrop.bitmap(theme)

        val bank = SceneSprites(colors)
        sprites = bank
        clouds = if (theme == BackgroundTheme.DANDY_NIGHT) {
            emptyList()
        } else {
            listOf(
                Cloud(bank.cloudHuge, 24, 18, 1.7f),
                Cloud(bank.cloudSmall, 150, 48, 4.2f),
                Cloud(bank.cloudBig, 250, 66, 1.5f),
                Cloud(bank.cloudHuge, 300, 38, 2.2f)
            )
        }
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
        val bitmap = base ?: return
        canvas.drawBitmap(bitmap, 0f, 0f, bitmapPaint)

        val bank = sprites ?: return
        val time = timeMs / 1000f
        val isNight = theme == BackgroundTheme.DANDY_NIGHT
        val egg = if (allowEggs && !isNight) eggs.frame(clockMs, activity) else null
        val night = if (allowEggs && isNight) nightEggs.frame(clockMs, activity) else null

        if (!isNight) drawClouds(canvas, time)
        eggArt.draw(canvas, egg, EggLayer.SKY, colors)
        drawBirds(canvas, bank, time)
        if (isNight) {
            drawStars(canvas, time)
            nightArt.draw(canvas, night, EggLayer.SKY, colors)
        }
        drawSeaShimmer(canvas, timeMs, time)
        eggArt.draw(canvas, egg, EggLayer.SEA, colors)
        nightArt.draw(canvas, night, EggLayer.SEA, colors)
        if (!isNight) drawBoat(canvas, bank, time)
        eggArt.draw(canvas, egg, EggLayer.BACK, colors)
        nightArt.draw(canvas, night, EggLayer.BACK, colors)

        if (isNight) {
            drawTent(canvas, 118, 195)
        }
        couple.draw(canvas, activity, time, colors, bank)

        eggArt.draw(canvas, egg, EggLayer.FRONT, colors)
        nightArt.draw(canvas, night, EggLayer.FRONT, colors)
        if (isNight) drawFireflies(canvas, time)
    }

    private fun drawClouds(canvas: Canvas, time: Float) {
        clouds.forEach { cloud ->
            val span = (W + cloud.sprite.width).toFloat()
            val x = ((cloud.startX + time * cloud.speed) % span) - cloud.sprite.width
            if (x < W) {
                cloud.sprite.draw(canvas, x.toInt(), cloud.y)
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
                rect(canvas, x, y, length, 1, color)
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

    private fun drawStars(canvas: Canvas, time: Float) {
        val phase = ((time * 1000f).toLong() / 700L % 3L).toInt()
        for (i in 0 until STAR_COUNT) {
            val group = stars[i * 3 + 2]
            if (group != 0 && group != phase + 1) continue
            val color = if (group == 0 && i % 3 != 0) colors.starDim else colors.star
            val size = if (group == 0 && i % 7 != 0) 1 else 2
            px(canvas, stars[i * 3], stars[i * 3 + 1], color, size, 1)
        }
    }

    private fun drawFireflies(canvas: Canvas, time: Float) {
        for (i in 0 until 6) {
            val baseX = 140 + (i * 41) % 150
            val baseY = 168 + (i * 17) % 32
            val x = baseX + (sin(time * 0.6f + i) * 7f).toInt()
            val y = baseY + (cos(time * 0.45f + i * 1.7f) * 4f).toInt()
            if (((time * 2f).toInt() + i) % 4 != 0) {
                px(canvas, x, y, colors.fireHot, if (i % 2 == 0) 2 else 1, 1)
            }
        }
    }

    private fun drawTent(canvas: Canvas, x: Int, y: Int) {
        path.reset()
        path.moveTo(x.toFloat(), (y + 18).toFloat())
        path.lineTo((x + 14).toFloat(), y.toFloat())
        path.lineTo((x + 28).toFloat(), (y + 18).toFloat())
        path.close()
        fill.color = colors.silhouette
        canvas.drawPath(path, fill)

        path.reset()
        path.moveTo((x + 10).toFloat(), (y + 18).toFloat())
        path.lineTo((x + 14).toFloat(), (y + 8).toFloat())
        path.lineTo((x + 18).toFloat(), (y + 18).toFloat())
        path.close()
        fill.color = colors.sandDark
        canvas.drawPath(path, fill)
    }

    private fun buildStars() {
        var seed = 0x51ED
        for (i in 0 until STAR_COUNT) {
            seed = seed * 1664525 + 1013904223
            stars[i * 3] = 8 + ((seed ushr 8) % (W - 16))
            seed = seed * 1664525 + 1013904223
            stars[i * 3 + 1] = 8 + ((seed ushr 8) % (HORIZON - 28))
            stars[i * 3 + 2] = i and 3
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
