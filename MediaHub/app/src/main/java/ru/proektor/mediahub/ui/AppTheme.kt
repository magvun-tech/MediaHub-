package ru.proektor.mediahub.ui

import android.content.res.Resources
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.BackgroundTheme
import java.util.Calendar

object AppTheme {

    fun resolve(theme: BackgroundTheme): BackgroundTheme =
        resolve(theme, Calendar.getInstance().get(Calendar.HOUR_OF_DAY))

    fun resolve(theme: BackgroundTheme, hour: Int): BackgroundTheme {
        if (theme != BackgroundTheme.DANDY_AUTO) return theme
        return when (hour) {
            in 7..16 -> BackgroundTheme.DANDY_DAY
            in 17..20 -> BackgroundTheme.DANDY_SUNSET
            else -> BackgroundTheme.DANDY_NIGHT
        }
    }

    fun accentOverlay(theme: BackgroundTheme): Int = when (resolve(theme)) {
        BackgroundTheme.DANDY_DAY -> R.style.ThemeOverlay_MediaHub_Day
        BackgroundTheme.DANDY_SUNSET -> R.style.ThemeOverlay_MediaHub_Sunset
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
