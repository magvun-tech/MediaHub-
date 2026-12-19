package ru.proektor.mediahub.online

import okhttp3.HttpUrl

data class OnlineItem(
    val id: String,
    val title: String,
    val year: String?,
    val pageUrl: HttpUrl,
    val posterUrl: HttpUrl? = null
)

data class OnlineStream(
    val manifestUrl: HttpUrl,
    val headers: Map<String, String>,
    val referer: HttpUrl
)

class OnlineException(message: String) : Exception(message)
