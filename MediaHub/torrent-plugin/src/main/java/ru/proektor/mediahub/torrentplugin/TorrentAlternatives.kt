package ru.proektor.mediahub.torrentplugin

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class AlternativeTarget(
    val hash: String,
    val name: String,
    val size: Long,
    val done: Long,
    val downloadRate: Long,
    val seeders: Int,
    val peers: Int,
    val state: String,
    val paused: Boolean,
    val detached: Boolean,
    val finished: Boolean,
    val metadata: Boolean,
    val files: List<String>
)

data class TorrentCandidate(
    val hash: String,
    val name: String,
    val size: Long,
    val seeders: Int,
    val leechers: Int,
    val source: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("hash", hash)
        .put("name", name)
        .put("size", size)
        .put("seeders", seeders)
        .put("leechers", leechers)
        .put("source", source)

    fun magnet(): String {
        val builder = StringBuilder("magnet:?xt=urn:btih:")
            .append(hash)
            .append("&dn=")
            .append(encode(name))
        PUBLIC_TRACKERS.forEach { tracker ->
            builder.append("&tr=").append(encode(tracker))
        }
        return builder.toString()
    }

    companion object {
        private val PUBLIC_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "udp://tracker.openbittorrent.com:6969/announce"
        )

        private fun encode(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}

data class SearchSource(
    val source: String,
    val count: Int,
    val error: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("source", source)
        .put("count", count)
        .put("error", error)
}

private data class SearchQuery(
    val title: String,
    val year: Int?,
    val season: Int?,
    val episode: Int?
)

private data class RawCandidate(
    val hash: String,
    val name: String,
    val size: Long,
    val seeders: Int,
    val leechers: Int,
    val source: String,
    val year: Int? = null
)

private data class ProviderOutcome(
    val source: String,
    val candidates: List<RawCandidate>,
    val error: String
)

data class SearchOutcome(
    val query: String,
    val candidates: List<TorrentCandidate>,
    val sources: List<SearchSource>
)

private interface SearchProvider {
    val name: String
    fun search(query: SearchQuery): List<RawCandidate>
}

private object SearchHttp {

    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 5_000
    private const val MAX_BYTES = 2 * 1024 * 1024

    fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "MediaHub Torrent")
        connection.setRequestProperty("Accept", "application/json, application/xml, */*")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            if (connection.contentLengthLong > MAX_BYTES) throw IOException("Ответ слишком большой")
            connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_BYTES) throw IOException("Ответ слишком большой")
                    output.write(buffer, 0, read)
                }
                return output.toString("UTF-8")
            }
        } finally {
            connection.disconnect()
        }
    }
}

private object SearchText {

    private const val HASH_PATTERN = "^[a-f0-9]{40}$"

    private val HASH = Regex(HASH_PATTERN)
    private val YEAR = Regex("""(?i)\b(19\d{2}|20\d{2})\b""")
    private val YEAR_FULL = Regex("""^(19|20)\d{2}$""")
    private val EPISODE = Regex("""(?i)\bS(\d{1,2})E(\d{1,2})\b""")
    private val EPISODE_RANGE = Regex("""(?i)\bS(\d{1,2})E(\d{1,2})\s*[-–]\s*(?:S\d{1,2})?E?(\d{1,2})\b""")
    private val SEASON = Regex("""(?i)\bS(\d{1,2})\b""")
    private val SEASON_WORD = Regex("""(?i)\b(?:season|сезон)[\s._-]*(\d{1,2})\b""")
    private val SEASON_TOKEN = Regex("""(?i)^s\d{1,2}(e\d{1,2})?$""")
    private val RESOLUTION = Regex("""(?i)\b(\d{3,4}[pi]|4k|uhd)\b""")
    private val TOKEN_SEPARATOR = Regex("""[^\p{L}\p{N}]+""")
    private val TITLE_SEPARATOR = Regex("""[._\s]+""")
    private val BRACKETS = Regex("""\[[^\]]*]|\([^)]*\)""")

