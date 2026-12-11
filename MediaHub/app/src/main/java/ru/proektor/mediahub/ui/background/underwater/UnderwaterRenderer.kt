package ru.proektor.mediahub.ui.background.underwater

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Underwater pier background: a dense shoal of small fish drifting in streams
 * around the pilings, travelling bands of light and a cormorant that dives at
 * a different spot each time, parting the school.
 *
 * Port of test/prototype/underwater_preview.py. Every frame is a pure function
 * of time, so the desktop prototype and the device render the same picture.
 */
internal class UnderwaterRenderer {

    private companion object {
        const val W = 384
        const val H = 216
        const val N = W * H
        const val TWO_PI = (PI * 2.0).toFloat()
        const val ALPHA = 0xFF000000.toInt()

        const val POSE_SWIM = 0
        const val POSE_DIVE = 1
        const val POSE_BRAKE = 2
        const val POSE_CLIMB = 3

        val STOP_Y = intArrayOf(0, 14, 42, 78, 120, 160, 192, 216)
        val STOP_C = intArrayOf(
            0x0B8CE0, 0x0882D8, 0x0776CC, 0x0566BC,
            0x0556AC, 0x04469A, 0x033888, 0x022A74
        )

        const val GLOW = 0xFFA8E6FA.toInt()
        const val RAY = 0xFF8FD4EE.toInt()
        const val PILLAR = 0xFF04101E.toInt()
        const val PILLAR_DARK = 0xFF020A14.toInt()
        const val PILLAR_RIM = 0xFF1C4E76.toInt()
        const val PILLAR_SPEC = 0xFF2C6890.toInt()
        const val PILLAR_SPEC_DIM = 0xFF143A5A.toInt()

        val FISH_HEAD = intArrayOf(
            0xFF2A5C82.toInt(), 0xFF74B4DC.toInt(),
            0xFFBCE8FA.toInt(), 0xFFFFFFFF.toInt()
        )
        val FISH_BODY = intArrayOf(
            0xFF0E2A46.toInt(), 0xFF3E7EA8.toInt(),
            0xFF92D0EE.toInt(), 0xFFE4F8FF.toInt()
        )
        val FISH_TAIL = intArrayOf(
            0xFF081A2E.toInt(), 0xFF1D4A6E.toInt(),
            0xFF3E7EA4.toInt(), 0xFF9CD4EC.toInt()
        )
        const val FISH_SHADOW = 0xFF020C18.toInt()

        const val BIRD = 0xFF02070C.toInt()
        const val BIRD_BELLY = 0xFF0A1B2A.toInt()
        const val BIRD_RIM = 0xFF5FA8D0.toInt()
        const val BIRD_BEAK = 0xFF08141F.toInt()
        const val BIRD_EYE = 0xFFD8F4FF.toInt()

        const val BUBBLE = 0xFF9ADCF2.toInt()
        const val BUBBLE_HI = 0xFFE4FAFF.toInt()
        const val SNOW = 0xFF5E9CC0.toInt()
        const val DEEP = 0xFF010C1E.toInt()

        const val LENS_X = 176f
        const val LENS_Y = 88f
        const val LENS_RX = 34f
        const val LENS_RY = 27f

        const val EVENT_PERIOD = 21f
        const val EVENT_START = 4f
        const val EVENT_LIFE = 10f

        const val KIND_DIVE = 0
        const val KIND_PASS = 1
        const val KIND_QUICK = 2
        const val KIND_NONE = 3

        val LANES = floatArrayOf(56f, 150f, 232f, 312f)
        val LANE_DEPTH = floatArrayOf(104f, 122f, 100f, 126f)

        val BAYER = intArrayOf(
            0, 8, 2, 10, 12, 4, 14, 6,
            3, 11, 1, 9, 15, 7, 13, 5
        )

        val DEEP_X = floatArrayOf(86f, 196f, 312f, 236f, 48f, 352f, 124f)
        val DEEP_Y = floatArrayOf(168f, 198f, 168f, 146f, 118f, 102f, 74f)
        val DEEP_SX = floatArrayOf(34f, 42f, 38f, 28f, 26f, 24f, 30f)
        val DEEP_SY = floatArrayOf(18f, 14f, 22f, 16f, 20f, 24f, 15f)
        val DEEP_DRIFT = floatArrayOf(1.8f, 2.4f, -1.6f, 1.2f, 2.0f, -2.2f, 1.5f)

        val RAY_SLOPE = floatArrayOf(-0.95f, -0.62f, -0.28f, 0.08f, 0.46f, 0.78f)
        val RAY_HALF = floatArrayOf(10f, 7f, 15f, 9f, 6f, 11f)
        val RAY_ALPHA = floatArrayOf(30f, 44f, 34f, 48f, 24f, 18f)

        // bird rig, forward = +x
        val BODY = floatArrayOf(
            8.4f, 0.6f, 6.8f, -2.0f, 4.0f, -3.2f, 0.0f, -3.4f,
            -4.0f, -3.0f, -7.2f, -2.2f, -9.4f, -1.0f, -9.4f, 1.3f,
            -7.2f, 2.8f, -3.0f, 3.6f, 2.0f, 3.8f, 6.2f, 2.9f
        )
        val TAIL = floatArrayOf(
            -8.6f, -1.2f, -18.2f, 0.2f, -18.2f, 1.5f, -8.6f, 2.4f
        )
        val WING = floatArrayOf(
            -6.2f, -2.0f, -0.5f, -3.0f, 3.4f, -2.0f, 0.2f, 1.1f, -4.8f, 1.9f
        )
        const val BIRD_SCALE = 1.22f
    }

    /** One stream of fish: a bezier sheet or a ring around a piling. */
    private class Stream(
        val ring: Boolean,
        val pts: FloatArray?,
        val width: Float,
        val gap: Float,
        val count: Int,
        val speed: Float,
        val salt: Int,
        val farRatio: Float,
        val phase: Float,
        val cx: Float = 0f,
        val cy: Float = 0f,
        val rx: Float = 0f,
        val ry: Float = 0f,
        val tilt: Float = 0f
    ) {
        val threads: Int = max(3, (width / gap).toInt())
        val u0 = FloatArray(count)
        val speedVar = FloatArray(count)
        val base = FloatArray(count)
        val amp = FloatArray(count)
        val orbitR = FloatArray(count)
        val orbitW = FloatArray(count)
        val orbitP = FloatArray(count)
        val headP = FloatArray(count)
        val jitter = FloatArray(count)
        val length = IntArray(count)
        val bias = FloatArray(count)
        val isFar = BooleanArray(count)
    }

    private class Event(val kind: Int, val lane: Float, val depth: Float, val dir: Float)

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
    private val path = Path()

    private val frame = IntArray(N)
    private val water = IntArray(N)
    private val pillars = IntArray(N)
    private val frameBitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    private var pillarMask = IntArray(0)

