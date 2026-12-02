package ru.proektor.mediahub.data

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import ru.proektor.mediahub.R
import ru.proektor.mediahub.util.formatSize
import ru.proektor.torrentplugin.api.TorrentPluginContract
import java.io.File
import java.io.IOException

object FileBrowser {

    data class Volume(
        val path: String,
        val label: String,
        val primary: Boolean,
        val uuid: String?
    )

    private val torrentFolder =
        "Android/data/${TorrentPluginContract.PACKAGE}/files/MediaHubTorrents"

    private val playableExtensions = setOf(
        "mp4", "m4v", "mkv", "webm", "mov", "3gp", "ts", "m2ts", "mts",
        "flv", "avi", "mpg", "mpeg", "vob", "ogv",
        "mp3", "m4a", "aac", "flac", "ogg", "wav", "opus"
    )

    private val ignoredFolders = setOf(
        "Android", "LOST.DIR", "System Volume Information", "\$RECYCLE.BIN", ".thumbnails"
    )

    fun volumes(context: Context): List<Volume> {
        val manager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val storageVolumes = if (manager == null) {
            emptyList()
        } else {
            runCatching { manager.storageVolumes }.getOrDefault(emptyList())
        }

        val found = LinkedHashMap<String, Volume>()
        val labels = HashMap<String, Int>()

        storageVolumes.forEach { volume ->
            val path = volumePath(volume) ?: return@forEach
            val directory = File(path)
            if (!directory.isDirectory || !directory.canRead()) return@forEach
            if (found.containsKey(path)) return@forEach

            val primary = isPrimary(volume)
            val base = if (primary) {
                context.getString(R.string.files_internal_storage)
            } else {
                context.getString(R.string.files_usb_storage)
            }
            val index = (labels[base] ?: 0) + 1
            labels[base] = index
            val uuid = if (Build.VERSION.SDK_INT >= 24) volume.uuid else null
            found[path] = Volume(
                path = path,
                label = if (index > 1) "$base $index" else base,
                primary = primary,
                uuid = uuid
            )
        }

        val primaryPath = Environment.getExternalStorageDirectory().absolutePath
        if (found.isEmpty()) {
            val fallback = File(primaryPath)
            if (fallback.isDirectory) {
                found[primaryPath] = Volume(
                    primaryPath,
                    context.getString(R.string.files_internal_storage),
                    primary = true,
                    uuid = null
                )
            }
        }

        return found.values.sortedWith(
            compareByDescending<Volume> { it.path == primaryPath }.thenBy { it.label.lowercase() }
        )
    }

    fun volumeEntries(context: Context): List<FileEntry> {
        val volumes = volumes(context)
        val entries = volumes.map { volume ->
            val free = runCatching { formatSize(StatFs(volume.path).availableBytes) }.getOrDefault("")
            FileEntry(
                path = volume.path,
                name = volume.label,
                kind = FileKind.VOLUME,
                detail = if (free.isBlank()) {
                    context.getString(R.string.files_storage)
                } else {
                    context.getString(R.string.files_free_space, free)
                }
            )
        }
        val torrents = (volumes.filterNot { it.primary } + volumes.filter { it.primary }).asSequence()
            .map { File(it.path, torrentFolder) }
            .firstOrNull { it.isDirectory }
            ?: return entries
        return listOf(
            FileEntry(
                path = torrents.absolutePath,
                name = context.getString(R.string.files_torrents),
                kind = FileKind.FOLDER
            )
        ) + entries
    }

    fun list(directory: File): List<FileEntry> {
        val children = directory.listFiles() ?: return emptyList()

        val folders = children.asSequence()
            .filter { it.isDirectory && it.canRead() && isVisibleFolder(it.name) }
            .sortedBy { it.name.lowercase() }
            .map { FileEntry(it.absolutePath, it.name, FileKind.FOLDER) }
            .toList()

        val files = children.asSequence()
            .filter { it.isFile && isPlayable(it.name) }
            .sortedBy { it.name.lowercase() }
            .map { file ->
                val extension = file.extension.uppercase()
                val size = formatSize(file.length())
                FileEntry(
                    path = file.absolutePath,
                    name = file.name,
                    kind = FileKind.VIDEO,
                    detail = if (size.isBlank()) extension else "$extension · $size"
                )
            }
            .toList()

        return folders + files
    }

    fun displayPath(context: Context, path: String): String {
        val volume = volumes(context).firstOrNull { entry ->
            path == entry.path || path.startsWith(entry.path + File.separator)
        } ?: return path

        val relative = path.removePrefix(volume.path).trim(File.separatorChar)
        if (relative.isEmpty()) return volume.label

        return volume.label + " / " +
            relative.split(File.separatorChar).filter { it.isNotBlank() }.joinToString(" / ")
    }

    fun volumeOf(context: Context, path: String): Volume? = volumes(context)
        .filter { path == it.path || path.startsWith(it.path + File.separator) }
        .maxByOrNull { it.path.length }

    fun isPlayable(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() in playableExtensions

    fun delete(file: File): Boolean = file.isFile && file.delete()

    fun move(file: File, targetDirectory: File): File {
        if (!file.isFile) throw IOException("Файл не найден")
        if (!targetDirectory.isDirectory) throw IOException("Папка не найдена")

        val sourceDirectory = file.parentFile
        if (sourceDirectory != null && sourceDirectory.absolutePath == targetDirectory.absolutePath) {
            throw IOException("Файл уже в этой папке")
        }

        var target = File(targetDirectory, file.name)
        if (target.exists()) {
            val base = file.nameWithoutExtension
            val extension = file.extension
            var index = 2
            do {
                val name = if (extension.isBlank()) "$base ($index)" else "$base ($index).$extension"
                target = File(targetDirectory, name)
                index++
            } while (target.exists())
        }

        if (file.renameTo(target)) return target

        try {
            file.copyTo(target, overwrite = false)
        } catch (error: Exception) {
            target.delete()
            throw error
        }
        if (!file.delete()) {
            target.delete()
            throw IOException("Не удалось удалить исходный файл")
        }
        return target
    }

    private fun isVisibleFolder(name: String): Boolean =
        !name.startsWith(".") && ignoredFolders.none { it.equals(name, ignoreCase = true) }

    private fun isPrimary(volume: StorageVolume): Boolean =
        if (Build.VERSION.SDK_INT >= 24) volume.isPrimary else volume.uuid == null

    private fun volumePath(volume: StorageVolume): String? {
        if (Build.VERSION.SDK_INT >= 30) return volume.directory?.absolutePath

        val reflected = runCatching {
            val method = StorageVolume::class.java.getMethod("getPath")
            method.invoke(volume) as? String
        }.getOrNull()
        if (!reflected.isNullOrBlank()) return reflected

        val uuid = volume.uuid
        return if (uuid.isNullOrBlank()) {
            Environment.getExternalStorageDirectory().absolutePath
        } else {
            "/storage/$uuid"
        }
    }
}
