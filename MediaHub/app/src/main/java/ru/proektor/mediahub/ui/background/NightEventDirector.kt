package ru.proektor.mediahub.ui.background

import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.BeachActivity
import kotlin.random.Random

internal enum class NightEvent(
    val layer: EggLayer,
    val seconds: Float,
    val activities: Set<BeachActivity>,
    val rare: Boolean = false
) {
    METEOR(
        EggLayer.SKY, 5f,
        setOf(BeachActivity.STARS, BeachActivity.SLEEP)
    ),
    METEOR_SHOWER(
        EggLayer.SKY, 8f,
        setOf(BeachActivity.STARS)
    ),
    SATELLITE(
        EggLayer.SKY, 8f,
        setOf(BeachActivity.STARS, BeachActivity.SLEEP)
    ),
    MUSK_CAR(
        EggLayer.SKY, 9f,
        setOf(BeachActivity.STARS)
    ),
    COMET(
        EggLayer.SKY, 10f,
        setOf(BeachActivity.STARS)
    ),
    UFO(
        EggLayer.SKY, 7f,
        setOf(BeachActivity.STARS, BeachActivity.CAMPFIRE, BeachActivity.DANCE)
    ),
    FIREFLY_HEART(
        EggLayer.BACK, 7f,
        setOf(BeachActivity.STARS, BeachActivity.DANCE)
    ),
    DREAM_BUBBLE(
        EggLayer.FRONT, 8f,
        setOf(BeachActivity.SLEEP)
    ),
    SPARKS_DRAGON(
        EggLayer.FRONT, 6f,
        setOf(BeachActivity.CAMPFIRE)
    ),
    SKY_LANTERN(
        EggLayer.FRONT, 8f,
        setOf(BeachActivity.CAMPFIRE, BeachActivity.DANCE)
    ),
    PALM_FIREFLIES(
        EggLayer.BACK, 8f,
        setOf(BeachActivity.STARS, BeachActivity.CAMPFIRE, BeachActivity.DANCE)
    ),
    PALM_STAR(
        EggLayer.BACK, 6f,
        setOf(BeachActivity.STARS)
    ),
    ECLIPSE(
        EggLayer.SKY, 10f,
        setOf(BeachActivity.STARS, BeachActivity.SLEEP),
        rare = true
    ),
    MOON_FISH(
        EggLayer.SEA, 5f,
        setOf(BeachActivity.STARS, BeachActivity.SLEEP)
    ),
    MOONBOW(
        EggLayer.SKY, 7f,
        setOf(BeachActivity.STARS),
        rare = true
    ),
    MILKY_WAY(
        EggLayer.SKY, 10f,
        setOf(BeachActivity.STARS),
        rare = true
    ),
    MOON_PATH_WAVE(
        EggLayer.SEA, 6f,
        setOf(BeachActivity.STARS, BeachActivity.SLEEP)
    ),
    TURTLES(
        EggLayer.BACK, 10f,
        setOf(BeachActivity.SLEEP, BeachActivity.STARS),
        rare = true
    ),
    PLANKTON(
        EggLayer.SEA, 6f,
        setOf(
            BeachActivity.STARS,
            BeachActivity.SLEEP,
            BeachActivity.CAMPFIRE,
            BeachActivity.DANCE
        )
    ),
    SPARK_CONSTELLATION(
        EggLayer.FRONT, 5f,
        setOf(BeachActivity.CAMPFIRE)
    )
}

internal data class NightEventFrame(val event: NightEvent, val seconds: Float)

internal class NightEventDirector {

    private val random = Random.Default
    private var preparedTheme: BackgroundTheme = BackgroundTheme.DARK
    private var active: NightEvent? = null
    private var activeStartMs = 0L
    private var nextAtMs = -1L
    private var previous: NightEvent? = null
    private val shownRare = mutableSetOf<NightEvent>()

    fun prepare(theme: BackgroundTheme) {
        if (preparedTheme == theme) return
        preparedTheme = theme
        active = null
        nextAtMs = -1L
        shownRare.clear()
    }

    fun frame(timeMs: Long, activity: BeachActivity): NightEventFrame? {
        if (nextAtMs < 0L) {
            nextAtMs = timeMs + firstDelay()
        }

        val event = active
        if (event != null) {
            val seconds = (timeMs - activeStartMs) / 1000f
            if (seconds >= event.seconds) {
                active = null
                nextAtMs = timeMs + gap()
                return null
            }
            return NightEventFrame(event, seconds.coerceAtLeast(0f))
        }

        if (timeMs < nextAtMs) return null

        val picked = pick(activity)
        active = picked
        activeStartMs = timeMs
        previous = picked
        if (picked.rare) shownRare.add(picked)
        return NightEventFrame(picked, 0f)
    }

    private fun pick(activity: BeachActivity): NightEvent {
        val eligible = NightEvent.values().filter { !it.rare || it !in shownRare }
        val preferred = eligible.filter { activity in it.activities }
        val pool = if (preferred.size >= 2) preferred else eligible
        while (true) {
            val candidate = pool[random.nextInt(pool.size)]
            if (candidate != previous || pool.size == 1) return candidate
        }
    }

    private fun firstDelay(): Long = 10_000L + random.nextLong(8_000L)

    private fun gap(): Long = 80_000L + random.nextLong(50_000L)
}
