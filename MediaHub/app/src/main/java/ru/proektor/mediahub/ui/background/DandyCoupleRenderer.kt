package ru.proektor.mediahub.ui.background

import android.graphics.Canvas
import android.graphics.Paint
import ru.proektor.mediahub.data.BeachActivity
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

internal class DandyCoupleRenderer {

    companion object {
        const val GROUND = 196
        private const val WATER = 164
        private const val PI_F = 3.1415927f
        private const val FIRE_X = 210
        private const val FIRE_Y = GROUND - 8
        private const val BOY_X = 184
        private const val GIRL_X = 196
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

    fun draw(
        canvas: Canvas,
        activity: BeachActivity,
        time: Float,
        colors: SceneColors,
        bank: SceneSprites
    ) {
        when (activity) {
            BeachActivity.KITE -> drawDay(canvas, time)
            BeachActivity.RUN -> drawRun(canvas, time, colors)
            BeachActivity.SANDCASTLE -> drawSandcastle(canvas, time, colors)
            BeachActivity.SWIM -> drawSwim(canvas, time, colors)
            BeachActivity.FRISBEE -> drawFrisbee(canvas, time)
            BeachActivity.PICNIC -> drawPicnic(canvas, time, bank)
            BeachActivity.SUNRISE -> drawSunrise(canvas, time)
            BeachActivity.LOG -> drawSunset(canvas, time)
            BeachActivity.FISHING -> drawFishing(canvas, time)
            BeachActivity.BOAT -> drawPaperBoat(canvas, time, colors)
            BeachActivity.CAMPFIRE -> drawNight(canvas, time, colors, bank)
            BeachActivity.DANCE -> drawDance(canvas, time, colors, bank)
            BeachActivity.STARS -> drawStargazing(canvas, time, colors)
            BeachActivity.SLEEP -> drawSleep(canvas, time, colors)
        }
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

        props.log.draw(canvas, 176, GROUND)
        props.flower.draw(canvas, girlX + 7, GROUND - 12)

        characters.draw(canvas, boyX, GROUND, false, boyPose, false)
        characters.draw(canvas, girlX, GROUND, true, girlPose, false)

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
        props.blanket.draw(canvas, 174, GROUND - 6)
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

    private fun drawRun(canvas: Canvas, time: Float, colors: SceneColors) {
        val x = -50f + (time * 26f) % (SceneRenderer.W + 100f)
        val frame = ((time * 1000f / 140f).toInt()) % 2
        val pose = if (frame == 0) ActorPose.RUN_A else ActorPose.RUN_B
        characters.draw(canvas, x.toInt(), GROUND, false, pose, false)
        characters.draw(canvas, (x - 14f).toInt(), GROUND, true, pose, false)
        if (frame == 0) {
            px(canvas, x.toInt() - 3, GROUND - 1, colors.sandShadow, 2, 1)
            px(canvas, (x - 17f).toInt(), GROUND - 1, colors.sandShadow, 2, 1)
        }
    }

    private fun drawSunrise(canvas: Canvas, time: Float) {
        val loop = time % 44f
        val lean = loop in 14f..26f
        props.blanket.draw(canvas, 158, GROUND - 8)
        characters.draw(canvas, 166, GROUND, false, if (lean) ActorPose.SIT_ARM else ActorPose.SIT, false)
        characters.draw(canvas, 194, GROUND, true, if (lean) ActorPose.SIT_LEAN else ActorPose.SIT, false)
        props.cup.draw(canvas, 174, GROUND - 8)
        props.cup.draw(canvas, 191, GROUND - 8)
        drawSteam(canvas, 175, GROUND - 11, time, CoupleProps.CREAM)
        drawSteam(canvas, 192, GROUND - 11, time * 0.8f, CoupleProps.CREAM)
        if (loop in 30f..36f) {
            props.heart.draw(canvas, 180, 150 - ((loop - 30f) * 1.2f).toInt())
        }
    }

    private fun drawSandcastle(canvas: Canvas, time: Float, colors: SceneColors) {
        val loop = time % 52f
        val working = loop < 28f
        drawCastle(canvas, 196, GROUND, time, colors)
        characters.draw(
            canvas, 162, GROUND, false,
            if (working) ActorPose.OFFER else ActorPose.STAND, false
        )
        characters.draw(
            canvas, 228, GROUND, true,
            if (working) ActorPose.OFFER else ActorPose.LOOK_UP, false
        )
        props.bucket.draw(canvas, 146, GROUND - 6)
        if (!working && loop in 32f..40f) {
            props.heart.draw(canvas, 190, 166 - ((loop - 32f) * 1.1f).toInt())
        }
    }

    private fun drawCastle(canvas: Canvas, cx: Int, baseY: Int, time: Float, colors: SceneColors) {
        val body = colors.glow
        val shade = colors.sandDark
        val dark = colors.sandShadow

        rect(canvas, cx - 16, baseY - 12, 32, 12, body)
        rect(canvas, cx + 10, baseY - 12, 6, 12, shade)
        for (i in -16 until 16 step 5) {
            rect(canvas, cx + i, baseY - 15, 3, 3, body)
        }

        rect(canvas, cx - 6, baseY - 20, 12, 8, body)
        rect(canvas, cx + 3, baseY - 20, 3, 8, shade)
        for (i in -6 until 6 step 4) {
            rect(canvas, cx + i, baseY - 23, 3, 3, body)
        }

        rect(canvas, cx - 23, baseY - 17, 8, 17, body)
        rect(canvas, cx - 18, baseY - 17, 3, 17, shade)
        rect(canvas, cx + 15, baseY - 17, 8, 17, body)
        rect(canvas, cx + 20, baseY - 17, 3, 17, shade)
        for (i in 0..1) {
            rect(canvas, cx - 23 + i * 4, baseY - 20, 3, 3, body)
            rect(canvas, cx + 15 + i * 4, baseY - 20, 3, 3, body)
        }

        rect(canvas, cx - 4, baseY - 8, 8, 8, dark)
        rect(canvas, cx - 2, baseY - 6, 4, 6, shade)
        px(canvas, cx - 1, baseY - 18, dark, 2, 2)
        px(canvas, cx + 5, baseY - 18, dark, 2, 2)

        rect(canvas, cx, baseY - 28, 1, 10, dark)
        val wave = (sin(time * 3f) * 1.2f).toInt()
        props.flag.draw(canvas, cx + 1 + wave, baseY - 28)

        for (x in cx - 26..cx + 26 step 3) {
            px(canvas, x, baseY + 1, dark)
        }
    }

    private fun drawSwim(canvas: Canvas, time: Float, colors: SceneColors) {
        val boyX = 142 + (sin(time * 0.4f) * 8f).toInt()
        val girlX = 196 + (sin(time * 0.3f + 1.2f) * 10f).toInt()
        val boyBob = (sin(time * 2.2f) * 2f).toInt()
        val girlBob = (sin(time * 1.8f + 0.8f) * 2f).toInt()
        val boyDown = (time % 7f) in 3.2f..4.4f
        val girlDown = (time % 9f) in 5.4f..6.6f

        if (!boyDown) drawSwimmer(canvas, boyX, WATER - 12 + boyBob, false)
        if (!girlDown) drawSwimmer(canvas, girlX, WATER - 12 + girlBob, true)

        if (boyDown) drawSplash(canvas, boyX - 2, WATER - 2, time, colors)
        if (girlDown) drawSplash(canvas, girlX + 2, WATER - 2, time, colors)
        if ((time * 1.4f).toInt() % 3 == 0) drawSplash(canvas, boyX - 5, WATER - 2, time, colors)
        if ((time * 1.1f).toInt() % 4 == 1) drawSplash(canvas, girlX + 5, WATER - 2, time, colors)
        if (!girlDown) props.ring.draw(canvas, girlX - 3, WATER - 4 + girlBob)
    }

    private fun drawSwimmer(canvas: Canvas, x: Int, y: Int, girl: Boolean) {
        rect(canvas, x, y, 5, 4, CoupleProps.DARK)
        rect(canvas, x + 1, y - 1, 4, 1, CoupleProps.DARK)
        px(canvas, x + 4, y + 1, CoupleProps.CREAM)
        if (girl) {
            rect(canvas, x - 1, y + 1, 2, 3, CoupleProps.DARK)
            px(canvas, x - 1, y + 2, CoupleProps.CORAL)
        }
        rect(canvas, x - 1, y + 4, 7, 1, CoupleProps.DARK)
    }

    private fun drawSplash(canvas: Canvas, x: Int, y: Int, time: Float, colors: SceneColors) {
        val step = (time * 9f).toInt() % 3
        px(canvas, x - 1, y, colors.seaLight, 3, 1)
        px(canvas, x + 1, y - 1, colors.wave)
        px(canvas, x - 3, y - step, colors.wave)
        px(canvas, x + 4, y - (2 - step), colors.wave)
    }

    private fun drawFrisbee(canvas: Canvas, time: Float) {
        val period = 4.4f
        val cycle = (time / period).toInt()
        val t = (time % period) / period
        val right = cycle % 2 == 0
        val leftX = 142
        val rightX = 246
        val fromX = if (right) leftX else rightX
        val toX = if (right) rightX else leftX
        val flying = t < 0.72f
        val p = (t / 0.72f).coerceIn(0f, 1f)
        val discX = fromX + (toX - fromX) * p
        val discY = GROUND - 18 - (sin(p * PI_F) * 20f)

        val boyPose = if (right) {
            if (flying) ActorPose.POINT else ActorPose.OFFER
        } else {
            if (flying) ActorPose.LOOK_UP else ActorPose.POINT_LEFT
        }
        val girlPose = if (right) {
            if (flying) ActorPose.LOOK_UP else ActorPose.POINT_LEFT
        } else {
            if (flying) ActorPose.POINT else ActorPose.OFFER
        }

        characters.draw(canvas, leftX, GROUND, false, boyPose, false)
        characters.draw(canvas, rightX, GROUND, true, girlPose, false)
        if (flying) {
            props.disc.draw(canvas, discX.toInt(), discY.toInt())
        }
    }

    private fun drawPicnic(canvas: Canvas, time: Float, bank: SceneSprites) {
        val loop = time % 48f
        val stealing = loop in 20f..30f
        props.blanket.draw(canvas, 164, GROUND - 8)
        props.basket.draw(canvas, 176, GROUND - 16)
        characters.draw(canvas, 170, GROUND, false, ActorPose.SIT, false)
        characters.draw(
            canvas, 198, GROUND, true,
            if (stealing) ActorPose.SIT_ARM else ActorPose.SIT, false
        )
        if (!stealing || loop > 27f) props.sandwich.draw(canvas, 184, GROUND - 8)
        props.bottle.draw(canvas, 190, GROUND - 10)
        if (stealing) {
            val p = (loop - 20f) / 10f
            val x: Int
            val y: Int
            if (p < 0.6f) {
                val k = p / 0.6f
                x = (360f - k * 166f).toInt()
                y = (64f + k * 62f).toInt()
            } else {
                val k = (p - 0.6f) / 0.4f
                x = (194f + k * 120f).toInt()
                y = (126f - k * 58f).toInt()
            }
            val sprite = if (((time * 5f).toInt() % 2) == 0) bank.bird1 else bank.bird2
            sprite.draw(canvas, x, y)
            if (p > 0.35f) props.sandwich.draw(canvas, x + 6, y + 4)
        }
        if (loop in 36f..42f) {
            props.heart.draw(canvas, 184, 176 - ((loop - 36f) * 1.2f).toInt())
        }
    }

    private fun drawFishing(canvas: Canvas, time: Float) {
        val loop = time % 64f
        val boyX = 96
        val girlX = 286
        val boyPose = if (loop in 30f..38f) ActorPose.LEAN else ActorPose.STAND
        val girlPose = if (loop in 52f..60f) ActorPose.LEAN else ActorPose.STAND
        characters.draw(canvas, boyX, GROUND, false, boyPose, false)
        characters.draw(canvas, girlX, GROUND, true, girlPose, false)

        drawRod(canvas, boyX + 8, GROUND - 17, boyX + 38, WATER - 12)
        drawRod(canvas, girlX + 6, GROUND - 17, girlX + 34, WATER - 12)

        val boyBite = loop in 30f..38f
        val girlBite = loop in 52f..60f
        val boyBob = if (boyBite) (loop.toInt() % 4) else (sin(time * 1.3f) * 1f).toInt()
        val girlBob = if (girlBite) (loop.toInt() % 4) else (sin(time * 1.1f + 2f) * 1f).toInt()

        pixelLine(canvas, boyX + 38, WATER - 12, boyX + 38, WATER - 4 + boyBob, CoupleProps.CREAM)
        pixelLine(canvas, girlX + 34, WATER - 12, girlX + 34, WATER - 4 + girlBob, CoupleProps.CREAM)
        px(canvas, boyX + 38, WATER - 5 + boyBob, CoupleProps.CORAL, 2, 2)
        px(canvas, girlX + 34, WATER - 5 + girlBob, CoupleProps.CORAL, 2, 2)
        props.bucket.draw(canvas, boyX - 12, GROUND - 8)

        if (boyBite) drawFishJump(canvas, boyX + 40, (loop - 30f) / 8f)
        if (girlBite) drawFishJump(canvas, girlX + 36, (loop - 52f) / 8f)
        if (loop in 40f..44f) {
            props.heart.draw(canvas, 190, 150 - ((loop - 40f) * 1.4f).toInt())
        }
    }

    private fun drawRod(canvas: Canvas, x0: Int, y0: Int, x1: Int, y1: Int) {
        pixelLine(canvas, x0, y0, x1, y1, CoupleProps.BROWN)
    }

    private fun drawFishJump(canvas: Canvas, x: Int, k: Float) {
        if (k < 0f || k > 1f) return
        val jumpX = x + (k * 12f).toInt()
        val jumpY = WATER - 6 - (sin(k * PI_F) * 12f).toInt()
        props.fish.draw(canvas, jumpX, jumpY)
    }

    private fun drawPaperBoat(canvas: Canvas, time: Float, colors: SceneColors) {
        val loop = time % 36f
        val sailing = loop in 12f..30f
        val pose = if (sailing) ActorPose.POINT else ActorPose.STAND
        characters.draw(canvas, 128, GROUND, false, pose, false)
        characters.draw(canvas, 158, GROUND, true, pose, false)
        if (sailing) {
            val p = (loop - 12f) / 18f
            val x = (156f + p * 190f).toInt()
            val y = WATER - 7 + (sin(time * 1.7f) * 1f).toInt()
            props.paperBoat.draw(canvas, x, y)
        }
        if (loop in 30f..32f) {
            drawSplash(canvas, 344, WATER - 2, time, colors)
        }
    }

    private fun drawStargazing(canvas: Canvas, time: Float, colors: SceneColors) {
        val loop = time % 40f
        props.blanketLong.draw(canvas, 156, GROUND - 10)
        val point = loop in 12f..22f
        val breath = if (sin(time * 0.7f) > 0.5f) -1 else 0
        characters.draw(
            canvas, 162, GROUND + breath, false,
            if (point) ActorPose.LIE_POINT else ActorPose.LIE, true
        )
        characters.draw(canvas, 188, GROUND, true, ActorPose.LIE, true)
        props.lantern.draw(canvas, 146, GROUND - 10)
        drawGlow(canvas, 148, GROUND - 7, colors)
        if (loop in 28f..34f) {
            props.heart.draw(canvas, 184, 174 - ((loop - 28f) * 1.4f).toInt())
        }
        val s = time % 23f
        if (s < 1.4f) {
            val k = s / 1.4f
            val x = (300f - k * 80f).toInt()
            val y = (30f + k * 18f).toInt()
            rect(canvas, x, y, 5, 1, colors.star)
            px(canvas, x - 2, y + 1, colors.starDim)
            px(canvas, x - 4, y + 2, colors.starDim)
        }
    }

    private fun drawSleep(canvas: Canvas, time: Float, colors: SceneColors) {
        props.blanketLong.draw(canvas, 152, GROUND - 10)
        props.lantern.draw(canvas, 147, GROUND - 10)
        drawGlow(canvas, 149, GROUND - 7, colors)
        val boyBreath = if (sin(time * 0.8f) > 0.4f) -1 else 0
        val girlBreath = if (sin(time * 0.8f + 0.9f) > 0.5f) -1 else 0
        characters.draw(canvas, 158, GROUND + boyBreath, false, ActorPose.LIE, true)
        characters.draw(canvas, 184, GROUND + girlBreath, true, ActorPose.LIE, true)
        val z = time % 2.4f
        if (z < 1.7f) {
            drawZ(canvas, 176 + (z * 3f).toInt(), 182 - (z * 8f).toInt(), colors)
            if (z > 0.7f) {
                drawZ(canvas, 184 + (z * 2f).toInt(), 176 - (z * 7f).toInt(), colors)
            }
        }
    }

    private fun drawSteam(canvas: Canvas, x: Int, y: Int, time: Float, color: Int) {
        for (i in 0 until 3) {
            val phase = (time * 0.8f + i * 0.37f) % 1f
            val sy = y - (phase * 7f).toInt()
            val sx = x + (phase * 3f).toInt() - 1
            px(canvas, sx, sy, alphaColor(color, 170 - i * 30))
        }
    }

    private fun drawGlow(canvas: Canvas, cx: Int, cy: Int, colors: SceneColors) {
        for (dy in -5..5) {
            for (dx in -7..7) {
                val distance = sqrt(dx * dx / 49f + dy * dy / 25f)
                if (distance >= 1f || distance < 0.4f) continue
                val threshold = BAYER[((dx + cx) and 3) * 4 + ((dy + cy) and 3)] / 16f
                if (threshold < (1f - distance) * 0.9f) {
                    px(canvas, cx + dx, cy + dy, alphaColor(colors.glowSoft, 80))
                }
            }
        }
    }

    private fun drawZ(canvas: Canvas, x: Int, y: Int, colors: SceneColors) {
        px(canvas, x, y, colors.star, 3, 1)
        px(canvas, x + 1, y + 1, colors.star)
        px(canvas, x, y + 2, colors.star, 3, 1)
    }

    private fun drawDance(canvas: Canvas, time: Float, colors: SceneColors, bank: SceneSprites) {
        drawFireGlow(canvas, colors, 1f)
        drawFireLogs(canvas)
        drawFire(canvas, time, bank)

        val sway = (sin(time * 3.2f) * 5f).toInt()
        characters.draw(canvas, 172 + sway, GROUND, false, ActorPose.DANCE, true)
        characters.draw(canvas, 226 - sway, GROUND, true, ActorPose.DANCE, true)

        val loop = time % 28f
        if (loop in 4f..10f) {
            val notes = if (((time * 2f).toInt() % 2) == 0) 1 else 2
            for (i in 0 until notes) {
                val x = 180 + i * 44 + (sin(time + i) * 3f).toInt()
                val y = 174 - ((loop - 4f) * 3f).toInt() - i * 4
                px(canvas, x, y, colors.glow, 2, 1)
                px(canvas, x + 1, y - 1, colors.glowSoft)
            }
        }
        if (loop in 16f..22f) {
            props.heart.draw(canvas, 198, 150 - ((loop - 16f) * 1.2f).toInt())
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
            rect(canvas, 181 + i * 2, GROUND - 9, 2, 3, color)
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
