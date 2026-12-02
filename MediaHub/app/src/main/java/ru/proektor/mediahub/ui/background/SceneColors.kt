package ru.proektor.mediahub.ui.background

import ru.proektor.mediahub.data.BackgroundTheme

internal data class SceneColors(
    val skyTop: Int,
    val skyMid: Int,
    val skyLow: Int,
    val cloud: Int,
    val cloudShade: Int,
    val seaTop: Int,
    val seaMid: Int,
    val seaLow: Int,
    val seaLight: Int,
    val seaShadow: Int,
    val wave: Int,
    val sand: Int,
    val sandDark: Int,
    val sandShadow: Int,
    val silhouette: Int,
    val trunk: Int,
    val glow: Int,
    val glowSoft: Int,
    val fireHot: Int,
    val fireWarm: Int,
    val fireCool: Int,
    val star: Int,
    val starDim: Int
) {

    companion object {

        fun of(theme: BackgroundTheme): SceneColors = when (theme) {
            BackgroundTheme.DANDY_DAWN -> DAWN
            BackgroundTheme.DANDY_DAY -> DAY
            BackgroundTheme.DANDY_SUNSET -> SUNSET
            BackgroundTheme.DANDY_NIGHT -> NIGHT
            else -> DAY
        }

        private val DAWN = SceneColors(
            skyTop = 0xFF281060.toInt(),
            skyMid = 0xFF6844FC.toInt(),
            skyLow = 0xFFF87858.toInt(),
            cloud = 0xFFF8B8F8.toInt(),
            cloudShade = 0xFFF85898.toInt(),
            seaTop = 0xFFF87858.toInt(),
            seaMid = 0xFFA81000.toInt(),
            seaLow = 0xFF4428BC.toInt(),
            seaLight = 0xFFFCE0A8.toInt(),
            seaShadow = 0xFFA81000.toInt(),
            wave = 0xFFFCE0A8.toInt(),
            sand = 0xFFE45C10.toInt(),
            sandDark = 0xFFA81000.toInt(),
            sandShadow = 0xFF881400.toInt(),
            silhouette = 0xFF000000.toInt(),
            trunk = 0xFF881400.toInt(),
            glow = 0xFFFCE0A8.toInt(),
            glowSoft = 0xFFF87858.toInt(),
            fireHot = 0xFFF8D878.toInt(),
            fireWarm = 0xFFF83800.toInt(),
            fireCool = 0xFFA81000.toInt(),
            star = 0xFFF8F8F8.toInt(),
            starDim = 0xFFF8B8F8.toInt()
        )

        private val DAY = SceneColors(
            skyTop = 0xFF0058F8.toInt(),
            skyMid = 0xFF0058F8.toInt(),
            skyLow = 0xFF3CBCFC.toInt(),
            cloud = 0xFFF8F8F8.toInt(),
            cloudShade = 0xFFA4E4FC.toInt(),
            seaTop = 0xFF3CBCFC.toInt(),
            seaMid = 0xFF0078F8.toInt(),
            seaLow = 0xFF0000BC.toInt(),
            seaLight = 0xFFA4E4FC.toInt(),
            seaShadow = 0xFF0000BC.toInt(),
            wave = 0xFFF8F8F8.toInt(),
            sand = 0xFFFCA044.toInt(),
            sandDark = 0xFFE45C10.toInt(),
            sandShadow = 0xFF881400.toInt(),
            silhouette = 0xFF000000.toInt(),
            trunk = 0xFF881400.toInt(),
            glow = 0xFFFCE0A8.toInt(),
            glowSoft = 0xFFF8B800.toInt(),
            fireHot = 0xFFF8D878.toInt(),
            fireWarm = 0xFFF83800.toInt(),
            fireCool = 0xFFA81000.toInt(),
            star = 0xFFF8F8F8.toInt(),
            starDim = 0xFFA4E4FC.toInt()
        )

        private val SUNSET = SceneColors(
            skyTop = 0xFFA81000.toInt(),
            skyMid = 0xFFE45C10.toInt(),
            skyLow = 0xFFF87858.toInt(),
            cloud = 0xFFF8F8F8.toInt(),
            cloudShade = 0xFFF8B8F8.toInt(),
            seaTop = 0xFFF8B8F8.toInt(),
            seaMid = 0xFFF85898.toInt(),
            seaLow = 0xFFA81000.toInt(),
            seaLight = 0xFFFCE0A8.toInt(),
            seaShadow = 0xFF881400.toInt(),
            wave = 0xFFFCE0A8.toInt(),
            sand = 0xFFE45C10.toInt(),
            sandDark = 0xFF881400.toInt(),
            sandShadow = 0xFF000000.toInt(),
            silhouette = 0xFF000000.toInt(),
            trunk = 0xFF881400.toInt(),
            glow = 0xFFFCE0A8.toInt(),
            glowSoft = 0xFFF8B800.toInt(),
            fireHot = 0xFFF8D878.toInt(),
            fireWarm = 0xFFF83800.toInt(),
            fireCool = 0xFFA81000.toInt(),
            star = 0xFFF8F8F8.toInt(),
            starDim = 0xFFF8B8F8.toInt()
        )

        private val NIGHT = SceneColors(
            skyTop = 0xFF281060.toInt(),
            skyMid = 0xFF4428BC.toInt(),
            skyLow = 0xFF6844FC.toInt(),
            cloud = 0xFF6844FC.toInt(),
            cloudShade = 0xFF4428BC.toInt(),
            seaTop = 0xFF6844FC.toInt(),
            seaMid = 0xFF4428BC.toInt(),
            seaLow = 0xFF0000BC.toInt(),
            seaLight = 0xFF9878F8.toInt(),
            seaShadow = 0xFF0000BC.toInt(),
            wave = 0xFF9878F8.toInt(),
            sand = 0xFF281060.toInt(),
            sandDark = 0xFF101038.toInt(),
            sandShadow = 0xFF000000.toInt(),
            silhouette = 0xFF000000.toInt(),
            trunk = 0xFF000000.toInt(),
            glow = 0xFFF8B800.toInt(),
            glowSoft = 0xFFF83800.toInt(),
            fireHot = 0xFFF8D878.toInt(),
            fireWarm = 0xFFF83800.toInt(),
            fireCool = 0xFFA81000.toInt(),
            star = 0xFFF8F8F8.toInt(),
            starDim = 0xFF9878F8.toInt()
        )
    }
}