    private val streams = arrayOf(
        Stream(false, floatArrayOf(
            -40f, 236f, 60f, 206f, 150f, 172f, 250f, 130f, 340f, 86f, 430f, 44f
        ), 150f, 3.1f, 2900, 0.016f, 37, 0.15f, 0.10f),
        Stream(false, floatArrayOf(
            -40f, 150f, 90f, 128f, 200f, 96f, 300f, 60f, 430f, 20f
        ), 96f, 3.1f, 1700, 0.015f, 43, 0.15f, 0.35f),
        Stream(false, floatArrayOf(
            -30f, 44f, 90f, 30f, 206f, 40f, 320f, 24f, 420f, 34f
        ), 64f, 3.1f, 1000, 0.014f, 41, 0.18f, 0.55f),
        Stream(true, null, 44f, 3.4f, 940, 0.040f, 31, 0.14f, 0f,
            262f, 116f, 76f, 58f, -0.14f),
        Stream(false, floatArrayOf(
            330f, -22f, 352f, 60f, 326f, 140f, 364f, 226f
        ), 76f, 3.1f, 900, 0.015f, 53, 0.16f, 0.25f),
        Stream(false, floatArrayOf(
            -30f, 192f, 92f, 176f, 204f, 196f, 330f, 180f, 420f, 196f
        ), 46f, 3.3f, 600, 0.013f, 47, 0.18f, 0.70f),
        Stream(false, floatArrayOf(
            -40f, 120f, 100f, 96f, 232f, 120f, 420f, 84f
        ), 210f, 4.0f, 2100, 0.010f, 59, 0.92f, 0.45f)
    )

    private val impacts = FloatArray(5 * 4)
    private var impactCount = 0

    private val eventLocal = FloatArray(2)
    private val eventData = arrayOfNulls<Event>(2)
    private var eventCount = 0

    private var birdX = 0f
    private var birdY = 0f
    private var birdPose = 0
    private var birdVisible = false

    private var stateX = 0f
    private var stateY = 0f
    private var stateTx = 0f
    private var stateTy = 0f
    private var stateU = 0f
    private var stateHeading = 0f

    private var curveX = 0f
    private var curveY = 0f
    private var curveTx = 0f
    private var curveTy = 0f

    private var scatterX = 0f
    private var scatterY = 0f
    private var scatterK = 0f

    private val scratch = FloatArray(64)
    private val fillScratch = FloatArray(256)

    private var prepared = false

    fun prepare() {
        if (prepared) return
        buildWater()
        buildPillars()
        buildStreams()
        prepared = true
    }

    fun render(canvas: Canvas, timeMs: Long) {
        prepare()
        val t = timeMs / 1000f
        System.arraycopy(water, 0, frame, 0, N)
        collectEvents(t)
        collectImpacts()
        drawCaustics(t)
        drawRays(t)
        drawDeep(t)
        drawStreams(t, far = true)
        compositePillars()
        drawStreams(t, far = false)
        drawBird(t)
        drawMotes(t)
        drawSurface(t)

        frameBitmap.setPixels(frame, 0, W, 0, 0, W, H)
        canvas.drawBitmap(frameBitmap, 0f, 0f, bitmapPaint)
    }

    // ------------------------------------------------------------ background

    private fun buildWater() {
        for (y in 0 until H) {
            val base = rowColor(y)
            for (x in 0 until W) {
                val ripple = sin(x * 0.032f + y * 0.085f) * 1.2f +
                    sin(y * 0.19f + 1.3f)
                val amount = round(ripple + (bayer(x, y) - 0.5f) * 1.2f).toInt()
                water[y * W + x] = 0xFF000000.toInt() or shade(base, amount)
            }
        }

        for (y in 0 until 150) {
            for (x in 0 until W) {
                val dx = (x - 176f) / 210f
                val dy = (y + 62f) / 190f
                val d = dx * dx + dy * dy
                if (d >= 1f) continue
                val strength = (1f - d) * (1f - d) * 48f
                if (bayer(x, y) < strength / 48f) {
                    blend(water, y * W + x, GLOW, strength.toInt())
                }
            }
        }

        for (i in 0 until 34) {
            val cy = 2f + rand01(i, 41) * 26f
            val cx = rand01(i, 42) * W
            val length = 4f + rand01(i, 43) * 18f
            val alpha = (16f + rand01(i, 44) * 32f).toInt()
            for (k in 0 until length.toInt()) {
                val x = (cx + k).toInt()
                val y = (cy + sin(k * 0.9f + i) * 0.7f).toInt()
                if (x in 0 until W && y in 0 until H) {
                    blend(water, y * W + x, GLOW, alpha)
                }
            }
        }

        for (y in 0 until H) {
            for (x in 0 until W) {
                val edge = max(0f, abs(x - 192f) / 192f - 0.42f) / 0.58f
                val deep = max(0f, (y - 152f) / 64f)
                val alpha = ((edge * edge * 52f + deep * deep * 18f) *
                    (0.75f + 0.25f * bayer(x, y))).toInt()
                if (alpha > 0) blend(water, y * W + x, DEEP, alpha)
            }
        }
    }

    private fun rowColor(y: Int): Int {
        for (i in 0 until STOP_Y.size - 1) {
            val y0 = STOP_Y[i]
            val y1 = STOP_Y[i + 1]
            if (y <= y1) {
                return mix(STOP_C[i], STOP_C[i + 1], (y - y0).toFloat() / (y1 - y0))
            }
        }
        return STOP_C.last()
    }

    private fun buildPillars() {
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        drawBrace(canvas, 12f, -10f, 72f, 226f, 22f, PILLAR)
        drawBrace(canvas, 12f, -10f, 72f, 226f, 2f, PILLAR_DARK)
        drawBrace(canvas, 22f, -10f, 82f, 226f, 2f, PILLAR_RIM)
        drawBrace(canvas, -6f, 30f, 106f, 128f, 11f, PILLAR)
        drawBrace(canvas, -6f, 30f, 106f, 128f, 2f, PILLAR_RIM)
        drawBrace(canvas, 16f, 184f, 112f, 66f, 10f, PILLAR)
        drawBrace(canvas, 16f, 184f, 112f, 66f, 2f, PILLAR_DARK)
        drawPillar(canvas, 99f, -10f, H + 10f, 7f, 9f, 3)

        drawPillar(canvas, 262f, -8f, H + 8f, 12f, 16f, 11)
        rect(canvas, 236f, 20f, 290f, 27f, PILLAR)
        rect(canvas, 236f, 20f, 290f, 22f, PILLAR_RIM)
        rect(canvas, 240f, 27f, 249f, 32f, PILLAR_DARK)
        rect(canvas, 278f, 27f, 287f, 32f, PILLAR_DARK)
        rect(canvas, 248f, 99f, 285f, 103f, PILLAR)
        rect(canvas, 248f, 99f, 285f, 101f, PILLAR_SPEC_DIM)
        rect(canvas, 226f, 156f, 247f, 161f, PILLAR)
        rect(canvas, 226f, 156f, 247f, 158f, PILLAR_RIM)

        drawPillar(canvas, 354f, -8f, H + 8f, 11f, 13f, 17)
        drawBrace(canvas, 386f, 36f, 334f, 112f, 10f, PILLAR)
        drawBrace(canvas, 386f, 36f, 334f, 112f, 2f, PILLAR_RIM)
        drawBrace(canvas, 386f, 158f, 344f, 200f, 7f, PILLAR)

        drawBrace(canvas, 300f, -8f, 384f, 46f, 14f, PILLAR)
        drawBrace(canvas, 300f, -8f, 384f, 46f, 2f, PILLAR_RIM)

        bitmap.getPixels(pillars, 0, W, 0, 0, W, H)
        bitmap.recycle()

        var count = 0
        for (i in 0 until N) {
            if ((pillars[i] ushr 24) != 0) count++
        }
        pillarMask = IntArray(count)
        var index = 0
        for (i in 0 until N) {
            if ((pillars[i] ushr 24) != 0) pillarMask[index++] = i
        }
    }

