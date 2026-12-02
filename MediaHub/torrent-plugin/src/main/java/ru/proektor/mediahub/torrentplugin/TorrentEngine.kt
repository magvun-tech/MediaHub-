package ru.proektor.mediahub.torrentplugin

import android.content.Context
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.AlertListener
import org.libtorrent4j.BDecodeNode
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.swig.add_torrent_params
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File

class TorrentEngine(context: Context) {

    private val appContext = context.applicationContext
    private val store = TorrentStore(appContext)
    private val torrentFiles = File(appContext.filesDir, "torrents")
    private val session = SessionManager()
    private val lock = Any()

    private var started = false
    private var error: String = ""
    private var savePath: String = ""
    private var warning: String = ""
    private var needsPermission = false
    private var finishedRingtone: Ringtone? = null
    private var lastFinishedSoundAt = 0L
    private val entries = LinkedHashMap<String, StoredTorrent>()

    private val finishedListener = object : AlertListener {
        override fun types(): IntArray = intArrayOf(AlertType.TORRENT_FINISHED.swig())

        override fun alert(alert: Alert<*>) {
            playFinishedSound()
        }
    }

    init {
        store.load().forEach { entries[it.hash] = hydrate(it) }
    }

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
                session.addListener(finishedListener)

                entries.clear()
                store.load().forEach { entries[it.hash] = hydrate(it) }
                var changed = false
                entries.values.toList().forEach { entry ->
                    val moved = if (entry.savePath.isBlank()) {
                        entry.copy(savePath = savePath)
                    } else {
                        entry
                    }
                    if (moved != entry) {
                        entries[entry.hash] = moved
                        changed = true
                    }
                    if (!moved.detached) {
                        addToSession(moved)
                    }
                }
                persistIfChanged(changed)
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
            session.removeListener(finishedListener)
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
            val existing = entries[hash]
            if (existing != null) {
                if (existing.detached || existing.paused) {
                    val updated = existing.copy(paused = false, detached = false)
                    entries[hash] = updated
                    persist()
                    if (started) {
                        val handle = handle(hash)
                        if (handle == null) {
                            addToSession(updated)
                        } else {
                            handle.resume()
                        }
                    }
                }
                return hash
            }

