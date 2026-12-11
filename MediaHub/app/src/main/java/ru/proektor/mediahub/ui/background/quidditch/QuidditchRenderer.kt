package ru.proektor.mediahub.ui.background.quidditch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import ru.proektor.mediahub.ui.background.MoonPhase
import ru.proektor.mediahub.ui.background.PixelSprite
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal class QuidditchRenderer {

    private companion object {
        const val W = 384
        const val H = 216
        const val FAR_Y = 120
        const val NEAR_Y = 182
        const val CX = 192
        const val PERIOD = 96f

        const val STAND_DARK = 0x46301C
        const val SEAT = 0x6E4A2E
        const val SEAT_DARK = 0x5E3E26
        const val GRASS_DARK = 0x3A7032
        const val GRASS = 0x4A8A3C
        const val GRASS_LIGHT = 0x569A46
        const val LINE = 0xE8E4D4
        const val GOLD = 0xE8C24A
        const val GOLD_DARK = 0x8A6A20
        const val GOLD_HI = 0xFFE9A0
        const val WOOD = 0x6E4A2E
        const val WOOD_LIGHT = 0x8E6440
        const val WOOD_DARK = 0x3A2414

        const val MOON_R = 11
        const val MOON_HALO = 17
        const val STAR_COUNT = 80

        val CROWD_COLORS = intArrayOf(0xA82A38, 0xE8C24A, 0x2E6E46, 0xC8D0D8, 0x3A5A9E, 0xD8B43A)
        val CROWD_MUTED = intArrayOf(0x2E2E3A, 0x3A3A48, 0x46424E, 0x33303C)

        val SCARLET = mapOf(
            'k' to 0x1A1018, 's' to 0xE8B98E, 'r' to 0xA82A38, 'R' to 0x7A1A26,
            'g' to 0xE8C24A, 'b' to 0x8A5A2E, 'd' to 0x4E3418, 'B' to 0xD8B878,
            'h' to 0x3A2414, 'o' to 0x2A1A12, 'O' to 0x4A3424, 't' to 0x5A4030,
            'C' to 0xB89A58
        )
        val GREEN = mapOf(
            'k' to 0x101A14, 's' to 0xE8B98E, 'r' to 0x2E6E46, 'R' to 0x1E4A2E,
            'g' to 0xC8D0D8, 'b' to 0x8A5A2E, 'd' to 0x4E3418, 'B' to 0xD8B878,
            'h' to 0x3A2414, 'o' to 0x2A1A12, 'O' to 0x4A3424, 't' to 0x5A4030,
            'C' to 0xB89A58
        )
        val SEEKER = mapOf(
            'k' to 0x1A1410, 's' to 0xE8B98E, 'r' to 0xE8C24A, 'R' to 0xA88A28,
            'g' to 0xFFFFFF, 'b' to 0x8A5A2E, 'd' to 0x4E3418, 'B' to 0xD8B878,
            'h' to 0x3A2414, 'o' to 0x2A1A12, 'O' to 0x4A3424, 't' to 0x5A4030,
            'C' to 0xB89A58
        )

        val RIDER_A = listOf(
            "..............kkk.......",
            ".............khhhk......",
            ".............khsssk.....",
            ".............kskssk.....",
            ".............ksssk......",
            "..........ggkRrrrk......",
            "........ggkRrrrrrrk.....",
            "........gkRrrrrrrrrk....",
            "........kRRrrrrrrrkssk..",
            ".......kRttrrrrrksssk...",
            ".....koOktRRRRrrkssk....",
            "BBBBBBddbbbbbbbbbssbbbbg",
            "BBBBBBdddddddddddddddddd",
            "BBBBBC..................",
            ".BBBC...................",
            "..BB...................."
        )
        val RIDER_B = listOf(
            "..............kkk.......",
            ".............khhhk......",
            ".............khsssk.....",
            ".............kskssk.....",
            ".............ksssk......",
            "..........ggkRrrrk......",
            "........ggkRrrrrrrk.....",
            ".......ggkRrrrrrrrrk....",
            ".......gkRRrrrrrrrkssk..",
            ".......kRttrrrrrksssk...",
            ".....koOktRRRRrrkssk....",
            "BBBBBBddbbbbbbbbbssbbbbg",
            "BBBBBBdddddddddddddddddd",
            "BBBBBC..................",
            ".BBBC...................",
            "..BB...................."
        )

        val CLOUD_SMALL = listOf(
            "..####..",
            ".######.",
            "########",
            ".++++++."
        )
        val CLOUD_BIG = listOf(
            "...####....",
            ".########..",
            "###########",
            ".+++++++++."
        )

        val BIRD_UP = listOf("..#...#..", "...#.#...", ".........")
        val BIRD_DOWN = listOf(".........", "...#.#...", "..#...#..")

        val OWL_A = listOf(
            "..k.k..",
            "kkkkkkk",
            "kbkkkbk",
            "kkkkkkk",
            ".kkkkk.",
            "..k.k.."
        )
        val OWL_B = listOf(
            ".k...k.",
            "kkkkkkk",
            "kbkkkbk",
            "kkkkkkk",
            "kkkkkkk",
            "..k.k.."
        )
        val OWL_MAP = mapOf('k' to 0x6A5238, 'b' to 0xE8C24A)

        val BROOM = listOf(
            "bbbbbbbbbbbbbbbb",
            "dddddddddddddddd",
            "BBBB............"
        )
        val BROOM_MAP = mapOf('b' to WOOD, 'd' to 0x4E3418, 'B' to 0xC8A868)

        val HAGRID_ROWS = listOf(
            "....kkkkkk....",
            "...kbbbbbbk...",
            "..kbbbbbbbbk..",
            "..kbssssssbk..",
            "..kbshhhssbk..",
            "..kbssssssbk..",
            ".kbhhhhhhhhbk.",
            ".kbhhhhhhhhbk.",
            "kbbbbbbbbbbbbk",
            "kbbbbbbbbbbbbk",
            ".kbbbbbbbbbbk.",
            ".kbbbbbbbbbbk.",
            "..kbbbbbbbbk..",
            "..kbbb..bbbk..",
            "..kbbb..bbbk..",
            "..kkkk..kkkk.."
        )
        val HAGRID_MAP = mapOf('k' to 0x1A1410, 'b' to 0x5A4030,
            's' to 0xD8B08C, 'h' to 0xB8B0A0)
        val DOBBY_ROWS = listOf(
            ".kkkk.",
            "kbbbbk",
            "kbssbk",
            "kbkkbk",
            "kbbbbk",
            "kbbbbk",
            ".kbbk.",
            ".kbbk.",
            ".kkkk."
        )
        val DOBBY_MAP = mapOf('k' to 0x14100C, 'b' to 0xC8B8A0, 's' to 0xE8E0D8)
        val MANDRAGORA_A = listOf(
            "..ggg...",
            ".ggggg..",
            "ggggggg.",
            "..ggg...",
            "kwwwwwk.",
            "kwkwkwk.",
            ".kkkkk.."
        )
        val MANDRAGORA_B = listOf(
            "...ggg..",
            "..ggggg.",
            ".ggggggg",
            "...ggg..",
            "kwwwwwk.",
            "kwkwkwk.",
            ".kkkkk.."
        )
        val MANDRAGORA_MAP = mapOf('k' to 0x1A1410, 'g' to 0x3E7A3E, 'w' to 0x8A5A3A)
        val ELF_ROWS = listOf(
            "..kkkkk..",
            ".kbbbbbk.",
            ".kbsssbk.",
            ".kbbbbbk.",
            ".kbbbbbk.",
            "..kbbbk..",
            "ttttttttt",
            ".c.c.c.c."
        )
        val ELF_MAP = mapOf('k' to 0x14100C, 'b' to 0x6E5A44,
            's' to 0xD8B08C, 't' to 0xC8A868, 'c' to 0xE8E0D0)
        val HAT_A = listOf(
            "...kkk...",
            "..kbbbk..",
            ".kbbbbbk.",
            ".kbbbbbk.",
            "kbbbbbbbk",
            "kbskbskbk",
            "kbbbbbbbk",
            ".kbbkkbbk",
            "..kk..kk."
        )
        val HAT_B = listOf(
            "....kkk..",
            "...kbbbk.",
            "..kbbbbbk",
            "..kbbbbbk",
            ".kbbbbbbk",
            ".kbskbsbk",
            ".kbbbbbbk",
            "..kbbkkbk",
            "...kk.kk."
        )
        val HAT_MAP = mapOf('k' to 0x14100C, 'b' to 0x6E4A2E, 's' to 0xE8E0D0)
        val FROG_ROWS = listOf(
            ".gg.",
            "gggg",
            "k..k"
        )
        val FROG_MAP = mapOf('g' to 0x3E8E3E, 'k' to 0x141410)
        val MAP_ROWS = listOf(
            "wwwwwwwwwwww",
            "wwwkwwwwkwww",
            "wwwwkwwkwwww",
            "wwwkwwwwkwww",
            "wwwwwwwwwwww",
            "wkkwwkwwkkww",
            "wwkkwkkwwkww",
            "wwwwwwwwwwww",
            "wwwwwwwwwwww"
        )
        val MAP_MAP = mapOf('w' to 0xE8DCC0, 'k' to 0x3A2A1E)
        val CUP_ROWS = listOf(
            "k.....k",
            "kk...kk",
            "kkkkkkk",
            ".kkkkk.",
            "..kkk..",
            "..kkk..",
            ".kkkkk.",
            "kkkkkkk"
        )
        val CUP_MAP = mapOf('k' to 0xE8C24A)
        val THESTRAL_MAP = mapOf('k' to 0x2A2630)
        val CHOC_MAP = mapOf('g' to 0x7A4A2E, 'k' to 0x3A2014)

        val SIGN_ROWS = listOf(
            "wwwwwwwwwwwww",
            "wkwwwkkkwkwkw",
            "wkwwwkwkwkwkw",
            "wkwwwkwkwwkww",
            "wkwwwkwkwkwkw",
            "wkkkwkkkwkwkw",
            "wwwwwwwwwwwww"
        )
        val SIGN_MAP = mapOf('w' to 0xE8E4D8, 'k' to 0xA82430)
        val HIPPO_A = listOf(
            "..k..........k..",
            ".kkk........kkk.",
            "kkkkk......kkkkk",
            "kkkkkkkkkkkkkkkk",
            "kkkkkkkkkkkkkkkk",
            ".kkkkkkkkkkkkkk.",
            "..kkkk....kkkk..",
            "...kk......kk..."
        )
        val HIPPO_B = listOf(
            "................",
            "................",
            "....k......k....",
            "kkkkkkkkkkkkkkkk",
            "kkkkkkkkkkkkkkkk",
            "kkkkkkkkkkkkkkkk",
            ".kkkkk....kkkkk.",
            "..kkk......kkk.."
        )
        val HIPPO_MAP = mapOf('k' to 0x3A4A58)
        val DRAGON_A = listOf(
            "k..............k",
            "kk............kk",
            "kkk..........kkk",
            ".kkkkkkkkkkkkkk.",
            "..kkkkkkkkkkkk..",
            "....kkkkkkkk....",
            "......kkkk......"
        )
        val DRAGON_B = listOf(
            "................",
            "k..............k",
            "kk............kk",
            ".kkkkkkkkkkkkkk.",
            "kkkkkkkkkkkkkkkk",
            "..kkkkkkkkkkkk..",
            "....kkkkkkkk...."
        )
        val DRAGON_MAP = mapOf('k' to 0x2A3440)
        val LETTER_ROWS = listOf(
            "www",
            "wkw",
            "www",
            ".w."
        )
        val LETTER_MAP = mapOf('w' to 0xE8E0D0, 'k' to 0x8A6A20)

        val SNITCH_FLY = listOf(
            "w..........w",
            ".w...gg...w.",
            "..w.gggg.w..",
            "...gggggg...",
            "....gggg....",
            ".....gg....."
        )
        val SNITCH_FLY_MAP = mapOf('w' to 0xF0E8D0, 'g' to GOLD)

        val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

        val SKY_KEYS = listOf(
            SkyKey(0f, 0x0A1430, 0x141E38, 0x1E2840),
            SkyKey(4.5f, 0x0A1430, 0x141E38, 0x1E2840),
            SkyKey(5.5f, 0x1E2A4E, 0x3A3A5E, 0x8A5A5A),
            SkyKey(6.5f, 0x3E5A86, 0x8A6A7A, 0xE8A070),
            SkyKey(8f, 0x4E86B8, 0x8FB8D0, 0xD8E0D8),
            SkyKey(16.5f, 0x4E86B8, 0x8FB8D0, 0xD8E0D8),
            SkyKey(18f, 0x5E7A9E, 0xA88A80, 0xF0C080),
            SkyKey(19.5f, 0x3E4E78, 0x8A5E60, 0xE89050),
            SkyKey(20.5f, 0x24304E, 0x3A3A5E, 0x7A4A50),
            SkyKey(21.5f, 0x141E3A, 0x1E2842, 0x2E3450),
            SkyKey(22.5f, 0x0A1430, 0x141E38, 0x1E2840),
            SkyKey(24f, 0x0A1430, 0x141E38, 0x1E2840)
        )

        val LIGHT_KEYS = listOf(
            LightKey(0f, 0x070C18, 150, 200f, 0f),
            LightKey(4.5f, 0x070C18, 150, 200f, 0f),
            LightKey(5.5f, 0x0C1420, 125, 150f, 0.15f),
            LightKey(6.5f, 0x2A2028, 80, 30f, 0.75f),
            LightKey(7.5f, 0x403020, 30, 0f, 0.30f),
            LightKey(9f, 0x000000, 0, 0f, 0f),
            LightKey(16.5f, 0x000000, 0, 0f, 0f),
            LightKey(18f, 0x3A2018, 30, 0f, 0.5f),
            LightKey(19.5f, 0x402018, 55, 25f, 0.9f),
            LightKey(20.5f, 0x201822, 95, 90f, 0.5f),
            LightKey(21.5f, 0x0A1220, 130, 150f, 0.1f),
            LightKey(22.5f, 0x070C18, 150, 200f, 0f),
            LightKey(24f, 0x070C18, 150, 200f, 0f)
        )
    }

    private data class SkyKey(val hour: Float, val top: Int, val mid: Int, val horizon: Int)
    private data class LightKey(val hour: Float, val tint: Int, val alpha: Int, val stars: Float, val warmth: Float)
    private data class SkyColors(val top: Int, val mid: Int, val horizon: Int)
    private data class Light(val tint: Int, val alpha: Int, val stars: Float, val warmth: Float)

    private val fill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isDither = false
    }
    private val bitmapPaint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isDither = false
    }
    private val spritePaint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isDither = false
    }
    private val tintPaint = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }

    private val scarletRiders = arrayOf(
        PixelSprite.build(RIDER_A, SCARLET),
        PixelSprite.build(RIDER_B, SCARLET)
    )
    private val greenRiders = arrayOf(
        PixelSprite.build(RIDER_A, GREEN),
        PixelSprite.build(RIDER_B, GREEN)
    )
    private val seekerRiders = arrayOf(
        PixelSprite.build(RIDER_A, SEEKER),
        PixelSprite.build(RIDER_B, SEEKER)
    )
    private val dementorRenderer = DementorRenderer()
    private val owlSprites = arrayOf(
        PixelSprite.build(OWL_A, OWL_MAP),
        PixelSprite.build(OWL_B, OWL_MAP)
    )
    private val broomSprite = PixelSprite.build(BROOM, BROOM_MAP)
    private val snitchFlySprite = PixelSprite.build(SNITCH_FLY, SNITCH_FLY_MAP)
    private val birdSprites = arrayOf(
        PixelSprite.build(BIRD_UP, mapOf('#' to 0x3A4A58)),
        PixelSprite.build(BIRD_DOWN, mapOf('#' to 0x3A4A58))
    )
    private val hagridSprite = PixelSprite.build(HAGRID_ROWS, HAGRID_MAP)
    private val dobbySprite = PixelSprite.build(DOBBY_ROWS, DOBBY_MAP)
    private val mandragoraSprites = arrayOf(
        PixelSprite.build(MANDRAGORA_A, MANDRAGORA_MAP),
        PixelSprite.build(MANDRAGORA_B, MANDRAGORA_MAP)
    )
    private val elfSprite = PixelSprite.build(ELF_ROWS, ELF_MAP)
    private val hatSprites = arrayOf(
        PixelSprite.build(HAT_A, HAT_MAP),
        PixelSprite.build(HAT_B, HAT_MAP)
    )
    private val frogSprite = PixelSprite.build(FROG_ROWS, FROG_MAP)
    private val signSprite = PixelSprite.build(SIGN_ROWS, SIGN_MAP)
    private val hippoSprites = arrayOf(
        PixelSprite.build(HIPPO_A, HIPPO_MAP),
        PixelSprite.build(HIPPO_B, HIPPO_MAP)
    )
    private val dragonSprites = arrayOf(
        PixelSprite.build(DRAGON_A, DRAGON_MAP),
        PixelSprite.build(DRAGON_B, DRAGON_MAP)
    )
    private val letterSprite = PixelSprite.build(LETTER_ROWS, LETTER_MAP)
    private val cupSprite = PixelSprite.build(CUP_ROWS, CUP_MAP)
    private val thestralSprites = arrayOf(
        PixelSprite.build(HIPPO_A, THESTRAL_MAP),
        PixelSprite.build(HIPPO_B, THESTRAL_MAP)
    )
    private val chocFrogSprite = PixelSprite.build(FROG_ROWS, CHOC_MAP)

    private val stars = IntArray(STAR_COUNT * 2)
    private val riderFacing = IntArray(8) { 1 }

    private val plotDirector = QuidditchPlotDirector()
    private val eggDirector = QuidditchEggDirector()

    private var groundDay: Bitmap? = null
    private var groundTinted: Bitmap? = null
    private var groundTintBucket = -1
    private var groundTintColor = 0
    private var groundTintAlpha = 0

    private val calendar = Calendar.getInstance()

    private var moonBitmap: Bitmap? = null
    private var moonStep = -1
    private val sunSprites = arrayOfNulls<Bitmap>(4)

    init {
        for (i in 0 until STAR_COUNT) {
            stars[i * 2] = hash(i, 1) % W
            stars[i * 2 + 1] = 4 + hash(i, 2) % 86
        }
    }

    fun prepare() {
        if (groundDay == null) groundDay = buildGround()
        groundTintBucket = -1
        groundTinted?.recycle()
        groundTinted = null
        moonStep = -1
        plotDirector.reset()
        eggDirector.reset()
    }

    fun render(canvas: Canvas, clockMs: Long, timeMs: Long) {
        if (groundDay == null) groundDay = buildGround()
        canvas.drawColor(0xFF0A1430.toInt())
        val hour = hourOf(clockMs)
        val light = lightAt(hour)
        val plot = plotDirector.frame(timeMs)
        val egg = eggDirector.frame(timeMs)
        val t = timeMs / 1000f
        val coldAmount = if (plot != null && plot.plot == QuidditchPlot.DEMENTORS) {
            val p = plot.progress
            val edge = min(p / 0.15f, (1f - p) / 0.15f).coerceIn(0f, 1f)
            edge * edge * (3f - 2f * edge)
        } else {
            0f
        }
        val cold = coldAmount > 0.01f

        drawSky(canvas, hour)
        drawHorizonGlow(canvas, light.warmth)
        drawStars(canvas, t, light.stars)
        drawSunMoon(canvas, hour, clockMs)
        drawClouds(canvas, hour, t)
        drawBirds(canvas, hour, t)
        if (egg != null) drawSkyEgg(canvas, t, egg)
        if (cold) drawColdSky(canvas, coldAmount)

        canvas.drawBitmap(tintedGround(hour, light), 0f, 0f, bitmapPaint)
        drawFrontCrowd(canvas, t, light, coldAmount, egg)
        if (egg != null && egg.egg == QuidditchEgg.ZZZ) drawZzz(canvas, light, egg.progress)
        if (plot != null && plot.plot == QuidditchPlot.CROWD) drawFans(canvas, light, plot.progress)

        if (cold) drawColdGround(canvas, coldAmount)
        drawHoops(canvas)

        if (cold) {
            drawDementors(canvas, t, coldAmount)
        }
        drawPlayers(canvas, t, 0.85f * coldAmount)
        if (egg != null) drawGroundEgg(canvas, t, egg)
        if (egg != null && egg.egg == QuidditchEgg.SNITCH_FLYBY) drawSnitchFlyby(canvas, egg.progress)
        if (egg != null && egg.egg == QuidditchEgg.FEATHER) drawFeather(canvas, egg.progress)
        if (egg != null && egg.egg == QuidditchEgg.PATRONUS) drawPatronus(canvas, egg.progress)
        if (cold) drawFog(canvas, t, coldAmount)
    }

    // ------------------------------------------------------------- backdrop

    private fun buildGround(): Bitmap {
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawHills(canvas)
        drawCastle(canvas)
        drawStand(canvas)
        drawTower(canvas, 0, 46, 0xA82A38)
        drawTower(canvas, 338, 384, 0x2E6E46)
        drawPitch(canvas)
        drawRailing(canvas)
        return bitmap
    }

    private fun tintedGround(hour: Float, light: Light): Bitmap {
        val base = groundDay ?: buildGround().also { groundDay = it }
        if (light.alpha <= 0) {
            groundTintBucket = -1
            groundTintColor = light.tint
            groundTintAlpha = 0
            groundTinted?.recycle()
            groundTinted = null
            return base
        }
        val bucket = (hour * 12f).toInt()
        if (bucket == groundTintBucket && groundTinted != null &&
            light.tint == groundTintColor && light.alpha == groundTintAlpha
        ) {
            return groundTinted!!
        }
        groundTintBucket = bucket
        groundTintColor = light.tint
        groundTintAlpha = light.alpha
        val tinted = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(tinted)
        tintPaint.color = light.tint
        tintPaint.alpha = light.alpha
        canvas.drawRect(0f, 0f, W.toFloat(), H.toFloat(), tintPaint)
        groundTinted?.recycle()
        groundTinted = tinted
        return tinted
    }

    private fun drawHills(canvas: Canvas) {
        for (x in 0 until W) {
            val top = 112 + (3f * sin(x * 0.03f)).toInt() + (2f * sin(x * 0.011f + 2f)).toInt()
            rect(canvas, x, top, 1, FAR_Y + 6 - top, 0x4E6656)
            rect(canvas, x, top, 1, 2, 0x5E7A66)
        }
    }

    private fun drawCastle(canvas: Canvas) {
        val baseY = 106
        rect(canvas, 126, baseY - 8, 104, 8, 0x4C6076)
        val towers = intArrayOf(
            132, 12, 24, 0,
            150, 16, 40, 1,
            176, 26, 52, 0,
            206, 14, 38, 1,
            224, 10, 26, 1
        )
        var i = 0
        while (i < towers.size) {
            val x = towers[i]
            val w = towers[i + 1]
            val h = towers[i + 2]
            val spire = towers[i + 3] == 1
            val top = baseY - h
            rect(canvas, x, top, w, h, 0x4C6076)
            rect(canvas, x, top, 1, h, 0x62788E)
            rect(canvas, x + w - 1, top, 1, h, 0x3C4E62)
            if (spire) {
                val roofH = 12
                for (y in top - roofH until top) {
                    val half = (y - (top - roofH)) * (w / 2 + 2) / roofH
                    rect(canvas, x + w / 2 - half, y, half * 2 + 1, 1, 0x3E526A)
                    px(canvas, x + w / 2 - half, y, 0x7A90A8)
                }
                rect(canvas, x + w / 2, top - roofH - 4, 1, 4, 0x3E526A)
                rect(canvas, x + w / 2, top - roofH - 4, 4, 2, 0x6E86A0)
            } else {
                var bx = x
                while (bx < x + w) {
                    rect(canvas, bx, top - 2, 2, 3, 0x4C6076)
                    bx += 3
                }
            }
            for (k in 0 until 2) {
                val wy = top + 6 + k * 9
                if (wy < baseY - 2 && hash(x, k) % 3 != 2) {
                    px(canvas, x + w / 2 - 2, wy, 0xE8C87A)
                    px(canvas, x + w / 2 + 2, wy, 0xE8C87A)
                }
            }
            i += 4
        }
        rect(canvas, 158, baseY - 5, 52, 5, 0x3C4E62)
        rect(canvas, 158, baseY - 5, 52, 1, 0x52687E)
        var bx = 162
        while (bx < 208) {
            rect(canvas, bx, baseY - 4, 3, 4, 0x4C6076)
            bx += 9
        }

        val clockX = 238
        val clockW = 20
        val clockTop = 56
        val clockH = 50
        rect(canvas, clockX, clockTop, clockW, clockH, 0x4C6076)
        rect(canvas, clockX, clockTop, 1, clockH, 0x62788E)
        rect(canvas, clockX + clockW - 1, clockTop, 1, clockH, 0x3C4E62)
        var bx2 = clockX
        while (bx2 < clockX + clockW) {
            rect(canvas, bx2, clockTop - 2, 2, 3, 0x4C6076)
            bx2 += 4
        }
        val cxc = clockX + clockW / 2
        val cyc = clockTop + 15
        val r = 6
        for (dy in -r..r) {
            for (dx in -r..r) {
                val d = hypot(dx.toFloat(), dy.toFloat())
                if (d <= r) {
                    px(canvas, cxc + dx, cyc + dy, if (d < r - 1) 0xE4DCC8 else 0x8E8676)
                }
            }
        }
        rect(canvas, cxc, cyc - 3, 1, 5, 0x2A2A34)
        rect(canvas, cxc, cyc, 3, 1, 0x2A2A34)
    }

    private fun drawStand(canvas: Canvas) {
        rect(canvas, 0, 96, W, FAR_Y - 96 + 4, STAND_DARK)
        for (row in 0 until 5) {
            val y = 97 + row * 5
            rect(canvas, 0, y, W, 4, if (row % 2 == 0) SEAT else SEAT_DARK)
            rect(canvas, 0, y, W, 1, if (row % 2 == 0) 0x7A5434 else 0x6A4628)
            var x = 1 + (row % 2)
            while (x < W) {
                val h = hash(x, row, 3)
                if (h % 4 != 0) {
                    val body = if (h % 6 == 0) {
                        CROWD_COLORS[(h and 0x7FFFFFFF) % CROWD_COLORS.size]
                    } else {
                        CROWD_MUTED[(h and 0x7FFFFFFF) % CROWD_MUTED.size]
                    }
                    px(canvas, x, y + 2, body)
                    if (h % 3 == 0) px(canvas, x, y + 1, 0xC8A882)
                }
                x += 3
            }
        }
        rect(canvas, 0, 94, W, 2, WOOD_DARK)
        rect(canvas, 0, 94, W, 1, WOOD_LIGHT)
        var x = 34
        while (x < W) {
            rect(canvas, x, 96, 4, 26, STAND_DARK)
            rect(canvas, x + 2, 96, 1, 26, 0x2A1C10)
            x += 78
        }
        x = 0
        while (x < W) {
            rect(canvas, x, 96, 2, 26, 0x3E2A18)
            x += 38
        }
        x = 11
        while (x < W) {
            val color = CROWD_COLORS[(x / 24) % CROWD_COLORS.size]
            rect(canvas, x, 91, 1, 3, WOOD_DARK)
            rect(canvas, x + 1, 91, 3, 2, color)
            rect(canvas, x + 2, 92, 1, 1, color)
            x += 24
        }
        drawStandBanner(canvas, 94, 0xA82A38, 0xE8C24A)
        drawStandBanner(canvas, 276, 0x2E6E46, 0xC8D0D8)
    }

    private fun drawStandBanner(canvas: Canvas, bx: Int, main: Int, trim: Int) {
        rect(canvas, bx - 1, 99, 14, 2, 0x2A1A0E)
        for (i in 0 until 16) {
            val cut = max(0, (i - 11) * 2)
            rect(canvas, bx, 101 + i, max(1, 12 - cut), 1, main)
        }
        rect(canvas, bx, 101, 12, 1, trim)
        rect(canvas, bx, 101, 1, 11, trim)
        rect(canvas, bx + 11, 101, 1, 11, trim)
        rect(canvas, bx + 4, 105, 5, 5, trim)
        rect(canvas, bx + 5, 106, 3, 3, main)
    }

    private fun drawTower(canvas: Canvas, x0: Int, x1: Int, roofColor: Int) {
        val cx = (x0 + x1) / 2
        rect(canvas, x0, 66, x1 - x0, FAR_Y - 66, 0x4E4032)
        rect(canvas, x0, 66, 2, FAR_Y - 66, 0x645442)
        rect(canvas, x1 - 2, 66, 2, FAR_Y - 66, 0x3A2E1E)
        var y = 72
        while (y < FAR_Y) {
            rect(canvas, x0, y, x1 - x0, 1, 0x42341F)
            y += 8
        }
        for (k in 0 until 3) {
            rect(canvas, cx - 5, 72 + k * 13, 3, 7, 0x2A2018)
            px(canvas, cx - 4, 74 + k * 13, 0xC8A85A)
        }
        val roofLight = if (roofColor == 0xA82A38) 0xC85A5E else 0x6A9A82
        val roofDark = if (roofColor == 0xA82A38) 0x6E1420 else 0x14301E
        for (yy in 44 until 67) {
            val half = (yy - 44) * (x1 - x0 + 8) / 44
            rect(canvas, cx - half / 2 - 1, yy, half + 2, 1, 0x24303E)
            rect(canvas, cx - half / 2, yy, half, 1, roofColor)
            rect(canvas, cx - half / 2, yy, 1, 1, roofLight)
            rect(canvas, cx + half / 2 - 1, yy, 1, 1, roofDark)
        }
        rect(canvas, x0 - 2, 66, (x1 - x0) + 4, 2, 0x3E2E1C)

        rect(canvas, cx, 30, 2, 15, 0x2A2A34)
        val flagMain = if (roofColor == 0xA82A38) 0xE8C24A else 0xC8D0D8
        for (i in 0 until 5) {
            rect(canvas, cx + 2, 31 + i, 9 - i, 1, flagMain)
        }

        rect(canvas, x0 + 7, 76, x1 - x0 - 14, 20, 0x3E2A18)
        rect(canvas, x0 + 7, 76, x1 - x0 - 14, 1, WOOD_LIGHT)
        val bMain = if (roofColor == 0xA82A38) 0xA82A38 else 0x2E6E46
        val bTrim = if (bMain == 0xA82A38) 0xE8C24A else 0xC8D0D8
        val bw = x1 - x0 - 18
        for (i in 0 until 16) {
            val cut = max(0, (i - 11) * 2)
            rect(canvas, x0 + 9, 79 + i, max(1, bw - cut), 1, bMain)
        }
        rect(canvas, x0 + 9, 79, 1, 12, bTrim)
        rect(canvas, x0 + 9 + bw - 1, 79, 1, 12, bTrim)
        rect(canvas, cx - 3, 83, 7, 7, bTrim)
        rect(canvas, cx - 2, 84, 5, 5, bMain)
        px(canvas, cx, 85, bTrim)
    }

    private fun halfAt(y: Int): Int {
        val t = (y - FAR_Y).toFloat() / (NEAR_Y - FAR_Y)
        return 120 + (120 * t).toInt()
    }

    private fun pitchPoint(xNear: Int, y: Int): Int =
        (CX + (xNear - CX) * halfAt(y) / 240f).toInt()

    private fun drawPitch(canvas: Canvas) {
        rect(canvas, 0, FAR_Y, W, NEAR_Y - FAR_Y + 2, GRASS)
        val rows = NEAR_Y - FAR_Y
        for (y in FAR_Y..NEAR_Y + 1) {
            val t = (y - FAR_Y).toFloat() / rows
            rect(canvas, 0, y, W, 1, mix(GRASS_DARK, GRASS_LIGHT, t))
        }
        for (i in -2 until 15) {
            val xn = i * 34
            val color = if (i % 2 == 0) GRASS else GRASS_LIGHT
            for (y in FAR_Y..NEAR_Y + 1) {
                val t = (y - FAR_Y).toFloat() / rows
                val x0 = pitchPoint(xn, y)
                val x1 = pitchPoint(xn + 30, y)
                rect(canvas, x0, y, max(1, x1 - x0), 1, mix(GRASS_DARK, color, 0.30f + t * 0.70f))
            }
        }
        for (i in 0 until 34) {
            val gx = hash(i, 4) % W
            val gy = FAR_Y + 6 + hash(i, 5) % (rows - 8)
            px(canvas, gx, gy, GRASS_DARK)
            px(canvas, gx, gy - 1, GRASS_LIGHT)
        }
        for (y in FAR_Y..NEAR_Y + 1) {
            val half = halfAt(y)
            px(canvas, CX - half, y, LINE)
            px(canvas, CX + half - 1, y, LINE)
        }
        rect(canvas, 0, FAR_Y, W, 1, LINE)
        rect(canvas, 0, NEAR_Y, W, 1, LINE)
        rect(canvas, 0, FAR_Y + 30, W, 1, LINE)
        var a = 0
        while (a < 360) {
            val x = CX + (28 * cos(a * PI / 180.0)).toInt()
            val y = 150 + (9 * sin(a * PI / 180.0)).toInt()
            if (y in FAR_Y + 1 until NEAR_Y) px(canvas, x, y, LINE)
            a += 2
        }
        for (side in intArrayOf(-1, 1)) {
            val hx = CX + side * 120
            for (y in FAR_Y + 4 until FAR_Y + 44) {
                px(canvas, pitchPoint(hx - 24, y), y, LINE)
                px(canvas, pitchPoint(hx + 24, y), y, LINE)
            }
            val left = pitchPoint(hx - 24, FAR_Y + 44)
            val right = pitchPoint(hx + 24, FAR_Y + 44)
            rect(canvas, left, FAR_Y + 44, max(1, right - left), 1, LINE)
        }
    }

    private fun drawRailing(canvas: Canvas) {
        rect(canvas, 0, NEAR_Y + 2, W, 6, WOOD_DARK)
        rect(canvas, 0, NEAR_Y + 2, W, 2, WOOD)
        rect(canvas, 0, NEAR_Y + 4, W, 1, 0x2A1A0E)
        var x = 8
        while (x < W) {
            rect(canvas, x, NEAR_Y + 2, 5, H - NEAR_Y - 2, 0x3E2A18)
            rect(canvas, x, NEAR_Y + 2, 2, H - NEAR_Y - 2, WOOD_LIGHT)
            rect(canvas, x + 2, NEAR_Y + 2, 1, H - NEAR_Y - 2, 0x2A1A0E)
            x += 42
        }
        rect(canvas, 0, NEAR_Y + 14, W, 4, 0x3E2A18)
        rect(canvas, 0, NEAR_Y + 14, W, 1, WOOD)
        x = 0
        while (x < W) {
            rect(canvas, x + 2, NEAR_Y + 18, 1, H - NEAR_Y - 18, 0x2A1A0E)
            x += 42
        }
        drawPennant(canvas, 150, 0xA82A38, 0xE8C24A)
        drawPennant(canvas, 192, 0x2E6E46, 0xC8D0D8)
        drawPennant(canvas, 234, 0x3A5A9E, 0xD8B43A)
        drawSilhouette(canvas, 30, 0xE8C24A)
        drawSilhouette(canvas, 352, 0xA82A38)
    }

    private fun drawPennant(canvas: Canvas, bx: Int, main: Int, trim: Int) {
        rect(canvas, bx - 1, NEAR_Y + 2, 3, 3, WOOD_DARK)
        for (yy in 0 until 20) {
            val cut = max(0, (yy - 14) * 2)
            rect(canvas, bx, NEAR_Y + 5 + yy, 16 - cut, 1, main)
            rect(canvas, bx, NEAR_Y + 5 + yy, 1, 1, trim)
            rect(canvas, bx + 15 - cut, NEAR_Y + 5 + yy, 1, 1, trim)
        }
        rect(canvas, bx + 5, NEAR_Y + 10, 6, 6, trim)
        rect(canvas, bx + 6, NEAR_Y + 11, 4, 4, main)
    }

    private fun drawSilhouette(canvas: Canvas, cx: Int, scarf: Int) {
        val bottom = H + 6
        val headY = bottom - 30
        for (dy in -5..5) {
            val half = sqrt((26 - dy * dy).toFloat()).toInt()
            rect(canvas, cx - half, headY + dy, half * 2, 1, 0x0A0A10)
        }
        rect(canvas, cx - 2, headY + 5, 4, 6, 0x0A0A10)
        for (dy in 0 until 16) {
            val half = 9 + dy * 2
            rect(canvas, cx - half, bottom - 14 + dy, half * 2, 1, 0x0A0A10)
        }
        rect(canvas, cx - 7, headY + 9, 14, 3, scarf)
        px(canvas, cx - 1, headY + 1, 0x2A2A34)
    }

    // ----------------------------------------------------------------- sky

    private fun drawSky(canvas: Canvas, hour: Float) {
        val sky = skyColors(hour)
        for (y in 0 until FAR_Y + 6) {
            val v = y.toFloat() / FAR_Y
            val color = if (v < 0.55f) {
                mix(sky.top, sky.mid, v / 0.55f)
            } else {
                mix(sky.mid, sky.horizon, (v - 0.55f) / 0.45f)
            }
            rect(canvas, 0, y, W, 1, color)
        }
    }

    private fun drawHorizonGlow(canvas: Canvas, warmth: Float) {
        if (warmth <= 0f) return
        val color = mix(0xE8B070, 0xF08040, warmth)
        for (y in 70..96) {
            val edge = 1f - abs(y - 88) / 14f
            if (edge <= 0f) continue
            fill.color = color
            fill.alpha = (warmth * 0.34f * edge * 46f).toInt()
            canvas.drawRect(0f, y.toFloat(), W.toFloat(), (y + 1).toFloat(), fill)
        }
        fill.alpha = 255
    }

    private fun drawStars(canvas: Canvas, t: Float, starsAlpha: Float) {
        if (starsAlpha <= 0f) return
        for (i in 0 until STAR_COUNT) {
            val sx = stars[i * 2]
            val sy = stars[i * 2 + 1]
            val twinkle = 0.55f + 0.45f * sin(t * 1.7f + i * 1.3f)
            val alpha = (starsAlpha * twinkle).toInt()
            if (alpha <= 0) continue
            fill.color = 0xD8E0F0
            fill.alpha = alpha.coerceIn(0, 255)
            canvas.drawRect(sx.toFloat(), sy.toFloat(), (sx + 1).toFloat(), (sy + 1).toFloat(), fill)
            if (i % 10 == 0 && alpha > 100) {
                fill.alpha = alpha / 2
                canvas.drawRect((sx - 1).toFloat(), sy.toFloat(), (sx + 2).toFloat(), (sy + 1).toFloat(), fill)
                canvas.drawRect(sx.toFloat(), (sy - 1).toFloat(), (sx + 1).toFloat(), (sy + 2).toFloat(), fill)
            }
        }
        fill.alpha = 255
    }

    private fun drawSunMoon(canvas: Canvas, hour: Float, clockMs: Long) {
        val moon = moonState(hour)
        if (moon != null) {
            val bitmap = moonBitmap(MoonPhase.fraction(clockMs))
            spritePaint.alpha = (255 * moon[2]).toInt().coerceIn(0, 255)
            canvas.drawBitmap(
                bitmap,
                (moon[0] - MOON_HALO).toFloat(),
                (moon[1] - MOON_HALO).toFloat(),
                spritePaint
            )
            spritePaint.alpha = 255
        }
        val sun = sunState(hour)
        if (sun != null) {
            val bitmap = sunSprite(sun[3])
            spritePaint.alpha = (255 * sun[2]).toInt().coerceIn(0, 255)
            canvas.drawBitmap(bitmap, (sun[0] - 12).toFloat(), (sun[1] - 12).toFloat(), spritePaint)
            spritePaint.alpha = 255
        }
    }

    private fun drawClouds(canvas: Canvas, hour: Float, t: Float) {
        val horizon = skyColors(hour).horizon
        val core = mix(0xF0E8DC, horizon, 0.45f)
        val shade = mix(0xD0C4B0, horizon, 0.55f)
        val clouds = intArrayOf(30, 26, 0, 120, 46, 1, 210, 18, 0, 300, 54, 1)
        var i = 0
        while (i < clouds.size) {
            val rows = if (clouds[i + 2] == 0) CLOUD_BIG else CLOUD_SMALL
            val speed = if (clouds[i + 2] == 0) 0.7f else 1.1f
            val span = W + 60
            val x = ((clouds[i] + t * speed * 4f) % span).toInt() - 30
            drawRows(canvas, rows, core, shade, x, clouds[i + 1])
            i += 3
        }
    }

    private fun drawBirds(canvas: Canvas, hour: Float, t: Float) {
        val color = mix(0x3A4A58, skyColors(hour).horizon, 0.4f)
        for (i in 0 until 3) {
            val bx = ((70 + i * 64 + t * 6f + i * 7) % (W + 30)).toInt() - 15
            val by = 40 + (i * 11) % 26 + (2 * sin(t * 2f + i)).toInt()
            val sprite = birdSprites[if (((t * 6).toInt() + i) % 2 == 0) 0 else 1]
            spritePaint.alpha = 255
            sprite.draw(canvas, bx, by, spritePaint)
        }
    }

    private fun drawSkyEgg(canvas: Canvas, t: Float, egg: QuidditchEggFrame) {
        when (egg.egg) {
            QuidditchEgg.OWL -> {
                val x = (-20 + (W + 40) * egg.progress).toInt()
                val y = 34 + (8 * sin(egg.progress * PI * 2)).toInt()
                val sprite = owlSprites[if ((t * 8).toInt() % 2 == 0) 0 else 1]
                spritePaint.alpha = 255
                sprite.draw(canvas, x, y, spritePaint)
                px(canvas, x + 7, y + 2, 0xE8E0D0)
                px(canvas, x + 8, y + 3, 0xD8D0C0)
            }
            QuidditchEgg.BROOM -> {
                val x = (-30 + (W + 60) * egg.progress).toInt()
                val y = 70 + (6 * sin(egg.progress * PI * 3)).toInt()
                val save = canvas.save()
                canvas.rotate(sin(t * 2.4f) * 6f, (x + 8).toFloat(), (y + 2).toFloat())
                broomSprite.draw(canvas, x, y, spritePaint)
                canvas.restoreToCount(save)
            }
            QuidditchEgg.FIREWORK -> drawFirework(canvas, t, egg.progress)
            QuidditchEgg.MINI_DEMENTOR -> {
                val x = (-30 + (W + 60) * egg.progress).toInt()
                val y = 40 + (4 * sin(egg.progress * 8f)).toInt()
                val save = canvas.save()
                canvas.translate(x.toFloat(), y.toFloat())
                canvas.scale(0.7f, 0.7f)
                dementorRenderer.draw(canvas, 13, 0, t, 0f, 190)
                canvas.restoreToCount(save)
            }
            QuidditchEgg.HIPPOGRIFF -> {
                val x = (W + 30 - (W + 60) * egg.progress).toInt()
                val y = 46 + (5 * sin(egg.progress * 6f)).toInt()
                hippoSprites[if ((t * 5).toInt() % 2 == 0) 0 else 1].draw(canvas, x, y, spritePaint)
            }
            QuidditchEgg.DRAGON -> {
                val x = (W + 40 - (W + 80) * egg.progress).toInt()
                val y = 62 + (4 * sin(egg.progress * 5f)).toInt()
                dragonSprites[if ((t * 4).toInt() % 2 == 0) 0 else 1].draw(canvas, x, y, spritePaint)
                if ((t * 2).toInt() % 2 == 0) {
                    for (i in 0 until 6) {
                        val fx = x - 2 - i
                        val fy = y + 4 + (i % 2)
                        fill.color = if (i < 3) 0xFFE9A0 else 0xF08040
                        fill.alpha = 200 - i * 25
                        canvas.drawRect(fx.toFloat(), fy.toFloat(), (fx + 1).toFloat(), (fy + 1).toFloat(), fill)
                    }
                    fill.alpha = 255
                }
            }
            QuidditchEgg.OWL_DROP -> {
                if (egg.progress < 0.6f) {
                    val k = egg.progress / 0.6f
                    val x = (-20 + (W + 40) * k).toInt()
                    val y = 34 + (6 * sin(k * PI.toFloat() * 2)).toInt()
                    owlSprites[if ((t * 8).toInt() % 2 == 0) 0 else 1].draw(canvas, x, y, spritePaint)
                }
            }
            QuidditchEgg.OWL_CRASH -> drawOwlCrash(canvas, t, egg.progress)
            QuidditchEgg.THESTRAL -> {
                val x = (W + 30 - (W + 60) * egg.progress).toInt()
                val y = 46 + (5 * sin(egg.progress * 6f)).toInt()
                thestralSprites[if ((t * 5).toInt() % 2 == 0) 0 else 1].draw(canvas, x, y, spritePaint)
            }
            else -> Unit
        }
    }

    private fun drawColdSky(canvas: Canvas, amount: Float) {
        fill.color = 0x141C2C
        fill.alpha = (55f * amount).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, W.toFloat(), 96f, fill)
        fill.alpha = 255
    }

    private fun drawColdGround(canvas: Canvas, amount: Float) {
        fill.color = 0x141C2C
        fill.alpha = (45f * amount).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 96f, W.toFloat(), H.toFloat(), fill)
        fill.alpha = 255
    }

    private fun drawFog(canvas: Canvas, t: Float, amount: Float) {
        fill.color = 0x8A9AB0
        fill.alpha = (26f * amount).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 138f, W.toFloat(), 180f, fill)
        fill.alpha = 255
        for (i in 0 until 46) {
            val x = hash(i, (t * 2).toInt() / 4, 124) % W
            val y = 120 + hash(i, 7, 125) % 58
            fill.color = 0x9AAAC0
            fill.alpha = ((55 + hash(i, 9) % 40) * amount).toInt().coerceIn(0, 255)
            canvas.drawRect(x.toFloat(), y.toFloat(), (x + 1).toFloat(), (y + 1).toFloat(), fill)
        }
        fill.alpha = 255
    }

    // -------------------------------------------------------------- ground

    private fun drawFrontCrowd(
        canvas: Canvas,
        t: Float,
        light: Light,
        coldAmount: Float,
        egg: QuidditchEggFrame?
    ) {
        val tintMix = light.alpha / 255f
        val robes = intArrayOf(0xA82A38, 0xE8C24A, 0x2E6E46, 0xC8D0D8, 0x3A5A9E, 0xD8B43A)
        val wave = if (egg != null && egg.egg == QuidditchEgg.WAVE) egg.progress else -1f
        for (i in 0 until 10) {
            val x = 16 + i * 36
            val robe = mix(robes[i % robes.size], light.tint, tintMix)
            val skin = mix(0xC8A882, light.tint, tintMix * 0.8f)
            val hair = mix(0x2A2018, light.tint, tintMix * 0.8f)
            val groundY = 121 + (3f * coldAmount).toInt()
            rect(canvas, x, groundY - 9, 4, 4, skin)
            rect(canvas, x, groundY - 9, 4, 1, hair)
            rect(canvas, x - 1, groundY - 5, 6, 5, robe)
            rect(canvas, x - 1, groundY - 5, 6, 1, mix(robe, 0xFFFFFF, 0.25f))
            val waving = coldAmount < 0.5f &&
                (wave >= 0f && (i / 10f) <= wave && ((i / 10f) + 0.25f) >= wave)
            if (waving || (coldAmount < 0.5f && (t * 2).toInt() + i % 3 != 0)) {
                px(canvas, x - 2, groundY - 6, robe)
                px(canvas, x + 5, groundY - 6, robe)
                px(canvas, x - 2, groundY - 7, skin)
                px(canvas, x + 5, groundY - 7, skin)
            }
        }
        rect(canvas, 98, 104, 9, 6, mix(0xA82A38, light.tint, tintMix))
        rect(canvas, 99, 105, 7, 4, mix(0xE8C24A, light.tint, tintMix))
        rect(canvas, 102, 104, 1, 6, mix(0x7A1A26, light.tint, tintMix))
    }

    private fun drawFans(canvas: Canvas, light: Light, progress: Float) {
        val k = when {
            progress < 0.25f -> progress / 0.25f
            progress < 0.75f -> 1f
            else -> 1f - (progress - 0.75f) / 0.25f
        }.coerceIn(0f, 1f)
        val ease = k * k * (3f - 2f * k)
        val tintMix = light.alpha / 255f
        val robes = intArrayOf(0xA82A38, 0x2E6E46, 0x3A5A9E, 0xE8C24A, 0x5A3E8E, 0x2E6E46, 0xA82A38)
        val starts = intArrayOf(-30, 410, -45, 420, -25, 415, -60)
        val targets = intArrayOf(70, 84, 98, 112, 126, 140, 154)
        for (i in 0 until 7) {
            val x = (starts[i] + (targets[i] - starts[i]) * ease).toInt()
            val y = 178 + (i % 3)
            val robe = mix(robes[i % robes.size], light.tint, tintMix)
            val skin = mix(0xC8A882, light.tint, tintMix * 0.8f)
            rect(canvas, x, y - 8, 4, 4, skin)
            rect(canvas, x, y - 8, 4, 1, mix(0x2A2018, light.tint, tintMix * 0.8f))
            rect(canvas, x - 1, y - 4, 6, 5, robe)
            rect(canvas, x - 1, y - 4, 6, 1, mix(robe, 0xFFFFFF, 0.25f))
            rect(canvas, x, y + 1, 2, 2, 0x2A2A34)
            rect(canvas, x + 3, y + 1, 1, 2, 0x2A2A34)
            if (i == 3) {
                rect(canvas, x + 5, y - 14, 1, 10, WOOD_DARK)
                rect(canvas, x + 5, y - 14, 8, 5, robe)
                px(canvas, x + 12, y - 13, mix(robe, 0xFFFFFF, 0.3f))
            } else {
                px(canvas, x - 2, y - 5, robe)
                px(canvas, x + 5, y - 5, robe)
            }
        }
    }

    private fun drawHoops(canvas: Canvas) {
        drawHoopsEnd(canvas, 58)
        drawHoopsEnd(canvas, 326)
    }

    private fun drawHoopsEnd(canvas: Canvas, cx: Int) {
        val baseY = 152
        val offsets = intArrayOf(-11, 0, 11)
        val heights = intArrayOf(50, 62, 55)
        for (i in 0 until 3) {
            val x = cx + offsets[i]
            val top = baseY - heights[i]
            rect(canvas, x, top, 2, heights[i], 0x5A3E26)
            rect(canvas, x, top, 1, heights[i], 0x7A5434)
            rect(canvas, x - 2, baseY - 2, 6, 3, 0x3E2A18)
            rect(canvas, x - 5, baseY + 1, 12, 1, 0x2E5628)
            drawRing(canvas, x + 1, top - 5, 5)
            rect(canvas, x + 1, top - 1, 1, 2, GOLD_DARK)
        }
    }

    private fun drawRing(canvas: Canvas, x: Int, y: Int, r: Int) {
        var angle = 0
        while (angle < 360) {
            val rad = angle * PI / 180.0
            val rx = x + (r * cos(rad)).toInt()
            val ry = y + (r * 0.8 * sin(rad)).toInt()
            rect(canvas, rx, ry, 1, 1, GOLD)
            if (ry > y) rect(canvas, rx, ry + 1, 1, 1, GOLD_DARK)
            angle += 5
        }
        rect(canvas, x - r + 2, y - r / 2, 1, 1, GOLD_HI)
        rect(canvas, x + r - 2, y + r / 2, 1, 1, GOLD_DARK)
    }

    private fun drawDementors(canvas: Canvas, t: Float, amount: Float) {
        val centers = intArrayOf(82, 192, 302)
        for (i in 0 until 3) {
            val cx = centers[i] + (sin(t * 0.37f + i * 1.9f) * 8f).toInt()
            val top = 64 + (sin(t * 0.55f + i * 1.3f) * 5f).toInt() + i * 2
            drawDementorMist(canvas, cx, top, t, i, amount)
            dementorRenderer.draw(canvas, cx, top, t, i * 2.1f, (255f * amount).toInt())
        }
    }

    private fun drawDementorMist(
        canvas: Canvas,
        cx: Int,
        top: Int,
        t: Float,
        index: Int,
        amount: Float
    ) {
        for (k in 0 until 5) {
            val x = cx - 14 + hash(k, index, 140) % 28 +
                (sin(t * 0.8f + k * 1.7f + index) * 3f).toInt()
            val y = top + 30 + hash(k, index, 141) % 16
            val length = 1 + hash(k, index, 142) % 3
            fill.color = 0x8A9AB0
            fill.alpha = ((18 + hash(k, index, 143) % 14) * amount).toInt().coerceIn(0, 255)
            canvas.drawRect(x.toFloat(), y.toFloat(), (x + length).toFloat(), (y + 1).toFloat(), fill)
        }
        fill.alpha = 255
    }

    // ------------------------------------------------------------- players

    private data class Riders(
        val seekerX: Float, val seekerY: Float,
        val aX: Float, val aY: Float,
        val bX: Float, val bY: Float,
        val cX: Float, val cY: Float,
        val beaterX: Float, val beaterY: Float
    )

    private fun riderPositions(t: Float): Riders {
        val phase = t % PERIOD
        val baseX = 140f + 95f * sin(t * 0.17f + 0.5f)
        val baseY = 52f + 10f * sin(t * 0.33f)
        val catchSnitch = snitchPos(92f, chase = true)
        val catchX = catchSnitch[0] - 8f
        val catchY = catchSnitch[1] - 5f
        var seekerX = baseX
        var seekerY = baseY
        if (phase < 8f) {
            val k = phase / 8f
            val ease = k * k * (3f - 2f * k)
            seekerX = catchX + (baseX - catchX) * ease
            seekerY = catchY + (baseY - catchY) * ease
        } else if (phase in 64f..92f) {
            val k = (phase - 64f) / 28f
            val ease = k * k * (3f - 2f * k)
            seekerX = baseX + (catchX - baseX) * ease
            seekerY = baseY + (catchY - baseY) * ease
        } else if (phase >= 92f) {
            seekerX = catchX
            seekerY = catchY
        }
        return Riders(
            seekerX, seekerY,
            110f + 100f * sin(t * 0.21f + 1.2f), 78f + 10f * sin(t * 0.47f),
            232f + 86f * sin(t * 0.19f + 3.0f), 88f + 9f * sin(t * 0.44f + 1f),
            280f + 70f * sin(t * 0.25f + 4.5f), 72f + 8f * sin(t * 0.6f),
            86f + 74f * sin(t * 0.21f + 2.2f), 62f + 8f * sin(t * 0.37f)
        )
    }

    private fun snitchPos(t: Float, chase: Boolean): FloatArray {
        val w = if (chase) 2.6f else 1.2f
        return floatArrayOf(
            210f + 46f * sin(t * 1.1f * w) + 12f * sin(t * 2.9f * w),
            62f + 14f * sin(t * 1.7f * w) + 5f * sin(t * 4.3f * w)
        )
    }

    private fun drawPlayers(canvas: Canvas, t: Float, scare: Float) {
        val riders = riderPositions(t)
        val phase = t % PERIOD
        val shift = -10f * scare
        val wobble = 1.5f * scare

        val beaterX = riders.beaterX + sin(t * 7f + 1f) * wobble
        val beaterY = riders.beaterY + shift
        drawRider(canvas, beaterX, beaterY,
            cos(t * 0.21f + 2.2f), greenRiders, t, 1)
        drawBeaterBat(canvas, beaterX, beaterY, riderFacing[1])
        drawRider(canvas, riders.cX + sin(t * 7f + 2f) * wobble, riders.cY + shift,
            cos(t * 0.25f + 4.5f), greenRiders, t, 2)
        drawRider(canvas, riders.bX + sin(t * 7f + 3f) * wobble, riders.bY + shift,
            cos(t * 0.19f + 3.0f), scarletRiders, t, 3)
        drawRider(canvas, riders.aX + sin(t * 7f + 4f) * wobble, riders.aY + shift,
            cos(t * 0.21f + 1.2f), scarletRiders, t, 4)
        drawRider(canvas, riders.seekerX + sin(t * 6f) * wobble, riders.seekerY + shift,
            cos(t * 0.17f), seekerRiders, t, 0)

        val b1 = bludgerPositions(t, riders.aX, riders.aY)
        for (i in 0 until 2) {
            val bx = b1[i * 2].toInt()
            val by = b1[i * 2 + 1].toInt()
            rect(canvas, bx, by, 3, 3, 0x22222A)
            px(canvas, bx, by, 0x44444E)
            fill.color = 0x2A2A32
            fill.alpha = 120
            canvas.drawRect((bx - 2).toFloat(), (by - 1).toFloat(), (bx - 1).toFloat(), by.toFloat(), fill)
            fill.alpha = 70
            canvas.drawRect((bx - 4).toFloat(), (by - 1).toFloat(), (bx - 3).toFloat(), by.toFloat(), fill)
            fill.alpha = 255
        }

        val aX = riders.aX + sin(t * 7f + 4f) * wobble
        val aY = riders.aY + shift
        val bX = riders.bX + sin(t * 7f + 3f) * wobble
        val bY = riders.bY + shift

        val since = t - 2f
        if (since >= 0f) {
            val cycleIndex = (since / 6f).toInt()
            val local = since % 6f
            val fromA = cycleIndex % 2 == 0
            val ax = handX(if (fromA) aX else bX, riderFacing[if (fromA) 4 else 3])
            val ay = handY(if (fromA) aY else bY)
            val bx = handX(if (fromA) bX else aX, riderFacing[if (fromA) 3 else 4])
            val by = handY(if (fromA) bY else aY)
            if (local < 1.2f) {
                val p = local / 1.2f
                val qx = ax + (bx - ax) * p
                val qy = ay + (by - ay) * p - sin(p * PI.toFloat()) * 12f
                drawQuaffle(canvas, qx, qy)
            } else {
                drawQuaffle(canvas, bx, by)
            }
        } else {
            drawQuaffle(canvas, handX(aX, riderFacing[4]), handY(aY))
        }

        if (phase in 92f..96f) {
            val catch = snitchPos(92f, chase = true)
            val burst = phase - 92f
            fill.color = 0xE8C24A
            for (i in 0 until 16) {
                val ang = i / 16f * 2f * PI.toFloat()
                val radius = 2f + burst * 3.2f
                fill.alpha = (220 - burst * 40).toInt().coerceIn(0, 255)
                canvas.drawRect(
                    (catch[0] + cos(ang) * radius).toFloat(),
                    (catch[1] + sin(ang) * radius * 0.8f).toFloat(),
                    (catch[0] + cos(ang) * radius + 1f).toFloat(),
                    (catch[1] + sin(ang) * radius * 0.8f + 1f).toFloat(),
                    fill
                )
            }
            fill.alpha = 255
        } else {
            val snitch = snitchPos(t, chase = phase in 64f..92f)
            val sx = snitch[0].toInt()
            val sy = snitch[1].toInt()
            px(canvas, sx, sy, GOLD_HI)
            fill.color = GOLD
            fill.alpha = 180
            canvas.drawRect(sx + 1f, sy + 1f, sx + 2f, sy + 2f, fill)
            fill.alpha = 90
            val wob = (sin(t * 9f) * 2f).toInt()
            canvas.drawRect((sx - 3).toFloat(), (sy + wob).toFloat(), (sx - 2).toFloat(), (sy + wob + 1).toFloat(), fill)
            fill.alpha = 255
        }

        for (i in 0 until 5) {
            val x = when (i) {
                0 -> riders.seekerX
                1 -> riders.aX
                2 -> riders.bX
                3 -> riders.cX
                else -> riders.beaterX
            }
            fill.color = 0x2E5628
            fill.alpha = 120
            canvas.drawRect(x + 8f, 168f, x + 16f, 169f, fill)
            fill.alpha = 80
            canvas.drawRect(x + 9f, 169f, x + 15f, 170f, fill)
            fill.alpha = 255
        }
    }

    private fun drawBeaterBat(canvas: Canvas, x: Float, y: Float, facing: Int) {
        val hand = handX(x, facing).toInt()
        val hy = (y + 10f).toInt()
        rect(canvas, hand, hy - 7, 2, 7, WOOD)
        px(canvas, hand, hy - 7, WOOD_LIGHT)
        rect(canvas, hand - 1, hy - 10, 3, 3, WOOD)
        px(canvas, hand - 1, hy - 10, WOOD_LIGHT)
        px(canvas, hand + 1, hy - 8, WOOD_DARK)
    }

    private fun drawQuaffle(canvas: Canvas, x: Float, y: Float) {
        rect(canvas, x.toInt(), y.toInt(), 3, 3, 0xA83228)
        px(canvas, x.toInt(), y.toInt(), 0xD85A44)
        px(canvas, x.toInt() + 2, y.toInt() + 2, 0x7A1A1A)
    }

    private fun bludgerPositions(t: Float, aX: Float, aY: Float): FloatArray {
        val phase = t % PERIOD
        var b1x = 200f + 110f * sin(t * 0.5f + 1.2f)
        var b1y = 80f + 18f * sin(t * 0.9f)
        val b2x = 170f + 95f * sin(t * 0.43f + 4.0f)
        val b2y = 58f + 14f * sin(t * 0.7f + 2f)
        if (phase in 32f..64f) {
            val k = (phase - 32f) / 32f
            val blend = sin(k * PI.toFloat())
            b1x += (aX + 16f - b1x) * blend
            b1y += (aY + 6f - b1y) * blend
        }
        return floatArrayOf(b1x, b1y, b2x, b2y)
    }

    private fun drawGroundEgg(canvas: Canvas, t: Float, egg: QuidditchEggFrame) {
        when (egg.egg) {
            QuidditchEgg.BLUDGER_STANDS -> drawBludgerStands(canvas, egg.progress)
            QuidditchEgg.HAGRID -> drawHagrid(canvas, t)
            QuidditchEgg.DOBBY -> drawDobby(canvas, egg.progress)
            QuidditchEgg.PEEVES_CONFETTI -> drawConfetti(canvas, t, egg.progress)
            QuidditchEgg.SIGN -> drawSign(canvas, t)
            QuidditchEgg.MANDRAGORA -> drawMandragora(canvas, t, egg.progress)
            QuidditchEgg.OWL_DROP -> drawLetter(canvas, egg.progress)
            QuidditchEgg.ELF_TRAY -> drawElf(canvas, t, egg.progress)
            QuidditchEgg.SORTING_HAT -> drawSortingHat(canvas, t)
            QuidditchEgg.FROG_RAIN -> drawFrogs(canvas, t, egg.progress)
            QuidditchEgg.SWEEP_BROOM -> drawSweeper(canvas, t, egg.progress)
            QuidditchEgg.MARAUDER_MAP -> drawMarauderMap(canvas, egg.progress)
            QuidditchEgg.SNITCH_SHOULDER -> drawSnitchShoulder(canvas, t, egg.progress)
            QuidditchEgg.MRS_NORRIS -> drawMrsNorris(canvas, t, egg.progress)
            QuidditchEgg.PEEVES_PAINT -> drawPeevesPaint(canvas, t, egg.progress)
            QuidditchEgg.QUIDDITCH_CUP -> drawCup(canvas, t, egg.progress)
            QuidditchEgg.LEPRECHAUN -> drawLeprechaun(canvas, t, egg.progress)
            QuidditchEgg.VEELA_MIST -> drawVeela(canvas, t, egg.progress)
            QuidditchEgg.CHOCOLATE_FROG -> drawChocolateFrog(canvas, t, egg.progress)
            else -> Unit
        }
    }

    private fun drawBludgerStands(canvas: Canvas, progress: Float) {
        if (progress < 0.55f) {
            val k = progress / 0.55f
            val x = (220f + (120f - 220f) * k).toInt()
            val y = (120f + (102f - 120f) * k - sin(k * PI.toFloat()) * 20f).toInt()
            rect(canvas, x, y, 3, 3, 0x22222A)
            px(canvas, x, y, 0x44444E)
            for (i in 1..3) {
                fill.color = 0x2A2A32
                fill.alpha = 90 - i * 25
                canvas.drawRect((x - i * 2).toFloat(), (y + i).toFloat(),
                    (x - i * 2 + 1).toFloat(), (y + i + 1).toFloat(), fill)
            }
            fill.alpha = 255
        } else {
            val k = (progress - 0.55f) / 0.45f
            val cx = 120
            val cy = 102
            for (i in 0 until 12) {
                val ang = i / 12f * 2f * PI.toFloat()
                val radius = 2f + k * 12f
                fill.color = if (i % 2 == 0) 0xD8C8A0 else 0x8A6A20
                fill.alpha = ((1f - k) * 210).toInt().coerceIn(0, 255)
                canvas.drawRect(
                    (cx + cos(ang) * radius).toFloat(),
                    (cy + sin(ang) * radius * 0.8f).toFloat(),
                    (cx + cos(ang) * radius + 1).toFloat(),
                    (cy + sin(ang) * radius * 0.8f + 1).toFloat(),
                    fill
                )
            }
            fill.alpha = 255
        }
    }

    private fun drawHagrid(canvas: Canvas, t: Float) {
        val x = 52
        val y = 94
        hagridSprite.draw(canvas, x, y, spritePaint)
        val handY = y + 5 + (sin(t * 3f) * 3f).toInt()
        rect(canvas, x + 15, handY, 3, 3, 0xD8B08C)
        rect(canvas, x + 15, handY, 3, 1, 0xE8C89C)
    }

    private fun drawDobby(canvas: Canvas, progress: Float) {
        if (progress in 0.15f..0.62f) {
            val x = 178
            val y = 148 + (sin(progress * 20f) * 1f).toInt()
            dobbySprite.draw(canvas, x, y, spritePaint)
            rect(canvas, x + 6, y + 3, 2, 2, 0xE8E0D0)
        } else if (progress in 0.62f..0.82f) {
            val k = (progress - 0.62f) / 0.2f
            for (i in 0 until 8) {
                val ang = i / 8f * 2f * PI.toFloat()
                fill.color = 0x8A9AB0
                fill.alpha = ((1f - k) * 160).toInt().coerceIn(0, 255)
                canvas.drawRect(
                    (182 + cos(ang) * k * 10f).toFloat(),
                    (152 + sin(ang) * k * 8f).toFloat(),
                    (182 + cos(ang) * k * 10f + 1).toFloat(),
                    (152 + sin(ang) * k * 8f + 1).toFloat(),
                    fill
                )
            }
            fill.alpha = 255
        }
    }

    private fun drawConfetti(canvas: Canvas, t: Float, progress: Float) {
        for (i in 0 until 26) {
            val speed = 0.5f + (hash(i, 1) % 50) / 100f
            val cycle = (progress * speed * 5f + (hash(i, 2) % 100) / 100f) % 1f
            val x = 40 + hash(i, 3) % 300 + (sin(t * 8f + i) * 3f).toInt()
            val y = (cycle * 150f).toInt() - 10
            fill.color = CROWD_COLORS[i % CROWD_COLORS.size]
            fill.alpha = 220
            canvas.drawRect(x.toFloat(), y.toFloat(), (x + 1).toFloat(), (y + 1).toFloat(), fill)
        }
        fill.alpha = 255
    }

    private fun drawSign(canvas: Canvas, t: Float) {
        val x = 244 + (sin(t * 2.5f) * 1.5f).toInt()
        val y = 90
        rect(canvas, x + 6, y + 7, 1, 13, WOOD_DARK)
        signSprite.draw(canvas, x, y, spritePaint)
    }

    private fun drawMandragora(canvas: Canvas, t: Float, progress: Float) {
        val x = 114
        val y = 96
        val frame = if ((t * 4f).toInt() % 2 == 0) 0 else 1
        mandragoraSprites[frame].draw(canvas, x, y, spritePaint)
        if (progress > 0.3f) {
            rect(canvas, x + 2, y - 3, 1, 2, 0xE8E0D0)
            rect(canvas, x + 4, y - 3, 1, 2, 0xE8E0D0)
        }
    }

    private fun drawLetter(canvas: Canvas, progress: Float) {
        if (progress < 0.55f) return
        val k = (progress - 0.55f) / 0.45f
        val x = 250 - (40 * k).toInt() + (sin(k * 10f) * 4f).toInt()
        val y = 42 + (80 * k).toInt()
        letterSprite.draw(canvas, x, y, spritePaint)
    }

    private fun drawElf(canvas: Canvas, t: Float, progress: Float) {
        val x = (-20 + (W + 40) * progress).toInt()
        val y = 92 + (sin(progress * 8f + t) * 2f).toInt()
        elfSprite.draw(canvas, x, y, spritePaint)
    }

    private fun drawSortingHat(canvas: Canvas, t: Float) {
        val bob = (sin(t * 4f) * 2f).toInt()
        hatSprites[if ((t * 4f).toInt() % 2 == 0) 0 else 1].draw(canvas, 320, 96 + bob, spritePaint)
    }

    private fun drawFrogs(canvas: Canvas, t: Float, progress: Float) {
        for (i in 0 until 6) {
            val delay = i * 0.08f
            if (progress < delay) continue
            val k = ((progress - delay) / 0.55f).coerceIn(0f, 1f)
            val x = 42 + i * 52 + (sin(t * 6f + i) * 3f).toInt()
            val y = (10 + k * k * 150f).toInt()
            val hop = if (k >= 1f) -(abs(sin((progress - delay) * 9f)) * 3f).toInt() else 0
            frogSprite.draw(canvas, x, y + hop, spritePaint)
        }
    }

    private fun drawSweeper(canvas: Canvas, t: Float, progress: Float) {
        val x = (-40 + (W + 80) * progress).toInt()
        val y = 172
        val save = canvas.save()
        canvas.rotate(sin(t * 3f) * 4f, (x + 8).toFloat(), (y + 2).toFloat())
        broomSprite.draw(canvas, x, y, spritePaint)
        canvas.restoreToCount(save)
        for (i in 0 until 5) {
            fill.color = 0xC8B890
            fill.alpha = (120 - i * 20).coerceAtLeast(0)
            val dx = x - 4 - i * 3
            val dy = y + 3 - (i % 2)
            canvas.drawRect(dx.toFloat(), dy.toFloat(), (dx + 1).toFloat(), (dy + 1).toFloat(), fill)
        }
        fill.alpha = 255
    }

    private fun drawOwlCrash(canvas: Canvas, t: Float, progress: Float) {
        val hitX = 262
        val hitY = 44
        if (progress < 0.55f) {
            val k = progress / 0.55f
            val x = (-20 + (hitX + 20) * k).toInt()
            val y = hitY + (sin(k * PI.toFloat() * 3) * 2).toInt()
            owlSprites[if ((t * 8).toInt() % 2 == 0) 0 else 1].draw(canvas, x, y, spritePaint)
        } else if (progress < 0.72f) {
            val k = (progress - 0.55f) / 0.17f
            val x = hitX
            val y = hitY + (k * 10).toInt()
            owlSprites[if ((t * 8).toInt() % 2 == 0) 0 else 1].draw(canvas, x, y, spritePaint)
            for (i in 0 until 8) {
                val ang = i / 8f * 2f * PI.toFloat()
                px(canvas, x + 4 + (cos(ang) * k * 8).toInt(),
                    y + 2 + (sin(ang) * k * 8).toInt(), 0xF0E8D0)
            }
            fill.color = 0x9FB4D0
            fill.alpha = (80 * (1f - k)).toInt().coerceIn(0, 255)
            canvas.drawRect((hitX + 1).toFloat(), 28f, (hitX + 2).toFloat(), 62f, fill)
            fill.alpha = 255
        } else {
            val k = (progress - 0.72f) / 0.28f
            val x = (hitX - (hitX + 20) * k).toInt()
            owlSprites[if ((t * 8).toInt() % 2 == 0) 0 else 1].draw(canvas, x, hitY, spritePaint)
        }
    }

    private fun drawMarauderMap(canvas: Canvas, progress: Float) {
        val x = 244
        val y = 90
        val unfold = (progress / 0.2f).coerceIn(0f, 1f)
        val w = (12 * unfold).toInt().coerceAtLeast(1)
        MAP_ROWS.forEachIndexed { ry, row ->
            for (i in 0 until min(w, row.length)) {
                when (row[i]) {
                    'w' -> px(canvas, x + i, y + ry, 0xE8DCC0)
                    'k' -> px(canvas, x + i, y + ry, 0x3A2A1E)
                }
            }
        }
        rect(canvas, x - 1, y, 2, 9, 0x8A6A20)
    }

    private fun drawSnitchShoulder(canvas: Canvas, t: Float, progress: Float) {
        val x = 234
        val y = 109
        val flap = (sin(t * 10f)).toInt()
        px(canvas, x - 2, y + flap, 0xF0E8D0)
        px(canvas, x + 3, y + flap, 0xF0E8D0)
        px(canvas, x, y, 0xE8C24A)
        px(canvas, x + 1, y, 0xFFE9A0)
        if ((t * 6).toInt() % 2 == 0) {
            px(canvas, x - 1, y - 1, 0xFFE9A0)
            px(canvas, x + 2, y + 1, 0xE8C24A)
        }
    }

    private fun drawMrsNorris(canvas: Canvas, t: Float, progress: Float) {
        val x = 30 + (300 * progress).toInt()
        val y = 178
        rect(canvas, x, y, 6, 3, 0x3A3A46)
        rect(canvas, x + 5, y - 2, 4, 3, 0x3A3A46)
        px(canvas, x + 6, y - 3, 0x3A3A46)
        px(canvas, x + 8, y - 3, 0x3A3A46)
        px(canvas, x + 6, y - 1, 0xE8D24A)
        px(canvas, x + 8, y - 1, 0xE8D24A)
        val tail = (sin(t * 5f) * 1.5f).toInt()
        px(canvas, x - 1, y + tail, 0x3A3A46)
        px(canvas, x - 2, y + 1 + tail, 0x3A3A46)
    }

    private fun drawPeevesPaint(canvas: Canvas, t: Float, progress: Float) {
        val bx = 70
        val by = (34 + progress * 44).toInt()
        rect(canvas, bx, by, 4, 4, 0x5A3E8E)
        rect(canvas, bx - 1, by - 1, 6, 1, 0x8A6A20)
        if (progress > 0.55f) {
            val colors = intArrayOf(0x7A4AB0, 0x3EB06A, 0xE8843A)
            val spots = intArrayOf(100, 108, 316, 104, 208, 116)
            for (i in 0 until 3) {
                val sx = spots[i * 2]
                val sy = spots[i * 2 + 1]
                val c = colors[i]
                px(canvas, sx, sy, c)
                px(canvas, sx + 1, sy, c)
                px(canvas, sx - 1, sy, c)
                px(canvas, sx, sy + 1, c)
                px(canvas, sx + 1, sy + 1, c)
                px(canvas, sx, sy + 2, c)
            }
        }
    }

    private fun drawCup(canvas: Canvas, t: Float, progress: Float) {
        val x = (-20 + (W + 40) * progress).toInt()
        val y = 96
        cupSprite.draw(canvas, x, y, spritePaint)
        for (i in 0 until 5) {
            val ang = i / 5f * 2f * PI.toFloat()
            val r = 6f + sin(t * 4f + i) * 2f
            px(canvas, x + 3 + (cos(ang) * r).toInt(), y + 3 + (sin(ang) * r).toInt(), 0xFFE9A0)
        }
    }

    private fun drawLeprechaun(canvas: Canvas, t: Float, progress: Float) {
        val x = 122
        val y = 96
        rect(canvas, x, y - 5, 6, 5, 0x2E7A46)
        rect(canvas, x + 1, y - 7, 4, 2, 0x1E5A34)
        rect(canvas, x + 2, y - 3, 2, 2, 0xD8B08C)
        px(canvas, x + 2, y - 2, 0x1A1410)
        px(canvas, x + 3, y - 2, 0x1A1410)
        rect(canvas, x + 7, y, 6, 3, 0x3A2A1E)
        rect(canvas, x + 8, y - 1, 4, 1, 0xE8C24A)
        for (i in 0 until 6) {
            val yy = y - 1 - ((progress * 30 + i * 7) % 18).toInt()
            px(canvas, x + 9 + (i * 3) % 5, yy, 0xFFE9A0)
        }
    }

    private fun drawVeela(canvas: Canvas, t: Float, progress: Float) {
        val x = 300
        val y = 92
        val pulse = (0.5f + 0.5f * sin(progress * PI.toFloat() * 3f)).coerceIn(0f, 1f)
        fill.color = 0xC8D0E0
        fill.alpha = (130 * pulse).toInt().coerceIn(0, 255)
        canvas.drawRect((x - 6).toFloat(), (y + 6).toFloat(), (x + 10).toFloat(), (y + 7).toFloat(), fill)
        fill.alpha = 255
        rect(canvas, x + 2, y + 1, 2, 3, 0xE8E8F0)
        rect(canvas, x, y + 4, 6, 4, 0xA8B4C8)
        px(canvas, x + 2, y + 2, 0x3A3A46)
        px(canvas, x + 3, y + 2, 0x3A3A46)
        for (i in 0 until 10) {
            px(canvas, x - 6 + hash(i, 3) % 14, y - 4 + hash(i, 4) % 14, 0xD8E0F0)
        }
    }

    private fun drawChocolateFrog(canvas: Canvas, t: Float, progress: Float) {
        val x = 60 + (140 * progress).toInt()
        val y = 100 - (abs(sin(progress * PI.toFloat() * 3f)) * 12f).toInt()
        chocFrogSprite.draw(canvas, x, y, spritePaint)
        if ((t * 5).toInt() % 2 == 0) {
            px(canvas, x + 5, y - 1, 0xE8C24A)
        }
    }

    private fun handX(x: Float, facing: Int): Float = x + if (facing > 0) 19f else 4f

    private fun handY(y: Float): Float = y + 8f

    private fun drawRider(
        canvas: Canvas,
        x: Float,
        y: Float,
        vx: Float,
        sprites: Array<PixelSprite>,
        t: Float,
        index: Int
    ) {
        val frame = (((t * 4f).toInt() + index) % 2 + 2) % 2
        val sprite = sprites[frame]
        val facing = when {
            vx > 0.03f -> 1
            vx < -0.03f -> -1
            else -> riderFacing[index]
        }
        riderFacing[index] = facing
        val save = canvas.save()
        if (facing < 0) {
            canvas.scale(-1f, 1f, (x.toInt() + 12).toFloat(), (y.toInt() + 8).toFloat())
        }
        sprite.draw(canvas, x.toInt(), y.toInt(), spritePaint)
        canvas.restoreToCount(save)
        fill.color = if (sprites === greenRiders) 0x2E6E46 else if (sprites === seekerRiders) GOLD else 0xA82A38
        val dir = if (vx >= 0f) -1 else 1
        val base = if (vx >= 0f) 4 else 20
        for (k in 1..3) {
            fill.alpha = (110 - k * 25).coerceAtLeast(0)
            val tx = (x + base + dir * k * 2).toInt()
            val ty = (y + 10 + k / 2).toInt()
            canvas.drawRect(tx.toFloat(), ty.toFloat(), (tx + 1).toFloat(), (ty + 1).toFloat(), fill)
        }
        fill.alpha = 255
    }

    private fun drawSnitchFlyby(canvas: Canvas, progress: Float) {
        val x = (-20 + (W + 40) * progress).toInt()
        val y = 112 + (10 * sin(progress * PI * 3)).toInt()
        spritePaint.alpha = 255
        snitchFlySprite.draw(canvas, x, y, spritePaint)
        for (i in 0 until 4) {
            fill.color = GOLD
            fill.alpha = 70 - i * 15
            val tx = x - 4 - i * 3
            val ty = y + 3 + (i % 2)
            canvas.drawRect(tx.toFloat(), ty.toFloat(), (tx + 1).toFloat(), (ty + 1).toFloat(), fill)
        }
        fill.alpha = 255
    }

    private fun drawZzz(canvas: Canvas, light: Light, progress: Float) {
        val tint = light.alpha / 255f
        val color = mix(0xE8E8F0, light.tint, tint * 0.5f)
        val baseX = 232
        val baseY = 104
        for (i in 0 until 3) {
            val appear = (progress * 3f - i).coerceIn(0f, 1f)
            if (appear <= 0f) continue
            val x = baseX + i * 4
            val y = baseY - i * 5 - (sin(progress * PI + i) * 2f).toInt()
            fill.color = color
            fill.alpha = (appear * 200).toInt().coerceIn(0, 255)
            canvas.drawRect(x.toFloat(), y.toFloat(), (x + 3).toFloat(), (y + 1).toFloat(), fill)
            canvas.drawRect((x + 2).toFloat(), (y + 1).toFloat(), (x + 3).toFloat(), (y + 2).toFloat(), fill)
            canvas.drawRect((x + 1).toFloat(), (y + 2).toFloat(), (x + 2).toFloat(), (y + 3).toFloat(), fill)
            canvas.drawRect(x.toFloat(), (y + 3).toFloat(), (x + 3).toFloat(), (y + 4).toFloat(), fill)
        }
        fill.alpha = 255
    }

    private fun drawFirework(canvas: Canvas, t: Float, progress: Float) {
        val bursts = intArrayOf(118, 62, 260, 54)
        for (b in 0 until 2) {
            val local = ((progress * 2.4f) - b * 0.4f).coerceIn(0f, 1f)
            if (local <= 0f || local >= 1f) continue
            val bx = bursts[b * 2]
            val by = bursts[b * 2 + 1]
            for (i in 0 until 14) {
                val ang = i / 14f * 2f * PI.toFloat() + b
                val radius = local * 18f
                val x = bx + (cos(ang) * radius).toInt()
                val y = by + (sin(ang) * radius * 0.8f + local * local * 10f).toInt()
                fill.color = when ((i + b) % 3) {
                    0 -> 0xFFE9A0
                    1 -> 0xE85A5A
                    else -> 0x7AC8E8
                }
                fill.alpha = ((1f - local) * 220).toInt().coerceIn(0, 255)
                canvas.drawRect(x.toFloat(), y.toFloat(), (x + 1).toFloat(), (y + 1).toFloat(), fill)
            }
        }
        fill.alpha = 255
    }

    private fun drawFeather(canvas: Canvas, progress: Float) {
        val x = (-10 + (W + 20) * progress).toInt()
        val y = 30 + (progress * (H - 70)).toInt() + (6 * sin(progress * PI * 4)).toInt()
        fill.color = 0xEDEDF4
        fill.alpha = 220
        canvas.drawRect(x.toFloat(), y.toFloat(), (x + 1).toFloat(), (y + 5).toFloat(), fill)
        canvas.drawRect((x - 1).toFloat(), (y + 1).toFloat(), (x).toFloat(), (y + 4).toFloat(), fill)
        canvas.drawRect((x + 1).toFloat(), (y + 1).toFloat(), (x + 2).toFloat(), (y + 4).toFloat(), fill)
        fill.alpha = 90
        canvas.drawRect((x - 3).toFloat(), (y + 5).toFloat(), (x).toFloat(), (y + 6).toFloat(), fill)
        fill.alpha = 255
    }

    private fun drawPatronus(canvas: Canvas, progress: Float) {
        val x = (-20 + (W + 40) * progress).toInt()
        val y = 162 + (3 * sin(progress * PI * 5)).toInt()
        fill.color = 0xBFE0F0
        fill.alpha = 210
        canvas.drawRect((x + 3).toFloat(), y.toFloat(), (x + 7).toFloat(), (y + 1).toFloat(), fill)
        canvas.drawRect((x + 2).toFloat(), (y + 1).toFloat(), (x + 8).toFloat(), (y + 3).toFloat(), fill)
        canvas.drawRect((x + 1).toFloat(), (y + 3).toFloat(), (x + 9).toFloat(), (y + 5).toFloat(), fill)
        canvas.drawRect((x + 3).toFloat(), (y + 5).toFloat(), (x + 7).toFloat(), (y + 6).toFloat(), fill)
        canvas.drawRect(x.toFloat(), (y + 1).toFloat(), (x + 2).toFloat(), (y + 3).toFloat(), fill)
        canvas.drawRect((x + 8).toFloat(), (y + 1).toFloat(), (x + 10).toFloat(), (y + 2).toFloat(), fill)
        for (i in 0 until 5) {
            fill.alpha = 70 - i * 12
            canvas.drawRect((x - 2 - i * 3).toFloat(), (y + 3 + (i % 2)).toFloat(),
                (x - 1 - i * 3).toFloat(), (y + 4 + (i % 2)).toFloat(), fill)
        }
        fill.alpha = 255
    }

    // --------------------------------------------------------------- light

    private fun skyColors(hour: Float): SkyColors {
        val h = ((hour % 24f) + 24f) % 24f
        for (i in 0 until SKY_KEYS.size - 1) {
            val a = SKY_KEYS[i]
            val b = SKY_KEYS[i + 1]
            if (h in a.hour..b.hour) {
                val k = if (b.hour > a.hour) (h - a.hour) / (b.hour - a.hour) else 0f
                return SkyColors(mix(a.top, b.top, k), mix(a.mid, b.mid, k), mix(a.horizon, b.horizon, k))
            }
        }
        val first = SKY_KEYS.first()
        return SkyColors(first.top, first.mid, first.horizon)
    }

    private fun lightAt(hour: Float): Light {
        val h = ((hour % 24f) + 24f) % 24f
        for (i in 0 until LIGHT_KEYS.size - 1) {
            val a = LIGHT_KEYS[i]
            val b = LIGHT_KEYS[i + 1]
            if (h in a.hour..b.hour) {
                val k = if (b.hour > a.hour) (h - a.hour) / (b.hour - a.hour) else 0f
                return Light(
                    mix(a.tint, b.tint, k),
                    (a.alpha + (b.alpha - a.alpha) * k).toInt(),
                    a.stars + (b.stars - a.stars) * k,
                    a.warmth + (b.warmth - a.warmth) * k
                )
            }
        }
        val first = LIGHT_KEYS.first()
        return Light(first.tint, first.alpha, first.stars, first.warmth)
    }

    private fun sunState(hour: Float): FloatArray? {
        val t = (hour - 5.5f) / 15f
        if (t < 0f || t > 1f) return null
        val x = -50f + (W + 100) * t
        val y = 158f - sin(PI.toFloat() * t) * 128f
        val low = (1f - 4f * (t - 0.5f) * (t - 0.5f)).coerceIn(0f, 1f)
        val edge = min(1f, min(t / 0.02f, (1f - t) / 0.02f))
        return floatArrayOf(x, y, max(0f, edge), low)
    }

    private fun moonState(hour: Float): FloatArray? {
        val t = (((hour - 19f) % 24f + 24f) % 24f) / 12f
        if (t > 1f) return null
        val x = -50f + (W + 100) * t
        val y = 152f - sin(PI.toFloat() * t) * 122f
        val edge = min(1f, min(t / 0.02f, (1f - t) / 0.02f))
        return floatArrayOf(x, y, max(0f, edge))
    }

    private fun moonBitmap(phase: Float): Bitmap {
        val step = MoonPhase.step(phase)
        val cached = moonBitmap
        if (step == moonStep && cached != null) return cached
        moonStep = step
        val size = MOON_HALO * 2 + 1
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val k = cos(phase * 2f * PI.toFloat())
        val waxing = phase < 0.5f
        val glow = 0.15f + (1f - k) * 0.5f * 0.45f
        for (dy in -MOON_HALO..MOON_HALO) {
            for (dx in -MOON_HALO..MOON_HALO) {
                val dist = hypot(dx.toFloat(), dy.toFloat())
                val threshold = BAYER[(dy + MOON_HALO and 3) * 4 + (dx + MOON_HALO and 3)] / 16f
                if (dist > MOON_R) {
                    val fall = 1f - (dist - MOON_R) / (MOON_HALO - MOON_R)
                    if (fall > 0f && threshold < fall * glow) {
                        px(canvas, MOON_HALO + dx, MOON_HALO + dy, 0x9878F8)
                    }
                    continue
                }
                val half = sqrt((MOON_R * MOON_R - dy * dy).toFloat())
                val lit = if (waxing) dx >= k * half else dx <= -k * half
                if (lit) {
                    if (dist > MOON_R - 1.5f && threshold >= 0.6f) continue
                    px(canvas, MOON_HALO + dx, MOON_HALO + dy, moonDetail(dx, dy))
                } else if (threshold < 0.45f) {
                    px(canvas, MOON_HALO + dx, MOON_HALO + dy, 0x281060)
                }
            }
        }
        moonBitmap = bitmap
        return bitmap
    }

    private fun moonDetail(dx: Int, dy: Int): Int = when {
        dx in -6..-5 && dy == -6 -> 0xF8F8F8
        dx == -7 && dy == -5 -> 0xF8F8F8
        dx in -5..-3 && dy in -3..-2 -> 0xAC7C00
        dx in 2..3 && dy in 1..3 -> 0xAC7C00
        dx in -2..-1 && dy == 5 -> 0xAC7C00
        dx == 4 && dy == -4 -> 0xAC7C00
        dx == -6 && dy == 1 -> 0xAC7C00
        else -> 0xFCE0A8
    }

    private fun sunSprite(low: Float): Bitmap {
        val index = (low * 3f).toInt().coerceIn(0, 3)
        sunSprites[index]?.let { return it }
        val bitmap = Bitmap.createBitmap(25, 25, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val core = mix(0xFFF6D8, 0xFFB44E, 1f - index / 3f)
        val rim = mix(0xFFE4A0, 0xF09030, 1f - index / 3f)
        for (dy in -12..12) {
            for (dx in -12..12) {
                val dist = hypot(dx.toFloat(), dy.toFloat())
                val threshold = BAYER[(dy + 12 and 3) * 4 + (dx + 12 and 3)] / 16f
                if (dist <= 6f) {
                    px(canvas, 12 + dx, 12 + dy, if (dist < 4f) core else rim)
                } else if (dist <= 12f) {
                    val fall = 1f - (dist - 6f) / 6f
                    if (threshold < fall * 0.5f) px(canvas, 12 + dx, 12 + dy, 0xF0C070)
                }
            }
        }
        sunSprites[index] = bitmap
        return bitmap
    }

    private fun hourOf(clockMs: Long): Float {
        calendar.timeInMillis = clockMs
        return calendar.get(Calendar.HOUR_OF_DAY) + calendar.get(Calendar.MINUTE) / 60f
    }

    // -------------------------------------------------------------- helpers

    private fun rect(canvas: Canvas, x: Int, y: Int, w: Int, h: Int, color: Int, alpha: Int = 255) {
        if (w <= 0 || h <= 0) return
        fill.color = color
        fill.alpha = alpha
        canvas.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), fill)
        fill.alpha = 255
    }

    private fun px(canvas: Canvas, x: Int, y: Int, color: Int) {
        fill.color = color
        fill.alpha = 255
        canvas.drawRect(x.toFloat(), y.toFloat(), (x + 1).toFloat(), (y + 1).toFloat(), fill)
    }

    private fun drawRows(canvas: Canvas, rows: List<String>, main: Int, shade: Int, x: Int, y: Int) {
        rows.forEachIndexed { ry, row ->
            row.forEachIndexed { rx, ch ->
                when (ch) {
                    '#' -> px(canvas, x + rx, y + ry, main)
                    '+' -> px(canvas, x + rx, y + ry, shade)
                }
            }
        }
    }

    private fun mix(c1: Int, c2: Int, t: Float): Int {
        val tt = t.coerceIn(0f, 1f)
        val r = ((c1 shr 16 and 0xFF) + ((c2 shr 16 and 0xFF) - (c1 shr 16 and 0xFF)) * tt).toInt()
        val g = ((c1 shr 8 and 0xFF) + ((c2 shr 8 and 0xFF) - (c1 shr 8 and 0xFF)) * tt).toInt()
        val b = ((c1 and 0xFF) + ((c2 and 0xFF) - (c1 and 0xFF)) * tt).toInt()
        return (r shl 16) or (g shl 8) or b
    }

    private fun hash(a: Int, b: Int, salt: Int = 0): Int {
        var n = a * 73856093 xor b * 19349663 xor salt * 83492791
        n = (n xor (n ushr 13)) * 1274126177
        return (n xor (n ushr 16)) and 0x7FFFFFFF
    }
}