    private val VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "avi", "mov", "m4v", "webm", "ts", "m2ts", "flv", "wmv", "mpg", "mpeg"
    )

    private val STOP_WORDS = setOf("the", "a", "an")

    private val JUNK_WORDS = setOf(
        "sample", "samples", "trailer", "trailers", "teaser", "featurette", "featurettes",
        "extras", "soundtrack", "ost"
    )

    private val RELEASE_MARKERS = listOf(
        "bluray", "blu-ray", "bdrip", "brrip", "bdremux", "webrip", "web-dl", "webdl",
        "hdtv", "hdtvrip", "hdrip", "dvdrip", "dvdscr", "remux", "x264", "x265", "h264",
        "h265", "hevc", "avc", "xvid", "divx", "aac", "ac3", "eac3", "dts", "dts-hd",
        "ddp", "dd5", "dd2", "atmos", "truehd", "flac", "mp3", "hdr", "hdr10", "hdr10+",
        "dv", "dovi", "10bit", "8bit", "proper", "repack", "rerip", "extended", "unrated",
        "remastered", "complete", "season", "сезон"
    )

    fun isValidHash(value: String): Boolean = HASH.matches(value.lowercase(Locale.ROOT))

    fun parseQuery(name: String, files: List<String>): SearchQuery {
        val raw = name.trim()
        val title = extractTitle(raw)
        val year = yearOf(raw)
        val (season, episode) = parseSeasonEpisode(raw, files)
        return SearchQuery(title, year, season, episode)
    }

    fun matches(target: AlternativeTarget, query: SearchQuery, candidate: RawCandidate): Boolean {
        val hash = candidate.hash.lowercase(Locale.ROOT)
        if (!isValidHash(hash) || hash == target.hash.lowercase(Locale.ROOT)) return false
        if (candidate.name.isBlank() || candidate.size <= 0L) return false
        if (candidate.seeders <= 0 || candidate.seeders <= target.seeders) return false
        if (!titleMatches(query.title, candidate.name)) return false
        if (containsJunk(query.title, candidate.name)) return false
        val queryYear = query.year
        if (queryYear != null) {
            val candidateYear = candidate.year ?: yearOf(candidate.name)
            if (candidateYear != null && abs(candidateYear - queryYear) > 1) return false
        }
        if (target.size > 0L) {
            val ratio = candidate.size.toDouble() / target.size.toDouble()
            if (ratio < MIN_SIZE_RATIO || ratio > MAX_SIZE_RATIO) return false
        }
        val querySeason = query.season
        if (querySeason != null) {
            val seasons = seasonsOf(candidate.name)
            if (querySeason !in seasons) return false
            val episodes = episodesOf(candidate.name)
            if (query.episode != null) {
                if ((querySeason to query.episode) !in episodes) return false
            } else if (episodes.size == 1 && !EPISODE_RANGE.containsMatchIn(candidate.name)) {
                return false
            }
        }
        return true
    }

    private fun extractTitle(raw: String): String {
        val withoutExtension = stripVideoExtension(raw)
        val cleaned = BRACKETS.replace(withoutExtension, " ")
        val tokens = ArrayList<String>()
        for (part in cleaned.split(TITLE_SEPARATOR)) {
            val token = part.trim(' ', '-', '_', '.', ',')
            if (token.isBlank()) continue
            if (isMarker(token)) break
            tokens += token
        }
        val title = tokens.joinToString(" ").trim()
        if (title.isNotBlank()) return title
        return stripVideoExtension(raw).replace(TITLE_SEPARATOR, " ").trim()
    }

    private fun isMarker(token: String): Boolean {
        val lower = token.lowercase(Locale.ROOT)
        if (YEAR_FULL.matches(lower)) return true
        if (SEASON_TOKEN.matches(lower)) return true
        if (RESOLUTION.containsMatchIn(lower)) return true
        return RELEASE_MARKERS.any { marker ->
            lower == marker || lower.startsWith("$marker-") || lower.startsWith("$marker.")
        }
    }

    private fun stripVideoExtension(value: String): String {
        val dot = value.lastIndexOf('.')
        if (dot <= 0) return value
        val extension = value.substring(dot + 1).lowercase(Locale.ROOT)
        return if (extension in VIDEO_EXTENSIONS) value.substring(0, dot) else value
    }

    private fun parseSeasonEpisode(name: String, files: List<String>): Pair<Int?, Int?> {
        EPISODE.find(name)?.let { match ->
            return match.groupValues[1].toInt() to match.groupValues[2].toInt()
        }
        (SEASON.find(name) ?: SEASON_WORD.find(name))?.let { match ->
            return match.groupValues[1].toInt() to null
        }
        val fileEpisodes = files.mapNotNull { file ->
            EPISODE.find(file)?.let { match ->
                match.groupValues[1].toInt() to match.groupValues[2].toInt()
            }
        }
        if (fileEpisodes.isNotEmpty()) {
            val seasons = fileEpisodes.map { it.first }.toSet()
            if (seasons.size == 1) {
                return if (fileEpisodes.size == 1) fileEpisodes.first()
                else seasons.first() to null
            }
        }
        return null to null
    }

    private fun yearOf(value: String): Int? =
        YEAR.find(value)?.groupValues?.get(1)?.toIntOrNull()

    private fun seasonsOf(name: String): Set<Int> {
        val result = HashSet<Int>()
        EPISODE.findAll(name).forEach { result += it.groupValues[1].toInt() }
        SEASON.findAll(name).forEach { result += it.groupValues[1].toInt() }
        SEASON_WORD.findAll(name).forEach { result += it.groupValues[1].toInt() }
        return result
    }

    private fun episodesOf(name: String): Set<Pair<Int, Int>> {
        val result = HashSet<Pair<Int, Int>>()
        EPISODE.findAll(name).forEach { match ->
            result += match.groupValues[1].toInt() to match.groupValues[2].toInt()
        }
        EPISODE_RANGE.findAll(name).forEach { match ->
            val season = match.groupValues[1].toInt()
            val from = match.groupValues[2].toInt()
            val to = match.groupValues[3].toInt()
            if (to in from..(from + 200)) {
                for (episode in from..to) result += season to episode
            }
        }
        return result
    }

    private fun titleMatches(title: String, candidateName: String): Boolean {
        val queryTokens = wordTokens(title).filter { it !in STOP_WORDS }
        if (queryTokens.isEmpty()) return false
        val candidateTitle = extractTitle(candidateName)
        val candidateTokens = wordTokens(candidateTitle).filter { it !in STOP_WORDS }
        if (candidateTokens.isEmpty()) return false
        return queryTokens.joinToString("") == candidateTokens.joinToString("")
    }

    private fun containsJunk(title: String, candidateName: String): Boolean {
        val titleWords = wordTokens(title).toSet()
        return wordTokens(candidateName).any { it in JUNK_WORDS && it !in titleWords }
    }

    private fun wordTokens(value: String): List<String> =
        value.lowercase(Locale.ROOT).split(TOKEN_SEPARATOR).filter { it.isNotEmpty() }

    private const val MIN_SIZE_RATIO = 0.15
    private const val MAX_SIZE_RATIO = 4.0
}

