package ru.proektor.mediahub.data

enum class BackgroundTheme(val id: String) {
    DARK("dark"),
    DANDY_DAY("dandy_day"),
    DANDY_SUNSET("dandy_sunset"),
    DANDY_NIGHT("dandy_night"),
    DANDY_AUTO("dandy_auto");

    companion object {
        fun fromId(id: String): BackgroundTheme =
            values().firstOrNull { it.id == id } ?: DARK
    }
}
