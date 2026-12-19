package ru.proektor.mediahub.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

class OnlineRepository(
    private val config: OnlineConfig = OnlineConfig.Default,
    private val http: OnlineHttp = OnlineHttp()
) {

    private val searchCache = ConcurrentHashMap<String, CacheEntry<List<OnlineItem>>>()
    private val streamCache = ConcurrentHashMap<String, CacheEntry<OnlineStream>>()

    suspend fun search(query: String): List<OnlineItem> = withContext(Dispatchers.IO) {
        val url = config.searchUrl(query)
            ?: throw OnlineException("Источник не настроен")

        val now = System.currentTimeMillis()
        searchCache[url.toString()]
            ?.takeIf { it.expiresAt > now }
            ?.let { return@withContext it.value }

        val html = http.get(url)
        val items = OnlineHtml.parseSearch(url, html, config.selectors)
        searchCache[url.toString()] = CacheEntry(items, now + SEARCH_TTL_MS)
        items
    }

    suspend fun resolve(item: OnlineItem): OnlineStream = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        streamCache[item.id]
            ?.takeIf { it.expiresAt > now }
            ?.let { return@withContext it.value }

        val pageHtml = http.get(item.pageUrl)
        val embed = OnlineHtml.findEmbed(
            item.pageUrl,
            pageHtml,
            config.iframeSelector,
            config.allowedHosts
        )

        val stream = if (embed == null) {
            val manifest = OnlineHtml.findManifest(
                item.pageUrl,
                pageHtml,
                config.allowedHosts
            ) ?: throw OnlineException("Поток не найден")

            buildStream(manifest, item.pageUrl)
        } else {
            val embedHtml = http.get(
                embed,
                mapOf(
                    "Referer" to item.pageUrl.toString(),
                    "Origin" to origin(item.pageUrl)
                )
            )

            var manifest = OnlineHtml.findManifest(embed, embedHtml, config.allowedHosts)

            if (manifest == null) {
                val nested = OnlineHtml.findEmbed(
                    embed,
                    embedHtml,
                    config.iframeSelector,
                    config.allowedHosts
                )

                if (nested != null) {
                    val nestedHtml = http.get(
                        nested,
                        mapOf(
                            "Referer" to embed.toString(),
                            "Origin" to origin(embed)
                        )
                    )
                    manifest = OnlineHtml.findManifest(nested, nestedHtml, config.allowedHosts)
                }
            }

            if (manifest == null) throw OnlineException("HLS-поток не найден")

            buildStream(manifest, embed)
        }

        streamCache[item.id] = CacheEntry(stream, now + STREAM_TTL_MS)
        stream
    }

    private fun buildStream(manifest: HttpUrl, referer: HttpUrl): OnlineStream {
        val headers = linkedMapOf(
            "Referer" to referer.toString(),
            "Origin" to origin(referer)
        )

        http.cookieHeader(manifest)?.let { headers["Cookie"] = it }

        return OnlineStream(manifest, headers, referer)
    }

    private fun origin(url: HttpUrl): String {
        val defaultPort = if (url.scheme == "https") 443 else 80
        return if (url.port == defaultPort) {
            "${url.scheme}://${url.host}"
        } else {
            "${url.scheme}://${url.host}:${url.port}"
        }
    }

    private data class CacheEntry<T>(val value: T, val expiresAt: Long)

    companion object {
        private const val SEARCH_TTL_MS = 5 * 60 * 1000L
        private const val STREAM_TTL_MS = 2 * 60 * 1000L
    }
}