private class PirateBayProvider : SearchProvider {

    override val name: String = "TPB"

    override fun search(query: SearchQuery): List<RawCandidate> {
        val url = "https://apibay.org/q.php?q=" +
            URLEncoder.encode(query.title, "UTF-8").replace("+", "%20") +
            "&cat=200"
        val text = SearchHttp.get(url)
        val array = JSONArray(text)
        val result = ArrayList<RawCandidate>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            if (item.optString("id") == "0") continue
            val category = item.optString("category").toIntOrNull() ?: 0
            if (category !in 200..299) continue
            val hash = item.optString("info_hash").lowercase(Locale.ROOT)
            if (!SearchText.isValidHash(hash)) continue
            val candidateName = item.optString("name").trim()
            if (candidateName.isBlank()) continue
            result += RawCandidate(
                hash = hash,
                name = candidateName,
                size = item.optString("size").toLongOrNull() ?: 0L,
                seeders = item.optString("seeders").toIntOrNull() ?: 0,
                leechers = item.optString("leechers").toIntOrNull() ?: 0,
                source = name
            )
        }
        return result
    }
}

private class YtsProvider : SearchProvider {

    override val name: String = "YTS"

    override fun search(query: SearchQuery): List<RawCandidate> {
        val url = "https://yts.mx/api/v2/list_movies.json?query_term=" +
            URLEncoder.encode(query.title, "UTF-8").replace("+", "%20") +
            "&limit=20&sort_by=seeds"
        val root = JSONObject(SearchHttp.get(url))
        val data = root.optJSONObject("data") ?: return emptyList()
        val movies = data.optJSONArray("movies") ?: return emptyList()
        val result = ArrayList<RawCandidate>()
        for (index in 0 until movies.length()) {
            val movie = movies.optJSONObject(index) ?: continue
            var title = movie.optString("title_long").trim()
            if (title.isBlank()) title = movie.optString("title").trim()
            if (title.isBlank()) continue
            val year = movie.optInt("year").takeIf { it > 0 }
            val torrents = movie.optJSONArray("torrents") ?: continue
            for (torrentIndex in 0 until torrents.length()) {
                val torrent = torrents.optJSONObject(torrentIndex) ?: continue
                val hash = torrent.optString("hash").lowercase(Locale.ROOT)
                if (!SearchText.isValidHash(hash)) continue
                val size = torrent.optLong("size_bytes", 0L)
                if (size <= 0L) continue
                val quality = torrent.optString("quality").trim()
                val type = torrent.optString("type").trim()
                val qualityTag = listOf(quality, type).filter { it.isNotBlank() }.joinToString(" ")
                val label = buildString {
                    append(title)
                    if (year != null) append(" (").append(year).append(")")
                    if (qualityTag.isNotBlank()) append(" [").append(qualityTag).append("]")
                }
                result += RawCandidate(
                    hash = hash,
                    name = label,
                    size = size,
                    seeders = torrent.optInt("seeds"),
                    leechers = torrent.optInt("peers"),
                    source = name,
                    year = year
                )
            }
        }
        return result
    }
}