    private fun compositePillars() {
        for (i in 0 until N) {
            val alpha = (pillars[i] ushr 24) and 0xFF
            if (alpha == 0) continue
            blend(frame, i, pillars[i] and 0xFFFFFF, alpha)
        }
    }

    private fun drawPillar(
        canvas: Canvas,
        cx: Float,
        top: Float,
        bottom: Float,
        halfTop: Float,
        halfBottom: Float,
        seed: Int
    ) {
        path.reset()
        path.moveTo(cx - halfTop, top)
        path.lineTo(cx + halfTop, top)
        path.lineTo(cx + halfBottom, bottom)
        path.lineTo(cx - halfBottom, bottom)
        path.close()
        fill.color = PILLAR
        canvas.drawPath(path, fill)

        val leftTop = cx - halfTop
        val leftBottom = cx - halfBottom
        val rightTop = cx + halfTop
        val rightBottom = cx + halfBottom
        for (y in max(0f, top).toInt() until min(H.toFloat(), bottom).toInt()) {
            val k = (y - top) / max(1f, bottom - top)
            val lx = (leftTop + (leftBottom - leftTop) * k).toInt()
            val rx = (rightTop + (rightBottom - rightTop) * k).toInt()
            pixel(canvas, lx, y, PILLAR_RIM)
            pixel(canvas, rx, y, PILLAR_DARK)
            if (hash(lx, y, seed) % 9 == 0) pixel(canvas, lx + 1, y, PILLAR_SPEC)
            if (hash(rx, y, seed + 1) % 7 == 0) {
                pixel(canvas, rx - 1, y, PILLAR_SPEC_DIM)
            }
        }
        specklePillar(canvas, cx, top, bottom, halfTop, halfBottom, seed + 4)
    }

    private fun specklePillar(
        canvas: Canvas,
        cx: Float,
        top: Float,
        bottom: Float,
        halfTop: Float,
        halfBottom: Float,
        seed: Int
    ) {
        for (y in max(0f, top).toInt() until min(H.toFloat(), bottom).toInt()) {
            val k = (y - top) / max(1f, bottom - top)
            val lx = (cx - halfTop + (halfTop - halfBottom) * k).toInt()
            val rx = (cx + halfTop - (halfTop - halfBottom) * k).toInt()
            val width = rx - lx
            for (step in 0 until max(1, width / 16)) {
                val sx = lx + 2 + (rand01(y, step, seed) * max(1, width - 4)).toInt()
                val color = if (hash(sx, y, seed + 1) % 5 == 0) {
                    PILLAR_SPEC_DIM
                } else {
                    PILLAR_DARK
                }
                pixel(canvas, sx, y, color)
            }
            for (step in 0 until width / 13) {
                val sx = lx + 3 + (rand01(y, step, seed + 2) *
                    max(1, width - 5)).toInt()
                if (hash(sx, y, seed + 3) % 6 == 0) {
                    pixel(canvas, sx, y, PILLAR_SPEC)
                }
            }
        }
    }

    private fun drawBrace(
        canvas: Canvas,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        width: Float,
        color: Int
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val length = hypot(dx, dy)
        if (length <= 0f) return
        val nx = -dy / length * width * 0.5f
        val ny = dx / length * width * 0.5f
        path.reset()
        path.moveTo(x0 + nx, y0 + ny)
        path.lineTo(x1 + nx, y1 + ny)
        path.lineTo(x1 - nx, y1 - ny)
        path.lineTo(x0 - nx, y0 - ny)
        path.close()
        fill.color = color
        canvas.drawPath(path, fill)
    }

    private fun rect(
        canvas: Canvas,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        color: Int
    ) {
        fill.color = color
        canvas.drawRect(x0, y0, x1, y1, fill)
    }

    private fun pixel(canvas: Canvas, x: Int, y: Int, color: Int) {
        fill.color = color
        canvas.drawRect(x.toFloat(), y.toFloat(), (x + 1).toFloat(),
            (y + 1).toFloat(), fill)
    }

    private fun drawCaustics(t: Float) {
        for (y in 0 until 76) {
            val fade = (1f - y / 76f).pow(1.5f)
            for (x in 0 until W) {
                val v = sin(x * 0.085f + y * 0.048f + t * 0.75f) *
                    sin(x * 0.052f - y * 0.093f - t * 0.53f + 1.9f)
                if (v > 0.42f) {
                    val alpha = ((v - 0.42f) * 52f * fade).toInt()
                    if (alpha > 2) blend(x, y, GLOW, alpha)
                }
            }
        }
        for (index in pillarMask) {
            val y = index / W
            val x = index - y * W
            val v = sin(x * 0.075f + y * 0.021f + t * 0.62f) *
                sin(x * 0.033f - y * 0.041f - t * 0.41f + 2.4f)
            if (v > 0.52f) {
                val alpha = ((v - 0.52f) * 26f).toInt()
                if (alpha > 1) blend(index, PILLAR_SPEC, alpha)
            }
        }
    }

    private fun catmull(points: FloatArray, u: Float) {
        val n = points.size / 2 - 1
        val uu = mod1(u)
        val seg = min((uu * n).toInt(), n - 1)
        val k = uu * n - seg
        val i0 = max(0, seg - 1) * 2
        val i1 = seg * 2
        val i2 = (seg + 1) * 2
        val i3 = min(n, seg + 2) * 2
        val k2 = k * k
        val k3 = k2 * k
        val p1x = points[i1]
        val p1y = points[i1 + 1]
        val p0x = points[i0]
        val p0y = points[i0 + 1]
        val p2x = points[i2]
        val p2y = points[i2 + 1]
        val p3x = points[i3]
        val p3y = points[i3 + 1]
        curveX = 0.5f * ((2f * p1x) + (-p0x + p2x) * k +
            (2f * p0x - 5f * p1x + 4f * p2x - p3x) * k2 +
            (-p0x + 3f * p1x - 3f * p2x + p3x) * k3)
        curveY = 0.5f * ((2f * p1y) + (-p0y + p2y) * k +
            (2f * p0y - 5f * p1y + 4f * p2y - p3y) * k2 +
            (-p0y + 3f * p1y - 3f * p2y + p3y) * k3)
        val tx = 0.5f * ((-p0x + p2x) +
            2f * (2f * p0x - 5f * p1x + 4f * p2x - p3x) * k +
            3f * (-p0x + 3f * p1x - 3f * p2x + p3x) * k2)
        val ty = 0.5f * ((-p0y + p2y) +
            2f * (2f * p0y - 5f * p1y + 4f * p2y - p3y) * k +
            3f * (-p0y + 3f * p1y - 3f * p2y + p3y) * k2)
        val length = hypot(tx, ty).coerceAtLeast(0.001f)
        curveTx = tx / length
        curveTy = ty / length
    }

