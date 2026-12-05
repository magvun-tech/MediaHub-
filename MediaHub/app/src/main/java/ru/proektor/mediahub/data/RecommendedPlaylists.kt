package ru.proektor.mediahub.data

object RecommendedPlaylists {

    val items = listOf(
        Playlist(
            "recommended:ru",
            "Русские",
            "https://iptv-org.github.io/iptv/countries/ru.m3u"
        ),
        Playlist(
            "recommended:ru-live",
            "Проверенные",
            "https://chelslava.github.io/iptv-ru-monitor/ru/russia.m3u"
        )
    )

    val retiredIds = setOf(
        "recommended:movies",
        "recommended:outdoor",
        "recommended:relax"
    )
}
