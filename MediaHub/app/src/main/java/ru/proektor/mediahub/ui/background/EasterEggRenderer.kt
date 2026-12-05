package ru.proektor.mediahub.ui.background

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.cos
import kotlin.math.sin

internal class EasterEggRenderer {

    private companion object {
        const val INK = 0xFF140E0C.toInt()
        const val WHITE = 0xFFF8F8F8.toInt()
        const val SILVER = 0xFFD8E4F0.toInt()
        const val CREAM = 0xFFFCE0A8.toInt()
        const val GOLD = 0xFFF8B800.toInt()
        const val CORAL = 0xFFFF8A6A.toInt()
        const val RED = 0xFFD82800.toInt()
        const val PINK = 0xFFFF9AD5.toInt()
        const val PURPLE = 0xFF8C5AD8.toInt()
        const val VIOLET = 0xFF6438A8.toInt()
        const val GREEN = 0xFF58D854.toInt()
        const val DARK_GREEN = 0xFF187018.toInt()
        const val BLUE = 0xFF3CBCFC.toInt()
        const val GRAY = 0xFF9AA0A8.toInt()
        const val DARK_GRAY = 0xFF4A4E58.toInt()
        const val BROWN = 0xFF8B5A2B.toInt()
        const val DARK_BROWN = 0xFF4A2A12.toInt()
        const val PUDDLE = 0xFFF8D878.toInt()
        const val SAND_LIGHT = 0xFFFCD8A0.toInt()
        const val SAND_DARK = 0xFFC07028.toInt()
        const val WHALE = 0xFF3A4A78.toInt()
        const val DOLPHIN = 0xFF7A8A9E.toInt()
        const val GLASS = 0xFF58B078.toInt()
        const val FISH = 0xFF7AE0F8.toInt()
        const val PI_F = 3.1415927f
    }