    private fun buildStreams() {
        for (stream in streams) {
            val threads = stream.threads
            val perThread = max(1, stream.count / threads)
            val salt = stream.salt
            val phase = stream.phase
            val groundA = rand01(salt, 71) * TWO_PI
            val groundB = rand01(salt, 72) * TWO_PI
            for (i in 0 until stream.count) {
                val k = i % threads
                val j = i / threads
                var u0 = (j + 0.5f) / perThread
                u0 = mod1(u0 + phase + k * 0.09f)
                u0 = densityWarp(u0, groundA, groundB)
                u0 = mod1(u0 + (rand01(i, salt + 14) - 0.5f) * 1.4f / perThread)
                stream.u0[i] = u0
                stream.speedVar[i] = stream.speed * (0.72f + 0.56f * rand01(i, salt + 3))
                stream.jitter[i] = (rand01(i, salt + 2) - 0.5f) * 3.2f
                stream.orbitR[i] = 0.3f + 0.9f * rand01(i, salt + 4)
                stream.orbitW[i] = 0.5f + 1.0f * rand01(i, salt + 5)
                stream.orbitP[i] = rand01(i, salt + 6) * TWO_PI
                stream.headP[i] = rand01(i, salt + 7)
                stream.bias[i] = rand01(i, salt + 17) - 0.5f
                stream.isFar[i] = rand01(i, salt + 9) < stream.farRatio
                stream.length[i] = if (stream.isFar[i]) {
                    3
                } else if (rand01(i, salt + 7) > 0.82f) {
                    6
                } else {
                    4 + (if (rand01(i, salt + 8) > 0.45f) 1 else 0)
                }
                val threadBase = (k - (threads - 1) * 0.5f +
                    (rand01(k, salt + 20) - 0.5f) * 0.75f) * stream.gap
                stream.base[i] = threadBase
                stream.amp[i] = 0.45f + 1.10f * rand01(k, salt + 21)
            }
        }
    }

    private fun densityWarp(u: Float, a: Float, b: Float): Float {
        return mod1(u + 0.105f * sin(TWO_PI * u + a) +
            0.055f * sin(2f * TWO_PI * u + b))
    }

    private fun streamState(stream: Stream, i: Int, t: Float) {
        val salt = stream.salt
        val speed = stream.speedVar[i]
        val u = mod1(stream.u0[i] + t * speed)
        stateU = u
        val k = i % stream.threads
        val threads = stream.threads

        if (stream.ring) {
            val a = u * TWO_PI
            val breathe = 1f + 0.055f * sin(3f * a + t * 0.30f) +
                0.025f * sin(7f * a - t * 0.19f)
            val radial = (k - threads * 0.5f) * stream.gap
            val rx = (stream.rx + radial) * breathe
            val ry = (stream.ry + radial) * breathe
            val ca = cos(a)
            val sa = sin(a)
            var x = rx * ca
            var y = ry * sa
            var tx = -rx * sa
            var ty = ry * ca
            val length = hypot(tx, ty).coerceAtLeast(0.001f)
            tx /= length
            ty /= length
            val tilt = stream.tilt + 0.05f * sin(t * 0.07f)
            val ct = cos(tilt)
            val st = sin(tilt)
            val rx2 = x * ct - y * st
            val ry2 = x * st + y * ct
            val tx2 = tx * ct - ty * st
            val ty2 = tx * st + ty * ct
            x = rx2 + stream.cx
            y = ry2 + stream.cy
            tx = tx2
            ty = ty2
            stateX = x
            stateY = y
            stateTx = tx
            stateTy = ty
        } else {
            catmull(stream.pts!!, u)
            val taper = 1f - 0.30f * abs(2f * u - 1f)
            val base = stream.base[i] * taper
            val meander = stream.amp[i] * sin(u * TWO_PI * 1.1f + k * 0.25f +
                t * 0.17f) + 0.4f * sin(u * TWO_PI * 2.7f - k * 0.1f + t * 0.11f)
            val lat = base + meander + stream.jitter[i]
            stateX = curveX - curveTy * lat
            stateY = curveY + curveTx * lat
            stateTx = curveTx
            stateTy = curveTy
        }

        val radius = stream.orbitR[i]
        val omega = stream.orbitW[i]
        val phase = stream.orbitP[i]
        stateX += radius * cos(t * omega + phase)
        stateY += radius * sin(t * omega + phase)

        lensPush(t)

        stateHeading = 0.26f * sin(t * 0.55f + stream.headP[i] * TWO_PI) +
            0.10f * sin(t * 1.7f + i * 2.3f)
    }

    private fun lensPush(t: Float) {
        val cx = LENS_X + 5f * sin(t * 0.07f)
        val cy = LENS_Y + 3f * sin(t * 0.05f + 1.2f)
        val dx = (stateX - cx) / LENS_RX
        val dy = (stateY - cy) / LENS_RY
        var d = hypot(dx, dy)
        if (d >= 1f || d < 1e-4f) return
        val ang = atan2(dy, dx)
        val wob = 1f + 0.10f * sin(3f * ang + t * 0.25f) +
            0.06f * sin(5f * ang - t * 0.17f)
        d *= wob
        val k = max(0f, 1f - d).pow(1.8f)
        val scale = 1f + 0.85f * k / max(d, 0.32f)
        stateX = cx + (stateX - cx) * scale
        stateY = cy + (stateY - cy) * scale
    }

    // ---------------------------------------------------------------- events

    private fun collectEvents(t: Float) {
        eventCount = 0
        val cycle = floor(t / EVENT_PERIOD).toInt()
        for (c in cycle - 1..cycle) {
            val local = t - (c * EVENT_PERIOD + EVENT_START)
            if (local < -0.1f || local > EVENT_LIFE) continue
            val event = eventSetup(c)
            if (event.kind == KIND_NONE) continue
            if (eventCount < 2) {
                eventLocal[eventCount] = local
                eventData[eventCount] = event
                eventCount++
            }
        }
    }

    private fun eventSetup(cycle: Int): Event {
        val pick = hash(cycle, 101) % 10
        val kind = when {
            pick < 5 -> KIND_DIVE
            pick < 7 -> KIND_PASS
            pick < 9 -> KIND_QUICK
            else -> KIND_NONE
        }
        val laneIndex = hash(cycle, 102) % 4
        var depth = LANE_DEPTH[laneIndex] + (hash(cycle, 103) % 24) - 12f
        if (kind == KIND_PASS) depth = 84f + (hash(cycle, 103) % 44)
        if (kind == KIND_QUICK) depth = 76f + (hash(cycle, 103) % 34)
        val dir = if (LANES[laneIndex] > W * 0.5f) 1f else -1f
        return Event(kind, LANES[laneIndex], depth, dir)
    }

    private fun ease(k: Float): Float {
        val c = clamp01(k)
        return c * c * (3f - 2f * c)
    }