            val entry = StoredTorrent(
                hash = hash,
                magnet = magnet,
                name = parsed.name.ifBlank { hash },
                addedAt = System.currentTimeMillis(),
                paused = false,
                savePath = savePath
            )
            entries[hash] = entry
            persist()
            addToSession(entry)
            return hash
        }
    }

    fun addTorrentFile(data: ByteArray, fileName: String): String {
        if (data.isEmpty()) throw IllegalArgumentException("Пустой .torrent-файл")

        val info = runCatching { TorrentInfo(data) }.getOrElse {
            throw IllegalArgumentException("Не удалось прочитать .torrent-файл")
        }

        synchronized(lock) {
            if (!started) throw IllegalStateException("Торрент-движок не запущен")

            val hash = info.infoHash().toHex()
            torrentFiles.mkdirs()
            val saved = File(torrentFiles, "$hash.torrent")
            try {
                saved.writeBytes(data)
            } catch (error: Throwable) {
                throw IllegalStateException("Не удалось сохранить .torrent-файл")
            }

            val existing = entries[hash]
            if (existing != null) {
                val updated = existing.copy(
                    name = info.name().ifBlank { existing.name },
                    paused = false,
                    detached = false,
                    torrentPath = saved.absolutePath,
                    files = if (existing.files.isEmpty()) filesFromInfo(info) else existing.files
                )
                entries[hash] = updated
                persist()
                if (started) {
                    val handle = handle(hash)
                    if (handle == null) {
                        addToSession(updated)
                    } else {
                        handle.resume()
                    }
                }
                return hash
            }

            val entry = StoredTorrent(
                hash = hash,
                magnet = "",
                name = info.name().ifBlank { fileName.ifBlank { hash } },
                addedAt = System.currentTimeMillis(),
                paused = false,
                torrentPath = saved.absolutePath,
                savePath = savePath,
                files = filesFromInfo(info)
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
            val updated = entry.copy(paused = false, detached = false)
            entries[hash] = updated
            persist()

            if (!started) return
            val handle = handle(hash)
            if (handle == null) {
                addToSession(updated)
            } else {
                handle.resume()
            }
        }
    }

    fun remove(hash: String) {
        synchronized(lock) {
            removeHandle(hash)
            entries.remove(hash)?.let { entry ->
                deleteSavedTorrent(entry.torrentPath)
            }
            persist()
        }
    }

    fun deleteFiles(hash: String) {
        val entry = synchronized(lock) {
            val current = entries[hash] ?: return
            removeHandle(hash)
            val updated = current.copy(paused = true, detached = true, finished = false)
            entries[hash] = updated
            persist()
            current to updated
        }
        try {
            deleteStoredFiles(entry.second)
        } catch (error: Throwable) {
            synchronized(lock) {
                entries[hash]?.let {
                    entries[hash] = entry.first.copy(paused = true, detached = false)
                    persist()
                }
            }
            throw error
        }
    }

    fun deleteAll(hash: String) {
        val entry = synchronized(lock) {
            val current = entries.remove(hash) ?: return
            removeHandle(hash)
            deleteSavedTorrent(current.torrentPath)
            persist()
            current
        }
        deleteStoredFiles(entry)
    }

    fun statusJson(includeFiles: Boolean = false): String {
        synchronized(lock) {
            val torrents = JSONArray()
            var changed = false

            entries.values.toList().forEach { entry ->
                val handle = handle(entry.hash)
                val status = runCatching { handle?.status() }.getOrNull()
                var current = entry

                if (status != null) {
                    if (status.hasMetadata()) {
                        if (current.files.isEmpty()) {
                            val info = runCatching { handle?.torrentFile() }.getOrNull()
                            if (info != null) {
                                val files = filesFromInfo(info)
                                if (files.isNotEmpty()) {
                                    current = current.copy(files = files)
                                    changed = true
                                }
                            }
                        }
                        if (status.name().isNotBlank() && status.name() != current.name) {
                            current = current.copy(name = status.name())
                            changed = true
                        }
                        val finishedNow = status.isFinished()
                        if (current.finished != finishedNow) {
                            current = current.copy(finished = finishedNow)
                            changed = true
                        }
                    }
                    if (current != entry) entries[entry.hash] = current
                }

                val trackers = JSONArray()
                runCatching {
                    handle?.trackers()?.forEach { trackers.put(it.url()) }
                }

                val item = JSONObject()
                    .put("hash", current.hash)
                    .put("name", current.name)
                    .put("addedAt", current.addedAt)
                    .put("savePath", current.savePath)
                    .put("paused", current.paused)
                    .put("detached", current.detached)
                    .put("finished", current.finished)
                    .put("filesCount", current.files.size)
                    .put("progress", if (current.finished) 1.0 else 0.0)
                    .put("size", current.files.sumOf { it.size })
                    .put("done", if (current.finished) current.files.sumOf { it.size } else 0L)
                    .put("downloadRate", 0L)
                    .put("uploadRate", 0L)
                    .put("peers", 0)
                    .put("seeds", 0)
                    .put("state", fallbackState(current))
                    .put("metadata", current.files.isNotEmpty())
                    .put("trackers", trackers)
                    .put("error", "")

                if (includeFiles) {
                    item.put("files", filesJson(current.files))
                }

                if (status != null) {
                    val total = if (status.totalWanted() > 0) status.totalWanted() else status.total()
                    item.put("name", status.name().ifBlank { current.name })
                    item.put("progress", status.progress().toDouble())
                    item.put("size", total)
                    item.put("done", status.totalWantedDone())
                    item.put("downloadRate", status.downloadPayloadRate().toLong())
                    item.put("uploadRate", status.uploadPayloadRate().toLong())
                    item.put("peers", status.numPeers())
                    item.put("seeds", status.numSeeds())
                    item.put(
                        "state",
                        if (current.detached) "detached" else if (current.paused) {
                            "paused"
                        } else {
                            status.state().name.lowercase()
                        }
                    )
                    item.put("metadata", status.hasMetadata() || current.files.isNotEmpty())
                    item.put("finished", status.isFinished() || current.finished)
                    item.put("paused", current.paused)
                    item.put("detached", current.detached)
                    val errorCode = status.errorCode()
                    item.put(
                        "error",
                        if (errorCode != null && errorCode.isError) errorCode.message else ""
                    )
                }

                torrents.put(item)
            }

            if (changed) persist()

            return JSONObject()
                .put("running", started)
                .put("savePath", savePath)
                .put("warning", warning)
                .put("needsStoragePermission", needsPermission)
                .put("dhtRunning", started && runCatching { session.isDhtRunning() }.getOrDefault(false))
                .put("dhtNodes", if (started) runCatching { session.dhtNodes() }.getOrDefault(0) else 0)
                .put("error", error)
                .put("torrents", torrents)
                .toString()
        }
    }

    private fun fallbackState(entry: StoredTorrent): String = when {
        entry.detached -> "detached"
        entry.finished -> "finished"
        entry.paused -> "paused"
        else -> "waiting"
    }

    private fun filesJson(files: List<StoredFile>): JSONArray {
        val array = JSONArray()
        files.forEach { file ->
            array.put(
                JSONObject()
                    .put("path", file.path)
                    .put("size", file.size)
            )
        }
        return array
    }

    private fun hydrate(entry: StoredTorrent): StoredTorrent {
        if (entry.files.isNotEmpty() || entry.torrentPath.isBlank()) return entry
        val file = File(entry.torrentPath)
        if (!file.isFile) return entry
        val info = runCatching { TorrentInfo(file) }.getOrNull() ?: return entry
        return entry.copy(
            name = info.name().ifBlank { entry.name },
            files = filesFromInfo(info)
        )
    }

    private fun filesFromInfo(info: TorrentInfo): List<StoredFile> {
        val storage = runCatching { info.files() }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until storage.numFiles()) {
                if (runCatching { storage.padFileAt(index) }.getOrDefault(false)) continue
                val path = runCatching { storage.filePath(index) }.getOrDefault("")
                if (path.isBlank()) continue
                add(StoredFile(path, runCatching { storage.fileSize(index) }.getOrDefault(0L)))
            }
        }
    }

    private fun addToSession(entry: StoredTorrent) {
        if (entry.detached) return
        try {
            val target = entry.savePath.ifBlank { savePath }
            val torrentFile = entry.torrentPath.takeIf { it.isNotBlank() }?.let(::File)
            val data = torrentFile?.takeIf { it.isFile }?.readBytes()
            if (data != null) {
                val info = runCatching { TorrentInfo(data) }.getOrNull()
                if (info != null && entry.files.isEmpty()) {
                    val files = filesFromInfo(info)
                    if (files.isNotEmpty()) {
                        entries[entry.hash] = entry.copy(files = files)
                        persist()
                    }
                }
                addTorrentData(data, target)
            } else {
                if (entry.magnet.isBlank()) {
                    throw IllegalStateException("Файл .torrent не найден")
                }
                session.download(entry.magnet, File(target), torrent_flags_t())
            }
            if (entry.paused) handle(entry.hash)?.pause()
        } catch (error: Throwable) {
            this.error = error.message ?: error.javaClass.simpleName
        }
    }

    private fun addTorrentData(data: ByteArray, target: String) {
        val node = BDecodeNode.bdecode(data).swig()
        val ec = error_code()
        val params = add_torrent_params.load_torrent_parsed(node, ec)
        if (ec.value() != 0) {
            throw IllegalArgumentException("Не удалось прочитать .torrent: ${ec.message()}")
        }

        params.setSave_path(target)
        val flags = params.getFlags()
            .and_(TorrentFlags.AUTO_MANAGED.inv())
            .and_(TorrentFlags.PAUSED.inv())
        params.setFlags(flags)

        session.swig().async_add_torrent(params)
    }

    private fun deleteStoredFiles(entry: StoredTorrent) {
        val fallback = savePath.ifBlank {
            TorrentStorage.resolve(appContext).directory.absolutePath
        }
        val root = File(entry.savePath.ifBlank { fallback })
        val shared = synchronized(lock) {
            entries.values
                .filter { it.hash != entry.hash }
                .flatMap { it.files }
                .map { it.path }
                .toSet()
        }
        val failed = TorrentFiles.delete(root, entry.files, shared)
        if (failed.isNotEmpty()) {
            val names = failed.take(3).joinToString(", ")
            throw IllegalStateException("Не удалось удалить файлы: $names")
        }
    }

    private fun removeHandle(hash: String) {
        handle(hash)?.let { runCatching { session.remove(it) } }
    }

    private fun playFinishedSound() {
        val now = System.currentTimeMillis()
        if (now - lastFinishedSoundAt < 2_000L) return
        lastFinishedSoundAt = now

        Handler(Looper.getMainLooper()).post {
            val ringtone = runCatching {
                RingtoneManager.getRingtone(
                    appContext,
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                )
            }.getOrNull()

            if (ringtone != null) {
                finishedRingtone = ringtone
                runCatching { ringtone.play() }
            } else {
                playFinishedTone()
            }
        }
    }

    private fun playFinishedTone() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 700)
            Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, 1_000)
        }
    }

    private fun handle(hash: String) = runCatching {
        session.find(Sha1Hash.parseHex(hash))
    }.getOrNull()

    private fun deleteSavedTorrent(path: String) {
        if (path.isBlank()) return
        val file = File(path)
        if (file.parentFile != torrentFiles) return
        runCatching { file.delete() }
    }

    private fun persistIfChanged(changed: Boolean) {
        if (changed) persist()
    }

    private fun persist() {
        store.save(entries.values)
    }
}