class TorrentSearch {

    private val providers: List<SearchProvider> = listOf(PirateBayProvider(), YtsProvider())
    private val pool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "torrent-search").apply { isDaemon = true }
    }

    fun search(target: AlternativeTarget): SearchOutcome {
        val query = SearchText.parseQuery(target.name, target.files)
        if (query.title.isBlank()) return SearchOutcome("", emptyList(), emptyList())
        val completion = ExecutorCompletionService<ProviderOutcome>(pool)
        val futures = providers.map { provider ->
            completion.submit(Callable {
                try {
                    ProviderOutcome(provider.name, provider.search(query), "")
                } catch (error: Throwable) {
                    ProviderOutcome(
                        provider.name,
                        emptyList(),
                        error.message ?: error.javaClass.simpleName
                    )
                }
            })
        }
        val raw = ArrayList<RawCandidate>()
        val sources = ArrayList<SearchSource>()
        val collected = HashSet<String>()
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TOTAL_TIMEOUT_MS)
        var remaining = providers.size
        var haveResult = false
        while (remaining > 0) {
            val now = System.nanoTime()
            val waitNanos = if (!haveResult) {
                deadline - now
            } else {
                TimeUnit.MILLISECONDS.toNanos(GRACE_MS)
            }
            if (waitNanos <= 0L) break
            val future = try {
                completion.poll(waitNanos, TimeUnit.NANOSECONDS)
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            } ?: break
            remaining--
            val outcome = future.get()
            if (outcome.error.isBlank()) haveResult = true
            collected += outcome.source
            raw += outcome.candidates
            sources += SearchSource(outcome.source, outcome.candidates.size, outcome.error)
        }
        futures.forEach { future -> if (!future.isDone) future.cancel(true) }
        providers.forEach { provider ->
            if (provider.name !in collected) {
                sources += SearchSource(provider.name, 0, "таймаут")
            }
        }

        val byHash = LinkedHashMap<String, RawCandidate>()
        raw.forEach { candidate ->
            if (!SearchText.matches(target, query, candidate)) return@forEach
            val hash = candidate.hash.lowercase(Locale.ROOT)
            val existing = byHash[hash]
            if (existing == null || candidate.seeders > existing.seeders) {
                byHash[hash] = candidate.copy(hash = hash)
            }
        }
        val candidates = byHash.values
            .sortedWith(compareByDescending<RawCandidate> { it.seeders }.thenBy { it.name })
            .take(MAX_CANDIDATES)
            .map {
                TorrentCandidate(
                    hash = it.hash,
                    name = it.name,
                    size = it.size,
                    seeders = it.seeders,
                    leechers = it.leechers,
                    source = it.source
                )
            }
        return SearchOutcome(query.title, candidates, sources)
    }

    fun close() {
        pool.shutdownNow()
    }

    private companion object {
        const val TOTAL_TIMEOUT_MS = 7_000L
        const val GRACE_MS = 500L
        const val MAX_CANDIDATES = 8
    }
}

