package ru.proektor.mediahub.ui.background.quidditch

import kotlin.random.Random

internal enum class QuidditchPlot(val seconds: Float) {
    CROWD(18f),
    DEMENTORS(25f)
}

internal data class QuidditchPlotFrame(val plot: QuidditchPlot, val progress: Float)

internal class QuidditchPlotDirector {

    private val random = Random.Default
    private var active: QuidditchPlot? = null
    private var activeStartMs = 0L
    private var nextAtMs = -1L
    private var previous: QuidditchPlot? = null

    fun reset() {
        active = null
        activeStartMs = 0L
        nextAtMs = -1L
        previous = null
    }

    fun frame(timeMs: Long): QuidditchPlotFrame? {
        if (nextAtMs < 0L) {
            nextAtMs = timeMs + FIRST_MIN_MS + random.nextLong(FIRST_SPAN_MS)
        }

        val plot = active
        if (plot != null) {
            val seconds = (timeMs - activeStartMs) / 1000f
            if (seconds >= plot.seconds) {
                active = null
                nextAtMs = timeMs + GAP_MIN_MS + random.nextLong(GAP_SPAN_MS)
                return null
            }
            return QuidditchPlotFrame(plot, (seconds / plot.seconds).coerceIn(0f, 1f))
        }

        if (timeMs < nextAtMs) return null

        val picked = if (previous == null) QuidditchPlot.CROWD
        else QuidditchPlot.values().first { it != previous }
        active = picked
        activeStartMs = timeMs
        previous = picked
        return QuidditchPlotFrame(picked, 0f)
    }

    private companion object {
        const val FIRST_MIN_MS = 40_000L
        const val FIRST_SPAN_MS = 20_000L
        const val GAP_MIN_MS = 70_000L
        const val GAP_SPAN_MS = 50_000L
    }
}

internal enum class QuidditchEgg(val seconds: Float, val weight: Int = 1) {
    OWL(10f, 3),
    BROOM(8f, 2),
    SNITCH_FLYBY(6f, 2),
    WAVE(9f, 2),
    ZZZ(8f, 2),
    FIREWORK(7f),
    FEATHER(9f),
    PATRONUS(8f),
    BLUDGER_STANDS(6f),
    HAGRID(8f),
    DOBBY(7f),
    PEEVES_CONFETTI(9f),
    SIGN(8f),
    MINI_DEMENTOR(6f),
    MANDRAGORA(8f),
    OWL_DROP(9f),
    HIPPOGRIFF(9f),
    DRAGON(8f),
    ELF_TRAY(9f),
    SORTING_HAT(8f),
    FROG_RAIN(9f),
    SWEEP_BROOM(9f),
    MARAUDER_MAP(9f),
    SNITCH_SHOULDER(8f),
    OWL_CRASH(6f),
    MRS_NORRIS(10f),
    PEEVES_PAINT(7f),
    QUIDDITCH_CUP(9f),
    LEPRECHAUN(8f),
    VEELA_MIST(8f),
    CHOCOLATE_FROG(8f),
    THESTRAL(8f)
}

internal data class QuidditchEggFrame(val egg: QuidditchEgg, val progress: Float)

internal class QuidditchEggDirector {

    private val random = Random.Default
    private var active: QuidditchEgg? = null
    private var activeStartMs = 0L
    private var nextAtMs = -1L
    private var previous: QuidditchEgg? = null

    fun reset() {
        active = null
        activeStartMs = 0L
        nextAtMs = -1L
        previous = null
    }

    fun frame(timeMs: Long): QuidditchEggFrame? {
        if (nextAtMs < 0L) {
            nextAtMs = timeMs + FIRST_MIN_MS + random.nextLong(FIRST_SPAN_MS)
        }

        val egg = active
        if (egg != null) {
            val seconds = (timeMs - activeStartMs) / 1000f
            if (seconds >= egg.seconds) {
                active = null
                nextAtMs = timeMs + GAP_MIN_MS + random.nextLong(GAP_SPAN_MS)
                return null
            }
            return QuidditchEggFrame(egg, (seconds / egg.seconds).coerceIn(0f, 1f))
        }

        if (timeMs < nextAtMs) return null

        val picked = pickWeighted()
        active = picked
        activeStartMs = timeMs
        previous = picked
        return QuidditchEggFrame(picked, 0f)
    }

    private fun pickWeighted(): QuidditchEgg {
        val pool = QuidditchEgg.values().filter { it != previous }
        val total = pool.sumOf { it.weight }
        var roll = random.nextInt(total)
        for (egg in pool) {
            roll -= egg.weight
            if (roll < 0) return egg
        }
        return pool.last()
    }

    private companion object {
        const val FIRST_MIN_MS = 18_000L
        const val FIRST_SPAN_MS = 12_000L
        const val GAP_MIN_MS = 60_000L
        const val GAP_SPAN_MS = 50_000L
    }
}
