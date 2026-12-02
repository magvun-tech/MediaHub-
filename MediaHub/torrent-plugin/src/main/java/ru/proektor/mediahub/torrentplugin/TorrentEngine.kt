package ru.proektor.mediahub.torrentplugin

import android.content.Context
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import org.json.JSONArray
import org.json.JSONObject
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.AlertListener
import org.libtorrent4j.BDecodeNode
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.TorrentAlert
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
    private val handles = LinkedHashMap<String, TorrentHandle>()
    private val trackerUrls = HashMap<String, List<String>>()
    private var statusCache: Pair<Long, String>? = null
    private val entries = LinkedHashMap<String, StoredTorrent>()
    private val appliedPriorities = HashMap<String, String>()

    private val finishedListener = object : AlertListener {
        override fun types(): IntArray = intArrayOf(AlertType.TORRENT_FINISHED.swig())

        override fun alert(alert: Alert<*>) {
            playFinishedSound()
        }
    }

    private val metadataListener = object : AlertListener {
        override fun types(): IntArray = intArrayOf(AlertType.METADATA_RECEIVED.swig())

        override fun alert(alert: Alert<*>) {
            val handle = (alert as? TorrentAlert<*>)?.handle() ?: return
            val hash = runCatching { handle.infoHash().toHex() }.getOrNull() ?: return
            synchronized(lock) {
                val entry = entries[hash] ?: return
                val info = runCatching { handle.torrentFile() }.getOrNull() ?: return
                val updated = entry.copy(files = mergeFiles(entry.files, filesFromInfo(info)))
                entries[hash] = updated
                persist()
                applyPriorities(handle, updated)
                if (updated.awaitingSelection && !updated.paused) {
                    entries[hash] = updated.copy(paused = true)
                    persist()
                    pauseHandle(handle)
                }
            }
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
                handles.clear()
                trackerUrls.clear()
                appliedPriorities.clear()
                session.addListener(finishedListener)
                session.addListener(metadataListener)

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
            session.removeListener(metadataListener)
            runCatching { session.stop() }
            handles.clear()
            trackerUrls.clear()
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
                if (existing.detached) {
                    val updated = existing.copy(
                        paused = true,
                        detached = false,
                        awaitingSelection = true
                    )
                    entries[hash] = updated
                    persist()
                    if (started) addToSession(updated)
                } else if (started && handle(hash) == null && !existing.paused) {
                    addToSession(existing)
                }
                return hash
            }

            val entry = StoredTorrent(
                hash = hash,
                magnet = magnet,
                name = parsed.name.ifBlank { hash },
                addedAt = System.currentTimeMillis(),
                paused = false,
                savePath = savePath,
                awaitingSelection = true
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
                val restarted = existing.detached
                val updated = existing.copy(
                    name = info.name().ifBlank { existing.name },
                    paused = if (restarted) true else existing.paused,
                    detached = false,
                    awaitingSelection = if (restarted) true else existing.awaitingSelection,
                    torrentPath = saved.absolutePath,
                    files = mergeFiles(existing.files, filesFromInfo(info))
                )
                entries[hash] = updated
                persist()
                if (started) {
                    val handle = handle(hash)
                    val hasMetadata = handle != null &&
                        runCatching { handle.status().hasMetadata() }.getOrDefault(false)
                    when {
                        handle == null && !updated.paused -> addToSession(updated)
                        handle == null && restarted -> addToSession(updated)
                        handle != null && !hasMetadata -> {
                            removeHandle(hash)
                            addToSession(updated)
                        }
                        handle != null -> {
                            applyPriorities(handle, updated)
                            if (updated.paused) pauseHandle(handle) else handle.resume()
                        }
                    }
                }
                return hash
            }

            val entry = StoredTorrent(
                hash = hash,
                magnet = "",
                name = info.name().ifBlank { fileName.ifBlank { hash } },
                addedAt = System.currentTimeMillis(),
                paused = true,
                torrentPath = saved.absolutePath,
                savePath = savePath,
                files = filesFromInfo(info),
                awaitingSelection = true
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
            handle(hash)?.let(::pauseHandle)
            entries[hash] = entry.copy(paused = true, awaitingSelection = false)
            persist()
        }
    }

    fun resume(hash: String) {
        synchronized(lock) {
            val entry = entries[hash] ?: return
            val updated = entry.copy(
                paused = false,
                detached = false,
                awaitingSelection = false
            )
            entries[hash] = updated
            persist()

            if (!started) return
            val handle = handle(hash)
            if (handle == null) {
                addToSession(updated)
            } else {
                applyPriorities(handle, updated)
                handle.resume()
            }
        }
    }

    fun selectFiles(hash: String, indexes: Set<Int>, start: Boolean) {
        synchronized(lock) {
            val entry = entries[hash] ?: throw IllegalArgumentException("Торрент не найден")
            if (entry.files.isEmpty()) {
                throw IllegalArgumentException("Файлы ещё не известны")
            }
            val known = entry.files.map { it.index }.toSet()
            val selected = indexes.filter { it in known }.toSet()
            if (selected.isEmpty()) {
                throw IllegalArgumentException("Не выбран ни один файл")
            }

            val updated = entry.copy(
                files = entry.files.map { it.copy(wanted = it.index in selected) },
                paused = !start,
                detached = false,
                finished = false,
                awaitingSelection = false
            )
            entries[hash] = updated
            persist()

            if (!started) return
            val handle = handle(hash)
            if (handle == null) {
                addToSession(updated)
            } else {
                applyPriorities(handle, updated)
                if (start) handle.resume() else pauseHandle(handle)
            }
        }
    }

    fun remove(hash: String) {
        synchronized(lock) {
            removeHandle(hash)
            appliedPriorities.remove(hash)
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
            appliedPriorities.remove(hash)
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
            appliedPriorities.remove(hash)
            deleteSavedTorrent(current.torrentPath)
            persist()
            current
        }
        deleteStoredFiles(entry)
    }

    fun statusJson(includeFiles: Boolean = false): String {
        val full = fullStatusJson()
        return if (includeFiles) full else withoutFiles(full)
    }

    private fun fullStatusJson(): String = synchronized(lock) {
        statusCache?.let { (at, json) ->
            if (System.currentTimeMillis() - at < STATUS_CACHE_MS) return json
        }
        val json = buildStatusJson(includeFiles = true)
        statusCache = System.currentTimeMillis() to json
        json
    }

    private fun withoutFiles(json: String): String {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return json
        val torrents = root.optJSONArray("torrents") ?: return json
        for (index in 0 until torrents.length()) {
            torrents.optJSONObject(index)?.remove("files")
        }
        return root.toString()
    }

    private fun buildStatusJson(includeFiles: Boolean): String {
        synchronized(lock) {
            val torrents = JSONArray()
            var changed = false

            entries.values.toList().forEach { entry ->
                val handle = handle(entry.hash)
                val status = runCatching { handle?.status() }.getOrNull()
                var current = entry
                var fileProgress: LongArray? = null

                if (status != null && handle != null) {
                    if (status.hasMetadata()) {
                        if (current.files.isEmpty()) {
                            val info = runCatching { handle.torrentFile() }.getOrNull()
                            if (info != null) {
                                val fresh = filesFromInfo(info)
                                if (fresh.isNotEmpty()) {
                                    val files = mergeFiles(current.files, fresh)
                                    if (files != current.files) {
                                        current = current.copy(files = files)
                                        changed = true
                                    }
                                }
                            }
                        }
                        if (status.name().isNotBlank() && status.name() != current.name) {
                            current = current.copy(name = status.name())
                            changed = true
                        }
                        val finishedNow = status.isFinished() ||
                            (status.totalWanted() > 0 &&
                                status.totalWantedDone() >= status.totalWanted())
                        if (current.finished != finishedNow) {
                            current = current.copy(finished = finishedNow)
                            changed = true
                        }

                        if (current.awaitingSelection && !current.paused) {
                            current = current.copy(paused = true)
                            changed = true
                            pauseHandle(handle)
                        }

                        if (
                            current.files.isNotEmpty() &&
                            appliedPriorities[current.hash] != wantedSignature(current.files)
                        ) {
                            applyPriorities(handle, current)
                        }
                        if (includeFiles) {
                            fileProgress = runCatching {
                                handle.fileProgress(TorrentHandle.PIECE_GRANULARITY)
                            }.getOrNull()
                        }
                    }
                    if (current != entry) entries[entry.hash] = current
                }

                val trackers = JSONArray()
                runCatching {
                    val cached = trackerUrls[entry.hash]
                    if (cached != null) {
                        cached.forEach { trackers.put(it) }
                    } else {
                        val urls = ArrayList<String>()
                        handle?.trackers()?.forEach { urls += it.url() }
                        if (urls.isNotEmpty()) trackerUrls[entry.hash] = urls
                        urls.forEach { trackers.put(it) }
                    }
                }

                val fallbackSize = current.files.sumOf { it.size }
                val fallbackWanted = current.files.filter { it.wanted }.sumOf { it.size }
                val item = JSONObject()
                    .put("hash", current.hash)
                    .put("name", current.name)
                    .put("addedAt", current.addedAt)
                    .put("savePath", current.savePath)
                    .put("paused", current.paused)
                    .put("detached", current.detached)
                    .put("finished", current.finished)
                    .put("awaitingSelection", current.awaitingSelection)
                    .put("filesCount", current.files.size)
                    .put("wantedFiles", current.files.count { it.wanted })
                    .put("progress", if (current.finished) 1.0 else 0.0)
                    .put("size", fallbackSize)
                    .put("wantedSize", fallbackWanted)
                    .put("done", if (current.finished) fallbackWanted else 0L)
                    .put("downloadRate", 0L)
                    .put("uploadRate", 0L)
                    .put("peers", 0)
                    .put("seeds", 0)
                    .put("state", fallbackState(current))
                    .put("metadata", current.files.isNotEmpty())
                    .put("trackers", trackers)
                    .put("error", "")

                if (includeFiles) {
                    item.put("files", filesJson(current.files, fileProgress))
                }

                if (status != null) {
                    val stateName = status.state().name.lowercase()
                    val checking = stateName == "checking_files" ||
                        stateName == "checking_resume_data"
                    val total = status.total().takeIf { it > 0L } ?: fallbackSize
                    val wantedNow = status.totalWanted()
                    val wanted = when {
                        checking -> total
                        wantedNow > 0L -> wantedNow
                        !status.hasMetadata() -> total
                        else -> 0L
                    }
                    val checkedProgress = runCatching {
                        status.progress().toDouble()
                    }.getOrNull()
                        ?.takeIf { it.isFinite() }
                        ?.coerceIn(0.0, 1.0)
                        ?: 0.0
                    val done = if (checking) {
                        (checkedProgress * total).toLong().coerceIn(0L, total)
                    } else {
                        status.totalWantedDone().coerceIn(0L, wanted)
                    }
                    val progress = when {
                        checking -> checkedProgress
                        wanted > 0L -> done.toDouble() / wanted
                        else -> 0.0
                    }
                    val finishedNow = !checking && wanted > 0L && done >= wanted
                    item.put("name", status.name().ifBlank { current.name })
                    item.put("progress", progress)
                    item.put("size", total)
                    item.put("wantedSize", wanted)
                    item.put("done", done)
                    val payloadRate = status.downloadPayloadRate().toLong()
                    val networkRate = status.downloadRate().toLong()
                    item.put(
                        "downloadRate",
                        if (payloadRate > 0L) payloadRate else networkRate
                    )
                    item.put("uploadRate", status.uploadPayloadRate().toLong())
                    item.put("peers", status.numPeers())
                    item.put("seeds", status.numSeeds())
                    item.put("state", if (current.detached) "detached" else stateName)
                    item.put("metadata", status.hasMetadata() || current.files.isNotEmpty())
                    item.put("finished", finishedNow)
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

            val (freeSpace, totalSpace) = storageSpace()
            return JSONObject()
                .put("running", started)
                .put("savePath", savePath)
                .put("freeSpace", freeSpace)
                .put("totalSpace", totalSpace)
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

    private fun filesJson(files: List<StoredFile>, progress: LongArray?): JSONArray {
        val array = JSONArray()
        files.forEach { file ->
            val done = progress?.getOrNull(file.index)
                ?.coerceIn(0L, file.size)
                ?: 0L
            array.put(
                JSONObject()
                    .put("path", file.path)
                    .put("size", file.size)
                    .put("index", file.index)
                    .put("wanted", file.wanted)
                    .put("done", done)
                    .put(
                        "progress",
                        if (file.size > 0L) done.toDouble() / file.size else 0.0
                    )
            )
        }
        return array
    }

    private fun hydrate(entry: StoredTorrent): StoredTorrent {
        if (entry.torrentPath.isBlank()) return entry
        val file = File(entry.torrentPath)
        if (!file.isFile) return entry
        val info = runCatching { TorrentInfo(file) }.getOrNull() ?: return entry
        return entry.copy(
            name = info.name().ifBlank { entry.name },
            files = mergeFiles(entry.files, filesFromInfo(info))
        )
    }

    private fun filesFromInfo(info: TorrentInfo): List<StoredFile> {
        val storage = runCatching { info.files() }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until storage.numFiles()) {
                if (runCatching { storage.padFileAt(index) }.getOrDefault(false)) continue
                val path = runCatching { storage.filePath(index) }.getOrDefault("")
                if (path.isBlank()) continue
                add(
                    StoredFile(
                        path = path,
                        size = runCatching { storage.fileSize(index) }.getOrDefault(0L),
                        index = index
                    )
                )
            }
        }
    }

    private fun mergeFiles(
        old: List<StoredFile>,
        fresh: List<StoredFile>
    ): List<StoredFile> {
        if (fresh.isEmpty()) return old
        val byIndex = old.filter { it.index >= 0 }.associateBy { it.index }
        val byPath = old.associateBy { it.path }
        return fresh.map { file ->
            val previous = byPath[file.path] ?: byIndex[file.index]
            if (previous == null) file else file.copy(wanted = previous.wanted)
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
                if (info == null) {
                    throw IllegalStateException("Не удалось прочитать .torrent-файл")
                }
                var current = entry
                val files = mergeFiles(current.files, filesFromInfo(info))
                if (files.isNotEmpty() && files != current.files) {
                    current = current.copy(files = files)
                    entries[current.hash] = current
                    persist()
                }
                addTorrentData(data, target, current, info)
                appliedPriorities[current.hash] = wantedSignature(current.files)
            } else {
                if (entry.magnet.isBlank()) {
                    throw IllegalStateException("Файл .torrent не найден")
                }
                val params = AddTorrentParams.parseMagnetUri(entry.magnet)
                params.savePath = target
                var flags = params.flags
                    .and_(TorrentFlags.AUTO_MANAGED.inv())
                    .and_(TorrentFlags.PAUSED.inv())
                if (entry.paused) flags = flags.or_(TorrentFlags.PAUSED)
                params.flags = flags
                session.swig().async_add_torrent(params.swig())
            }
            if (entry.paused) handle(entry.hash)?.let(::pauseHandle)
        } catch (error: Throwable) {
            this.error = error.message ?: error.javaClass.simpleName
        }
    }

    private fun addTorrentData(
        data: ByteArray,
        target: String,
        entry: StoredTorrent,
        info: TorrentInfo
    ) {
        val node = BDecodeNode.bdecode(data).swig()
        val ec = error_code()
        val params = AddTorrentParams(add_torrent_params.load_torrent_parsed(node, ec))
        if (ec.value() != 0) {
            throw IllegalArgumentException("Не удалось прочитать .torrent: ${ec.message()}")
        }

        params.savePath = target
        var flags = params.flags
            .and_(TorrentFlags.AUTO_MANAGED.inv())
            .and_(TorrentFlags.PAUSED.inv())
        if (entry.paused) flags = flags.or_(TorrentFlags.PAUSED)
        params.flags = flags

        val priorities = prioritiesFor(info, entry.files)
        if (priorities.isNotEmpty()) params.filePriorities(priorities)

        session.swig().async_add_torrent(params.swig())
    }

    private fun pauseHandle(handle: TorrentHandle) {
        runCatching { handle.unsetFlags(TorrentFlags.AUTO_MANAGED) }
        runCatching { handle.pause() }
    }

    private fun applyPriorities(handle: TorrentHandle, entry: StoredTorrent) {
        val info = runCatching { handle.torrentFile() }.getOrNull() ?: return
        val priorities = prioritiesFor(info, entry.files)
        if (priorities.isEmpty()) return
        runCatching { handle.prioritizeFiles(priorities) }
        appliedPriorities[entry.hash] = wantedSignature(entry.files)
    }

    private fun prioritiesFor(info: TorrentInfo, files: List<StoredFile>): Array<Priority> {
        val count = info.numFiles()
        if (count <= 0) return emptyArray()
        val priorities = Priority.array(Priority.DEFAULT, count)
        val storage = runCatching { info.files() }.getOrNull()
        if (storage != null) {
            for (index in 0 until storage.numFiles()) {
                if (runCatching { storage.padFileAt(index) }.getOrDefault(false)) {
                    priorities[index] = Priority.IGNORE
                }
            }
        }
        files.forEach { file ->
            if (file.index in priorities.indices) {
                priorities[file.index] = if (file.wanted) Priority.DEFAULT else Priority.IGNORE
            }
        }
        return priorities
    }

    private fun wantedSignature(files: List<StoredFile>): String =
        files.joinToString(",") { "${it.index}:${if (it.wanted) 1 else 0}" }

    private fun storageSpace(): Pair<Long, Long> {
        val path = savePath.ifBlank { appContext.filesDir.absolutePath }
        val stats = runCatching { StatFs(path) }.getOrNull() ?: return 0L to 0L
        return stats.availableBytes to stats.totalBytes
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
        trackerUrls.remove(hash)
        val cached = handles.remove(hash)
        val handle = cached ?: runCatching { session.find(Sha1Hash.parseHex(hash)) }.getOrNull()
        if (handle != null) runCatching { session.remove(handle) }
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

    private fun handle(hash: String): TorrentHandle? = synchronized(lock) {
        handles[hash]?.let { return@synchronized it }
        val found = runCatching { session.find(Sha1Hash.parseHex(hash)) }.getOrNull()
        if (found != null) handles[hash] = found
        found
    }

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
        statusCache = null
    }

    private companion object {
        const val STATUS_CACHE_MS = 3_000L
    }
}