    private fun birdPath(local: Float, event: Event) {
        val kind = event.kind
        val lane = event.lane
        val depth = event.depth
        val d = event.dir

        if (kind == KIND_PASS) {
            val k = clamp01(local / 6.4f)
            val x = if (d > 0) -34f + (W + 68f) * k else W + 34f - (W + 68f) * k
            val y = 84f + 20f * sin(k * 3f) + 9f * sin(k * 6.2f) +
                (depth - 84f) * 0.35f
            birdX = x
            birdY = y
            birdPose = POSE_SWIM
            birdVisible = k >= 0.30f && k <= 0.86f
            return
        }

        if (kind == KIND_QUICK) {
            when {
                local < 0.55f -> {
                    birdX = lane
                    birdY = -30f + 30f * (local / 0.55f)
                    birdPose = POSE_DIVE
                    birdVisible = false
                }
                local < 1.15f -> {
                    birdX = lane
                    birdY = 30f * ((local - 0.55f) / 0.60f)
                    birdPose = POSE_DIVE
                    birdVisible = true
                }
                local < 2.55f -> {
                    birdX = lane
                    birdY = 30f + (depth - 30f) * ease((local - 1.15f) / 1.40f)
                    birdPose = POSE_DIVE
                    birdVisible = true
                }
                local < 3.35f -> {
                    val k = ease((local - 2.55f) / 0.80f)
                    birdX = lane + 10f * d * k
                    birdY = depth - 6f * sin(k * (PI.toFloat()))
                    birdPose = POSE_SWIM
                    birdVisible = true
                }
                local < 6.15f -> {
                    val k = ease((local - 3.35f) / 2.80f)
                    birdX = lane + 10f * d + 14f * d * k
                    birdY = depth - (depth + 30f) * k
                    birdPose = POSE_CLIMB
                    birdVisible = true
                }
                else -> {
                    birdX = lane + 24f * d
                    birdY = -30f - 20f * clamp01((local - 6.15f) / 0.5f)
                    birdPose = POSE_CLIMB
                    birdVisible = false
                }
            }
            return
        }

        when {
            local < 0.55f -> {
                birdX = lane
                birdY = -34f + 34f * (local / 0.55f)
                birdPose = POSE_DIVE
                birdVisible = false
            }
            local < 1.20f -> {
                birdX = lane + 3f * d * ((local - 0.55f) / 0.65f)
                birdY = 26f * ((local - 0.55f) / 0.65f)
                birdPose = POSE_DIVE
                birdVisible = true
            }
            local < 3.60f -> {
                val k = ease((local - 1.20f) / 2.40f)
                birdX = lane + 3f * d + 9f * d * k
                birdY = 26f + (depth - 26f) * k
                birdPose = POSE_DIVE
                birdVisible = true
            }
            local < 5.70f -> {
                val k = (local - 3.60f) / 2.10f
                birdX = lane + 12f * d - 34f * d * k
                birdY = depth + sin(k * (PI.toFloat()) * 2f) * 3f
                birdPose = POSE_SWIM
                birdVisible = true
            }
            local < 6.60f -> {
                val k = ease((local - 5.70f) / 0.90f)
                birdX = lane - 22f * d
                birdY = depth - 10f * k
                birdPose = POSE_BRAKE
                birdVisible = true
            }
            local < 9.40f -> {
                val k = ease((local - 6.60f) / 2.80f)
                birdX = lane - 22f * d - 26f * d * k
                birdY = depth - 10f - (depth + 26f) * k
                birdPose = POSE_CLIMB
                birdVisible = true
            }
            else -> {
                birdX = lane - 48f * d
                birdY = -36f - 14f * clamp01((local - 9.40f) / 0.6f)
                birdPose = POSE_CLIMB
                birdVisible = false
            }
        }
    }

    private fun birdPressure(local: Float): Float {
        if (local < 0.5f) return 0f
        if (local < 1.2f) return smoothstep(0.5f, 1.2f, local)
        if (local < 4.6f) return 1f
        if (local < 8f) return 1f - smoothstep(4.6f, 8f, local) * 0.8f
        return max(0f, 0.2f - (local - 8f) * 0.1f)
    }

    private fun collectImpacts() {
        impactCount = 0
        for (e in 0 until eventCount) {
            val local = eventLocal[e]
            val event = eventData[e] ?: continue
            if (event.kind == KIND_PASS) {
                for (s in 0 until 7) {
                    val tau = local - s * 0.30f
                    if (tau < 0f || tau > 6.4f) continue
                    birdPath(tau, event)
                    if (!birdVisible) continue
                    addImpact(birdX, birdY, 26f * (1f - s / 8.6f), 58f)
                }
                continue
            }
            for (s in 0 until 5) {
                val tau = local - s * 0.34f
                if (tau < 0f) continue
                birdPath(tau, event)
                if (!birdVisible) continue
                val press = birdPressure(tau)
                if (press <= 0.02f) continue
                val decay = exp(-s * 0.34f / 1.35f)
                addImpact(birdX, birdY, 15f * press * decay, 34f)
            }
            if (event.kind == KIND_DIVE && local in 0.55f..3.4f) {
                val pulse = local - 0.55f
                val radius = 12f + pulse * 18f
                val strength = 16f * (1f - pulse / 2.85f)
                addImpact(event.lane, 8f, strength, radius)
            }
        }
    }

    private fun addImpact(x: Float, y: Float, strength: Float, radius: Float) {
        if (impactCount >= 5) return
        val index = impactCount * 4
        impacts[index] = x
        impacts[index + 1] = y
        impacts[index + 2] = strength
        impacts[index + 3] = radius
        impactCount++
    }

    private fun fear(x: Float, y: Float) {
        var dx = 0f
        var dy = 0f
        for (k in 0 until impactCount) {
            val index = k * 4
            val ix = impacts[index]
            val iy = impacts[index + 1]
            val strength = impacts[index + 2]
            val radius = impacts[index + 3]
            if (abs(x - ix) > radius || abs(y - iy) > radius) continue
            val d = hypot(x - ix, y - iy)
            if (d >= radius || d < 0.01f) continue
            val fall = (1f - d / radius).pow(1.5f)
            dx += (x - ix) / d * strength * fall
            dy += (y - iy) / d * strength * fall
        }
        var length = hypot(dx, dy)
        if (length > 12f) {
            dx = dx / length * 12f
            dy = dy / length * 12f
            length = 12f
        }
        scatterX = dx
        scatterY = dy
        scatterK = min(1f, length / 8f)
    }

    // ------------------------------------------------------------------ fish

    private fun lightAt(x: Float, y: Float, t: Float): Float {
        val a = sin(x * 0.030f - y * 0.009f - t * 0.75f + 0.9f)
        val b = sin(x * 0.012f + y * 0.020f - t * 0.31f + 2.2f)
        val band = max(0f, 0.72f * a + 0.28f * b).pow(2f)
        val depth = 1f - clamp01((y - 24f) / 176f)
        return band * (0.30f + 0.70f * depth)
    }

    private fun fishTier(
        x: Float,
        y: Float,
        t: Float,
        i: Int,
        salt: Int,
        bias: Float
    ): Int {
        val band = lightAt(x, y, t)
        val depth = 1f - clamp01((y - 24f) / 176f)
        val flash = smoothstep(0.94f, 0.998f,
            sin(t * 0.83f + i * 2.13f + salt * 0.7f))
        var value = 0.55f + 0.18f * depth + 0.22f * bias +
            band * (0.55f + 0.20f * depth) +
            flash * 0.45f * (0.4f + 0.6f * band)
        value -= (bayer(x.toInt(), y.toInt()) - 0.5f) * 0.16f
        return when {
            value > 0.90f -> 3
            value > 0.50f -> 2
            value > 0.30f -> 1
            else -> 0
        }
    }

