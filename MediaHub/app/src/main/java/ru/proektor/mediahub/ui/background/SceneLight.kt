package ru.proektor.mediahub.ui.background

import ru.proektor.mediahub.data.BackgroundTheme

data class SceneLight(
    val from: BackgroundTheme,
    val to: BackgroundTheme,
    val amount: Float
) {
    fun nightWeight(): Float = when {
        from == BackgroundTheme.DANDY_NIGHT && to == BackgroundTheme.DANDY_NIGHT -> 1f
        from == BackgroundTheme.DANDY_NIGHT -> 1f - amount
        to == BackgroundTheme.DANDY_NIGHT -> amount
        else -> 0f
    }
}
