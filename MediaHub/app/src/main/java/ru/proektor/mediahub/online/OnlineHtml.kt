package ru.proektor.mediahub.online

import okhttp3.HttpUrl
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

object OnlineHtml {

    fun parseSearch(
        pageUrl: HttpUrl,
        html: String,
        selectors: OnlineSelectors
    ): List<OnlineItem> {
        val doc = Jsoup.parse(html, pageUrl.toString())

        return doc.select(selectors.result)
            .mapNotNull { element ->
                val link = linkOf(element, selectors, pageUrl) ?: return@mapNotNull null
                val title = element.selectFirst(selectors.title)
                    ?.text()
                    ?.trim()
                    .orEmpty()
                    .ifBlank { element.text().trim() }

                if (title.isBlank()) return@mapNotNull null

                val year = selectors.year
                    ?.let { element.selectFirst(it)?.text()?.trim() }
                    ?.takeIf { it.isNotBlank() }

                val poster = selectors.poster?.let { selector ->
                    element.selectFirst(selector)?.let { image ->
                        imageUrl(image, pageUrl)
                    }
                }

                OnlineItem(
                    id = link.toString(),
                    title = title,
                    year = year,
                    pageUrl = link,
                    posterUrl = poster
                )
            }
            .distinctBy { it.pageUrl }
    }

    fun findEmbed(
        pageUrl: HttpUrl,
        html: String,
        iframeSelector: String,
        allowedHosts: Set<String>
    ): HttpUrl? {
        val doc = Jsoup.parse(html, pageUrl.toString())
        val selector = iframeSelector.ifBlank { "iframe" }

        val frames = doc.select(selector).flatMap { element ->
            EMBED_ATTRIBUTES.mapNotNull { attribute ->
                element.attr(attribute).takeIf { it.isNotBlank() }
            }
        }

        val dataUrls = doc.select("[data-embed], [data-player], [data-url]").flatMap { element ->
            val explicit = listOf("data-embed", "data-player").mapNotNull { attribute ->
                element.attr(attribute).takeIf { it.isNotBlank() }
            }

            val generic = element.attr("data-url")
                .takeIf { it.isNotBlank() }
                ?.takeIf { it.contains("embed", true) || it.contains("player", true) }

            explicit + listOfNotNull(generic)
        }

        val links = doc.select("a[href]").mapNotNull { element ->
            val href = element.absUrl("href").ifBlank { element.attr("href") }
            href.takeIf { it.contains("/embed", true) || it.contains("player", true) }
        }

        return (frames + dataUrls + links)
            .asSequence()
            .mapNotNull { resolve(pageUrl, it) }
            .firstOrNull { allowed(it, allowedHosts) }
    }

    fun findManifest(
        pageUrl: HttpUrl,
        html: String,
        allowedHosts: Set<String>
    ): HttpUrl? {
        val normalized = html
            .replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u003d", "=")
            .replace("&amp;", "&")

        val doc = Jsoup.parse(normalized, pageUrl.toString())

        val fromTags = doc
            .select("video[src], source[src], [data-src], [data-url], [data-hls], [data-manifest]")
            .mapNotNull { element ->
                val raw = element.attr("src").ifBlank {
                    element.attr("data-src").ifBlank {
                        element.attr("data-url").ifBlank {
                            element.attr("data-hls").ifBlank { element.attr("data-manifest") }
                        }
                    }
                }

                val type = element.attr("type")
                val isHls = raw.contains(".m3u8", true) ||
                    type.contains("mpegurl", true) ||
                    element.hasAttr("data-hls") ||
                    element.hasAttr("data-manifest")

                raw.takeIf { isHls && it.isNotBlank() }
            }

        val quoted = QUOTED_M3U8.findAll(normalized).map { it.groupValues[1] }
        val named = QUOTED_HLS.findAll(normalized).map { it.groupValues[1] }
        val bare = BARE_M3U8.findAll(normalized).map { it.value }

        return (fromTags + quoted + named + bare)
            .asSequence()
            .map(::clean)
            .mapNotNull { resolve(pageUrl, it) }
            .firstOrNull { allowed(it, allowedHosts) }
    }

    private fun linkOf(
        element: Element,
        selectors: OnlineSelectors,
        pageUrl: HttpUrl
    ): HttpUrl? {
        val anchor = element.selectFirst(selectors.link) ?: element
        val raw = anchor.absUrl("href")
            .ifBlank { anchor.attr("href") }
            .ifBlank { anchor.attr("data-href") }

        return resolve(pageUrl, raw)
    }

    private fun imageUrl(image: Element, pageUrl: HttpUrl): HttpUrl? {
        val raw = image.absUrl("src")
            .ifBlank { image.absUrl("data-src") }
            .ifBlank { image.attr("src") }

        return resolve(pageUrl, raw)
    }

    private fun clean(raw: String): String =
        raw.trim()
            .trimEnd('\\', '"', '\'', ',', ';', ')', ']', '}')
            .replace("&amp;", "&")

    private fun resolve(base: HttpUrl, raw: String): HttpUrl? {
        val value = raw.trim()
        if (value.isBlank()) return null
        if (value.startsWith("javascript:", true) ||
            value.startsWith("data:", true) ||
            value.startsWith("about:", true) ||
            value.startsWith("file:", true)
        ) {
            return null
        }

        return base.resolve(value)
    }

    private fun allowed(url: HttpUrl, allowedHosts: Set<String>): Boolean {
        if (url.scheme != "http" && url.scheme != "https") return false
        if (allowedHosts.isEmpty()) return true

        return allowedHosts.any { host ->
            url.host.equals(host, true) || url.host.endsWith(".$host", true)
        }
    }

    private val EMBED_ATTRIBUTES = listOf("src", "data-src", "data-url", "data-embed", "data-player")
    private val QUOTED_M3U8 = Regex("""["']([^"']+?\.m3u8[^"']*)["']""", RegexOption.IGNORE_CASE)
    private val QUOTED_HLS = Regex(
        """["'](?:hls|hls_url|manifest|manifest_url)["']\s*:\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val BARE_M3U8 = Regex(
        """(?:https?:)?//[^"'\s\\<>]+?\.m3u8[^"'\s\\<>]*""",
        RegexOption.IGNORE_CASE
    )
}