    private fun drawFish(
        x: Float,
        y: Float,
        tx: Float,
        ty: Float,
        t: Float,
        i: Int,
        salt: Int,
        far: Boolean,
        length: Int,
        fearK: Float,
        bias: Float
    ) {
        var dx = tx
        var dy = ty
        if (fearK > 0.02f) {
            val ang = atan2(scatterY, scatterX)
            val blend = 0.55f * fearK
            val ca = cos(ang)
            val sa = sin(ang)
            dx = dx * (1f - blend) + ca * blend
            dy = dy * (1f - blend) + sa * blend
            val length2 = hypot(dx, dy).coerceAtLeast(0.001f)
            dx /= length2
            dy /= length2
        }

        var upX = -dy
        var upY = dx
        if (upY > 0f) {
            upX = -upX
            upY = -upY
        }

        var tier = fishTier(x, y, t, i, salt, bias)
        if (fearK > 0.3f) tier = min(3, tier + 1)
        if (far) tier = min(tier, 2)

        val waterC = if (far || y > 128f) {
            waterColor(x.toInt() and 383, y.toInt() and 215)
        } else {
            0
        }
        val head = depthFade(FISH_HEAD[tier], y, far, waterC)
        val body = depthFade(FISH_BODY[tier], y, far, waterC)
        val tail = depthFade(FISH_TAIL[tier], y, far, waterC)

        if (!far) {
            val shadow = if (y > 180f) 0xFF02101C.toInt() else FISH_SHADOW
            dash(x + 0.6f, y + 1.1f, dx, dy, 1, shadow, 0.55f)
            dash(x + 0.6f, y + 1.1f, dx, dy, 2, shadow, 0.50f)
            dash(x + 0.6f, y + 1.1f, dx, dy, 3, shadow, 0.42f)
            dash(x + 0.6f, y + 1.1f, dx, dy, length - 1, shadow, 0.34f)
        }

        softAxis(x, y, dx, dy, head, 0.55f)
        dash(x, y, dx, dy, 1, body, 1.0f)
        dash(x, y, dx, dy, 2, body, 0.96f)
        if (length >= 4) dash(x, y, dx, dy, 3, body, 0.88f)
        if (length >= 5) dash(x, y, dx, dy, 4, body, 0.74f)
        if (length >= 6) dash(x, y, dx, dy, 5, body, 0.60f)
        dash(x, y, dx, dy, length - 1, tail, 0.78f)
        dash(x, y, dx, dy, length, tail, 0.55f)

        if (tier >= 2 && !far) {
            dash(x - dx + upX, y - dy + upY, dx, dy, 0, head, 0.48f)
        }
        if (tier >= 3) {
            blend(round(x + upX * 0.5f).toInt(), round(y + upY * 0.5f).toInt(),
                FISH_HEAD[3], 200)
        }
    }

    private fun depthFade(color: Int, y: Float, far: Boolean, waterC: Int): Int {
        var fade = clamp01((y - 128f) / 96f) * 0.5f
        if (far) fade = max(fade, 0.45f)
        if (fade <= 0.01f || waterC == 0) return color
        return mix(color, waterC, fade)
    }

    private fun dash(
        x: Float,
        y: Float,
        dx: Float,
        dy: Float,
        step: Int,
        color: Int,
        coverage: Float
    ) {
        blend(round(x - dx * step).toInt(), round(y - dy * step).toInt(),
            color, (255f * coverage).toInt())
    }

    private fun softAxis(
        x: Float,
        y: Float,
        dx: Float,
        dy: Float,
        color: Int,
        coverage: Float
    ) {
        val a = (255f * coverage * 0.5f).toInt()
        blend(round(x - dx * 0.45f).toInt(), round(y - dy * 0.45f).toInt(), color, a)
        blend(round(x + dx * 0.45f).toInt(), round(y + dy * 0.45f).toInt(), color, a)
    }

    private fun drawStreams(t: Float, far: Boolean) {
        for (stream in streams) {
            for (i in 0 until stream.count) {
                if (stream.isFar[i] != far) continue
                streamState(stream, i, t)
                val x0 = stateX
                val y0 = stateY
                if (x0 < -10f || x0 > W + 10f || y0 < -10f || y0 > H + 10f) continue
                fear(x0, y0)
                val x = x0 + scatterX
                val y = y0 + scatterY
                val ca = cos(stateHeading)
                val sa = sin(stateHeading)
                val tx = stateTx * ca - stateTy * sa
                val ty = stateTx * sa + stateTy * ca
                drawFish(x, y, tx, ty, t, i, stream.salt, far, stream.length[i],
                    scatterK, stream.bias[i])
            }
        }
    }

    // ------------------------------------------------------------------ bird

    private fun drawBird(t: Float) {
        for (e in 0 until eventCount) {
            val local = eventLocal[e]
            val event = eventData[e] ?: continue
            if (local < 0f || local > EVENT_LIFE) continue
            birdPath(local, event)
            val x = birdX
            val y = birdY
            val pose = birdPose
            val visible = birdVisible
            birdPath(local - 0.06f, event)
            val prevVisible = birdVisible
            val px = birdX
            val py = birdY
            var heading = 0f
            if (prevVisible) {
                val mdx = x - px
                val mdy = y - py
                if (hypot(mdx, mdy) > 0.6f) heading = atan2(mdy, mdx)
            }

            if (event.kind == KIND_DIVE && local in 0.55f..2.4f) {
                splash(event.lane + 3f * event.dir, local - 0.55f, t)
            }
            wake(t, local, event)

            if (visible) {
                birdSprite(x, y, heading, pose, t, local)
            }
        }
    }

    private fun splash(x: Float, life: Float, t: Float) {
        val k = clamp01(life / 1.6f)
        if (k >= 1f) return
        val rx = 6f + k * 26f
        for (i in 0 until 26) {
            val a = rand01(i, 121) * TWO_PI
            val px = x + cos(a) * rx * (0.8f + rand01(i, 122) * 0.4f)
            val py = 1f + sin(a) * rx * 0.22f
            val alpha = (150f * (1f - k) * (0.5f + rand01(i, 123))).toInt()
            blend(px.toInt(), py.toInt(), BUBBLE_HI, alpha)
        }
        for (i in 0 until 18) {
            val px = x + (rand01(i, 124) - 0.5f) * rx * 1.4f
            val py = 1f - rand01(i, 125) * 9f * (1f - k)
            blend(px.toInt(), py.toInt(), GLOW, (90f * (1f - k)).toInt())
        }
    }

    private fun wake(t: Float, local: Float, event: Event) {
        for (s in 0 until 9) {
            val tau = local - 0.12f - s * 0.16f
            if (tau < 0f) continue
            birdPath(tau, event)
            if (!birdVisible) continue
            val wob = sin(s * 2.4f + t * 3.1f)
            val px = (birdX + 2f + wob * 1.5f).toInt()
            val py = (birdY - 6f - s * 0.5f - (t * 4f + s * 7f) % 5f).toInt()
            if (hash(s, (local * 8f).toInt(), 131) % 5 != 0) {
                blend(px, py, BUBBLE, 110)
                if (s % 4 == 0) blend(px, py - 1, BUBBLE_HI, 80)
            }
        }
        for (s in 0 until 5) {
            val tau = local - 0.2f - s * 0.22f
            if (tau < 0f) continue
            birdPath(tau, event)
            if (!birdVisible) continue
            blend((birdX - 9f).toInt(), (birdY + 1f).toInt(), 0xFF0B2740.toInt(), 40)
        }
    }

