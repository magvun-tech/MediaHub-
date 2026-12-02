package ru.proektor.mediahub.torrentplugin

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentStatus
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File

class TorrentEngine(context: Context) {

    private val appContext = context.applicationContext
    private val store = TorrentStore(appContext)
    private val session = SessionManager()
    private val lock = Any()

    private var started = false
    private var error: String = ""
    private var savePath: String = ""
    private var warning: String = ""
    private var needsPermission = false
    private val entries = LinkedHashMap<String, StoredTorrent>()

    fun start() {
        synchronized(lock) {
            if (started) return

            val location = TorrentStorage.resolve(appContext)
            savePath = location.directory.absolutePath
            warning = location.warning.orEmpty()
            needsPermission = location.needsPermission

            try {
                val settings = SettingsPack()
                    .connectionsLimit(40)
                    .activeDownloads(2)
                    .activeSeeds(2)
                    .downloadRateLimit(0)
                    .uploadRateLimit(0)

                val params = SessionParams()
                params.settings = settings
                session.start(params)
                started = true
                error = ""

                entries.clear()
                store.load().forEach { entries[it.hash] = it }
                entries.values.toList().forEach { addToSession(it) }
            } catch (error: Throwable) {
                this.error = error.message ?: error.javaClass.simpleName
                started = false
                runCatching { session.stop() }
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            if (!started) return
            persist()
            started = false
            runCatching { session.stop() }
        }
    }

    fun add(magnet: String): String {
        val link = magnet.trim()
        if (!link.startsWith("magnet:?", ignoreCase = true) &&
            !link.matches(Regex("(?i)[a-f0-9]{40}"))
        ) {
            throw IllegalArgumentException("Нужна magnet-ссылка или info hash")
        }

        synchronized(lock) {
            if (!started) throw IllegalStateException("Торрент-движок не запущен")

            val magnet = if (link.matches(Regex("(?i)[a-f0-9]{40}"))) {
                "magnet:?xt=urn:btih:$link"
            } else {
                link
            }
            val parsed = AddTorrentParams.parseMagnetUri(magnet)
            val hash = parsed.infoHashes.best.toHex()
            if (entries.containsKey(hash)) return hash

            val entry = StoredTorrent(
                hash = hash,
                magnet = magnet,
                name = parsed.name.ifBlank { hash },
                addedAt = System.currentTimeMillis(),
                paused = false
            )
            entries[hash] = entry
            persist()
            addToSession(entry)
            return hash
        }
    }

    fun pause(hash: String) {
        synchronized(lock) {
            val entry = entries[hash] ?: return
            handle(hash)?.pause()
            entries[hash] = entry.copy(paused = true)
            persist()
        }
    }

    fun resume(hash: String) {
        synchronized(lock) {
            val entry = entries[hash] ?: return
            handle(hash)?.resume()
            entries[hash] = entry.copy(paused = false)
            persist()
        }
    }

    fun remove(hash: String) {
        synchronized(lock) {
            handle(hash)?.let { runCatching { session.remove(it) } }
            entries.remove(hash)
            persist()
        }
    }

    fun statusJson(): String {
        synchronized(lock) {
            val torrents = JSONArray()
            var metadataChanged = false

            entries.values.toList().forEach { entry ->
                val handle = handle(entry.hash)
                val status = runCatching { handle?.status() }.getOrNull()
                val item = JSONObject()
                    .put("hash", entry.hash)
                    .put("name", entry.name)
                    .put("progress", 0.0)
                    .put("size", 0L)
                    .put("done", 0L)
                    .put("downloadRate", 0L)
                    .put("uploadRate", 0L)
                    .put("peers", 0)
                    .put("seeds", 0)
                    .put("state", if (entry.paused) "paused" else "waiting")
                    .put("metadata", false)
                    .put("finished", false)
                    .put("error", "")

                if (status != null) {
                    if (status.hasMetadata() && status.name().isNotBlank() && status.name() != entry.name) {
                        entries[entry.hash] = entry.copy(name = status.name())
                        metadataChanged = true
                    }

                    val total = if (status.totalWanted() > 0) status.totalWanted() else status.total()
                    item.put("name", status.name().ifBlank { entry.name })
                    item.put("progress", status.progress().toDouble())
                    item.put("size", total)
                    item.put("done", status.totalWantedDone())
                    item.put("downloadRate", status.downloadPayloadRate().toLong())
                    item.put("uploadRate", status.uploadPayloadRate().toLong())
                    item.put("peers", status.numPeers())
                    item.put("seeds", status.numSeeds())
                    item.put(
                        "state",
                        if (entry.paused) "paused" else status.state().name.lowercase()
                    )
                    item.put("metadata", status.hasMetadata())
                    item.put("finished", status.isFinished())
                    val errorCode = status.errorCode()
                    item.put(
                        "error",
                        if (errorCode != null && errorCode.isError) errorCode.message else ""
                    )
                }

                torrents.put(item)
            }

            if (metadataChanged) persist()

            return JSONObject()
                .put("running", started)
                .put("savePath", savePath)
                .put("warning", warning)
                .put("needsStoragePermission", needsPermission)
                .put("error", error)
                .put("torrents", torrents)
                .toString()
        }
    }

    private fun addToSession(entry: StoredTorrent) {
        try {
            session.download(entry.magnet, File(savePath), torrent_flags_t())
            if (entry.paused) handle(entry.hash)?.pause()
        } catch (error: Throwable) {
            this.error = error.message ?: error.javaClass.simpleName
        }
    }

    private fun handle(hash: String) = runCatching {
        session.find(Sha1Hash.parseHex(hash))
    }.getOrNull()

    private fun persist() {
        store.save(entries.values)
    }
}
