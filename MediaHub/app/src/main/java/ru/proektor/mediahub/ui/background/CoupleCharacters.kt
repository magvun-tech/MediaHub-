package ru.proektor.mediahub.ui.background

import android.graphics.Canvas
import android.graphics.Paint

internal enum class ActorPose {
    STAND,
    WALK_A,
    WALK_B,
    RUN_A,
    RUN_B,
    SIT,
    SIT_LEAN,
    SIT_ARM,
    SIT_ROAST,
    RECLINE,
    LIE,
    LIE_POINT,
    CROUCH,
    OFFER,
    DANCE,
    CARRY,
    POINT,
    POINT_LEFT,
    LAUGH,
    CURTSY,
    YAWN,
    LOOK_UP,
    LEAN,
    EXTINGUISH
}

internal class CoupleCharacters {

    companion object {
        private const val BODY = 0xFF120C0A.toInt()
        private const val NIGHT_BODY = 0xFF3A2418.toInt()
        private const val DAY_RIM = 0xFFFCE0A8.toInt()
        private const val NIGHT_RIM = 0xFFF8B800.toInt()
        private const val RIBBON = 0xFFFF8A6A.toInt()
    }

    private val fill = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isDither = false
    }

    fun draw(
        canvas: Canvas,
        x: Int,
        groundY: Int,
        girl: Boolean,
        pose: ActorPose,
        night: Boolean
    ) {
        val rim = if (night) NIGHT_RIM else DAY_RIM
        val body = if (night) NIGHT_BODY else BODY
        drawBody(canvas, x + 1, groundY, girl, pose, rim, false)
        drawBody(canvas, x, groundY, girl, pose, body, true)
    }

    private fun drawBody(
        canvas: Canvas,
        x: Int,
        groundY: Int,
        girl: Boolean,
        pose: ActorPose,
        color: Int,
        details: Boolean
    ) {
        if (girl) {
            drawGirl(canvas, x, groundY, pose, color, details)
        } else {
            drawBoy(canvas, x, groundY, pose, color, details)
        }
    }

    private fun drawBoy(
        canvas: Canvas,
        x: Int,
        groundY: Int,
        pose: ActorPose,
        color: Int,
        details: Boolean
    ) {
        when (pose) {
            ActorPose.LIE, ActorPose.LIE_POINT -> {
                val top = groundY - 8
                rect(canvas, x - 2, top + 3, 2, 2, color)
                rect(canvas, x, top, 4, 4, color)
                rect(canvas, x + 4, top + 2, 2, 2, color)
                rect(canvas, x + 6, top + 2, 6, 3, color)
                rect(canvas, x + 12, top + 3, 2, 2, color)
                rect(canvas, x + 13, top - 1, 3, 3, color)
                rect(canvas, x + 16, top + 2, 2, 4, color)
                rect(canvas, x + 18, top + 6, 1, 1, color)
                if (pose == ActorPose.LIE_POINT) {
                    pixelLine(canvas, x + 7, top + 2, x + 7, top - 4, color)
                } else {
                    rect(canvas, x + 8, top + 5, 3, 1, color)
                }
            }
            ActorPose.RECLINE -> {
                val top = groundY - 10
                rect(canvas, x + 1, top, 4, 4, color)
                rect(canvas, x + 5, top + 2, 6, 3, color)
                rect(canvas, x + 11, top + 3, 5, 2, color)
                rect(canvas, x + 3, top + 4, 2, 1, color)
                rect(canvas, x + 8, top + 5, 1, 2, color)
            }
            ActorPose.CROUCH, ActorPose.EXTINGUISH -> {
                val top = groundY - 12
                rect(canvas, x + 3, top, 4, 4, color)
                rect(canvas, x + 2, top, 6, 1, color)
                rect(canvas, x + 4, top + 4, 1, 1, color)
                rect(canvas, x + 2, top + 5, 5, 5, color)
                rect(canvas, x + 1, top + 6, 1, 3, color)
                rect(canvas, x + 7, top + 6, 1, 4, color)
                rect(canvas, x + 2, top + 10, 2, 2, color)
                rect(canvas, x + 5, top + 10, 2, 2, color)
                if (pose == ActorPose.EXTINGUISH) {
                    pixelLine(canvas, x + 7, top + 8, x + 10, top + 11, color)
                }
            }
            ActorPose.SIT, ActorPose.SIT_LEAN, ActorPose.SIT_ARM, ActorPose.SIT_ROAST -> {
                val top = groundY - 12
                val dx = if (pose == ActorPose.SIT_LEAN) 1 else 0
                rect(canvas, x + 3 + dx, top, 4, 4, color)
                rect(canvas, x + 2 + dx, top, 6, 1, color)
                rect(canvas, x + 4 + dx, top + 4, 1, 1, color)
                rect(canvas, x + 2 + dx, top + 5, 5, 5, color)
                rect(canvas, x + 3, groundY - 2, 5, 2, color)
                rect(canvas, x + 7, groundY - 2, 1, 2, color)
                rect(canvas, x + 1 + dx, top + 6, 1, 4, color)
                if (pose == ActorPose.SIT_ARM) {
                    rect(canvas, x + 7, top + 6, 5, 1, color)
                } else if (pose == ActorPose.SIT_ROAST) {
                    rect(canvas, x + 7, top + 6, 5, 1, color)
                } else {
                    rect(canvas, x + 7 + dx, top + 6, 1, 4, color)
                }
            }
            ActorPose.CURTSY -> {
                val top = groundY - 17
                rect(canvas, x + 3, top, 4, 4, color)
                rect(canvas, x + 2, top, 6, 1, color)
                rect(canvas, x + 4, top + 4, 1, 1, color)
                rect(canvas, x + 2, top + 5, 5, 6, color)
                rect(canvas, x + 1, top + 6, 1, 3, color)
                rect(canvas, x + 7, top + 6, 1, 3, color)
                rect(canvas, x + 3, top + 11, 1, 6, color)
                rect(canvas, x + 5, top + 11, 2, 5, color)
            }
            ActorPose.OFFER -> {
                val top = groundY - 19
                boyStandingTop(canvas, x, top, color)
                rect(canvas, x + 7, top + 6, 5, 1, color)
                rect(canvas, x + 11, top + 5, 1, 1, color)
            }
            ActorPose.DANCE -> {
                val top = groundY - 19
                boyStandingTop(canvas, x, top, color)
                rect(canvas, x + 1, top + 5, 1, 3, color)
                rect(canvas, x + 2, top + 4, 2, 1, color)
                rect(canvas, x + 7, top + 5, 1, 3, color)
                rect(canvas, x + 6, top + 4, 2, 1, color)
            }
            ActorPose.CARRY, ActorPose.LOOK_UP, ActorPose.POINT, ActorPose.POINT_LEFT,
            ActorPose.LAUGH, ActorPose.LEAN -> {
                val top = groundY - 19 + if (pose == ActorPose.LAUGH) 1 else 0
                boyStandingTop(canvas, x, top, color)
                when (pose) {
                    ActorPose.POINT -> pixelLine(canvas, x + 7, top + 6, x + 11, top + 2, color)
                    ActorPose.LAUGH -> {
                        rect(canvas, x + 6, top + 5, 1, 3, color)
                        rect(canvas, x + 7, top + 4, 2, 1, color)
                    }
                    ActorPose.LOOK_UP -> rect(canvas, x + 3, top - 1, 4, 1, color)
                    else -> Unit
                }
            }
            ActorPose.WALK_A, ActorPose.WALK_B, ActorPose.RUN_A, ActorPose.RUN_B -> {
                val run = pose == ActorPose.RUN_A || pose == ActorPose.RUN_B
                val top = groundY - 19 + if (pose == ActorPose.WALK_B) 1 else 0
                val lean = if (run) 1 else 0
                rect(canvas, x + 3 + lean, top, 4, 4, color)
                rect(canvas, x + 2 + lean, top, 6, 1, color)
                rect(canvas, x + 4 + lean, top + 4, 1, 1, color)
                rect(canvas, x + 2 + lean, top + 5, 5, 6, color)
                rect(canvas, x + 1 + lean, top + 6, 1, 4, color)
                rect(canvas, x + 7 + lean, top + 6, 1, 4, color)
                if (pose == ActorPose.WALK_A || pose == ActorPose.RUN_A) {
                    rect(canvas, x + 2, top + 11, 2, 8, color)
                    rect(canvas, x + 5, top + 11, 2, 6, color)
                    rect(canvas, x + 5, top + 17, 2, 2, color)
                } else {
                    rect(canvas, x + 2, top + 11, 2, 6, color)
                    rect(canvas, x + 5, top + 11, 2, 8, color)
                    rect(canvas, x + 2, top + 17, 2, 2, color)
                }
            }
            ActorPose.STAND, ActorPose.YAWN -> {
                val top = groundY - 19
                boyStandingTop(canvas, x, top, color)
            }
        }
    }

    private fun boyStandingTop(canvas: Canvas, x: Int, top: Int, color: Int) {
        rect(canvas, x + 3, top, 4, 4, color)
        rect(canvas, x + 2, top, 6, 1, color)
        rect(canvas, x + 4, top + 4, 1, 1, color)
        rect(canvas, x + 2, top + 5, 5, 7, color)
        rect(canvas, x + 1, top + 6, 1, 5, color)
        rect(canvas, x + 7, top + 6, 1, 5, color)
        rect(canvas, x + 3, top + 12, 2, 7, color)
        rect(canvas, x + 5, top + 12, 2, 7, color)
    }

    private fun drawGirl(
        canvas: Canvas,
        x: Int,
        groundY: Int,
        pose: ActorPose,
        color: Int,
        details: Boolean
    ) {
        when (pose) {
            ActorPose.LIE, ActorPose.LIE_POINT -> {
                val top = groundY - 8
                rect(canvas, x - 2, top + 2, 2, 3, color)
                rect(canvas, x + 1, top, 4, 4, color)
                rect(canvas, x + 5, top + 2, 2, 2, color)
                rect(canvas, x + 7, top + 2, 5, 3, color)
                rect(canvas, x + 12, top + 3, 2, 2, color)
                rect(canvas, x + 13, top - 1, 3, 3, color)
                rect(canvas, x + 16, top + 2, 2, 4, color)
                rect(canvas, x + 18, top + 6, 1, 1, color)
                if (pose == ActorPose.LIE_POINT) {
                    pixelLine(canvas, x + 8, top + 2, x + 8, top - 4, color)
                } else {
                    rect(canvas, x + 9, top + 5, 3, 1, color)
                }
                if (details) rect(canvas, x + 3, top, 2, 1, RIBBON)
            }
            ActorPose.RECLINE -> {
                val top = groundY - 10
                rect(canvas, x + 2, top, 4, 4, color)
                rect(canvas, x - 1, top + 1, 3, 3, color)
                rect(canvas, x + 6, top + 2, 7, 3, color)
                rect(canvas, x + 13, top + 3, 4, 2, color)
                rect(canvas, x + 8, top + 5, 1, 2, color)
                if (details) rect(canvas, x - 1, top + 3, 2, 1, RIBBON)
            }
            ActorPose.CROUCH -> {
                val top = groundY - 12
                rect(canvas, x + 3, top, 4, 4, color)
                rect(canvas, x + 2, top, 5, 1, color)
                rect(canvas, x + 7, top + 1, 2, 3, color)
                rect(canvas, x + 4, top + 4, 1, 1, color)
                rect(canvas, x + 2, top + 5, 4, 4, color)
                rect(canvas, x + 1, top + 9, 6, 2, color)
                rect(canvas, x + 2, top + 11, 1, 2, color)
                rect(canvas, x + 5, top + 11, 1, 2, color)
                rect(canvas, x + 1, top + 6, 1, 3, color)
                rect(canvas, x + 6, top + 6, 1, 3, color)
                if (details) rect(canvas, x + 7, top + 1, 2, 1, RIBBON)
            }
            ActorPose.SIT, ActorPose.SIT_LEAN, ActorPose.SIT_ARM, ActorPose.SIT_ROAST -> {
                val top = groundY - 12
                val dx = if (pose == ActorPose.SIT_LEAN) 1 else 0
                rect(canvas, x + 3 + dx, top, 4, 4, color)
                rect(canvas, x + 2 + dx, top, 6, 1, color)
                rect(canvas, x + 7 + dx, top + 1, 2, 3, color)
                rect(canvas, x + 4 + dx, top + 4, 1, 1, color)
                rect(canvas, x + 2 + dx, top + 5, 4, 4, color)
                rect(canvas, x + 1 + dx, top + 9, 6, 2, color)
                rect(canvas, x + 2, groundY - 2, 5, 2, color)
                rect(canvas, x + 7, groundY - 2, 1, 2, color)
                rect(canvas, x + 1 + dx, top + 6, 1, 3, color)
                if (pose == ActorPose.SIT_ARM) {
                    rect(canvas, x + 6, top + 5, 2, 1, color)
                } else if (pose == ActorPose.SIT_ROAST) {
                    rect(canvas, x + 5, top + 6, 5, 1, color)
                } else {
                    rect(canvas, x + 5 + dx, top + 6, 1, 3, color)
                }
                if (details) {
                    rect(canvas, x + 7 + dx, top + 1, 2, 1, RIBBON)
                }
            }
            ActorPose.CURTSY -> {
                val top = groundY - 17
                rect(canvas, x + 3, top, 4, 4, color)
                rect(canvas, x + 2, top, 5, 1, color)
                rect(canvas, x + 7, top + 1, 2, 3, color)
                rect(canvas, x + 4, top + 4, 1, 1, color)
                rect(canvas, x + 2, top + 5, 4, 4, color)
                rect(canvas, x + 1, top + 9, 7, 2, color)
                rect(canvas, x, top + 11, 9, 2, color)
                rect(canvas, x + 1, top + 6, 1, 3, color)
                rect(canvas, x + 6, top + 6, 1, 3, color)
                rect(canvas, x + 3, top + 12, 1, 5, color)
                rect(canvas, x + 6, top + 12, 1, 5, color)
                if (details) rect(canvas, x + 7, top + 1, 2, 1, RIBBON)
            }
            ActorPose.OFFER, ActorPose.DANCE, ActorPose.CARRY, ActorPose.LOOK_UP,
            ActorPose.POINT, ActorPose.POINT_LEFT, ActorPose.LAUGH, ActorPose.YAWN,
            ActorPose.LEAN, ActorPose.EXTINGUISH -> {
                val top = groundY - 18 + if (pose == ActorPose.LAUGH) 1 else 0
                val lean = if (pose == ActorPose.LEAN) 1 else 0
                girlStandingTop(canvas, x + lean, top, color)
                when (pose) {
                    ActorPose.POINT -> pixelLine(canvas, x + 6, top + 6, x + 10, top + 2, color)
                    ActorPose.POINT_LEFT -> pixelLine(canvas, x + 3, top + 6, x - 1, top + 2, color)
                    ActorPose.OFFER -> {
                        rect(canvas, x - 2, top + 6, 3, 1, color)
                        rect(canvas, x - 3, top + 5, 1, 1, color)
                    }
                    ActorPose.LAUGH -> {
                        rect(canvas, x + 6, top + 5, 1, 3, color)
                        rect(canvas, x + 7, top + 4, 2, 1, color)
                    }
                    ActorPose.YAWN -> pixelLine(canvas, x + 7, top + 5, x + 7, top, color)
                    ActorPose.LOOK_UP -> rect(canvas, x + 3, top - 1, 4, 1, color)
                    ActorPose.DANCE -> {
                        rect(canvas, x + 1, top + 5, 1, 3, color)
                        rect(canvas, x + 2, top + 4, 2, 1, color)
                        rect(canvas, x + 7, top + 5, 1, 3, color)
                        rect(canvas, x + 6, top + 4, 2, 1, color)
                    }
                    else -> Unit
                }
                if (details) rect(canvas, x + 8 + lean, top + 2, 2, 1, RIBBON)
            }
            ActorPose.WALK_A, ActorPose.WALK_B, ActorPose.RUN_A, ActorPose.RUN_B -> {
                val top = groundY - 18 + if (pose == ActorPose.WALK_B) 1 else 0
                val lean = if (pose == ActorPose.RUN_A || pose == ActorPose.RUN_B) 1 else 0
                rect(canvas, x + 3 + lean, top, 4, 4, color)
                rect(canvas, x + 2 + lean, top, 6, 1, color)
                rect(canvas, x + 7 + lean, top + 1, 1, 2, color)
                rect(canvas, x + 8 + lean, top + 1, 2, 3, color)
                rect(canvas, x + 4 + lean, top + 4, 1, 1, color)
                rect(canvas, x + 2 + lean, top + 5, 4, 4, color)
                rect(canvas, x + 1 + lean, top + 9, 6, 2, color)
                rect(canvas, x + lean, top + 11, 8, 2, color)
                rect(canvas, x + 1 + lean, top + 6, 1, 3, color)
                rect(canvas, x + 6 + lean, top + 6, 1, 3, color)
                if (pose == ActorPose.WALK_A || pose == ActorPose.RUN_A) {
                    rect(canvas, x + 2, top + 13, 1, 5, color)
                    rect(canvas, x + 5, top + 13, 1, 4, color)
                } else {
                    rect(canvas, x + 2, top + 13, 1, 4, color)
                    rect(canvas, x + 5, top + 13, 1, 5, color)
                }
                if (details) rect(canvas, x + 8 + lean, top + 2, 2, 1, RIBBON)
            }
            ActorPose.STAND -> {
                val top = groundY - 18
                girlStandingTop(canvas, x, top, color)
                if (details) rect(canvas, x + 8, top + 2, 2, 1, RIBBON)
            }
        }
    }

    private fun girlStandingTop(canvas: Canvas, x: Int, top: Int, color: Int) {
        rect(canvas, x + 3, top, 4, 4, color)
        rect(canvas, x + 2, top, 5, 1, color)
        rect(canvas, x + 7, top + 1, 1, 2, color)
        rect(canvas, x + 8, top + 1, 2, 4, color)
        rect(canvas, x + 4, top + 4, 1, 1, color)
        rect(canvas, x + 2, top + 5, 4, 4, color)
        rect(canvas, x + 1, top + 9, 6, 2, color)
        rect(canvas, x, top + 11, 8, 2, color)
        rect(canvas, x + 1, top + 6, 1, 3, color)
        rect(canvas, x + 6, top + 6, 1, 3, color)
        rect(canvas, x + 2, top + 13, 1, 5, color)
        rect(canvas, x + 5, top + 13, 1, 5, color)
    }

    private fun pixelLine(canvas: Canvas, x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
        var x = x0
        var y = y0
        val dx = kotlin.math.abs(x1 - x0)
        val sx = if (x0 < x1) 1 else -1
        val dy = -kotlin.math.abs(y1 - y0)
        val sy = if (y0 < y1) 1 else -1
        var error = dx + dy
        while (true) {
            rect(canvas, x, y, 1, 1, color)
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