    private val fill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isDither = false
    }

    private val evening = EveningEventRenderer()

    fun draw(
        canvas: Canvas,
        frame: EasterEggFrame?,
        layer: EggLayer,
        colors: SceneColors,
        sprites: SceneSprites
    ) {
        if (frame == null || frame.egg.layer != layer) return
        val t = frame.seconds
        when (frame.egg) {
            EasterEgg.DOG_PEE -> dogPee(canvas, t)
            EasterEgg.GULL_THEFT -> gullTheft(canvas, t)
            EasterEgg.SHARK_FIN -> sharkFin(canvas, t, colors)
            EasterEgg.DOLPHIN_FLOP -> dolphinFlop(canvas, t)
            EasterEgg.WHALE_SPOUT -> whaleSpout(canvas, t)
            EasterEgg.FISH_JUMP -> fishJump(canvas, t)
            EasterEgg.PELICAN_CHOKE -> pelicanChoke(canvas, t)
            EasterEgg.OCTOPUS_WAVE -> octopusWave(canvas, t)
            EasterEgg.COCONUT_BONK -> coconutBonk(canvas, t)
            EasterEgg.DRONE_DELIVERY -> droneDelivery(canvas, t)
            EasterEgg.CRAB_LUGGAGE -> crabLuggage(canvas, t, colors)
            EasterEgg.ANT_PICNIC -> antPicnic(canvas, t)
            EasterEgg.TURTLE_SIGN -> turtleSign(canvas, t)
            EasterEgg.PENGUIN_SURF -> penguinSurf(canvas, t)
            EasterEgg.MESSAGE_BOTTLE -> messageBottle(canvas, t)
            EasterEgg.ROOMBA_CRAB -> roombaCrab(canvas, t)
            EasterEgg.FLAMINGO_SANDAL -> flamingoSandal(canvas, t)
            EasterEgg.STARFISH_TAN -> starfishTan(canvas, t)
            EasterEgg.PINEAPPLE_DROP -> pineappleDrop(canvas, t)
            EasterEgg.CRAB_CASTLE -> crabCastle(canvas, t)
            EasterEgg.GUST,
            EasterEgg.LEAF_FALL,
            EasterEgg.BIRDS_ROOST,
            EasterEgg.GREEN_FLASH,
            EasterEgg.CLOUD_RAYS,
            EasterEgg.SUN_GLINT,
            EasterEgg.SUN_PATH,
            EasterEgg.BOAT_LANTERN,
            EasterEgg.POLLEN,
            EasterEgg.LIGHTHOUSE -> evening.drawDay(canvas, frame.egg, t, colors, sprites)
        }
    }

    private fun dogPee(canvas: Canvas, t: Float) {
        val ground = 200
        val running = t < 3f || t > 7.6f
        val x = when {
            t < 3f -> -26f + 74f * t / 3f
            t < 7.6f -> 48f
            else -> 48f + (t - 7.6f) * 110f
        }.toInt()
        val phase = running && ((t * 9f).toInt() and 1) == 0
        val lifted = t in 3.4f..7.2f
        val peeing = t in 3.8f..6.8f

        drawDog(canvas, x, ground, phase, running, lifted && !running, peeing)

        if (peeing) {
            for (i in 0..10) {
                val p = i / 10f
                val sx = (x + 1f - 14f * p).toInt()
                val sy = (ground - 6f + 6f * p * p).toInt()
                px(canvas, sx, sy, GOLD)
            }
        }
        if (t >= 3.8f) {
            val amount = ((t - 3.8f) / 3f).coerceIn(0f, 1f)
            val fade = if (t > 9.2f) (1f - (t - 9.2f) / 1.8f).coerceIn(0f, 1f) else 1f
            val width = ((4f + amount * 10f) * fade).toInt()
            if (width > 0) {
                rect(canvas, 36 - width / 2, ground + 1, width, 1, PUDDLE)
                rect(canvas, 37 - width / 2, ground + 2, width - 2, 1, PUDDLE)
                px(canvas, 32, ground - 1, GOLD)
                px(canvas, 30, ground, PUDDLE)
            }
        }
    }

    private fun drawDog(
        canvas: Canvas,
        x: Int,
        ground: Int,
        phase: Boolean,
        running: Boolean,
        lifted: Boolean,
        peeing: Boolean
    ) {
        val body = BROWN
        val dark = DARK_BROWN
        val top = ground - 9

        if (running) {
            px(canvas, x - 2, top - 1, body, 2, 1)
            px(canvas, x - 4, top - 2, 2, 1)
        } else {
            px(canvas, x - 1, top - 2, 1, 3, body)
            px(canvas, x - 3, top - 4, 2, 2, body)
        }

        rect(canvas, x, top, 10, 5, body)
        rect(canvas, x + 8, top - 4, 6, 5, body)
        rect(canvas, x + 9, top - 5, 3, 1, body)
        rect(canvas, x + 9, top - 5, 2, 2, dark)
        rect(canvas, x + 13, top - 2, 3, 2, CREAM)
        px(canvas, x + 15, top - 2, dark)
        px(canvas, x + 12, top - 3, dark)
        if (peeing) px(canvas, x + 10, top - 1, CORAL)

        if (running) {
            if (phase) {
                rect(canvas, x + 1, top + 5, 2, 3, body)
                rect(canvas, x + 1, top + 8, 2, 1, dark)
                rect(canvas, x + 6, top + 5, 2, 4, body)
                rect(canvas, x + 8, top + 5, 2, 3, body)
            } else {
                rect(canvas, x + 2, top + 5, 2, 4, body)
                rect(canvas, x + 1, top + 8, 2, 1, dark)
                rect(canvas, x + 5, top + 5, 2, 3, body)
                rect(canvas, x + 7, top + 5, 2, 4, body)
            }
        } else {
            rect(canvas, x + 2, top + 5, 2, 4, body)
            rect(canvas, x + 7, top + 5, 2, 4, body)
            if (lifted) {
                rect(canvas, x - 1, top + 3, 2, 2, body)
                rect(canvas, x - 3, top + 1, 2, 2, body)
            } else {
                rect(canvas, x + 4, top + 5, 2, 4, body)
            }
        }
    }

    private fun gullTheft(canvas: Canvas, t: Float) {
        val grabAt = 2.8f
        if (t < grabAt) {
            drawSandwich(canvas, 202, 196)
        }

        val x: Float
        val y: Float
        if (t < grabAt) {
            val p = t / grabAt
            x = 400f + (198f - 400f) * p
            y = 24f + 166f * p * p
        } else {
            val p = ((t - grabAt) / (9f - grabAt)).coerceIn(0f, 1f)
            x = 198f - 220f * p
            y = 190f - 174f * p * p
        }

        val flap = ((t * 9f).toInt() and 1) == 0
        drawGull(canvas, x.toInt(), y.toInt(), flap)

        if (t >= grabAt) {
            drawSandwich(canvas, x.toInt() + 8, y.toInt() + 1)
            val age = t - grabAt
            if (age < 1.2f) {
                val spread = (age * 8f).toInt()
                px(canvas, 205, 196 - spread, CREAM)
                px(canvas, 209, 194 + spread / 2, WHITE)
                px(canvas, 201, 193 - spread / 2, CREAM)
            }
        }
    }

    private fun sharkFin(canvas: Canvas, t: Float, colors: SceneColors) {
        val mainP = ((t - 0.5f) / 8.5f).coerceIn(0f, 1f)
        if (t > 0.5f && t < 9.2f) {
            val x = (330f - 300f * mainP).toInt()
            drawFin(canvas, x, 137, 1.6f, GRAY)
        }

        val babyP = ((t - 4.5f) / 7.5f).coerceIn(0f, 1f)
        if (t > 4.5f && t < 12.2f) {
            val x = (356f - 286f * babyP).toInt()
            drawFin(canvas, x, 149, 1f, GRAY)
        }

        val ballX = (306f - 330f * (t / 13f)).toInt()
        val bob = (sin(t * 3f) * 1.5f).toInt()
        drawBittenBall(canvas, ballX, 151 + bob, colors)
    }

    private fun drawFin(canvas: Canvas, x: Int, baseY: Int, scale: Float, color: Int) {
        val rows = (7 * scale).toInt().coerceAtLeast(3)
        for (i in 0..rows) {
            val width = ((rows - i) * 1.1f * scale).toInt().coerceAtLeast(1)
            rect(canvas, x - width / 2, baseY - i, width, 1, color)
        }
        px(canvas, x - 1, baseY - rows + 1, SILVER)
        rect(canvas, x - 8, baseY + 1, 16, 1, WHITE)
        rect(canvas, x - 15, baseY + 2, 9, 1, SILVER)
    }

    private fun drawBittenBall(canvas: Canvas, x: Int, y: Int, colors: SceneColors) {
        disc(canvas, x, y, 4, CORAL)
        rect(canvas, x - 4, y, 9, 2, WHITE)
        px(canvas, x - 3, y - 2, CREAM)
        disc(canvas, x + 3, y - 3, 2, colors.seaMid)
        px(canvas, x + 4, y - 4, colors.seaMid)
    }

    private fun dolphinFlop(canvas: Canvas, t: Float) {
        val jumpEnd = 2.2f
        if (t <= jumpEnd) {
            val p = t / jumpEnd
            val x = quad(100f, 126f, 165f, p)
            val y = quad(150f, 78f, 188f, p)
            val angle = -32f + 74f * p
            canvas.save()
            canvas.rotate(angle, x, y + 1)
            drawDolphin(canvas, x.toInt() - 6, y.toInt(), false, 0)
            canvas.restore()
            if (p < 0.2f) drawSplash(canvas, 100, 150, 1f - p * 5f)
            if (p > 0.8f) drawSplash(canvas, 165, 188, p)
        } else {
            val slide = ((t - 8f) / 4f).coerceIn(0f, 1f)
            val x = (165f - 52f * slide).toInt()
            val y = (188f - 32f * slide * slide).toInt()
            if (slide > 0f && slide < 1f) {
                rect(canvas, x, 190, 165 - x, 1, SAND_LIGHT)
                px(canvas, x + 4, 191, SAND_DARK)
                px(canvas, x + 10, 190, SAND_DARK)
            }
            val tail = if ((t * 5f).toInt() and 1 == 0) -1 else 1
            drawDolphin(canvas, x, y, t > 2.6f, tail)
            if (t in 4f..7f) {
                val z = ((t - 4f) * 8f).toInt()
                px(canvas, x + 15, y - 10 - z, CREAM)
                px(canvas, x + 16, y - 10 - z, CREAM)
                px(canvas, x + 15, y - 8 - z, CREAM)
            }
            if (slide >= 1f) drawSplash(canvas, x, y + 2, 1f)
        }
    }

    private fun drawDolphin(canvas: Canvas, x: Int, y: Int, sunglasses: Boolean, tail: Int) {
        rect(canvas, x, y, 12, 3, DOLPHIN)
        rect(canvas, x + 3, y - 2, 7, 2, DOLPHIN)
        rect(canvas, x + 10, y - 1, 4, 3, DOLPHIN)
        rect(canvas, x + 14, y, 2, 1, DOLPHIN)
        rect(canvas, x + 2, y + 2, 9, 1, SILVER)
        rect(canvas, x + 5, y + 3, 3, 1, DARK_GRAY)
        rect(canvas, x - 3, y - 2 + tail, 3, 1, DOLPHIN)
        rect(canvas, x - 5, y - 3 + tail, 2, 2, DOLPHIN)
        if (sunglasses) {
            rect(canvas, x + 10, y - 1, 4, 1, INK)
            px(canvas, x + 9, y - 1, INK)
        } else {
            px(canvas, x + 12, y - 1, INK)
        }
    }

    private fun whaleSpout(canvas: Canvas, t: Float) {
        val wx = if (t < 5f) 60 else (60f - 30f * (t - 5f)).toInt()
        val wy = 143
        rect(canvas, wx + 2, wy, 38, 6, WHALE)
        rect(canvas, wx + 36, wy - 3, 4, 6, WHALE)
        rect(canvas, wx + 40, wy - 6, 2, 3, WHALE)
        rect(canvas, wx + 42, wy - 8, 3, 2, WHALE)
        rect(canvas, wx + 44, wy - 10, 2, 2, WHALE)
        rect(canvas, wx, wy + 5, 46, 1, SILVER)
        px(canvas, wx + 30, wy, INK)

        if (t in 1.2f..5f) {
            val p = (t - 1.2f) / 3.8f
            val grow = sin(p * PI_F).coerceAtLeast(0f)
            val height = (grow * 54f).toInt()
            for (i in 0..height) {
                val spread = 1 + i / 7
                val sway = (sin(i * 0.55f + t * 5f) * spread).toInt()
                px(canvas, wx + 30 + sway, wy - 2 - i, WHITE)
                if (i % 4 == 0) px(canvas, wx + 29 + sway, wy - 3 - i, BLUE)
            }
            for (i in 0..6) {
                val a = t * 4f + i
                px(canvas, wx + 26 + (cos(a) * (6 + i)).toInt(), wy - height - 2, SILVER)
                px(canvas, wx + 36 + (sin(a) * (5 + i)).toInt(), wy - height - 4, WHITE)
            }
        }

        val gullX = (if (t < 5f) 30f + t * 24f else 150f + (t - 5f) * 45f).toInt()
        var gullY = 78
        if (t in 2f..2.6f) gullY += ((t - 2f) * 26f).toInt()
        if (t in 2.6f..4.8f) gullY = 94 + (sin(t * 6f) * 3f).toInt()
        drawGull(canvas, gullX, gullY, ((t * 9f).toInt() and 1) == 0)
        if (t in 2.4f..4.8f) {
            px(canvas, gullX + 2, gullY + 7, BLUE)
            px(canvas, gullX + 8, gullY + 6, SILVER)
            px(canvas, gullX - 2, gullY + 6, BLUE)
        }
    }

    private fun fishJump(canvas: Canvas, t: Float) {
        for (wave in 0 until 2) {
            for (i in 0 until 6) {
                val delay = wave * 3.6f + i * 0.55f
                val local = t - delay
                if (local < 0f || local > 1.25f) continue
                val p = local / 1.25f
                val baseX = 46f + i * 17f
                val flip = i == 5
                val x = baseX + (if (flip) -14f else 17f) * p
                val y = 151f - sin(p * PI_F) * (if (flip) 13f else 25f)
                drawFish(canvas, x.toInt(), y.toInt(), flip)
                if (p > 0.86f) {
                    drawSplash(canvas, x.toInt(), 151, (p - 0.86f) / 0.14f)
                }
            }
        }
    }

    private fun drawFish(canvas: Canvas, x: Int, y: Int, flip: Boolean) {
        if (!flip) {
            rect(canvas, x, y, 5, 2, SILVER)
            rect(canvas, x + 5, y + 1, 2, 1, FISH)
            rect(canvas, x - 2, y, 2, 2, BLUE)
            px(canvas, x + 1, y, INK)
        } else {
            rect(canvas, x, y, 5, 2, SILVER)
            rect(canvas, x - 2, y + 1, 2, 1, FISH)
            rect(canvas, x + 5, y, 2, 2, BLUE)
            px(canvas, x + 3, y, INK)
        }
    }

    private fun pelicanChoke(canvas: Canvas, t: Float) {
        val baseY = (148f + sin(t * 2f) * 1.5f).toInt()
        var bulge = 0
        if (t in 2.6f..4.5f) bulge = 1
        if (t in 4.5f..6.4f) bulge = 2
        val dip = if (t in 1.8f..2.8f) (sin((t - 1.8f) * PI_F) * 7f).toInt() else 0

        if (t < 8f) {
            drawPelican(canvas, 56, baseY + dip, bulge)
            if (bulge == 1) {
                rect(canvas, 78, baseY - 10, 3, 2, FISH)
                rect(canvas, 81, baseY - 11, 2, 1, FISH)
                px(canvas, 80, baseY - 10, INK)
            }
        } else {
            drawFlyingPelican(
                canvas,
                (56f + 60f * ((t - 8f) / 3f)).toInt(),
                (baseY - 62f * (t - 8f)).toInt()
            )
        }

        if (t > 4.2f && t < 6.5f) {
            drawBottle(canvas, 79, baseY - 8)
        }
        if (t >= 6.5f && t < 11f) {
            val x = 92f + (t - 6.5f) * 70f
            val bob = (sin(t * 3f) * 1.5f).toInt()
            drawBottle(canvas, x.toInt(), 152 + bob)
        }
        if (t in 6.4f..7.2f) {
            drawSplash(canvas, 84, 154, 1f - (t - 6.4f) / 0.8f)
        }
    }

    private fun drawPelican(canvas: Canvas, x: Int, y: Int, bulge: Int) {
        rect(canvas, x, y - 5, 13, 6, WHITE)
        rect(canvas, x + 2, y - 3, 7, 3, SILVER)
        rect(canvas, x + 10, y - 11, 4, 7, WHITE)
        rect(canvas, x + 12, y - 13, 4, 4, WHITE)
        px(canvas, x + 14, y - 12, INK)
        rect(canvas, x + 16, y - 11, 8 + bulge * 2, 1, GOLD)
        rect(canvas, x + 16, y - 10, 6 + bulge * 3, 1 + bulge * 2, CORAL)
        rect(canvas, x + 16, y - 9 + bulge * 2, 6 + bulge * 3, 1, GOLD)
        rect(canvas, x + 2, y + 1, 2, 1, GOLD)
    }

    private fun drawFlyingPelican(canvas: Canvas, x: Int, y: Int) {
        rect(canvas, x, y, 9, 4, WHITE)
        rect(canvas, x + 8, y - 4, 5, 4, WHITE)
        rect(canvas, x + 13, y - 4, 8, 1, GOLD)
        rect(canvas, x + 13, y - 3, 5, 1, CORAL)
        px(canvas, x + 11, y - 3, INK)
        rect(canvas, x - 5, y - 4, 6, 1, WHITE)
        rect(canvas, x + 2, y - 5, 4, 1, WHITE)
    }

    private fun octopusWave(canvas: Canvas, t: Float) {
        val rise = when {
            t < 1.5f -> t / 1.5f
            t > 7.5f -> ((10f - t) / 2.5f).coerceIn(0f, 1f)
            else -> 1f
        }
        if (rise <= 0f) return

        val cx = 300
        val headY = (154f - 18f * rise).toInt()

        for (i in 0 until 4) {
            val tx = cx - 7 + i * 5
            val length = (8 + i % 2 * 2) * rise
            for (j in 0..length.toInt()) {
                val y = headY + 7 + j
                val sway = (sin(t * 3f + i * 1.4f + j * 0.35f) * 2f).toInt()
                if (y < 155) px(canvas, tx + sway, y, if (j > length - 2) VIOLET else PURPLE)
            }
        }

        rect(canvas, cx - 7, headY, 14, 8, PURPLE)
        rect(canvas, cx - 5, headY - 2, 10, 2, PURPLE)
        rect(canvas, cx - 3, headY - 3, 6, 1, PURPLE)
        rect(canvas, cx - 4, headY + 3, 2, 2, WHITE)
        rect(canvas, cx + 2, headY + 3, 2, 2, WHITE)
        px(canvas, cx - 3, headY + 4, INK)
        px(canvas, cx + 3, headY + 4, INK)

        if (t in 1.5f..4.2f) {
            for (j in 0..7) {
                val ax = cx + 7 + j
                val ay = headY + 4 - j + (sin(t * 7f + j) * 1.5f).toInt()
                px(canvas, ax, ay, PURPLE)
            }
            px(canvas, cx + 15, headY - 4, VIOLET)
        }

        if (t in 4.2f..6.2f) {
            val hatX = (372f - 36f * (t - 4.2f)).toInt()
            drawHat(canvas, hatX, 148)
        }
        if (t >= 6.2f && rise > 0f) {
            drawHat(canvas, cx, headY - 4)
        }

        if (t > 7.5f) {
            px(canvas, cx + 5, headY - 4, SILVER)
            px(canvas, cx + 8, headY - 7, WHITE)
            px(canvas, cx - 6, headY - 5, SILVER)
        }
    }

    private fun drawHat(canvas: Canvas, x: Int, y: Int) {
        rect(canvas, x - 7, y, 14, 1, GOLD)
        rect(canvas, x - 4, y - 4, 8, 4, GOLD)
        rect(canvas, x - 4, y - 2, 8, 1, CORAL)
    }

    private fun coconutBonk(canvas: Canvas, t: Float) {
        val times = floatArrayOf(0f, 0.55f, 1f, 1.45f, 1.9f, 2.35f, 2.8f, 3.25f, 3.7f)
        val xs = floatArrayOf(342f, 332f, 318f, 300f, 282f, 262f, 242f, 220f, 196f)
        val ys = floatArrayOf(116f, 148f, 170f, 185f, 194f, 187f, 176f, 186f, 192f)

        if (t < 3.7f) {
            val x = sample(t, times, xs).toInt()
            val y = sample(t, times, ys).toInt()
            drawCoconut(canvas, x, y)
        } else {
            if (t < 4.3f) {
                drawCoconut(canvas, 196, 192)
            } else {
                val roll = ((t - 4.3f) * 42f).toInt()
                drawCoconut(canvas, 196 + roll, 203)
            }
            if (t < 4.2f) {
                px(canvas, 189, 186, GOLD)
                px(canvas, 203, 186, GOLD)
                px(canvas, 196, 181, GOLD)
                px(canvas, 192, 188, CREAM)
                px(canvas, 200, 188, CREAM)
            }
            if (t in 3.7f..6.4f) {
                val fade = ((6.4f - t) / 2.7f).coerceIn(0f, 1f)
                for (i in 0 until 5) {
                    val a = t * 3.4f + i * 1.256f
                    val sx = (192f + cos(a) * 11f).toInt()
                    val sy = (183f + sin(a) * 4.5f).toInt()
                    if (fade > 0.25f) drawSpark(canvas, sx, sy, if (i % 2 == 0) GOLD else CREAM)
                }
            }
        }
    }

    private fun drawCoconut(canvas: Canvas, x: Int, y: Int) {
        disc(canvas, x, y, 3, BROWN)
        px(canvas, x - 1, y - 1, DARK_BROWN)
        px(canvas, x + 1, y, DARK_BROWN)
        px(canvas, x, y + 1, DARK_BROWN)
        px(canvas, x - 2, y - 2, CREAM)
    }

    private fun droneDelivery(canvas: Canvas, t: Float) {
        val x = if (t < 6f) 430f - 38f * t else 202f - 90f * (t - 6f)
        val wobble = if (t in 3.2f..5.4f) sin((t - 3.2f) * 16f) * 3f else 0f
        val y = 50f + wobble
        val dropX = 240

        drawDrone(canvas, x.toInt(), y.toInt(), t)

        if (t < 5f) {
            px(canvas, x.toInt() + 5, y.toInt() + 6, SILVER)
            drawParcel(canvas, x.toInt() + 2, y.toInt() + 8)
        } else if (t < 6.2f) {
            val p = ((t - 5f) / 1.2f).coerceIn(0f, 1f)
            drawParcel(canvas, dropX + 2, (y + 8f + 82f * p * p).toInt())
        } else if (t < 7.8f) {
            val fade = 1f - (t - 6.2f) / 1.6f
            drawSplash(canvas, dropX + 4, 141, fade)
        }

        if (t in 3f..5.5f) {
            val gx = (400f - 30f * t).toInt()
            val gy = (25f + 8f * t).toInt()
            drawGull(canvas, gx, gy, ((t * 9f).toInt() and 1) == 0)
        } else if (t > 5.5f) {
            val p = t - 5.5f
            drawGull(
                canvas,
                (235f + 60f * p).toInt(),
                (69f - 16f * p).toInt(),
                ((t * 9f).toInt() and 1) == 0
            )
        }
    }

    private fun drawDrone(canvas: Canvas, x: Int, y: Int, t: Float) {
        rect(canvas, x + 2, y, 8, 4, DARK_GRAY)
        rect(canvas, x + 3, y - 1, 6, 1, GRAY)
        rect(canvas, x - 3, y, 4, 1, GRAY)
        rect(canvas, x + 11, y, 4, 1, GRAY)
        val spin = ((t * 20f).toInt() and 1) == 0
        val rotor = if (spin) 5 else 3
        rect(canvas, x - 4, y - 2, rotor, 1, SILVER)
        rect(canvas, x + 10, y - 2, rotor, 1, SILVER)
        px(canvas, x + 5, y + 4, RED)
        px(canvas, x + 7, y + 4, GREEN)
        px(canvas, x + 1, y + 2, INK)
        px(canvas, x + 10, y + 2, INK)
    }

    private fun drawParcel(canvas: Canvas, x: Int, y: Int) {
        rect(canvas, x, y, 7, 6, BROWN)
        rect(canvas, x + 3, y, 1, 6, CREAM)
        rect(canvas, x, y + 2, 7, 1, CREAM)
        px(canvas, x + 1, y + 4, DARK_BROWN)
    }

    private fun crabLuggage(canvas: Canvas, t: Float, colors: SceneColors) {
        val x = when {
            t < 5f -> -18f + 40f * t
            t < 6.5f -> 182f
            else -> 182f + 40f * (t - 6.5f)
        }.toInt()
        val ground = 191
        val walking = t < 5f || t > 6.5f
        val phase = walking && ((t * 8f).toInt() and 1) == 0

        if (walking) {
            for (i in 1..4) {
                val fx = x - i * 7
                if (fx > 0 && fx < SceneRenderer.W) px(canvas, fx, ground + 1, colors.sandShadow)
            }
        }

        drawCrab(canvas, x, ground, phase, true, false)
        if (t in 5f..6.5f) drawQuestion(canvas, x + 4, ground - 20)
    }

    private fun drawCrab(
        canvas: Canvas,
        x: Int,
        ground: Int,
        phase: Boolean,
        suitcase: Boolean,
        riding: Boolean
    ) {
        val top = ground - 6
        rect(canvas, x, top, 10, 4, RED)
        rect(canvas, x + 1, top + 1, 8, 1, CORAL)
        rect(canvas, x + 2, top - 2, 1, 2, RED)
        rect(canvas, x + 7, top - 2, 1, 2, RED)
        rect(canvas, x + 2, top - 3, 2, 1, WHITE)
        rect(canvas, x + 7, top - 3, 2, 1, WHITE)
        px(canvas, x + 2, top - 3, INK)
        px(canvas, x + 7, top - 3, INK)

        if (riding) {
            rect(canvas, x - 2, top - 5, 2, 3, RED)
            rect(canvas, x + 10, top - 5, 2, 3, RED)
            rect(canvas, x - 3, top - 6, 2, 1, CORAL)
            rect(canvas, x + 11, top - 6, 2, 1, CORAL)
        } else {
            rect(canvas, x - 2, top + 1, 2, 2, RED)
            rect(canvas, x + 10, top + 1, 2, 2, RED)
            px(canvas, x - 3, top, CORAL)
            px(canvas, x + 12, top, CORAL)
        }

        for (i in 0 until 3) {
            val dy = if (phase) i % 2 else (i + 1) % 2
            rect(canvas, x - 1, top + 3 + i, 1, 2 + dy, RED)
            rect(canvas, x + 10, top + 3 + i, 1, 2 + (1 - dy), RED)
        }

        if (suitcase) {
            rect(canvas, x + 11, top + 2, 5, 4, BROWN)
            rect(canvas, x + 12, top + 1, 3, 1, DARK_BROWN)
            rect(canvas, x + 11, top + 3, 5, 1, CREAM)
            px(canvas, x + 14, top + 4, DARK_BROWN)
        }
    }

    private fun antPicnic(canvas: Canvas, t: Float) {
        val x = (342f - 33f * t).toInt()
        val y = 193
        val bob = (sin(t * 6f) * 1f).toInt()
        val phase = ((t * 10f).toInt() and 1) == 0

        for (i in 0 until 4) {
            drawAnt(canvas, x + 2 + i * 4, y + 2, phase)
        }
        drawAnt(canvas, x + 8, y - 8 + bob, !phase)
        rect(canvas, x, y - 4 + bob, 16, 3, CREAM)
        rect(canvas, x, y - 1 + bob, 16, 1, GREEN)
        rect(canvas, x + 1, y + bob, 14, 1, CORAL)
        rect(canvas, x, y + 1 + bob, 16, 2, CREAM)
        px(canvas, x + 3, y - 3 + bob, GOLD)
        px(canvas, x + 8, y - 3 + bob, GOLD)
        px(canvas, x + 12, y - 3 + bob, GOLD)
        if (x + 20 < SceneRenderer.W) px(canvas, x + 20, y + 3, CREAM)
    }

    private fun drawAnt(canvas: Canvas, x: Int, y: Int, phase: Boolean) {
        rect(canvas, x, y, 2, 2, INK)
        rect(canvas, x + 2, y, 2, 2, INK)
        px(canvas, x + 4, y, INK)
        px(canvas, x + 5, y + 1, INK)
        if (phase) {
            px(canvas, x + 1, y + 2, INK)
            px(canvas, x + 3, y + 2, INK)
        } else {
            px(canvas, x + 1, y - 1, INK)
            px(canvas, x + 3, y - 1, INK)
        }
    }

    private fun turtleSign(canvas: Canvas, t: Float) {
        val x = (44f + 4.8f * t).toInt()
        val ground = (206f - 3.6f * t).toInt()

        if (t > 12f) {
            drawSplash(canvas, x + 6, 166, 1f - (t - 12f))
            return
        }

        rect(canvas, x, ground - 8, 12, 6, DARK_GREEN)
        rect(canvas, x + 1, ground - 7, 10, 1, GREEN)
        px(canvas, x + 3, ground - 5, GREEN)
        px(canvas, x + 7, ground - 6, GREEN)
        px(canvas, x + 5, ground - 3, GREEN)
        rect(canvas, x + 12, ground - 6, 4, 3, GREEN)
        px(canvas, x + 15, ground - 6, INK)
        rect(canvas, x + 1, ground - 2, 2, 2, GREEN)
        rect(canvas, x + 8, ground - 2, 2, 2, GREEN)
        rect(canvas, x - 2, ground - 4, 2, 1, GREEN)

        rect(canvas, x + 5, ground - 13, 1, 5, CREAM)
        rect(canvas, x + 3, ground - 18, 7, 4, CREAM)
        rect(canvas, x + 4, ground - 17, 5, 1, INK)
        px(canvas, x + 8, ground - 18, INK)
        px(canvas, x + 8, ground - 16, INK)

        if (t in 4.5f..6.8f) {
            val cx = (-10f + (t - 4.5f) * 165f).toInt()
            drawCrab(canvas, cx, 197, ((t * 14f).toInt() and 1) == 0, false, false)
            px(canvas, cx - 4, 199, SAND_LIGHT)
            px(canvas, cx - 7, 198, SAND_LIGHT)
            px(canvas, cx - 10, 200, SAND_LIGHT)
        }
    }

    private fun penguinSurf(canvas: Canvas, t: Float) {
        if (t < 5f) {
            val x = (410f - 54f * t).toInt()
            val y = (154f + sin(t * 3f) * 1.5f).toInt()
            drawBoard(canvas, x, y + 3)
            drawPenguin(canvas, x + 4, y - 3, (sin(t * 4f) * 1f).toInt(), true)
            px(canvas, x + 16, y + 4, WHITE)
            px(canvas, x + 19, y + 2, SILVER)
            px(canvas, x + 22, y + 4, WHITE)
        } else if (t < 6.5f) {
            val p = (t - 5f) / 1.5f
            val bx = (140f + 30f * p).toInt()
            val by = (157f - sin(p * PI_F) * 13f).toInt()
            drawBoard(canvas, bx, by)
            drawSplash(canvas, 150, 158, 1f - p * 0.4f)
            val hx = 145
            val hy = (162f + sin(t * 6f) * 1f).toInt()
            rect(canvas, hx, hy, 5, 3, INK)
            rect(canvas, hx + 1, hy + 1, 3, 1, WHITE)
            px(canvas, hx + 5, hy + 1, GOLD)
            px(canvas, hx + 6, hy + 1, GOLD)
            px(canvas, hx - 2, hy, WHITE)
            px(canvas, hx + 7, hy, WHITE)
        } else {
            val p = (t - 6.5f) / 3.5f
            val x = (170f - 190f * p).toInt()
            drawBoard(canvas, x, 160)
            drawPenguin(canvas, x + 4, 153, 0, true)
            px(canvas, x + 15, 162, WHITE)
            px(canvas, x + 18, 161, SILVER)
        }
    }

    private fun drawBoard(canvas: Canvas, x: Int, y: Int) {
        rect(canvas, x, y, 15, 2, CORAL)
        rect(canvas, x + 2, y + 2, 11, 1, CREAM)
        px(canvas, x + 14, y - 1, INK)
        px(canvas, x, y - 1, CORAL)
    }

    private fun drawPenguin(canvas: Canvas, x: Int, y: Int, sway: Int, sunglasses: Boolean) {
        rect(canvas, x + 1 + sway, y, 5, 7, INK)
        rect(canvas, x + 2 + sway, y + 3, 3, 4, WHITE)
        rect(canvas, x + 1 + sway, y - 2, 5, 3, INK)
        rect(canvas, x + 6 + sway, y - 1, 2, 1, GOLD)
        px(canvas, x + 2 + sway, y - 2, WHITE)
        px(canvas, x + 4 + sway, y - 2, WHITE)
        rect(canvas, x + sway, y + 2, 1, 3, INK)
        rect(canvas, x + 6 + sway, y + 2, 1, 3, INK)
        rect(canvas, x + 1 + sway, y + 7, 2, 1, GOLD)
        rect(canvas, x + 4 + sway, y + 7, 2, 1, GOLD)
        if (sunglasses) rect(canvas, x + 1 + sway, y - 2, 5, 1, DARK_GRAY)
    }

    private fun messageBottle(canvas: Canvas, t: Float) {
        var bx: Int
        var by: Int
        if (t < 9f) {
            bx = (382f - 30f * t).toInt()
            val wash = ((t - 8f) / 1f).coerceIn(0f, 1f)
            by = (148f + 18f * wash + sin(t * 2.4f) * 2f).toInt()
            drawBottle(canvas, bx, by)
            px(canvas, bx - 3, by + 5, SILVER)
            px(canvas, bx - 7, by + 6, WHITE)
        } else {
            bx = 112
            by = 166
            if (t < 11.6f) {
                drawBottle(canvas, bx, by)
                if (t > 9.8f) {
                    px(canvas, bx + 11, by - 4, BROWN)
                    px(canvas, bx + 14, by - 6, BROWN)
                    val paperX = (98f - (t - 9.8f) * 6f).toInt()
                    rect(canvas, paperX, 158, 11, 6, CREAM)
                    rect(canvas, paperX + 1, 159, 9, 1, SAND_DARK)
                    rect(canvas, paperX + 4, 161, 4, 2, FISH)
                    px(canvas, paperX + 2, 161, BLUE)
                    px(canvas, paperX + 3, 162, BLUE)
                    if (t < 10.9f) {
                        drawCrab(canvas, 88, 177, false, false, false)
                        px(canvas, 84, 158, CREAM)
                        px(canvas, 92, 156, CREAM)
                    }
                }
            }
            if (t in 9f..9.8f) drawSplash(canvas, 120, 166, 1f - (t - 9f) / 0.8f)
            if (t > 11.2f) drawSplash(canvas, 112, 168, 1f - (t - 11.2f) / 0.8f)
        }
    }

    private fun drawBottle(canvas: Canvas, x: Int, y: Int) {
        rect(canvas, x, y, 8, 4, GLASS)
        rect(canvas, x + 1, y + 1, 4, 2, CREAM)
        rect(canvas, x + 8, y + 1, 2, 2, BROWN)
        px(canvas, x + 1, y + 1, WHITE)
        px(canvas, x + 2, y + 4, GLASS)
    }

    private fun roombaCrab(canvas: Canvas, t: Float) {
        val x = (-30f + 44f * t).toInt()
        val ground = 204

        for (i in 1..3) {
            val tx = x - i * 10
            if (tx > 0) px(canvas, tx, ground + 1, SAND_LIGHT)
        }

        rect(canvas, x, ground - 4, 14, 3, GRAY)
        rect(canvas, x + 1, ground - 5, 12, 1, SILVER)
        rect(canvas, x, ground - 1, 14, 2, DARK_GRAY)
        rect(canvas, x + 1, ground, 3, 1, INK)
        rect(canvas, x + 10, ground, 3, 1, INK)
        px(canvas, x + 11, ground - 4, if (((t * 4f).toInt() and 1) == 0) GREEN else RED)
        px(canvas, x + 12, ground - 3, DARK_GRAY)

        drawCrab(canvas, x + 4, ground - 5, false, false, true)
    }

    private fun flamingoSandal(canvas: Canvas, t: Float) {
        if (t < 7f) {
            val wobble = if (t in 4f..6f) (sin(t * 9f) * 2f).toInt() else 0
            val lifted = t > 2f
            drawFlamingo(canvas, 278 + wobble, 201, lifted, t > 2.5f)
            if (t in 2.5f..4f) {
                px(canvas, 291 + wobble, 174, CREAM)
                px(canvas, 294 + wobble, 171, CREAM)
            }
        } else {
            val p = (t - 7f) / 3f
            drawFlyingFlamingo(
                canvas,
                (278f - 80f * p).toInt(),
                (181f - 200f * p).toInt()
            )
            if (t < 7.6f) {
                val sy = (193f - (t - 7f) * 4f).toInt()
                rect(canvas, 286, sy, 4, 1, CORAL)
                px(canvas, 287, sy + 1, CREAM)
            } else if (t < 8.4f) {
                rect(canvas, 288, 198, 4, 1, CORAL)
                px(canvas, 289, 199, CREAM)
            }
        }
    }

    private fun drawFlamingo(canvas: Canvas, x: Int, ground: Int, lifted: Boolean, sandal: Boolean) {
        rect(canvas, x, ground - 16, 11, 5, PINK)
        rect(canvas, x + 8, ground - 12, 3, 2, CORAL)
        rect(canvas, x + 9, ground - 16, 2, 5, PINK)
        rect(canvas, x + 10, ground - 20, 3, 4, PINK)
        rect(canvas, x + 13, ground - 20, 3, 1, INK)
        px(canvas, x + 12, ground - 19, INK)
        rect(canvas, x + 3, ground - 20, 1, 4, PINK)
        px(canvas, x + 4, ground - 19, CREAM)

        rect(canvas, x + 5, ground - 11, 1, 11, PINK)
        px(canvas, x + 6, ground - 1, GOLD)
        if (lifted) {
            rect(canvas, x + 2, ground - 11, 1, 5, PINK)
            rect(canvas, x, ground - 7, 3, 1, PINK)
            if (sandal) {
                rect(canvas, x - 2, ground - 7, 3, 1, CORAL)
                px(canvas, x - 1, ground - 8, CREAM)
            }
        } else {
            rect(canvas, x + 2, ground - 11, 1, 11, PINK)
            px(canvas, x + 1, ground - 1, GOLD)
        }
    }

    private fun drawFlyingFlamingo(canvas: Canvas, x: Int, y: Int) {
        rect(canvas, x, y, 9, 4, PINK)
        rect(canvas, x + 8, y - 3, 2, 4, PINK)
        rect(canvas, x + 10, y - 4, 4, 3, PINK)
        rect(canvas, x + 14, y - 3, 3, 1, INK)
        rect(canvas, x - 4, y - 3, 5, 1, PINK)
        rect(canvas, x + 1, y - 4, 5, 1, CORAL)
        rect(canvas, x, y + 4, 3, 1, PINK)
        rect(canvas, x + 5, y + 4, 3, 1, PINK)
    }

    private fun starfishTan(canvas: Canvas, t: Float) {
        val cx = (140f - 160f * ((t - 8.5f) / 2.5f).coerceIn(0f, 1f)).toInt()
        val cy = 197
        val wiggle = if (t in 5f..7f) sin(t * 18f) * 0.18f else 0f
        val angle = t * 0.35f + wiggle
        drawStarfish(canvas, cx, cy, angle, t < 6.2f)

        if (t in 5.2f..8.5f) {
            val gx: Float
            val gy: Float
            if (t < 6.2f) {
                val q = (t - 5.2f) / 1f
                gx = 230f + (146f - 230f) * q
                gy = 120f + (190f - 120f) * q * q
            } else {
                val q = (t - 6.2f) / 2.3f
                gx = 146f + 284f * q
                gy = 190f - 170f * q * q
            }
            drawGull(canvas, gx.toInt(), gy.toInt(), ((t * 10f).toInt() and 1) == 0)
            if (t > 6.2f) rect(canvas, gx.toInt() + 8, gy.toInt() + 1, 4, 1, INK)
        }

        if (t > 7f) {
            px(canvas, cx - 8, cy - 14, CREAM)
            px(canvas, cx - 7, cy - 15, CREAM)
            px(canvas, cx - 8, cy - 16, CREAM)
            px(canvas, cx - 8, cy - 18, CREAM)
        }
    }

    private fun drawStarfish(
        canvas: Canvas,
        cx: Int,
        cy: Int,
        angle: Float,
        sunglasses: Boolean
    ) {
        for (arm in 0 until 5) {
            val a = angle + arm * (2f * PI_F / 5f) - PI_F / 2f
            val dx = cos(a)
            val dy = sin(a) * 0.66f
            for (step in 1..7) {
                val px = (cx + dx * step).toInt()
                val py = (cy + dy * step).toInt()
                px(canvas, px, py, if (step > 4) CORAL else RED)
                if (step in 2..5) px(canvas, px - 1, py, CORAL)
            }
        }
        rect(canvas, cx - 2, cy - 2, 5, 4, CORAL)
        px(canvas, cx, cy, RED)
        if (sunglasses) {
            rect(canvas, cx - 5, cy - 4, 10, 2, INK)
            rect(canvas, cx - 4, cy - 4, 3, 1, DARK_GRAY)
            rect(canvas, cx + 2, cy - 4, 3, 1, DARK_GRAY)
            px(canvas, cx - 3, cy - 4, SILVER)
            px(canvas, cx + 3, cy - 4, SILVER)
        } else {
            px(canvas, cx - 4, cy - 2, INK)
            px(canvas, cx + 4, cy - 2, INK)
        }
    }

    private fun pineappleDrop(canvas: Canvas, t: Float) {
        if (t < 5f) {
            val p = t / 5f
            val x = (250f + sin(t * 2.2f) * 8f).toInt()
            val y = (-24f + 194f * p).toInt()
            drawParachute(canvas, x, y - 22)
            rect(canvas, x - 1, y - 20, 1, 12, CREAM)
            rect(canvas, x + 5, y - 20, 1, 12, CREAM)
            drawPineapple(canvas, x, y)
        } else {
            if (t < 5.6f) {
                val bounce = sin((t - 5f) * PI_F / 0.6f)
                drawPineapple(canvas, 250, (176f - bounce * 6f).toInt())
            } else {
                val drag = ((t - 6f) / 4f).coerceIn(0f, 1f)
                val x = (250f - 280f * drag).toInt()
                drawPineapple(canvas, x, 174)
                drawCrab(canvas, x - 10, 183, ((t * 9f).toInt() and 1) == 0, false, false)
            }
            drawCollapsedParachute(
                canvas,
                (258f + 45f * (t - 7f).coerceAtLeast(0f)).toInt(),
                170 - ((t - 7f).coerceAtLeast(0f) * 2f).toInt()
            )
        }
    }

    private fun drawParachute(canvas: Canvas, cx: Int, top: Int) {
        for (row in 0..7) {
            val width = 6 + row * 2
            val color = if (row < 3) CREAM else if ((row / 2) % 2 == 0) CORAL else CREAM
            rect(canvas, cx - width / 2, top + row, width, 1, color)
        }
        rect(canvas, cx - 12, top + 7, 24, 1, CORAL)
    }

    private fun drawCollapsedParachute(canvas: Canvas, x: Int, y: Int) {
        rect(canvas, x, y, 14, 2, CORAL)
        rect(canvas, x + 2, y + 2, 10, 1, CREAM)
        px(canvas, x + 14, y, CREAM)
    }

    private fun drawPineapple(canvas: Canvas, x: Int, y: Int) {
        rect(canvas, x + 1, y + 1, 6, 8, GOLD)
        rect(canvas, x, y + 3, 8, 5, GOLD)
        px(canvas, x + 1, y + 3, SAND_DARK)
        px(canvas, x + 4, y + 5, SAND_DARK)
        px(canvas, x + 2, y + 6, SAND_DARK)
        px(canvas, x + 6, y + 4, SAND_DARK)
        rect(canvas, x + 1, y - 3, 1, 4, DARK_GREEN)
        rect(canvas, x + 4, y - 4, 1, 5, DARK_GREEN)
        rect(canvas, x + 6, y - 2, 1, 3, DARK_GREEN)
        px(canvas, x + 3, y - 3, GREEN)
        px(canvas, x + 5, y - 4, GREEN)
    }

    private fun crabCastle(canvas: Canvas, t: Float) {
        val baseX = 298
        val baseY = 177
        val build = ((t - 2f) / 3.5f).coerceIn(0f, 1f)
        val washed = t in 8.4f..10.2f

        if (t < 8.8f) {
            val height = (4f + 14f * build).toInt()
            rect(canvas, baseX, baseY - height, 26, height, SAND_LIGHT)
            rect(canvas, baseX, baseY - height, 26, 1, CREAM)
            if (build > 0.35f) {
                rect(canvas, baseX + 2, baseY - height - 8, 6, 8, SAND_LIGHT)
                rect(canvas, baseX + 18, baseY - height - 8, 6, 8, SAND_LIGHT)
                rect(canvas, baseX + 2, baseY - height - 9, 2, 1, CREAM)
                rect(canvas, baseX + 6, baseY - height - 9, 2, 1, CREAM)
                rect(canvas, baseX + 18, baseY - height - 9, 2, 1, CREAM)
                rect(canvas, baseX + 22, baseY - height - 9, 2, 1, CREAM)
            }
            if (build > 0.65f) {
                rect(canvas, baseX + 10, baseY - 8, 6, 8, SAND_DARK)
                rect(canvas, baseX + 11, baseY - 7, 4, 7, INK)
                rect(canvas, baseX + 12, baseY - height - 12, 1, 4, CREAM)
                rect(canvas, baseX + 13, baseY - height - 12, 4, 3, CORAL)
            }
            if (build > 0.9f) {
                rect(canvas, baseX + 8, baseY - height - 4, 2, 2, SAND_DARK)
                rect(canvas, baseX + 16, baseY - height - 4, 2, 2, SAND_DARK)
            }
        }

        if (washed) {
            val p = (t - 8.4f) / 1.8f
            val waveY = (184f - sin(p * PI_F) * 30f).toInt()
            for (row in 0..4) {
                val color = if (row < 2) WHITE else BLUE
                rect(canvas, 0, waveY + row, SceneRenderer.W, 1, color)
            }
            px(canvas, 310, waveY + 6, WHITE)
            px(canvas, 330, waveY + 7, SILVER)
            px(canvas, 292, waveY + 5, WHITE)
        }

        val crabX = when {
            t < 2f -> (360f - 36f * t).toInt()
            t < 10.5f -> 288
            else -> (288f + 50f * (t - 10.5f)).toInt()
        }
        val crabGround = 184
        val phase = ((t * 9f).toInt() and 1) == 0
        drawCrab(canvas, crabX, crabGround, phase, false, false)
        if (t in 6f..8.4f) {
            px(canvas, crabX, 166, GOLD)
            px(canvas, crabX + 2, 163, CREAM)
            px(canvas, crabX + 4, 165, GOLD)
        }
        if (t > 9f) {
            rect(canvas, crabX + 10, crabGround - 2, 4, 3, GRAY)
            rect(canvas, crabX + 11, crabGround - 4, 2, 1, DARK_GRAY)
        }
        if (t in 10.5f..12.5f) drawQuestion(canvas, 282, crabGround - 20)
    }

    private fun drawGull(canvas: Canvas, x: Int, y: Int, flapUp: Boolean) {
        rect(canvas, x + 2, y, 7, 4, WHITE)
        rect(canvas, x + 8, y - 2, 3, 3, WHITE)
        rect(canvas, x + 11, y - 1, 2, 1, GOLD)
        px(canvas, x + 9, y - 2, INK)
        rect(canvas, x - 1, y + 1, 3, 2, WHITE)
        if (flapUp) {
            rect(canvas, x + 3, y - 3, 2, 3, SILVER)
            rect(canvas, x + 2, y - 4, 2, 1, SILVER)
            rect(canvas, x + 3, y - 4, 3, 1, WHITE)
        } else {
            rect(canvas, x + 3, y + 3, 2, 3, SILVER)
            rect(canvas, x + 4, y + 5, 2, 1, SILVER)
            rect(canvas, x + 5, y + 2, 3, 1, WHITE)
        }
    }

    private fun drawSandwich(canvas: Canvas, x: Int, y: Int) {
        rect(canvas, x, y, 8, 3, CREAM)
        rect(canvas, x, y + 3, 8, 1, GREEN)
        rect(canvas, x + 1, y + 4, 6, 1, CORAL)
        rect(canvas, x, y + 5, 8, 2, CREAM)
        px(canvas, x + 2, y + 1, GOLD)
        px(canvas, x + 6, y + 1, GOLD)
    }

    private fun drawQuestion(canvas: Canvas, x: Int, y: Int) {
        rect(canvas, x + 1, y, 3, 1, CREAM)
        px(canvas, x + 4, y + 1, CREAM)
        px(canvas, x + 3, y + 2, CREAM)
        px(canvas, x + 2, y + 3, CREAM)
        px(canvas, x + 2, y + 5, CREAM)
    }

    private fun drawSpark(canvas: Canvas, x: Int, y: Int, color: Int) {
        px(canvas, x, y - 1, color)
        px(canvas, x - 1, y, color)
        px(canvas, x, y, color)
        px(canvas, x + 1, y, color)
        px(canvas, x, y + 1, color)
    }

    private fun drawSplash(canvas: Canvas, cx: Int, y: Int, strength: Float) {
        val s = strength.coerceIn(0f, 1f)
        if (s <= 0f) return
        val spread = (12f * s).toInt()
        rect(canvas, cx - spread / 2, y, spread, 1, WHITE)
        px(canvas, cx - spread / 2 - 1, y - 1, SILVER)
        px(canvas, cx + spread / 2, y - 1, SILVER)
        px(canvas, cx - 2, y - 2 - (3 * s).toInt(), WHITE)
        px(canvas, cx + 3, y - 3 - (3 * s).toInt(), WHITE)
    }

    private fun disc(canvas: Canvas, cx: Int, cy: Int, radius: Int, color: Int) {
        for (y in -radius..radius) {
            val half = kotlin.math.sqrt((radius * radius - y * y).toFloat()).toInt()
            rect(canvas, cx - half, cy + y, half * 2 + 1, 1, color)
        }
    }

    private fun quad(p0: Float, p1: Float, p2: Float, t: Float): Float {
        val mt = 1f - t
        return mt * mt * p0 + 2f * mt * t * p1 + t * t * p2
    }

    private fun sample(t: Float, keys: FloatArray, values: FloatArray): Float {
        if (t <= keys[0]) return values[0]
        for (i in 1 until keys.size) {
            if (t <= keys[i]) {
                val p = (t - keys[i - 1]) / (keys[i] - keys[i - 1])
                return values[i - 1] + (values[i] - values[i - 1]) * p
            }
        }
        return values[values.size - 1]
    }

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
