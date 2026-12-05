package ru.proektor.mediahub.ui.background

import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.BeachActivity
import kotlin.random.Random

internal enum class EggLayer {
    SKY,
    SEA,
    BACK,
    FRONT
}

internal enum class EasterEgg(
    val layer: EggLayer,
    val seconds: Float,
    val sunsetOnly: Boolean = false
) {
    DOG_PEE(EggLayer.BACK, 11f),
    GULL_THEFT(EggLayer.FRONT, 9f),
    SHARK_FIN(EggLayer.SEA, 13f),
    DOLPHIN_FLOP(EggLayer.SEA, 12f),
    WHALE_SPOUT(EggLayer.SEA, 11f),
    FISH_JUMP(EggLayer.SEA, 8f),
    PELICAN_CHOKE(EggLayer.SEA, 11f),
    OCTOPUS_WAVE(EggLayer.SEA, 10f),
    COCONUT_BONK(EggLayer.FRONT, 9f),
    DRONE_DELIVERY(EggLayer.SKY, 9f),
    CRAB_LUGGAGE(EggLayer.BACK, 12f),
    ANT_PICNIC(EggLayer.BACK, 11f),
    TURTLE_SIGN(EggLayer.BACK, 13f),
    PENGUIN_SURF(EggLayer.BACK, 10f),
    MESSAGE_BOTTLE(EggLayer.BACK, 12f),
    ROOMBA_CRAB(EggLayer.BACK, 11f),
    FLAMINGO_SANDAL(EggLayer.BACK, 10f),
    STARFISH_TAN(EggLayer.BACK, 11f),
    PINEAPPLE_DROP(EggLayer.BACK, 10f),
    CRAB_CASTLE(EggLayer.BACK, 13f),
    GUST(EggLayer.BACK, 4f),
    LEAF_FALL(EggLayer.BACK, 6f),
    BIRDS_ROOST(EggLayer.BACK, 8f),
    GREEN_FLASH(EggLayer.SKY, 3f, sunsetOnly = true),
    CLOUD_RAYS(EggLayer.SKY, 8f, sunsetOnly = true),
    SUN_GLINT(EggLayer.SEA, 3f),
    SUN_PATH(EggLayer.SEA, 5f, sunsetOnly = true),
    BOAT_LANTERN(EggLayer.BACK, 8f),
    POLLEN(EggLayer.FRONT, 8f),
    LIGHTHOUSE(EggLayer.SKY, 6f)
}

internal data class EasterEggFrame(val egg: EasterEgg, val seconds: Float)

internal class EasterEggDirector {

    private val random = Random.Default
    private var preparedTheme: BackgroundTheme = BackgroundTheme.DARK
    private var active: EasterEgg? = null
    private var activeStartMs = 0L
    private var nextAtMs = -1L
    private var previous: EasterEgg? = null

    fun prepare(theme: BackgroundTheme) {
        if (preparedTheme == theme) return
        preparedTheme = theme
        active = null
        nextAtMs = -1L
    }

    fun frame(timeMs: Long, activity: BeachActivity): EasterEggFrame? {
        if (nextAtMs < 0L) {
            nextAtMs = timeMs + firstDelay()
        }

        val egg = active
        if (egg != null) {
            val seconds = (timeMs - activeStartMs) / 1000f
            if (seconds >= egg.seconds) {
                active = null
                nextAtMs = timeMs + gap()
                return null
            }
            return EasterEggFrame(egg, seconds.coerceAtLeast(0f))
        }

        if (timeMs < nextAtMs) return null

        val picked = pick(activity)
        active = picked
        activeStartMs = timeMs
        previous = picked
        return EasterEggFrame(picked, 0f)
    }

    private fun pick(activity: BeachActivity): EasterEgg {
        val related = PREFERRED[activity].orEmpty()
        val source = if (related.isNotEmpty() && random.nextFloat() < 0.6f) {
            related
        } else {
            EasterEgg.values().toList()
        }
        val pool = source.filter { !it.sunsetOnly || preparedTheme == BackgroundTheme.DANDY_SUNSET }
        val candidates = pool.ifEmpty {
            EasterEgg.values().filter {
                !it.sunsetOnly || preparedTheme == BackgroundTheme.DANDY_SUNSET
            }
        }
        while (true) {
            val candidate = candidates[random.nextInt(candidates.size)]
            if (candidate != previous || candidates.size == 1) return candidate
        }
    }

    private fun firstDelay(): Long = 30_000L + random.nextLong(20_000L)

    private fun gap(): Long = 155_000L + random.nextLong(30_000L)

    private companion object {
        val PREFERRED: Map<BeachActivity, List<EasterEgg>> = mapOf(
            BeachActivity.KITE to listOf(
                EasterEgg.COCONUT_BONK,
                EasterEgg.DRONE_DELIVERY,
                EasterEgg.GUST
            ),
            BeachActivity.RUN to listOf(
                EasterEgg.DOG_PEE,
                EasterEgg.CRAB_LUGGAGE,
                EasterEgg.GUST
            ),
            BeachActivity.SANDCASTLE to listOf(
                EasterEgg.ROOMBA_CRAB,
                EasterEgg.CRAB_CASTLE,
                EasterEgg.CRAB_LUGGAGE,
                EasterEgg.GUST
            ),
            BeachActivity.SWIM to listOf(
                EasterEgg.SHARK_FIN,
                EasterEgg.DOLPHIN_FLOP,
                EasterEgg.WHALE_SPOUT,
                EasterEgg.OCTOPUS_WAVE
            ),
            BeachActivity.FRISBEE to listOf(
                EasterEgg.DOG_PEE,
                EasterEgg.GULL_THEFT
            ),
            BeachActivity.PICNIC to listOf(
                EasterEgg.GULL_THEFT,
                EasterEgg.ANT_PICNIC,
                EasterEgg.FLAMINGO_SANDAL,
                EasterEgg.PINEAPPLE_DROP,
                EasterEgg.POLLEN,
                EasterEgg.BIRDS_ROOST
            ),
            BeachActivity.FISHING to listOf(
                EasterEgg.FISH_JUMP,
                EasterEgg.PELICAN_CHOKE,
                EasterEgg.SUN_GLINT,
                EasterEgg.SUN_PATH
            ),
            BeachActivity.BOAT to listOf(
                EasterEgg.MESSAGE_BOTTLE,
                EasterEgg.TURTLE_SIGN,
                EasterEgg.PENGUIN_SURF,
                EasterEgg.BOAT_LANTERN,
                EasterEgg.SUN_PATH
            ),
            BeachActivity.LOG to listOf(
                EasterEgg.MESSAGE_BOTTLE,
                EasterEgg.TURTLE_SIGN,
                EasterEgg.SUN_PATH,
                EasterEgg.GREEN_FLASH
            ),
            BeachActivity.SUNRISE to listOf(
                EasterEgg.TURTLE_SIGN,
                EasterEgg.MESSAGE_BOTTLE
            )
        )
    }
}
