package ru.proektor.mediahub.online

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class OnlineSelectors(
    val result: String,
    val title: String,
    val link: String,
    val year: String? = null,
    val poster: String? = null
)

data class OnlineConfig(
    val baseUrl: String,
    val searchPath: String,
    val queryParam: String,
    val selectors: OnlineSelectors,
    val iframeSelector: String,
    val allowedHosts: Set<String> = emptySet()
) {
    val isConfigured: Boolean
        get() = baseUrl.toHttpUrlOrNull() != null &&
            selectors.result.isNotBlank() &&
            selectors.title.isNotBlank() &&
            selectors.link.isNotBlank()

    fun searchUrl(query: String): HttpUrl? {
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        val builder = base.newBuilder()
        val path = searchPath.trim('/')
        if (path.isNotEmpty()) builder.addPathSegments(path)
        return builder.addQueryParameter(queryParam, query).build()
    }

    companion object {
        val Default = OnlineConfig(
            baseUrl = "https://mg.lordfilm.md/",
            searchPath = "/search",
            queryParam = "q",
            selectors = OnlineSelectors(
                result = ".video-item",
                title = ".video-item__title",
                link = "a",
                year = ".video-item__year"
            ),
            iframeSelector = "iframe",
            allowedHosts = emptySet()
        )
    }
}
