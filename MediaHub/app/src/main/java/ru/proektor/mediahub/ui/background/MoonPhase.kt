package ru.proektor.mediahub.ui.background

import kotlin.math.sin

internal object MoonPhase {

    const val STEPS = 64

    private const val J2000_MS = 946_728_000_000.0
    private const val DAY_MS = 86_400_000.0
    private const val CENTURY_DAYS = 36_525.0
    private const val DEG = 3.141592653589793 / 180.0

    fun fraction(timeMs: Long): Float {
        val t = (timeMs - J2000_MS) / DAY_MS / CENTURY_DAYS
        val sun = sunLongitude(t)
        val moon = moonLongitude(t)
        var elongation = (moon - sun) % 360.0
        if (elongation < 0.0) elongation += 360.0
        return (elongation / 360.0).toFloat()
    }

    fun step(fraction: Float): Int = (fraction * STEPS).toInt()

    private fun sunLongitude(t: Double): Double {
        val m = (357.52911 + 35999.05029 * t) * DEG
        val center = 1.914602 * sin(m) + 0.019993 * sin(2.0 * m) + 0.000289 * sin(3.0 * m)
        val mean = 280.46646 + 36000.76983 * t + 0.0003032 * t * t
        return mean + center
    }

    private fun moonLongitude(t: Double): Double {
        val elongation = (297.8501921 + 445267.1114034 * t) * DEG
        val sunAnomaly = (357.5291092 + 35999.05029 * t) * DEG
        val moonAnomaly = (134.9633964 + 477198.8675055 * t) * DEG
        val latitude = (93.2720950 + 483202.0175233 * t) * DEG
        val mean = 218.3164477 + 481267.88123421 * t
        val correction = 6.288774 * sin(moonAnomaly) +
            1.274027 * sin(2.0 * elongation - moonAnomaly) +
            0.658314 * sin(2.0 * elongation) +
            0.213618 * sin(2.0 * moonAnomaly) -
            0.185116 * sin(sunAnomaly) -
            0.114332 * sin(2.0 * latitude)
        return mean + correction
    }
}
