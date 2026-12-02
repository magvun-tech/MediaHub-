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
import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.BeachActivity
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
    private var activity = BeachActivity.KITE
    private var running = false
    private var paused = false
    private var lastFrameMs = 0L
    private var timeBaseMs = -1L
    private var dimShader: LinearGradient? = null
    private var shaderHeight = 0
    private var shaderScene = BackgroundTheme.DARK
    private var shaderDim = -1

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
        if (scene == BackgroundTheme.DARK) return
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
                renderer.render(frameCanvas, scene, activity, now - timeBaseMs, now)
                invalidate()
            }
            choreographer.postFrameCallback(this)
        }
    }

    private fun renderStatic(timeMs: Long = STATIC_TIME_MS) {
        if (scene == BackgroundTheme.DARK) return
        renderer.render(frameCanvas, scene, activity, timeMs, 0L, false)
    }

    private fun updateLoop() {
        val shouldRun = animated && !paused && scene != BackgroundTheme.DARK && isShown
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
        if (screensaver || scene == BackgroundTheme.DARK || height <= 0) {
            dimShader = null
            dimPaint.shader = null
            shaderHeight = -1
            return
        }
        if (height == shaderHeight && scene == shaderScene && dimLevel == shaderDim) return

        shaderHeight = height
        shaderScene = scene
        shaderDim = dimLevel

        val base = when (scene) {
            BackgroundTheme.DANDY_DAWN -> 0.60f
            BackgroundTheme.DANDY_DAY -> 0.72f
            BackgroundTheme.DANDY_SUNSET -> 0.58f
            BackgroundTheme.DANDY_NIGHT -> 0.42f
            else -> 0f
        } + (dimLevel - 1) * 0.15f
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

    private fun scrim(alpha: Float): Int {
        val value = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        return 0x000E1116 or (value shl 24)
    }
}
