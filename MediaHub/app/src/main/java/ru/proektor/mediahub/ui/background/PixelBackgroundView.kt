package ru.proektor.mediahub.ui.background

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import ru.proektor.mediahub.data.BackgroundStyle
import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.BeachActivity
import ru.proektor.mediahub.ui.background.quidditch.QuidditchRenderer
import ru.proektor.mediahub.ui.background.underwater.UnderwaterRenderer
import kotlin.math.max

class PixelBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private companion object {
        const val FRAME_MS = 33L
        const val STATIC_TIME_MS = 20_000L
        const val SCENE_W = SceneRenderer.W
        const val SCENE_H = SceneRenderer.H
    }

    private val backdrop = SceneBackdrop()
    private val renderer = SceneRenderer(backdrop)
    private val quidditch = QuidditchRenderer()
    private val underwater = UnderwaterRenderer()
    private val frameBitmap = Bitmap.createBitmap(SCENE_W, SCENE_H, Bitmap.Config.ARGB_8888)
    private val frameCanvas = Canvas(frameBitmap)
    private val scenePaint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isDither = false
    }
    private val dimPaint = Paint().apply {
        isAntiAlias = false
        isDither = false
    }
    private val choreographer = Choreographer.getInstance()

    private var scene = BackgroundTheme.DARK
    private var style = BackgroundStyle.BEACH
    private var activity = BeachActivity.KITE
    private var light = SceneLight(
        BackgroundTheme.DARK,
        BackgroundTheme.DARK,
        0f
    )
    private var running = false
    private var paused = false
    private var lastFrameMs = 0L
    private var timeBaseMs = -1L
    private var dimShader: LinearGradient? = null
    private var shaderHeight = 0
    private var shaderScene = BackgroundTheme.DARK
    private var shaderStyle = BackgroundStyle.BEACH
    private var shaderDim = -1
    private var shaderLight: SceneLight? = null

    var dimLevel: Int = 1
        set(value) {
            val next = value.coerceIn(0, 2)
            if (field == next) return
            field = next
            updateDimShader()
            invalidate()
        }

    var screensaver: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            updateDimShader()
            invalidate()
        }

    var animated: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            if (!value) renderStatic()
            updateLoop()
        }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setScene(theme: BackgroundTheme) {
        if (scene == theme) return
        scene = theme
        if (style != BackgroundStyle.BEACH) {
            updateDimShader()
            return
        }
        if (light.from == BackgroundTheme.DARK) {
            light = SceneLight(theme, theme, 0f)
            renderer.setLight(light)
        }
        timeBaseMs = -1L
        renderer.prepare(theme)
        if (theme == BackgroundTheme.DARK) {
            stopLoop()
        } else {
            renderStatic(if (animated) 0L else STATIC_TIME_MS)
            updateLoop()
        }
        updateDimShader()
        invalidate()
    }

    fun setStyle(next: BackgroundStyle) {
        if (style == next) return
        style = next
        timeBaseMs = -1L
        if (next == BackgroundStyle.QUIDDITCH) {
            quidditch.prepare()
            renderStatic(if (animated) 0L else STATIC_TIME_MS)
        } else if (next == BackgroundStyle.UNDERWATER) {
            underwater.prepare()
            renderStatic(if (animated) 0L else STATIC_TIME_MS)
        } else if (scene != BackgroundTheme.DARK) {
            renderStatic(if (animated) 0L else STATIC_TIME_MS)
        }
        updateDimShader()
        updateLoop()
        invalidate()
    }

    fun setLight(next: SceneLight) {
        if (light == next) return
        light = next
        renderer.setLight(next)
        updateDimShader()
        if (scene != BackgroundTheme.DARK && !animated) {
            renderStatic()
        }
        invalidate()
    }

    fun setActivity(next: BeachActivity) {
        if (activity == next) return
        activity = next
        if (scene != BackgroundTheme.DARK && !animated) {
            renderStatic(STATIC_TIME_MS)
        }
        invalidate()
    }

    fun pause() {
        paused = true
        stopLoop()
    }

    fun resume() {
        paused = false
        timeBaseMs = -1L
        updateLoop()
    }

    override fun onDraw(canvas: Canvas) {
        if (style == BackgroundStyle.BEACH && scene == BackgroundTheme.DARK) return
        val viewWidth = width
        val viewHeight = height
        if (viewWidth <= 0 || viewHeight <= 0) return

        val scale = max(
            viewWidth / SCENE_W.toFloat(),
            viewHeight / SCENE_H.toFloat()
        )
        val dx = (viewWidth - SCENE_W * scale) / 2f
        val dy = (viewHeight - SCENE_H * scale) / 2f

        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)
        canvas.drawBitmap(frameBitmap, 0f, 0f, scenePaint)
        canvas.restore()

        if (dimShader != null) {
            canvas.drawRect(
                0f,
                0f,
                viewWidth.toFloat(),
                viewHeight.toFloat(),
                dimPaint
            )
        }
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        updateDimShader()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateLoop()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateLoop()
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val now = frameTimeNanos / 1_000_000L
            if (timeBaseMs < 0L) {
                timeBaseMs = now
                lastFrameMs = 0L
            }
            if (now - lastFrameMs >= FRAME_MS) {
                lastFrameMs = now
                when (style) {
                    BackgroundStyle.QUIDDITCH ->
                        quidditch.render(frameCanvas, System.currentTimeMillis(), now - timeBaseMs)
                    BackgroundStyle.UNDERWATER ->
                        underwater.render(frameCanvas, now - timeBaseMs)
                    else ->
                        renderer.render(frameCanvas, scene, activity, now - timeBaseMs, now)
                }
                invalidate()
            }
            choreographer.postFrameCallback(this)
        }
    }

    private fun renderStatic(timeMs: Long = STATIC_TIME_MS) {
        when (style) {
            BackgroundStyle.QUIDDITCH -> {
                quidditch.render(frameCanvas, System.currentTimeMillis(), timeMs)
                return
            }
            BackgroundStyle.UNDERWATER -> {
                underwater.render(frameCanvas, timeMs)
                return
            }
            else -> Unit
        }
        if (scene == BackgroundTheme.DARK) return
        renderer.render(frameCanvas, scene, activity, timeMs, 0L, false)
    }

    private fun updateLoop() {
        val activeScene = style != BackgroundStyle.BEACH || scene != BackgroundTheme.DARK
        val shouldRun = animated && !paused && activeScene && isShown
        if (shouldRun && !running) {
            running = true
            lastFrameMs = 0L
            choreographer.postFrameCallback(frameCallback)
        } else if (!shouldRun) {
            stopLoop()
        }
    }

    private fun stopLoop() {
        if (!running) return
        running = false
        timeBaseMs = -1L
        choreographer.removeFrameCallback(frameCallback)
    }

    private fun updateDimShader() {
        val beachHidden = style == BackgroundStyle.BEACH && scene == BackgroundTheme.DARK
        if (screensaver || beachHidden || height <= 0) {
            dimShader = null
            dimPaint.shader = null
            shaderHeight = -1
            return
        }
        if (height == shaderHeight && scene == shaderScene && dimLevel == shaderDim &&
            light == shaderLight && style == shaderStyle
        ) {
            return
        }

        shaderHeight = height
        shaderScene = scene
        shaderDim = dimLevel
        shaderLight = light
        shaderStyle = style

        val base = if (style != BackgroundStyle.BEACH) {
            val styleBase = when (style) {
                BackgroundStyle.UNDERWATER -> 0.40f
                else -> 0.52f
            }
            styleBase + (dimLevel - 1) * 0.15f
        } else {
            val from = if (light.from == BackgroundTheme.DARK) scene else light.from
            val to = if (light.to == BackgroundTheme.DARK) scene else light.to
            val fromBase = sceneDim(from)
            val toBase = sceneDim(to)
            fromBase + (toBase - fromBase) * light.amount + (dimLevel - 1) * 0.15f
        }
        val middle = base.coerceIn(0.15f, 0.85f)
        val top = (middle + 0.12f).coerceAtMost(0.90f)
        val bottom = (middle - 0.25f).coerceAtLeast(0.12f)

        val gradient = LinearGradient(
            0f,
            0f,
            0f,
            height.toFloat(),
            intArrayOf(scrim(top), scrim(middle), scrim(bottom)),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        dimShader = gradient
        dimPaint.shader = gradient
    }

    private fun sceneDim(scene: BackgroundTheme): Float = when (scene) {
        BackgroundTheme.DANDY_DAWN -> 0.60f
        BackgroundTheme.DANDY_DAY -> 0.72f
        BackgroundTheme.DANDY_SUNSET -> 0.58f
        BackgroundTheme.DANDY_NIGHT -> 0.42f
        else -> 0f
    }

    private fun scrim(alpha: Float): Int {
        val value = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        return 0x000E1116 or (value shl 24)
    }
}
