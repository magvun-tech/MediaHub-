package ru.proektor.mediahub.ui

import android.content.res.Resources
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.BeachActivity
import ru.proektor.mediahub.ui.background.SceneLight
import java.util.Calendar

object AppTheme {

    private const val ACTION_ROTATION_MS = 10 * 60 * 1000L
    private const val TRANSITION_MIN = 20

    data class Moment(val scene: BackgroundTheme, val activity: BeachActivity)

    private data class Slot(val scene: BackgroundTheme, val activities: List<BeachActivity>)

    private data class Transition(
        val startMinute: Int,
        val from: BackgroundTheme,
        val to: BackgroundTheme
    )

    private val TRANSITIONS = listOf(
        Transition(4 * 60, BackgroundTheme.DANDY_NIGHT, BackgroundTheme.DANDY_DAWN),
        Transition(6 * 60, BackgroundTheme.DANDY_DAWN, BackgroundTheme.DANDY_DAY),
        Transition(18 * 60, BackgroundTheme.DANDY_DAY, BackgroundTheme.DANDY_SUNSET),
        Transition(21 * 60, BackgroundTheme.DANDY_SUNSET, BackgroundTheme.DANDY_NIGHT)
    )

    fun lightForNow(): SceneLight = lightFor(System.currentTimeMillis())

    fun lightFor(timeMs: Long): SceneLight {
        val calendar = Calendar.getInstance().apply { timeInMillis = timeMs }
        val minute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        TRANSITIONS.forEach { transition ->
            val delta = minute - transition.startMinute
            if (delta in -TRANSITION_MIN..TRANSITION_MIN) {
                val amount = (delta + TRANSITION_MIN).toFloat() / (TRANSITION_MIN * 2)
                return SceneLight(transition.from, transition.to, amount)
            }
        }
        val scene = momentFor(timeMs).scene
        return SceneLight(scene, scene, 0f)
    }

    fun momentForNow(): Moment = momentFor(System.currentTimeMillis())

    fun momentFor(timeMs: Long): Moment {
        val hour = Calendar.getInstance()
            .apply { timeInMillis = timeMs }
            .get(Calendar.HOUR_OF_DAY)
        val slot = slotForHour(hour)
        val pool = slot.activities
        val index = if (pool.size == 1) {
            0
        } else {
            ((timeMs / ACTION_ROTATION_MS) % pool.size).toInt()
        }
        return Moment(slot.scene, pool[index])
    }

    private fun slotForHour(hour: Int): Slot {
        val h = ((hour % 24) + 24) % 24
        return when (h) {
            0 -> Slot(BackgroundTheme.DANDY_NIGHT, listOf(BeachActivity.STARS))
            in 1..3 -> Slot(BackgroundTheme.DANDY_NIGHT, listOf(BeachActivity.SLEEP))
            in 4..5 -> Slot(BackgroundTheme.DANDY_DAWN, listOf(BeachActivity.SUNRISE))
            in 6..7 -> Slot(BackgroundTheme.DANDY_DAY, listOf(BeachActivity.KITE))
            in 8..9 -> Slot(BackgroundTheme.DANDY_DAY, listOf(BeachActivity.RUN))
            in 10..11 -> Slot(BackgroundTheme.DANDY_DAY, listOf(BeachActivity.SANDCASTLE))
            in 12..13 -> Slot(BackgroundTheme.DANDY_DAY, listOf(BeachActivity.SWIM))
            in 14..15 -> Slot(BackgroundTheme.DANDY_DAY, listOf(BeachActivity.FRISBEE))
            in 16..17 -> Slot(
                BackgroundTheme.DANDY_DAY,
                listOf(BeachActivity.PICNIC, BeachActivity.FRISBEE, BeachActivity.SANDCASTLE)
            )
            in 18..20 -> Slot(
                BackgroundTheme.DANDY_SUNSET,
                listOf(BeachActivity.LOG, BeachActivity.FISHING, BeachActivity.BOAT)
            )
            else -> Slot(
                BackgroundTheme.DANDY_NIGHT,
                listOf(BeachActivity.CAMPFIRE, BeachActivity.STARS, BeachActivity.DANCE)
            )
        }
    }

    fun accentOverlay(scene: BackgroundTheme): Int = when (scene) {
        BackgroundTheme.DANDY_DAWN, BackgroundTheme.DANDY_SUNSET ->
            R.style.ThemeOverlay_MediaHub_Sunset
        BackgroundTheme.DANDY_DAY -> R.style.ThemeOverlay_MediaHub_Day
        BackgroundTheme.DANDY_NIGHT -> R.style.ThemeOverlay_MediaHub_Night
        else -> 0
    }

    fun applyAccent(theme: Resources.Theme, resolved: BackgroundTheme) {
        val overlay = accentOverlay(resolved)
        if (overlay != 0) {
            theme.applyStyle(overlay, true)
        }
    }
}
