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
import org.libtorrent4j.FileStorage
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
import org.libtorrent4j.swig.bitfield
import org.libtorrent4j.swig.byte_vector
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class TorrentEngine(context: Context) {

    private val appContext = context.applicationContext
    private val store = TorrentStore(appContext)
    private val resumeStore = TorrentResumeStore(appContext)
    private val resumeSaveLock = Any()
    private var resumeExecutor: ScheduledExecutorService? = null
    private var stopping = false
    private val torrentFiles = File(appContext.filesDir, "torrents")
    private val session = SessionManager()
    private val lock = Any()

    private var started = false
    @Volatile private var starting = false
    private var error: String = ""
    @Volatile private var savePath: String = ""
    private var runtimeWarning: String = ""
    private var needsPermission = false
    var onStorageLost: (() -> Unit)? = null
    private var finishedRingtone: Ringtone? = null
    private var lastFinishedSoundAt = 0L
    private val handles = LinkedHashMap<String, TorrentHandle>()
    private val trackerUrls = HashMap<String, List<String>>()
    private var statusCache: Pair<Long, String>? = null
    private var libraryCache: Pair<Long, String>? = null
    private val entries = LinkedHashMap<String, StoredTorrent>()
    private val appliedPriorities = HashMap<String, String>()
    private val streamCache = HashMap<String, StreamFile>()
    private val activeStreams = HashMap<String, Int>()
    private val steeredPieces = HashMap<String, Int>()

    private val finishedListener = object : AlertListener {
        override fun types(): IntArray = intArrayOf(AlertType.TORRENT_FINISHED.swig())

        override fun alert(alert: Alert<*>) {
            playFinishedSound()
            val hash = (alert as? TorrentAlert<*>)
                ?.handle()
                ?.let { handle -> runCatching { handle.infoHash().toHex() }.getOrNull() }
            if (hash != null) requestResumeSave(hash)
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
            requestResumeSave(hash)
        }
    }

    init {
        store.load().forEach { entries[it.hash] = hydrate(it) }
    }

    fun start() {
        synchronized(lock) {
            if (started) return
            stopping = false
            starting = true
            needsPermission = !TorrentStorage.hasPermission(appContext)

            val location = runCatching { TorrentStorage.resolve(appContext) }.getOrElse { failure ->
                error = failure.message ?: failure.javaClass.simpleName
                savePath = ""
                runtimeWarning = ""
                starting = false
                return
            }
            savePath = location.directory.absolutePath
            runtimeWarning = ""
            needsPermission = false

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
                streamCache.clear()
                activeStreams.clear()
                steeredPieces.clear()
                session.addListener(finishedListener)
                session.addListener(metadataListener)
                invalidateStatusCaches()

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
                startResumeSaver()
                checkStorage()
            } catch (error: Throwable) {
                this.error = error.message ?: error.javaClass.simpleName
                started = false
                stopping = false
                resumeExecutor?.shutdownNow()
                resumeExecutor = null
                runCatching { session.stop() }
            } finally {
                starting = false
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            if (!started || stopping) return
            stopping = true
        }

        val executor = synchronized(lock) {
            resumeExecutor.also { resumeExecutor = null }
        }
        executor?.shutdownNow()
        val flushResume = synchronized(lock) { runtimeWarning != STORAGE_LOST_WARNING }
        saveAllResumeData(flush = flushResume)

        synchronized(lock) {
            if (!started) {
                stopping = false
                return
            }
            persist()
            started = false
            stopping = false
            runtimeWarning = ""
            session.removeListener(finishedListener)
            session.removeListener(metadataListener)
            runCatching { session.stop() }
            handles.clear()
            trackerUrls.clear()
            streamCache.clear()
            activeStreams.clear()
            steeredPieces.clear()
            invalidateStatusCaches()
        }
    }

    fun isRunning(): Boolean = synchronized(lock) { started }

    fun errorMessage(): String = synchronized(lock) { error }

    fun reopenNetwork() {
        synchronized(lock) {
            if (!started || stopping) return
            invalidateStatusCaches()
        }
        runCatching { session.reopenNetworkSockets() }
        runCatching {
            if (!session.isDhtRunning()) session.startDht()
        }
    }

    fun onStorageChanged() {
        checkStorage()
    }

    fun add(magnet: String): String = addLink(magnet, autoStart = false)

    fun replaceWith(hash: String, magnet: String): String {
        val link = magnet.trim()
        if (!link.startsWith("magnet:?", ignoreCase = true)) {
            throw IllegalArgumentException("Нужна magnet-ссылка")
        }
        val parsed = AddTorrentParams.parseMagnetUri(link)
        val newHash = parsed.infoHashes.best.toHex()
        val (oldHash, existing) = synchronized(lock) {
            if (!started) throw IllegalStateException("Торрент-движок не запущен")
            val oldHash = entries.keys.firstOrNull { it.equals(hash, ignoreCase = true) }
                ?: throw IllegalArgumentException("Торрент не найден")
            val entry = entries.getValue(oldHash)
            requireStorage(entry.savePath.ifBlank { savePath })
            if (newHash.equals(oldHash, ignoreCase = true)) {
                throw IllegalArgumentException("Это та же раздача")
            }
            oldHash to entries[newHash]
        }
        deleteAll(oldHash)
        if (existing != null) {
            if (!existing.finished && (existing.paused || existing.detached || existing.awaitingSelection)) {
                resume(existing.hash)
            }
            return existing.hash
        }
        return addLink(link, autoStart = true)
    }

    private fun addLink(magnet: String, autoStart: Boolean): String {
        val link = magnet.trim()
        if (!link.startsWith("magnet:?", ignoreCase = true) &&
            !link.matches(Regex("(?i)[a-f0-9]{40}"))
        ) {
            throw IllegalArgumentException("Нужна magnet-ссылка или info hash")
        }

        synchronized(lock) {
            if (!started) throw IllegalStateException("Торрент-движок не запущен")
            requireStorage(savePath)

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
                        paused = !autoStart,
                        detached = false,
                        awaitingSelection = !autoStart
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
                awaitingSelection = !autoStart
            )
            entries[hash] = entry
            persist()
            addToSession(entry)
            return hash
        }
    }

    fun alternativeTarget(hash: String): AlternativeTarget? {
        synchronized(lock) {
            val key = entries.keys.firstOrNull { it.equals(hash, ignoreCase = true) } ?: return null
            return targetFor(entries.getValue(key))
        }
    }

    fun alternativeTargets(): List<AlternativeTarget> {
        synchronized(lock) {
            return entries.values.mapNotNull { targetFor(it) }
        }
    }

    private fun targetFor(entry: StoredTorrent): AlternativeTarget? {
        if (entry.detached) return null
        val handle = handle(entry.hash)
        val status = runCatching { handle?.status() }.getOrNull()
        val fallbackSize = entry.files.sumOf { it.size }
        val hasMetadata = status?.hasMetadata() ?: entry.files.isNotEmpty()
        val total = if (status != null && status.hasMetadata()) {
            status.total().takeIf { it > 0L } ?: fallbackSize
        } else {
            fallbackSize
        }
        val wanted = if (status != null && status.hasMetadata()) {
            status.totalWanted().takeIf { it > 0L } ?: total
        } else {
            fallbackSize
        }
        val done = if (status != null) status.totalWantedDone().coerceAtLeast(0L) else 0L
        val stateName = status?.state()?.name?.lowercase(Locale.ROOT) ?: fallbackState(entry)
        val payloadRate = status?.downloadPayloadRate()?.toLong() ?: 0L
        val networkRate = status?.downloadRate()?.toLong() ?: 0L
        val rate = if (payloadRate > 0L) payloadRate else networkRate
        val name = status?.name()?.takeIf { it.isNotBlank() } ?: entry.name
        val finishedNow = entry.finished ||
            (status?.isFinished() ?: false) ||
            (wanted > 0L && done >= wanted)
        return AlternativeTarget(
            hash = entry.hash,
            name = name,
            size = wanted.takeIf { it > 0L } ?: total,
            done = done,
            downloadRate = rate,
            seeders = status?.numSeeds() ?: 0,
            peers = status?.numPeers() ?: 0,
            state = stateName,
            paused = entry.paused || stateName == "paused",
            detached = entry.detached,
            finished = finishedNow,
            metadata = hasMetadata,
            files = entry.files.map { it.path }
        )
    }

    fun addTorrentFile(data: ByteArray, fileName: String): String {
        if (data.isEmpty()) throw IllegalArgumentException("Пустой .torrent-файл")

        val info = runCatching { TorrentInfo(data) }.getOrElse {
            throw IllegalArgumentException("Не удалось прочитать .torrent-файл")
        }

        synchronized(lock) {
            if (!started) throw IllegalStateException("Торрент-движок не запущен")
            requireStorage(savePath)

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
            requestResumeSave(hash)
        }
    }

    fun resume(hash: String) {
        synchronized(lock) {
            val entry = entries[hash] ?: return
            if (started) requireStorage(entry.savePath.ifBlank { savePath })
            val updated = entry.copy(
                paused = false,
                detached = false,
                awaitingSelection = false
            )
            entries[hash] = updated
            persist()

            if (!started) return
            val target = updated.savePath.ifBlank { savePath }
            val handle = handle(hash)
            if (handle != null && updated.files.isNotEmpty() && !hasWantedFiles(updated, target)) {
                removeHandle(hash)
                appliedPriorities.remove(hash)
                resumeStore.delete(hash)
                addToSession(updated)
            } else if (handle == null) {
                addToSession(updated)
            } else {
                applyPriorities(handle, updated)
                handle.resume()
            }
            requestResumeSave(hash)
        }
    }

    fun selectFiles(hash: String, indexes: Set<Int>, start: Boolean) {
        synchronized(lock) {
            val entry = entries[hash] ?: throw IllegalArgumentException("Торрент не найден")
            if (entry.files.isEmpty()) {
                throw IllegalArgumentException("Файлы ещё не известны")
            }
            if (start) requireStorage(entry.savePath.ifBlank { savePath })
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
            requestResumeSave(hash)
        }
    }

    fun remove(hash: String) {
        synchronized(lock) {
            removeHandle(hash)
            appliedPriorities.remove(hash)
            resumeStore.delete(hash)
            entries.remove(hash)?.let { entry ->
                deleteSavedTorrent(entry.torrentPath)
            }
            persist()
        }
    }

    fun deleteFiles(hash: String) {
        val entry = synchronized(lock) {
            val current = entries[hash] ?: return
            val handle = removeHandle(hash)
            appliedPriorities.remove(hash)
            resumeStore.delete(hash)
            val updated = current.copy(paused = true, detached = true, finished = false)
            entries[hash] = updated
            persist()
            Triple(current, updated, handle)
        }
        awaitHandleRemoved(entry.third)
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
        val removed = synchronized(lock) {
            val current = entries.remove(hash) ?: return
            val handle = removeHandle(hash)
            appliedPriorities.remove(hash)
            resumeStore.delete(hash)
            deleteSavedTorrent(current.torrentPath)
            persist()
            current to handle
        }
        awaitHandleRemoved(removed.second)
        deleteStoredFiles(removed.first)
    }

    fun statusJson(includeFiles: Boolean = false): String {
        if (starting) return startingStatusJson(includeFiles)
        return synchronized(lock) {
            val now = System.currentTimeMillis()
            val cached = if (includeFiles) libraryCache else statusCache
            if (cached != null && now - cached.first < STATUS_CACHE_MS) return cached.second
            val json = buildStatusJson(includeFiles)
            if (includeFiles) {
                libraryCache = now to json
            } else {
                statusCache = now to json
            }
            json
        }
    }

    private fun startingStatusJson(includeFiles: Boolean): String {
        val (freeSpace, totalSpace) = storageSpace()
        val torrents = JSONArray()
        store.load().forEach { current ->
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
                .put("trackers", JSONArray())
                .put("error", "")
            if (includeFiles) item.put("files", filesJson(current.files, null))
            torrents.put(item)
        }
        return JSONObject()
            .put("running", true)
            .put("savePath", savePath)
            .put("freeSpace", freeSpace)
            .put("totalSpace", totalSpace)
            .put("warning", runtimeWarning)
            .put("needsStoragePermission", needsPermission)
            .put("dhtRunning", false)
            .put("dhtNodes", 0)
            .put("error", "")
            .put("torrents", torrents)
            .toString()
    }

    fun prepareStream(hash: String, fileIndex: Int): StreamFile? {
        synchronized(lock) {
            if (!started) return null
            val entry = entries[hash] ?: return null
            val target = entry.savePath.ifBlank { savePath }
            if (!TorrentStorage.isExternalPath(target)) return null
            if (!TorrentStorage.available(appContext, target)) {
                runtimeWarning = STORAGE_LOST_WARNING
                invalidateStatusCaches()
                return null
            }
            val handle = handle(hash) ?: return null
            val stream = resolveStreamFile(entry, handle, fileIndex) ?: return null

            val files = if (entry.files.any { it.index == fileIndex }) {
                entry.files.map { file ->
                    if (file.index == fileIndex) file.copy(wanted = true) else file
                }
            } else {
                entry.files + StoredFile(stream.relativePath, stream.size, fileIndex)
            }
            val updated = entry.copy(
                files = files,
                detached = false,
                awaitingSelection = false
            )
            if (updated != entry) {
                entries[hash] = updated
                persist()
            }

            applyPriorities(handle, updated)

            val key = streamKey(hash, fileIndex)
            streamCache[key] = stream
            return stream
        }
    }

    fun streamAvailable(hash: String, fileIndex: Int, offset: Long): Long {
        val key = streamKey(hash, fileIndex)
        val stream = synchronized(lock) { streamCache[key] } ?: resolveStreamFile(hash, fileIndex) ?: return 0L
        if (offset < 0L || offset >= stream.size) return 0L
        val handle = handle(hash) ?: return 0L
        val status = runCatching { handle.status(TorrentHandle.QUERY_PIECES) }.getOrNull() ?: return 0L
        val pieces = runCatching { status.pieces() }.getOrNull() ?: return 0L
        val count = runCatching { pieces.size() }.getOrDefault(0)
        if (count <= 0) return 0L

        val startPiece = ((stream.fileOffset + offset) / stream.pieceLength).toInt()
        val lastPiece = ((stream.fileOffset + stream.size - 1L) / stream.pieceLength).toInt()
        var piece = startPiece
        while (piece <= lastPiece && piece < count && pieces.getBit(piece)) piece++
        val end = minOf(stream.fileOffset + stream.size, piece.toLong() * stream.pieceLength)
        return (end - (stream.fileOffset + offset)).coerceAtLeast(0L)
    }

    fun steerStream(hash: String, fileIndex: Int, offset: Long) {
        val key = streamKey(hash, fileIndex)
        val stream = synchronized(lock) { streamCache[key] } ?: resolveStreamFile(hash, fileIndex) ?: return
        if (offset < 0L || offset >= stream.size) return
        val piece = ((stream.fileOffset + offset) / stream.pieceLength).toInt()
        synchronized(lock) {
            if (steeredPieces[key] == piece) return
        }
        val applied = handle(hash)?.let { handle ->
            runCatching { handle.setSequentialRange(piece) }.isSuccess
        } ?: false
        if (applied) {
            synchronized(lock) { steeredPieces[key] = piece }
        }
    }

    fun awaitStreamBytes(
        hash: String,
        fileIndex: Int,
        offset: Long,
        minBytes: Long,
        timeoutMs: Long
    ): Long {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val available = streamAvailable(hash, fileIndex, offset)
            if (available >= minBytes) return available
            try {
                Thread.sleep(STREAM_POLL_MS)
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                return available
            }
        }
        return streamAvailable(hash, fileIndex, offset)
    }

    fun streamOpened(hash: String, fileIndex: Int, offset: Long) {
        val key = streamKey(hash, fileIndex)
        synchronized(lock) {
            activeStreams[key] = (activeStreams[key] ?: 0) + 1
        }
        val stream = synchronized(lock) { streamCache[key] } ?: resolveStreamFile(hash, fileIndex) ?: return
        val handle = handle(hash) ?: return
        val piece = ((stream.fileOffset + offset.coerceIn(0L, stream.size - 1L)) / stream.pieceLength).toInt()
        runCatching { handle.unsetFlags(TorrentFlags.AUTO_MANAGED) }
        runCatching { handle.resume() }
        runCatching { handle.setSequentialRange(piece) }
        synchronized(lock) {
            steeredPieces[key] = piece
            entries[hash]?.let { entry ->
                val updated = entry.copy(
                    paused = false,
                    detached = false,
                    awaitingSelection = false
                )
                if (updated != entry) {
                    entries[hash] = updated
                    persist()
                }
            }
        }
    }

    fun streamClosed(hash: String, fileIndex: Int) {
        val key = streamKey(hash, fileIndex)
        val clear = synchronized(lock) {
            val count = activeStreams[key] ?: 0
            if (count <= 1) {
                activeStreams.remove(key)
            } else {
                activeStreams[key] = count - 1
            }
            activeStreams.keys.none { it.startsWith("$hash:") }
        }
        if (!clear) return

        handle(hash)?.let { handle ->
            runCatching { handle.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD) }
        }
        synchronized(lock) {
            steeredPieces.keys.removeAll { it.startsWith("$hash:") }
        }
    }

    private fun resolveStreamFile(hash: String, fileIndex: Int): StreamFile? {
        synchronized(lock) {
            val entry = entries[hash] ?: return null
            val handle = handle(hash) ?: return null
            val stream = resolveStreamFile(entry, handle, fileIndex) ?: return null
            streamCache[streamKey(hash, fileIndex)] = stream
            return stream
        }
    }

    private fun resolveStreamFile(
        entry: StoredTorrent,
        handle: TorrentHandle,
        fileIndex: Int
    ): StreamFile? {
        val info = runCatching { handle.torrentFile() }.getOrNull() ?: return null
        val storage = runCatching { info.files() }.getOrNull() ?: return null
        if (fileIndex !in 0 until storage.numFiles()) return null
        if (runCatching { storage.padFileAt(fileIndex) }.getOrDefault(false)) return null
        val size = runCatching { storage.fileSize(fileIndex) }.getOrDefault(0L)
        val relative = runCatching { storage.filePath(fileIndex) }.getOrDefault("")
        if (size <= 0L || relative.isBlank()) return null
        val fileOffset = runCatching { storage.fileOffset(fileIndex) }.getOrDefault(0L)
        val pieceLength = info.pieceLength().coerceAtLeast(1)
        return StreamFile(
            hash = entry.hash,
            index = fileIndex,
            relativePath = relative,
            file = File(entry.savePath.ifBlank { savePath }, relative),
            size = size,
            fileOffset = fileOffset,
            firstPiece = (fileOffset / pieceLength).toInt(),
            pieceLength = pieceLength
        )
    }

    private fun streamKey(hash: String, fileIndex: Int): String = "$hash:$fileIndex"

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

            val (freeSpace, totalSpace) = if (started) storageSpace() else 0L to 0L
            return JSONObject()
                .put("running", started)
                .put("savePath", savePath)
                .put("freeSpace", freeSpace)
                .put("totalSpace", totalSpace)
                .put("warning", runtimeWarning)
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
            if (!TorrentStorage.isExternalPath(target)) {
                if (!entry.paused) {
                    entries[entry.hash] = entry.copy(paused = true)
                    persist()
                }
                return
            }
            val blocked = storageBlockReason(target)
            if (blocked != null) {
                runtimeWarning = blocked
                invalidateStatusCaches()
                if (!entry.paused) {
                    entries[entry.hash] = entry.copy(paused = true)
                    persist()
                }
                return
            }
            val resume = loadResume(entry, target)
            if (resume.params != null) {
                addFromResume(entry, resume.params, target)
                appliedPriorities[entry.hash] = wantedSignature(entry.files)
            } else {
                addWithTorrentFileOrMagnet(entry, target, resume.skipCheck)
            }
            if (entry.paused) handle(entry.hash)?.let(::pauseHandle)
        } catch (error: Throwable) {
            this.error = error.message ?: error.javaClass.simpleName
        }
    }

    private fun addWithTorrentFileOrMagnet(
        entry: StoredTorrent,
        target: String,
        skipCheck: Boolean
    ) {
        val torrentFile = entry.torrentPath.takeIf { it.isNotBlank() }?.let(::File)
        val data = torrentFile?.takeIf { it.isFile }?.readBytes()
        if (data != null) {
            val info = runCatching { TorrentInfo(data) }.getOrNull()
                ?: throw IllegalStateException("Не удалось прочитать .torrent-файл")
            var current = entry
            val files = mergeFiles(current.files, filesFromInfo(info))
            if (files.isNotEmpty() && files != current.files) {
                current = current.copy(files = files)
                entries[current.hash] = current
                persist()
            }
            addTorrentData(data, target, current, info, skipCheck)
            appliedPriorities[current.hash] = wantedSignature(current.files)
            return
        }

        if (entry.magnet.isBlank()) {
            throw IllegalStateException("Файл .torrent не найден")
        }
        val params = AddTorrentParams.parseMagnetUri(entry.magnet)
        params.savePath = target
        applyAddFlags(params, entry, skipCheck)
        session.swig().async_add_torrent(params.swig())
    }

    private fun loadResume(entry: StoredTorrent, target: String): ResumeLoad {
        val skipCheck = !hasWantedFiles(entry, target)
        val data = resumeStore.load(entry.hash)
            ?: return ResumeLoad(null, skipCheck)
        val params = runCatching {
            val ec = error_code()
            val decoded = libtorrent.read_resume_data_ex(byte_vector(data), ec)
            if (ec.value() != 0) null else AddTorrentParams(decoded)
        }.getOrNull() ?: return ResumeLoad(null, skipCheck)

        val hashes = params.infoHashes
        val hash = runCatching {
            if (hashes.hasV1()) hashes.getV1().toHex() else hashes.getBest().toHex()
        }.getOrNull() ?: return ResumeLoad(null, skipCheck)
        if (!hash.equals(entry.hash, ignoreCase = true)) return ResumeLoad(null, skipCheck)
        if (!samePath(params.savePath, target)) return ResumeLoad(null, skipCheck)
        if (!filesPresent(entry, target, params)) return ResumeLoad(null, skipCheck)
        if (isFruitlessCheck(params)) {
            resumeStore.delete(entry.hash)
            return ResumeLoad(null, true)
        }
        return ResumeLoad(params, false)
    }

    private fun isFruitlessCheck(params: AddTorrentParams): Boolean {
        val data = params.swig()
        if (data.getTotal_downloaded() > 0L) return false
        if (!data.get_unfinished_pieces().isEmpty()) return false
        val pieces = data.get_have_pieces()
        return pieces.empty() || pieces.none_set()
    }

    private fun hasWantedFiles(entry: StoredTorrent, target: String): Boolean =
        entry.files.any { it.wanted && File(target, it.path).isFile }

    private fun filesPresent(
        entry: StoredTorrent,
        target: String,
        params: AddTorrentParams
    ): Boolean {
        val wanted = entry.files.filter { it.wanted }
        if (wanted.isEmpty()) return true
        val info = torrentInfo(entry, params)
        val storage = info?.let { runCatching { it.files() }.getOrNull() }
        val pieceLength = info?.pieceLength()?.takeIf { it > 0 } ?: 0
        val have = runCatching { params.swig().get_have_pieces() }.getOrNull()
        for (file in wanted) {
            val stored = File(target, file.path)
            if (!stored.isFile) {
                if (entry.finished) return false
                val files = storage ?: return false
                val pieces = have ?: return false
                if (pieceLength <= 0) return false
                if (fileHasCompletedPieces(files, pieces, pieceLength, file)) return false
                continue
            }
            val length = stored.length()
            if (length > file.size) return false
            if (entry.finished && length != file.size) return false
        }
        return true
    }

    private fun torrentInfo(entry: StoredTorrent, params: AddTorrentParams): TorrentInfo? {
        runCatching { params.torrentInfo }.getOrNull()?.let { return it }
        val path = entry.torrentPath
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.isFile) return null
        return runCatching { TorrentInfo(file) }.getOrNull()
    }

    private fun fileHasCompletedPieces(
        storage: FileStorage,
        have: bitfield,
        pieceLength: Int,
        file: StoredFile
    ): Boolean {
        val index = fileIndex(storage, file) ?: return true
        val offset = runCatching { storage.fileOffset(index) }.getOrDefault(-1L)
        if (offset < 0L) return true
        val size = runCatching { storage.fileSize(index) }.getOrDefault(file.size)
            .takeIf { it > 0L } ?: file.size
        if (size <= 0L) return false
        val count = runCatching { have.size() }.getOrDefault(0)
        if (count <= 0) return false
        val first = (offset / pieceLength).toInt().coerceAtLeast(0)
        val last = ((offset + size - 1L) / pieceLength).toInt().coerceAtMost(count - 1)
        if (first > last) return false
        for (piece in first..last) {
            if (runCatching { have.get_bit(piece) }.getOrDefault(false)) return true
        }
        return false
    }

    private fun fileIndex(storage: FileStorage, file: StoredFile): Int? {
        val count = runCatching { storage.numFiles() }.getOrDefault(0)
        if (file.index in 0 until count) return file.index
        for (index in 0 until count) {
            val path = runCatching { storage.filePath(index) }.getOrDefault("")
            if (path == file.path) return index
        }
        return null
    }

    private fun addFromResume(
        entry: StoredTorrent,
        params: AddTorrentParams,
        target: String
    ) {
        params.savePath = target
        applyAddFlags(params, entry, skipCheck = false)

        val info = params.torrentInfo
        if (info != null && entry.files.isNotEmpty()) {
            val priorities = prioritiesFor(info, entry.files)
            if (priorities.isNotEmpty()) params.filePriorities(priorities)
        }
        session.swig().async_add_torrent(params.swig())
    }

    private fun applyAddFlags(
        params: AddTorrentParams,
        entry: StoredTorrent,
        skipCheck: Boolean
    ) {
        var flags = params.flags
            .and_(TorrentFlags.AUTO_MANAGED.inv())
            .and_(TorrentFlags.PAUSED.inv())
        if (entry.paused) flags = flags.or_(TorrentFlags.PAUSED)
        if (skipCheck) flags = flags.or_(TorrentFlags.NO_VERIFY_FILES)
        params.flags = flags
    }

    private fun samePath(left: String, right: String): Boolean {
        if (left.isBlank() || right.isBlank()) return false
        val leftPath = runCatching { File(left).canonicalPath }
            .getOrElse { File(left).absolutePath }
        val rightPath = runCatching { File(right).canonicalPath }
            .getOrElse { File(right).absolutePath }
        return leftPath == rightPath
    }

    private fun startResumeSaver() {
        val executor = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "torrent-resume").apply { isDaemon = true }
        }
        resumeExecutor = executor
        executor.scheduleWithFixedDelay(
            { saveDirtyResumeData() },
            RESUME_SAVE_INTERVAL_MS,
            RESUME_SAVE_INTERVAL_MS,
            TimeUnit.MILLISECONDS
        )
        executor.scheduleWithFixedDelay(
            { runCatching { checkStorage() } },
            STORAGE_CHECK_INTERVAL_MS,
            STORAGE_CHECK_INTERVAL_MS,
            TimeUnit.MILLISECONDS
        )
    }

    private fun requestResumeSave(hash: String) {
        val executor = synchronized(lock) { resumeExecutor } ?: return
        runCatching { executor.execute { saveResume(hash) } }
    }

    private fun saveDirtyResumeData() {
        val hashes = synchronized(lock) {
            if (!started || stopping) return
            entries.values
                .filter { !it.detached }
                .mapNotNull { entry ->
                    val handle = handle(entry.hash) ?: return@mapNotNull null
                    val dirty = runCatching { handle.needSaveResumeData() }
                        .getOrDefault(false)
                    if (dirty) entry.hash else null
                }
        }
        hashes.forEach { saveResume(it) }
    }

    private fun saveAllResumeData(flush: Boolean) {
        val hashes = synchronized(lock) {
            entries.values.filter { !it.detached }.map { it.hash }
        }
        hashes.forEach { saveResume(it, flush) }
    }

    private fun saveResume(hash: String, flush: Boolean = false) {
        synchronized(resumeSaveLock) {
            val handle = handle(hash) ?: return
            val data = runCatching {
                var flags = TorrentHandle.SAVE_INFO_DICT
                if (flush) flags = flags.or_(TorrentHandle.FLUSH_DISK_CACHE)
                val params = AddTorrentParams(handle.swig().get_resume_data(flags))
                AddTorrentParams.writeResumeDataBuf(params)
            }.getOrNull() ?: return
            if (data.isEmpty()) return
            runCatching { resumeStore.save(hash, data) }
        }
    }

    private fun addTorrentData(
        data: ByteArray,
        target: String,
        entry: StoredTorrent,
        info: TorrentInfo,
        skipCheck: Boolean
    ) {
        val node = BDecodeNode.bdecode(data).swig()
        val ec = error_code()
        val params = AddTorrentParams(add_torrent_params.load_torrent_parsed(node, ec))
        if (ec.value() != 0) {
            throw IllegalArgumentException("Не удалось прочитать .torrent: ${ec.message()}")
        }

        params.savePath = target
        applyAddFlags(params, entry, skipCheck)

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

    private fun checkStorage() {
        val paused = ArrayList<String>()
        var lostNow = false
        synchronized(lock) {
            if (!started || stopping) return
            val targets = buildSet {
                if (savePath.isNotBlank()) add(savePath)
                entries.values.forEach { entry ->
                    if (!entry.detached) {
                        val target = entry.savePath.ifBlank { savePath }
                        if (TorrentStorage.isExternalPath(target)) add(target)
                    }
                }
            }.filter { it.isNotBlank() }

            val blocked = LinkedHashMap<String, String>()
            targets.forEach { target ->
                storageBlockReason(target)?.let { reason -> blocked[target] = reason }
            }

            val nextWarning = when {
                blocked.values.any { it == STORAGE_LOST_WARNING } -> STORAGE_LOST_WARNING
                blocked.isNotEmpty() -> LOW_SPACE_WARNING
                else -> ""
            }
            val warningChanged = nextWarning != runtimeWarning
            lostNow = nextWarning == STORAGE_LOST_WARNING &&
                runtimeWarning != STORAGE_LOST_WARNING
            runtimeWarning = nextWarning

            entries.values.toList().forEach { entry ->
                if (entry.detached || entry.paused) return@forEach
                val target = entry.savePath.ifBlank { savePath }
                if (target in blocked) {
                    entries[entry.hash] = entry.copy(paused = true)
                    paused += entry.hash
                }
            }

            if (paused.isNotEmpty()) {
                persist()
            } else if (warningChanged) {
                invalidateStatusCaches()
            }
        }
        paused.forEach { hash -> handle(hash)?.let(::pauseHandle) }
        if (lostNow) runCatching { onStorageLost?.invoke() }
    }

    private fun storageBlockReason(target: String): String? {
        if (!TorrentStorage.available(appContext, target)) return STORAGE_LOST_WARNING
        val free = runCatching { StatFs(target).availableBytes }.getOrDefault(Long.MAX_VALUE)
        return if (free < MIN_FREE_BYTES) LOW_SPACE_WARNING else null
    }

    private fun requireStorage(target: String) {
        if (!TorrentStorage.isExternalPath(target)) {
            throw IllegalStateException(INTERNAL_STORAGE_DISABLED)
        }
        val reason = storageBlockReason(target) ?: return
        runtimeWarning = reason
        invalidateStatusCaches()
        throw IllegalStateException(reason)
    }

    private fun storageSpace(): Pair<Long, Long> {
        val path = savePath.ifBlank { appContext.filesDir.absolutePath }
        val stats = runCatching { StatFs(path) }.getOrNull() ?: return 0L to 0L
        return stats.availableBytes to stats.totalBytes
    }

    private fun deleteStoredFiles(entry: StoredTorrent) {
        val fallback = savePath.ifBlank { appContext.filesDir.absolutePath }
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

    private fun removeHandle(hash: String): TorrentHandle? {
        trackerUrls.remove(hash)
        val cached = handles.remove(hash)
        val handle = cached ?: runCatching { session.find(Sha1Hash.parseHex(hash)) }.getOrNull()
        if (handle != null) {
            runCatching { handle.unsetFlags(TorrentFlags.AUTO_MANAGED) }
            runCatching { handle.pause() }
            runCatching { session.remove(handle) }
        }
        return handle
    }

    private fun awaitHandleRemoved(handle: TorrentHandle?) {
        if (handle == null) return
        val deadline = System.currentTimeMillis() + REMOVE_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            val active = runCatching { handle.isValid() && handle.inSession() }
                .getOrDefault(false)
            if (!active) return
            try {
                Thread.sleep(REMOVE_POLL_MS)
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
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

    private fun invalidateStatusCaches() {
        statusCache = null
        libraryCache = null
    }

    private fun persist() {
        store.save(entries.values)
        invalidateStatusCaches()
    }

    private data class ResumeLoad(
        val params: AddTorrentParams?,
        val skipCheck: Boolean
    )

    private companion object {
        const val STATUS_CACHE_MS = 3_000L
        const val REMOVE_TIMEOUT_MS = 5_000L
        const val REMOVE_POLL_MS = 25L
        const val STREAM_POLL_MS = 300L
        const val RESUME_SAVE_INTERVAL_MS = 30_000L
        const val STORAGE_CHECK_INTERVAL_MS = 3_000L
        const val MIN_FREE_BYTES = 512L * 1024L * 1024L
        const val STORAGE_LOST_WARNING =
            "Накопитель отключён — загрузки приостановлены."
        const val INTERNAL_STORAGE_DISABLED =
            "Загрузки во внутреннюю память отключены. Подключите внешний накопитель."
        const val LOW_SPACE_WARNING =
            "Мало свободного места на накопителе — загрузки приостановлены."
    }
}
