package ru.proektor.mediahub.ui.background

import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.BeachActivity
import kotlin.random.Random

internal data class ConstellationStar(val x: Int, val y: Int, val size: Int)

internal enum class Constellation(
    val stars: List<ConstellationStar>,
    val links: List<Pair<Int, Int>>
) {
    BIG_DIPPER(
        stars = listOf(
            ConstellationStar(0, 8, 1),
            ConstellationStar(8, 5, 1),
            ConstellationStar(16, 3, 1),
            ConstellationStar(22, 5, 2),
            ConstellationStar(35, 5, 1),
            ConstellationStar(35, 16, 1),
            ConstellationStar(22, 15, 2)
        ),
        links = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6, 6 to 3)
    ),
    CASSIOPEIA(
        stars = listOf(
            ConstellationStar(0, 12, 1),
            ConstellationStar(8, 1, 2),
            ConstellationStar(16, 9, 1),
            ConstellationStar(24, 0, 2),
            ConstellationStar(31, 11, 1)
        ),
        links = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4)
    ),
    ORION(
        stars = listOf(
            ConstellationStar(8, 5, 2),
            ConstellationStar(28, 6, 1),
            ConstellationStar(12, 15, 1),
            ConstellationStar(18, 15, 2),
            ConstellationStar(24, 15, 1),
            ConstellationStar(6, 27, 1),
            ConstellationStar(31, 27, 2),
            ConstellationStar(17, 0, 1)
        ),
        links = listOf(7 to 0, 7 to 1, 0 to 2, 1 to 4, 2 to 3, 3 to 4, 2 to 5, 4 to 6)
    ),
    CYGNUS(
        stars = listOf(
            ConstellationStar(14, 0, 2),
            ConstellationStar(14, 14, 1),
            ConstellationStar(0, 27, 1),
            ConstellationStar(0, 7, 1),
            ConstellationStar(27, 6, 1)
        ),
        links = listOf(0 to 1, 1 to 2, 3 to 1, 1 to 4)
    ),
    LYRA(
        stars = listOf(
            ConstellationStar(10, 0, 2),
            ConstellationStar(0, 10, 1),
            ConstellationStar(19, 8, 1),
            ConstellationStar(12, 19, 1)
        ),
        links = listOf(0 to 1, 0 to 2, 1 to 3, 2 to 3)
    ),
    LEO(
        stars = listOf(
            ConstellationStar(1, 19, 1),
            ConstellationStar(0, 11, 1),
            ConstellationStar(5, 4, 1),
            ConstellationStar(12, 0, 2),
            ConstellationStar(18, 5, 1),
            ConstellationStar(19, 11, 1),
            ConstellationStar(27, 8, 1),
            ConstellationStar(29, 16, 1)
        ),
        links = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6, 6 to 7, 7 to 5)
    ),
    SCORPIUS(
        stars = listOf(
            ConstellationStar(29, 0, 2),
            ConstellationStar(27, 7, 1),
            ConstellationStar(21, 11, 1),
            ConstellationStar(14, 14, 1),
            ConstellationStar(7, 16, 1),
            ConstellationStar(2, 19, 1),
            ConstellationStar(0, 21, 1)
        ),
        links = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6)
    ),
    TAURUS(
        stars = listOf(
            ConstellationStar(0, 0, 1),
            ConstellationStar(6, 9, 1),
            ConstellationStar(13, 13, 2),
            ConstellationStar(20, 9, 1),
            ConstellationStar(27, 0, 1)
        ),
        links = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4)
    )
}

internal data class ConstellationFrame(
    val constellation: Constellation,
    val x: Int,
    val y: Int,
    val alpha: Float
)

internal class ConstellationDirector {

    private companion object {
        const val SHOW_MS = 60_000L
        const val SHOW_S = 60f
        const val GAP_MS = 240_000L
        const val FADE_S = 4f
        const val FIRST_DELAY_MS = 40_000L
        val SLOTS = intArrayOf(
            22, 30,
            140, 26,
            246, 26,
            28, 58,
            132, 56,
            214, 54,
            330, 32
        )
    }

    private val random = Random.Default
    private var preparedTheme: BackgroundTheme = BackgroundTheme.DARK
    private var active: Constellation? = null
    private var activeX = 0
    private var activeY = 0
    private var activeStartMs = 0L
    private var nextAtMs = -1L
    private var previous: Constellation? = null
    private var slot = -1

    fun prepare(theme: BackgroundTheme) {
        if (preparedTheme == theme) return
        preparedTheme = theme
        reset()
    }

    fun frame(timeMs: Long, activity: BeachActivity): ConstellationFrame? {
        if (activity != BeachActivity.STARS) {
            reset()
            return null
        }
        if (nextAtMs < 0L) {
            nextAtMs = timeMs + FIRST_DELAY_MS + random.nextLong(20_000L)
        }

        val constellation = active
        if (constellation != null) {
            val elapsed = timeMs - activeStartMs
            if (elapsed >= SHOW_MS) {
                active = null
                nextAtMs = timeMs + GAP_MS
                return null
            }
            return ConstellationFrame(constellation, activeX, activeY, alpha(elapsed / 1000f))
        }

        if (timeMs < nextAtMs) return null

        val picked = pick()
        val index = pickSlot()
        active = picked
        activeX = SLOTS[index * 2]
        activeY = SLOTS[index * 2 + 1]
        activeStartMs = timeMs
        return ConstellationFrame(picked, activeX, activeY, 0f)
    }

    private fun alpha(seconds: Float): Float = when {
        seconds < FADE_S -> seconds / FADE_S
        seconds > SHOW_S - FADE_S -> (SHOW_S - seconds) / FADE_S
        else -> 1f
    }.coerceIn(0f, 1f)

    private fun pick(): Constellation {
        val pool = Constellation.values().filter { it != previous }
        val candidate = pool[random.nextInt(pool.size)]
        previous = candidate
        return candidate
    }

    private fun pickSlot(): Int {
        val count = SLOTS.size / 2
        var next = random.nextInt(count)
        if (next == slot) next = (next + 1) % count
        slot = next
        return next
    }

    private fun reset() {
        active = null
        nextAtMs = -1L
        slot = -1
    }
}