    private fun birdSprite(x: Float, y: Float, ang: Float, pose: Int, t: Float, local: Float) {
        val scale = BIRD_SCALE
        val wingBase = when (pose) {
            POSE_DIVE -> 0.25f
            POSE_SWIM -> 0.45f
            POSE_BRAKE -> 0.95f
            else -> 0.85f
        }
        val wing = wingBase + 0.12f * sin(t * 5.2f + local * 2f)
        val neckLift = when (pose) {
            POSE_DIVE -> -0.25f
            POSE_SWIM -> 0.35f
            POSE_BRAKE -> 0.75f
            else -> 0.55f
        }
        val beakDip = when (pose) {
            POSE_DIVE -> 1.7f
            POSE_SWIM -> 0.5f
            POSE_BRAKE -> 0.9f
            else -> -0.1f
        }
        val tailLift = when (pose) {
            POSE_DIVE -> 0f
            POSE_SWIM -> 0.12f
            POSE_BRAKE -> 0.3f
            else -> 0.2f
        }

        val body = scalePoly(BODY, scale, 0f)
        val tail = FloatArray(TAIL.size)
        for (i in TAIL.indices step 2) {
            val px = TAIL[i]
            val py = TAIL[i + 1] - tailLift * (px + 11f) * 0.16f
            tail[i] = px * scale
            tail[i + 1] = py * scale
        }

        val headCx = 12.2f * scale
        val headCy = (-7.4f - 2.4f * neckLift) * scale
        val neck = stroke(
            floatArrayOf(
                6.0f * scale, -1.6f * scale,
                5.8f * scale, (-3.6f - 1.6f * neckLift) * scale,
                8.4f * scale, (-5.6f - 2.2f * neckLift) * scale,
                11.0f * scale, (-6.6f - 2.4f * neckLift) * scale
            ),
            1.3f * scale
        )
        val head = FloatArray(20)
        for (i in 0 until 10) {
            val a = TWO_PI * i / 10f
            head[i * 2] = headCx + cos(a) * 1.9f * scale
            head[i * 2 + 1] = headCy + sin(a) * 1.7f * scale
        }
        val beak = floatArrayOf(
            headCx + 1.0f * scale, headCy - 0.9f * scale,
            headCx + 5.2f * scale, headCy + (-0.4f + beakDip) * scale,
            headCx + 5.0f * scale, headCy + (0.1f + beakDip) * scale,
            headCx + 1.0f * scale, headCy + 0.4f * scale
        )

        val parts = ArrayList<FloatArray>(5)
        parts.add(body)
        parts.add(tail)
        parts.add(neck)
        parts.add(head)
        if (wing > 0.55f) {
            parts.add(floatArrayOf(
                -2.0f * scale, -3.0f * scale,
                -7.5f * scale, (-3.4f + wing * 2f) * scale,
                (-10.0f + wing * 2f) * scale, (-8.0f - wing * 3f) * scale,
                -4.0f * scale, -6.0f * scale
            ))
        }

        // rim light: silhouette shifted one pixel up (light comes from above)
        for (part in parts) {
            fillPoly(offsetUp(rotate(part, ang, x, y), 1.2f), BIRD_RIM)
        }
        fillPoly(offsetUp(rotate(beak, ang, x, y), 1.0f), BIRD_RIM)

        for (part in parts) {
            fillPoly(rotate(part, ang, x, y), BIRD)
        }
        fillPoly(rotate(beak, ang, x, y), BIRD_BEAK)
        fillPoly(rotate(scalePoly(WING, scale, 0f), ang, x, y), BIRD_BELLY)

        val eye = rotate(floatArrayOf(
            headCx + 0.6f * scale, headCy - 0.7f * scale
        ), ang, x, y)
        blend(eye[0].toInt(), eye[1].toInt(), BIRD_EYE, 235)
        val tip = rotate(floatArrayOf(
            headCx + 4.6f * scale, headCy + (-0.5f + beakDip) * scale
        ), ang, x, y)
        blend(tip[0].toInt(), tip[1].toInt(), BIRD_RIM, 200)

        if (pose == POSE_CLIMB || pose == POSE_BRAKE) {
            for (i in 0 until 2) {
                val a = rotate(floatArrayOf(
                    (-8f - i * 1.2f) * scale, (2.6f + i * 0.6f) * scale
                ), ang, x, y)
                val b = rotate(floatArrayOf(
                    (-13f - i * 1.5f) * scale, (4.4f + i * 0.8f) * scale
                ), ang, x, y)
                for (k in 0 until 4) {
                    val f = k / 3f
                    put((a[0] + (b[0] - a[0]) * f).toInt(),
                        (a[1] + (b[1] - a[1]) * f).toInt(), BIRD)
                }
            }
        }
    }

    private fun scalePoly(points: FloatArray, scale: Float, dy: Float): FloatArray {
        val out = FloatArray(points.size)
        for (i in points.indices step 2) {
            out[i] = points[i] * scale
            out[i + 1] = points[i + 1] * scale + dy
        }
        return out
    }

    private fun rotate(points: FloatArray, ang: Float, cx: Float, cy: Float): FloatArray {
        val ca = cos(ang)
        val sa = sin(ang)
        val out = FloatArray(points.size)
        for (i in points.indices step 2) {
            val px = points[i]
            val py = points[i + 1]
            out[i] = cx + px * ca - py * sa
            out[i + 1] = cy + px * sa + py * ca
        }
        return out
    }

    private fun offsetUp(points: FloatArray, dy: Float): FloatArray {
        val out = points.copyOf()
        for (i in out.indices step 2) out[i + 1] -= dy
        return out
    }

    private fun stroke(points: FloatArray, halfWidth: Float): FloatArray {
        val n = points.size / 2
        val out = FloatArray(n * 4)
        var left = 0
        var right = n * 4 - 2
        for (idx in 0 until n) {
            val x = points[idx * 2]
            val y = points[idx * 2 + 1]
            val tx: Float
            val ty: Float
            if (idx < n - 1) {
                tx = points[(idx + 1) * 2] - x
                ty = points[(idx + 1) * 2 + 1] - y
            } else {
                tx = x - points[(idx - 1) * 2]
                ty = y - points[(idx - 1) * 2 + 1]
            }
            val length = hypot(tx, ty).coerceAtLeast(0.001f)
            val nx = -ty / length
            val ny = tx / length
            val k = idx.toFloat() / max(1, n - 1)
            val w = halfWidth * (1f - 0.45f * k)
            out[left] = x + nx * w
            out[left + 1] = y + ny * w
            out[right] = x - nx * w
            out[right + 1] = y - ny * w
            left += 2
            right -= 2
        }
        return out
    }

    private fun fillPoly(points: FloatArray, color: Int) {
        val n = points.size / 2
        if (n < 3) return
        var y0 = Int.MAX_VALUE
        var y1 = Int.MIN_VALUE
        for (i in 0 until n) {
            val y = points[i * 2 + 1]
            if (y < y0) y0 = floor(y).toInt()
            if (y > y1) y1 = floor(y).toInt() + 1
        }
        y0 = max(0, y0)
        y1 = min(H - 1, y1)
        for (y in y0..y1) {
            var xs = 0
            for (i in 0 until n) {
                val ax = points[i * 2]
                val ay = points[i * 2 + 1]
                val bx = points[((i + 1) % n) * 2]
                val by = points[((i + 1) % n) * 2 + 1]
                if (ay == by) continue
                if ((ay <= y && y < by) || (by <= y && y < ay)) {
                    val k = (y - ay) / (by - ay)
                    if (xs < fillScratch.size) {
                        fillScratch[xs] = ax + (bx - ax) * k
                        xs++
                    }
                }
            }
            if (xs < 2) continue
            // insertion sort: spans per scanline are few
            for (i in 1 until xs) {
                val v = fillScratch[i]
                var j = i - 1
                while (j >= 0 && fillScratch[j] > v) {
                    fillScratch[j + 1] = fillScratch[j]
                    j--
                }
                fillScratch[j + 1] = v
            }
            var i = 0
            while (i < xs - 1) {
                val xa = fillScratch[i].toInt()
                val xb = fillScratch[i + 1].toInt()
                for (x in xa until xb) {
                    if (x in 0 until W) frame[y * W + x] = color or ALPHA
                }
                i += 2
            }
        }
    }

