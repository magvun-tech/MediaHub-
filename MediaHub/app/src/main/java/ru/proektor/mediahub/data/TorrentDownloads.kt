package ru.proektor.mediahub.data

import android.content.Context
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import ru.proektor.torrentplugin.api.TorrentPluginContract
import java.io.File

object TorrentDownloads {

    data class Part(
        val path: String,
        val title: String,
        val size: Long,
        val duration: Long,
        val present: Boolean,
        val done: Long = 0L,
        val progress: Double = 0.0,
        val index: Int = -1
    )

    data class DiskEntry(
        val path: String,
        val title: String,
        val directory: Boolean,
        val size: Long,
        val modified: Long,
        val videoCount: Int,
        val episodeCount: Int,
        val seasonCount: Int,
        val duration: Long,
        val parts: List<Part>
    )

    data class TorrentFile(
        val path: String,
        val size: Long,
        val index: Int = -1,
        val wanted: Boolean = true,
        val done: Long = 0L,
        val progress: Double = 0.0
    )

    data class TorrentRecord(
        val hash: String,
        val name: String,
        val savePath: String,
        val files: List<TorrentFile>,
        val metadata: Boolean,
        val paused: Boolean,
        val detached: Boolean,
        val finished: Boolean,
        val awaitingSelection: Boolean,
        val progress: Double,
        val size: Long,
        val wantedSize: Long,
        val wantedFiles: Int,
        val done: Long,
        val addedAt: Long,
        val downloadRate: Long,
        val peers: Int,
        val seeds: Int,
        val state: String,
        val error: String
    )

    enum class State {
        DOWNLOADING,
        PAUSED,
        CHECKING,
        METADATA,
        READY,
        DETACHED,
        FILE_ONLY,
        MISSING_FILES,
        ERROR,
        WAITING
    }

    data class Item(
        val key: String,
        val hash: String?,
        val title: String,
        val path: String,
        val directory: Boolean,
        val size: Long,
        val wantedSize: Long,
        val wantedFiles: Int,
        val presentSize: Long,
        val done: Long,
        val modified: Long,
        val duration: Long,
        val location: String,
        val videoCount: Int,
        val episodeCount: Int,
        val seasonCount: Int,
        val state: State,
        val progress: Double,
        val downloadRate: Long,
        val peers: Int,
        val seeds: Int,
        val error: String,
        val awaitingSelection: Boolean,
        val parts: List<Part>
    )

    fun roots(
        context: Context,
        preferred: String? = null,
        records: List<TorrentRecord> = emptyList()
    ): List<File> {
        val found = LinkedHashMap<String, File>()
        fun add(file: File?) {
            if (file == null || !file.isDirectory) return
            found.putIfAbsent(file.absolutePath, file)
        }

        preferred?.takeIf { it.isNotBlank() }?.let { add(File(it)) }
        records.mapNotNull { it.savePath.takeIf { path -> path.isNotBlank() } }
            .forEach { add(File(it)) }
        candidates(context).forEach { add(it) }
        return found.values.toList()
    }

    fun mergeDisk(entries: List<DiskEntry>): List<DiskEntry> {
        val kept = ArrayList<DiskEntry>()
        entries.sortedBy { it.path.length }.forEach { entry ->
            val nested = kept.any { parent ->
                parent.directory &&
                    entry.path != parent.path &&
                    entry.path.startsWith(parent.path + File.separator)
            }
            if (!nested) kept += entry
        }
        return kept.sortedWith(
            compareByDescending<DiskEntry> { it.modified }.thenBy { it.title.lowercase() }
        )
    }

    fun scan(
        context: Context,
        folder: File,
        skipPaths: Set<String> = emptySet()
    ): List<DiskEntry> {
        val children = folder.listFiles() ?: return emptyList()
        return children.asSequence()
            .filter { !it.name.startsWith(".") }
            .filterNot { it.isFile && canonical(it) in skipPaths }
            .mapNotNull { child ->
                if (child.isDirectory) {
                    folderEntry(context, child, skipPaths)
                } else {
                    fileEntry(context, child)
                }
            }
            .sortedWith(compareByDescending<DiskEntry> { it.modified }.thenBy { it.title.lowercase() })
            .toList()
    }