class TorrentAlternativeFinder(private val engine: TorrentEngine) {

    private val search = TorrentSearch()
    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "torrent-alternatives").apply { isDaemon = true }
    }
    private val workers = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "torrent-alternative-search").apply { isDaemon = true }
    }
    private val lock = Any()
    private val cache = HashMap<String, CacheEntry>()
    private val slowSince = HashMap<String, Long>()
    private val lastAttempt = HashMap<String, Long>()
    private val searching = HashSet<String>()
    private var closed = false

    fun start() {
        scheduler.scheduleWithFixedDelay(
            { runCatching { tick() } },
            FIRST_TICK_MS,
            TICK_MS,
            TimeUnit.MILLISECONDS
        )
    }

    fun stop() {
        synchronized(lock) { closed = true }
        scheduler.shutdownNow()
        workers.shutdownNow()
        search.close()
    }

    fun find(hash: String, refresh: Boolean): JSONObject {
        val key = hash.lowercase(Locale.ROOT)
        val target = engine.alternativeTarget(key)
            ?: throw IllegalArgumentException("Торрент не найден")
        if (!refresh) {
            val cached = synchronized(lock) {
                cache[key]?.takeIf { System.currentTimeMillis() - it.at < it.ttlMs }
            }
            if (cached != null) {
                return resultJson(target, cached.query, cached.candidates, cached.sources)
            }
        }
        val outcome = search.search(target)
        val ttl = if (outcome.candidates.isEmpty()) EMPTY_TTL_MS else CACHE_TTL_MS
        synchronized(lock) {
            cache[key] = CacheEntry(
                at = System.currentTimeMillis(),
                query = outcome.query,
                candidates = outcome.candidates,
                sources = outcome.sources,
                ttlMs = ttl
            )
        }
        return resultJson(target, outcome.query, outcome.candidates, outcome.sources)
    }

    fun cachedCandidate(hash: String, candidateHash: String): TorrentCandidate? {
        val key = hash.lowercase(Locale.ROOT)
        val target = candidateHash.lowercase(Locale.ROOT)
        val entry = synchronized(lock) { cache[key] } ?: return null
        return entry.candidates.firstOrNull { it.hash == target }
    }

    fun forget(hash: String) {
        val key = hash.lowercase(Locale.ROOT)
        synchronized(lock) {
            cache.remove(key)
            slowSince.remove(key)
            lastAttempt.remove(key)
        }
    }

    fun decorateStatus(status: JSONObject) {
        val torrents = status.optJSONArray("torrents") ?: return
        for (index in 0 until torrents.length()) {
            val item = torrents.optJSONObject(index) ?: continue
            val hash = item.optString("hash").lowercase(Locale.ROOT)
            if (hash.isBlank()) continue
            val snapshot = synchronized(lock) { cache[hash] to (hash in searching) }
            val entry = snapshot.first
            val isSearching = snapshot.second
            if (entry != null) {
                val array = JSONArray()
                entry.candidates.forEach { array.put(it.toJson()) }
                item.put("alternatives", array)
            }
            if (isSearching) item.put("alternativesSearching", true)
        }
    }

    private fun tick() {
        val targets = engine.alternativeTargets()
        val now = System.currentTimeMillis()
        val knownHashes = targets.map { it.hash.lowercase(Locale.ROOT) }.toSet()
        synchronized(lock) {
            if (closed) return
            slowSince.keys.retainAll(knownHashes)
            cache.keys.retainAll(knownHashes)
            lastAttempt.keys.retainAll(knownHashes)
        }
        for (target in targets) {
            val key = target.hash.lowercase(Locale.ROOT)
            val active = !target.paused &&
                !target.detached &&
                !target.finished &&
                target.metadata &&
                target.state == "downloading"
            if (!active) {
                synchronized(lock) { slowSince.remove(key) }
                continue
            }
            if (target.downloadRate >= SLOW_RATE_BPS) {
                synchronized(lock) { slowSince.remove(key) }
                continue
            }
            val shouldStart = synchronized(lock) {
                if (closed || key in searching) return@synchronized false
                val since = slowSince.getOrPut(key) { now }
                if (now - since < SLOW_WINDOW_MS) return@synchronized false
                val cached = cache[key]
                if (cached != null && now - cached.at < cached.ttlMs) return@synchronized false
                val last = lastAttempt[key] ?: 0L
                if (now - last < MIN_RETRY_MS) return@synchronized false
                lastAttempt[key] = now
                searching += key
                true
            }
            if (shouldStart) startBackgroundSearch(key, target)
        }
    }

    private fun startBackgroundSearch(key: String, target: AlternativeTarget) {
        runCatching {
            workers.execute {
                try {
                    val outcome = search.search(target)
                    val ttl = if (outcome.candidates.isEmpty()) EMPTY_TTL_MS else CACHE_TTL_MS
                    synchronized(lock) {
                        if (!closed) {
                            cache[key] = CacheEntry(
                                at = System.currentTimeMillis(),
                                query = outcome.query,
                                candidates = outcome.candidates,
                                sources = outcome.sources,
                                ttlMs = ttl
                            )
                        }
                    }
                } catch (error: Throwable) {
                    synchronized(lock) {
                        if (!closed) {
                            cache[key] = CacheEntry(
                                at = System.currentTimeMillis(),
                                query = "",
                                candidates = emptyList(),
                                sources = emptyList(),
                                ttlMs = EMPTY_TTL_MS
                            )
                        }
                    }
                } finally {
                    synchronized(lock) { searching.remove(key) }
                }
            }
        }.onFailure {
            synchronized(lock) { searching.remove(key) }
        }
    }

    private fun resultJson(
        target: AlternativeTarget,
        query: String,
        candidates: List<TorrentCandidate>,
        sources: List<SearchSource>
    ): JSONObject {
        val candidateArray = JSONArray()
        candidates.forEach { candidateArray.put(it.toJson()) }
        val sourceArray = JSONArray()
        sources.forEach { sourceArray.put(it.toJson()) }
        return JSONObject()
            .put("ok", true)
            .put("hash", target.hash)
            .put("name", target.name)
            .put("query", query)
            .put("candidates", candidateArray)
            .put("sources", sourceArray)
    }

    private data class CacheEntry(
        val at: Long,
        val query: String,
        val candidates: List<TorrentCandidate>,
        val sources: List<SearchSource>,
        val ttlMs: Long
    )

    private companion object {
        const val FIRST_TICK_MS = 5_000L
        const val TICK_MS = 15_000L
        const val SLOW_RATE_BPS = 350_000L
        const val SLOW_WINDOW_MS = 45_000L
        const val CACHE_TTL_MS = 10 * 60_000L
        const val EMPTY_TTL_MS = 2 * 60_000L
        const val MIN_RETRY_MS = 60_000L
    }
}