    // --------------------------------------------------------------- water fx

    private fun drawRays(t: Float) {
        val ox = 166f
        for (i in RAY_SLOPE.indices) {
            val alpha = RAY_ALPHA[i] * (0.66f + 0.34f * sin(t * 0.31f + i * 1.7f))
            val length = (150 + i * 10).toFloat()
            for (y in 0 until min(H.toFloat(), length).toInt()) {
                val cx = ox + RAY_SLOPE[i] * y
                val hw = RAY_HALF[i] * (0.55f + y / length * 0.9f) *
                    (0.9f + 0.1f * sin(t * 0.37f + i))
                val x0 = max(0, (cx - hw).toInt())
                val x1 = min(W - 1, (cx + hw).toInt())
                val fade = (1f - y / length).pow(1.3f)
                for (x in x0..x1) {
                    val edge = 1f - abs(x - cx) / max(1f, hw)
                    val a = alpha * fade * edge * (0.7f + 0.3f * bayer(x, y))
                    if (a >= 2f) blend(x, y, RAY, a.toInt())
                }
            }
        }
    }

    private fun drawDeep(t: Float) {
        for (i in 0 until 480) {
            val cluster = i % DEEP_X.size
            var x = DEEP_X[cluster] + (rand01(i, 111) - 0.5f) * DEEP_SX[cluster] * 2f
            var y = DEEP_Y[cluster] + (rand01(i, 112) - 0.5f) * DEEP_SY[cluster] * 2f
            x = wrap(x + t * DEEP_DRIFT[cluster] + W + 12f, W + 24f) - 12f
            y += sin(t * 0.5f + i * 1.7f) * 1.4f
            if (x < 0f || x >= W || y < 0f || y >= H) continue
            val pick = hash(i, 113) % 10
            val color = when {
                pick < 3 -> 0xFF1D4A72.toInt()
                pick < 7 -> 0xFF2A5C82.toInt()
                else -> 0xFF3A7096.toInt()
            }
            blend(x.toInt(), y.toInt(), color, 190)
            if (pick < 2) blend(x.toInt() + 1, y.toInt(), 0xFF1D4A72.toInt(), 160)
        }
    }

    private fun drawMotes(t: Float) {
        for (i in 0 until 80) {
            val speed = 1.2f + rand01(i, 91) * 2.6f
            val x = wrap(rand01(i, 92) * W + t * (0.3f + rand01(i, 93) * 0.5f), W.toFloat())
            val y = wrap(rand01(i, 94) * H + t * speed * 0.30f, H.toFloat())
            val swirl = 1.6f * sin(t * 0.25f + i)
            val twinkle = 0.35f + 0.65f * abs(sin(t * 0.7f + i * 1.3f))
            val alpha = (24f + 68f * twinkle).toInt()
            blend((x + swirl).toInt(), y.toInt(), SNOW, alpha)
            if (i % 17 == 0) {
                blend((x + swirl).toInt() + 1, y.toInt(), SNOW, alpha / 2)
            }
        }
    }

    private fun drawSurface(t: Float) {
        for (i in 0 until 34) {
            val base = rand01(i, 101) * W
            val y = 1f + rand01(i, 102) * 8f
            val drift = wrap(t * (2f + rand01(i, 103) * 4f), W + 40f) - 20f
            val x = ((base + drift) % W).toInt()
            val length = 3 + (rand01(i, 104) * 11f).toInt()
            val alpha = (16f + 30f * (0.5f + 0.5f * sin(t * 1.4f + i))).toInt()
            for (k in 0 until length) {
                blend(x + k, (y + sin(k * 0.7f + t + i) * 0.6f).toInt(), GLOW, alpha)
            }
        }
    }

    // ----------------------------------------------------------------- utils

    private fun waterColor(x: Int, y: Int): Int {
        val base = rowColor(y)
        val ripple = sin(x * 0.032f + y * 0.085f) * 1.2f + sin(y * 0.19f + 1.3f)
        return shade(base, round(ripple + (bayer(x, y) - 0.5f) * 1.2f).toInt())
    }

    private fun put(x: Int, y: Int, color: Int) {
        if (x < 0 || x >= W || y < 0 || y >= H) return
        frame[y * W + x] = color or ALPHA
    }

    private fun blend(x: Int, y: Int, color: Int, alpha: Int) {
        if (x < 0 || x >= W || y < 0 || y >= H) return
        blend(frame, y * W + x, color, alpha)
    }

    private fun blend(index: Int, color: Int, alpha: Int) {
        blend(frame, index, color, alpha)
    }

    private fun blend(buffer: IntArray, index: Int, color: Int, alpha: Int) {
        val a = alpha.coerceIn(0, 255)
        if (a == 0) return
        if (a >= 255) {
            buffer[index] = color or ALPHA
            return
        }
        val inv = 255 - a
        val dst = buffer[index]
        val r = (((color ushr 16) and 0xFF) * a + ((dst ushr 16) and 0xFF) * inv) shr 8
        val g = (((color ushr 8) and 0xFF) * a + ((dst ushr 8) and 0xFF) * inv) shr 8
        val b = ((color and 0xFF) * a + (dst and 0xFF) * inv) shr 8
        buffer[index] = ALPHA or (r shl 16) or (g shl 8) or b
    }

    private fun mix(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r1 = (c1 ushr 16) and 0xFF
        val g1 = (c1 ushr 8) and 0xFF
        val b1 = c1 and 0xFF
        val r2 = (c2 ushr 16) and 0xFF
        val g2 = (c2 ushr 8) and 0xFF
        val b2 = c2 and 0xFF
        return ((r1 + (r2 - r1) * k).toInt() shl 16) or
            ((g1 + (g2 - g1) * k).toInt() shl 8) or
            (b1 + (b2 - b1) * k).toInt()
    }

    private fun shade(color: Int, amount: Int): Int {
        val r = (((color ushr 16) and 0xFF) + amount).coerceIn(0, 255)
        val g = (((color ushr 8) and 0xFF) + amount).coerceIn(0, 255)
        val b = ((color and 0xFF) + amount).coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    private fun bayer(x: Int, y: Int): Float =
        BAYER[(y and 3) * 4 + (x and 3)] / 16f

    private fun hash(a: Int, b: Int, salt: Int = 0): Int {
        var n = a * 73856093 xor b * 19349663 xor salt * 83492791
        n = (n xor (n ushr 13)) * 1274126177
        return (n xor (n ushr 16)) and 0x7FFFFFFF
    }

    private fun rand01(a: Int, b: Int, salt: Int = 0): Float =
        (hash(a, b, salt) % 1000) / 1000f

    private fun clamp01(v: Float): Float = when {
        v < 0f -> 0f
        v > 1f -> 1f
        else -> v
    }

    private fun smoothstep(a: Float, b: Float, x: Float): Float {
        if (a == b) return if (x < a) 0f else 1f
        val k = clamp01((x - a) / (b - a))
        return k * k * (3f - 2f * k)
    }

    private fun mod1(value: Float): Float {
        val result = value % 1f
        return if (result < 0f) result + 1f else result
    }

    private fun wrap(value: Float, span: Float): Float {
        var result = value % span
        if (result < 0f) result += span
        return result
    }

}