    fun claimedPaths(records: List<TorrentRecord>, preferred: String?): Set<String> {
        val paths = HashSet<String>()
        records.forEach { record ->
            val savePath = record.savePath.ifBlank { preferred.orEmpty() }
            record.files.forEach { file ->
                paths += canonical(absolute(savePath, file.path))
            }
        }
        return paths
    }

    fun parseTorrents(
        json: JSONObject,
        cachedFiles: MutableMap<String, List<TorrentFile>>
    ): List<TorrentRecord> {
        val array = json.optJSONArray("torrents") ?: return emptyList()
        val fallbackSavePath = json.optString("savePath")
        val result = ArrayList<TorrentRecord>()

        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val hash = item.optString("hash")
            if (hash.isBlank()) continue

            val filesArray = item.optJSONArray("files")
            if (filesArray != null) {
                cachedFiles[hash] = readFiles(filesArray)
            }
            val files = cachedFiles[hash].orEmpty()

            result += TorrentRecord(
                hash = hash,
                name = item.optString("name").ifBlank { hash },
                savePath = item.optString("savePath").ifBlank { fallbackSavePath },
                files = files,
                metadata = item.optBoolean("metadata", files.isNotEmpty()),
                paused = item.optBoolean("paused"),
                detached = item.optBoolean("detached"),
                finished = item.optBoolean("finished"),
                awaitingSelection = item.optBoolean("awaitingSelection"),
                progress = item.optDouble("progress", 0.0).coerceIn(0.0, 1.0),
                size = item.optLong("size").takeIf { it > 0L }
                    ?: files.sumOf { it.size },
                wantedSize = item.optLong("wantedSize").takeIf { it > 0L }
                    ?: (item.optLong("size").takeIf { it > 0L }
                        ?: files.sumOf { it.size }),
                wantedFiles = item.optInt("wantedFiles", files.count { it.wanted }),
                done = item.optLong("done"),
                addedAt = item.optLong("addedAt"),
                downloadRate = item.optLong("downloadRate"),
                peers = item.optInt("peers"),
                seeds = item.optInt("seeds"),
                state = item.optString("state"),
                error = item.optString("error")
            )
        }
        return result
    }

    fun build(
        context: Context,
        records: List<TorrentRecord>,
        disk: List<DiskEntry>,
        preferred: String?
    ): List<Item> {
        val claimedFiles = HashSet<String>()
        val claimedRoots = HashSet<String>()
        val items = ArrayList<Item>()
        val volumes = FileBrowser.volumes(context)
        val locationCache = HashMap<String, String>()
        fun location(path: String): String = locationCache.getOrPut(path) {
            volumes.firstOrNull { volume ->
                path == volume.path || path.startsWith(volume.path + File.separator)
            }?.label.orEmpty()
        }

        records.forEach { record ->
            val savePath = record.savePath.ifBlank { preferred.orEmpty() }
            val expected = record.files
            if (expected.isEmpty() && record.metadata) {
                val guessed = canonical(File(savePath, record.name))
                claimedFiles += guessed
                claimedRoots += guessed
            }
            val videoFiles = expected.filter {
                FileBrowser.isPlayable(File(it.path).name)
            }

            val completed = record.finished ||
                record.state == "seeding" ||
                record.state == "finished"
            val parts = sortParts(videoFiles.map { file ->
                val actual = absolute(savePath, file.path)
                val fileProgress = if (completed && file.wanted && file.progress <= 0.0) {
                    1.0
                } else {
                    file.progress
                }
                val fileDone = file.done.takeIf { it > 0L }
                    ?: (fileProgress * file.size).toLong()
                val present = actual.isFile && fileProgress >= 1.0
                val duration = if (present) {
                    MediaDurations.get(context, actual)
                } else {
                    0L
                }
                Part(
                    path = actual.absolutePath,
                    title = prettyName(actual.nameWithoutExtension),
                    size = file.size.takeIf { it > 0L } ?: actual.length(),
                    duration = duration,
                    present = present,
                    done = fileDone,
                    progress = fileProgress,
                    index = file.index
                )
            })

            expected.forEach { claimedFiles += canonical(absolute(savePath, it.path)) }
            val root = commonRoot(parts.map { File(it.path) })
            if (root != null && canonical(root) != canonical(File(savePath))) {
                claimedRoots += canonical(root)
            } else if (expected.size > 1) {
                val parent = parts.firstOrNull()?.let { File(it.path).parentFile }
                if (parent != null && canonical(parent) != canonical(File(savePath))) {
                    claimedRoots += canonical(parent)
                }
            }

            val wanted = expected.filter { it.wanted }
            val presentFiles = wanted.count { absolute(savePath, it.path).isFile }
            val allPresent = wanted.isNotEmpty() && presentFiles == wanted.size
            val presentSize = expected.sumOf { file ->
                val actual = absolute(savePath, file.path)
                if (actual.isFile) actual.length() else 0L
            }
            val videoCount = parts.size
            val episodes = episodes(parts)
            val duration = if (
                parts.isNotEmpty() &&
                parts.all { it.present && it.duration > 0L }
            ) {
                parts.sumOf { it.duration }
            } else {
                0L
            }

            val path = when {
                parts.size > 1 -> root?.absolutePath ?: savePath
                parts.size == 1 -> parts.first().path
                else -> File(savePath, record.name).absolutePath
            }

            items += Item(
                key = "torrent:${record.hash}",
                hash = record.hash,
                title = prettyName(record.name).ifBlank {
                    parts.firstOrNull()?.title ?: record.hash
                },
                path = path,
                directory = parts.size > 1,
                size = record.size.takeIf { it > 0L } ?: expected.sumOf { it.size },
                wantedSize = record.wantedSize,
                wantedFiles = record.wantedFiles,
                presentSize = presentSize,
                done = record.done,
                modified = record.addedAt,
                duration = duration,
                location = location(savePath),
                videoCount = videoCount,
                episodeCount = episodes.size,
                seasonCount = episodes.map { it.first }.distinct().size,
                state = stateOf(record, allPresent),
                progress = record.progress,
                downloadRate = record.downloadRate,
                peers = record.peers,
                seeds = record.seeds,
                error = record.error,
                awaitingSelection = record.awaitingSelection,
                parts = parts
            )
        }

        disk.forEach { entry ->
            if (isClaimed(entry, claimedFiles, claimedRoots)) return@forEach
            items += Item(
                key = (if (entry.directory) "folder:" else "file:") + entry.path,
                hash = null,
                title = entry.title,
                path = entry.path,
                directory = entry.directory,
                size = entry.size,
                wantedSize = entry.size,
                wantedFiles = entry.videoCount,
                presentSize = entry.size,
                done = entry.size,
                modified = entry.modified,
                duration = entry.duration,
                location = location(entry.path),
                videoCount = entry.videoCount,
                episodeCount = entry.episodeCount,
                seasonCount = entry.seasonCount,
                state = State.FILE_ONLY,
                progress = 1.0,
                downloadRate = 0L,
                peers = 0,
                seeds = 0,
                error = "",
                awaitingSelection = false,
                parts = entry.parts
            )
        }

        return items.sortedWith(
            compareBy<Item> { priority(it.state) }
                .thenByDescending { it.modified }
                .thenBy { it.title.lowercase() }
        )
    }

    private fun stateOf(record: TorrentRecord, allPresent: Boolean): State {
        if (record.error.isNotBlank()) return State.ERROR
        if (record.detached) return State.DETACHED
        if (!record.metadata && record.files.isEmpty()) {
            return if (record.state == "waiting") State.WAITING else State.METADATA
        }

        val finished = record.finished || record.state == "seeding" || record.state == "finished"
        if (finished) {
            return if (record.files.isEmpty() || allPresent) State.READY else State.MISSING_FILES
        }
        if (record.state.startsWith("checking")) return State.CHECKING
        if (record.state == "downloading_metadata") return State.METADATA
        if (record.state == "downloading" && !record.paused) return State.DOWNLOADING
        if (record.paused || record.state == "paused") return State.PAUSED
        if (record.progress > 0.0) return State.DOWNLOADING
        if (record.metadata) return State.WAITING
        return State.METADATA
    }

    private fun priority(state: State): Int = when (state) {
        State.DOWNLOADING, State.METADATA, State.CHECKING -> 0
        State.PAUSED -> 1
        State.READY, State.FILE_ONLY -> 2
        State.DETACHED, State.MISSING_FILES -> 3
        State.WAITING -> 4
        State.ERROR -> 5
    }

    private fun isClaimed(
        entry: DiskEntry,
        claimedFiles: Set<String>,
        claimedRoots: Set<String>
    ): Boolean {
        val path = canonical(File(entry.path))
        if (path in claimedFiles || path in claimedRoots) return true
        if (entry.directory && claimedFiles.any { it.startsWith(path + File.separator) }) {
            return true
        }
        return claimedRoots.any { path.startsWith(it + File.separator) }
    }

    private fun readFiles(array: JSONArray): List<TorrentFile> = buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val path = item.optString("path")
            if (path.isBlank()) continue
            add(
                TorrentFile(
                    path = path,
                    size = item.optLong("size"),
                    index = item.optInt("index", -1),
                    wanted = item.optBoolean("wanted", true),
                    done = item.optLong("done"),
                    progress = item.optDouble("progress", 0.0).coerceIn(0.0, 1.0)
                )
            )
        }
    }

    private fun fileEntry(context: Context, file: File): DiskEntry? {
        if (!file.isFile || !FileBrowser.isPlayable(file.name)) return null
        val duration = MediaDurations.get(context, file)
        val parsed = parseEpisode(file.nameWithoutExtension)
        val part = Part(
            path = file.absolutePath,
            title = prettyName(file.nameWithoutExtension),
            size = file.length(),
            duration = duration,
            present = true
        )
        return DiskEntry(
            path = file.absolutePath,
            title = prettyName(file.nameWithoutExtension),
            directory = false,
            size = file.length(),
            modified = file.lastModified(),
            videoCount = 1,
            episodeCount = if (parsed != null) 1 else 0,
            seasonCount = if (parsed != null) 1 else 0,
            duration = duration,
            parts = listOf(part)
        )
    }

    private fun folderEntry(
        context: Context,
        directory: File,
        skipPaths: Set<String> = emptySet()
    ): DiskEntry? {
        val stats = Stats()
        collect(directory, 0, stats, skipPaths)
        if (stats.videos.isEmpty()) return null

        val parts = sortParts(stats.videos.map { file ->
            val duration = MediaDurations.get(context, file)
            Part(
                path = file.absolutePath,
                title = prettyName(file.nameWithoutExtension),
                size = file.length(),
                duration = duration,
                present = true
            )
        })
        val episodes = episodes(parts)
        val duration = if (parts.all { it.duration > 0L }) {
            parts.sumOf { it.duration }
        } else {
            0L
        }

        return DiskEntry(
            path = directory.absolutePath,
            title = prettyName(directory.name),
            directory = true,
            size = stats.size,
            modified = stats.modified,
            videoCount = stats.videos.size,
            episodeCount = episodes.size,
            seasonCount = episodes.map { it.first }.distinct().size,
            duration = duration,
            parts = parts
        )
    }

    private fun sortParts(parts: List<Part>): List<Part> = parts.sortedWith(
        compareBy<Part> { partOrder(it).first }
            .thenBy { partOrder(it).second }
            .thenBy { it.title.lowercase() }
    )

    private fun partOrder(part: Part): Pair<Int, Int> {
        val name = File(part.path).nameWithoutExtension
        parseEpisode(name)?.let { return it }
        leadingNumber(name)?.let { return 1 to it }
        return Int.MAX_VALUE to Int.MAX_VALUE
    }

    private fun episodes(parts: List<Part>): Set<Pair<Int, Int>> {
        val episodes = mutableSetOf<Pair<Int, Int>>()
        val numbered = mutableSetOf<Int>()
        parts.forEach { part ->
            val parsed = parseEpisode(File(part.path).nameWithoutExtension)
            if (parsed != null) {
                episodes += parsed
            } else {
                leadingNumber(File(part.path).nameWithoutExtension)?.let { numbered += it }
            }
        }
        if (episodes.isEmpty() && numbered.size >= 2) {
            numbered.forEach { episodes += 1 to it }
        }
        return episodes
    }

    private fun commonRoot(files: List<File>): File? {
        val directories = files.mapNotNull { it.parentFile }
        if (directories.isEmpty()) return null
        var candidate: File? = directories.first()
        for (directory in directories) {
            var current = candidate
            while (
                current != null &&
                directory.absolutePath != current.absolutePath &&
                !directory.absolutePath.startsWith(current.absolutePath + File.separator)
            ) {
                current = current.parentFile
            }
            candidate = current
            if (candidate == null) return null
        }
        return candidate
    }

    private fun absolute(root: String, relative: String): File =
        if (root.isBlank()) File(relative) else File(root, relative)

    private fun canonical(file: File): String =
        runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)

    private class Stats {
        var size = 0L
        var modified = 0L
        val videos = ArrayList<File>()
    }

    private fun collect(
        directory: File,
        depth: Int,
        stats: Stats,
        skipPaths: Set<String>
    ) {
        if (depth > 3 || stats.videos.size > 5000) return
        val children = directory.listFiles() ?: return
        for (child in children) {
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                collect(child, depth + 1, stats, skipPaths)
            } else {
                if (child.isFile && canonical(child) in skipPaths) continue
                stats.size += child.length()
                stats.modified = maxOf(stats.modified, child.lastModified())
                if (FileBrowser.isPlayable(child.name)) stats.videos += child
            }
        }
    }

    private fun candidates(context: Context): List<File> {
        val volumes = FileBrowser.volumes(context)
        val ordered = volumes.filterNot { it.primary } + volumes.filter { it.primary }
        val found = LinkedHashMap<String, File>()
        for (volume in ordered) {
            val appFolder = File(
                volume.path,
                "Android/data/${TorrentPluginContract.PACKAGE}/files/MediaHubTorrents"
            )
            val publicFolder = File(volume.path, "MediaHubTorrents")
            listOf(appFolder, publicFolder).forEach { directory ->
                if (directory.isDirectory) {
                    found.putIfAbsent(directory.absolutePath, directory)
                }
            }
        }

        val movies = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            "MediaHubTorrents"
        )
        if (movies.isDirectory) found.putIfAbsent(movies.absolutePath, movies)
        return found.values.toList()
    }

    private val episodePattern = Regex(
        "(?i)(?:s(\\d{1,2})[ ._-]?e(\\d{1,3})|(\\d{1,2})x(\\d{1,3})|\\bE(\\d{1,3})\\b)"
    )
    private val leadingPattern = Regex("^(\\d{1,3})(?:[ ._-]|$)")

    private fun parseEpisode(name: String): Pair<Int, Int>? {
        val match = episodePattern.find(name) ?: return null
        val season = when {
            match.groupValues[1].isNotBlank() -> match.groupValues[1].toIntOrNull()
            match.groupValues[3].isNotBlank() -> match.groupValues[3].toIntOrNull()
            else -> 1
        } ?: 1
        val episode = when {
            match.groupValues[2].isNotBlank() -> match.groupValues[2].toIntOrNull()
            match.groupValues[4].isNotBlank() -> match.groupValues[4].toIntOrNull()
            match.groupValues[5].isNotBlank() -> match.groupValues[5].toIntOrNull()
            else -> null
        } ?: return null
        return season to episode
    }

    private fun leadingNumber(name: String): Int? {
        val match = leadingPattern.find(name) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    private fun prettyName(name: String): String = name
        .replace('.', ' ')
        .replace('_', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
}
