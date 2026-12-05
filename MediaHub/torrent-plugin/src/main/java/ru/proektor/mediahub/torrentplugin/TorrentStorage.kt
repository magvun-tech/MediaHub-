package ru.proektor.mediahub.torrentplugin

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.core.content.ContextCompat
import java.io.File

object TorrentStorage {

    private const val FOLDER = "MediaHubTorrents"

    data class Location(
        val directory: File
    )

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED

    fun resolve(context: Context): Location {
        val volumes = removableVolumes(context)
        if (hasPermission(context)) {
            volumes.forEach { root ->
                val directory = File(root, FOLDER)
                if (writable(directory)) {
                    return Location(directory)
                }
            }
        }

        val appDirs = context.getExternalFilesDirs(null).filterNotNull()
        for (root in volumes) {
            val appDir = appDirs.firstOrNull { it.absolutePath.startsWith(root.absolutePath + File.separator) }
                ?: continue
            val directory = File(appDir, FOLDER)
            if (writable(directory)) {
                return Location(directory)
            }
        }

        throw IllegalStateException(
            "Внешний накопитель не найден или недоступен для записи. Подключите SSD и повторите."
        )
    }

    fun isExternalPath(path: String): Boolean {
        if (path.isBlank()) return false
        val primary = Environment.getExternalStorageDirectory().absolutePath
        if (path == primary || path.startsWith(primary + File.separator)) return false
        if (path.startsWith("/storage/emulated/")) return false
        return path.startsWith("/storage/")
    }

    fun available(context: Context, path: String): Boolean {
        if (path.isBlank()) return false
        val directory = File(path)
        if (!runCatching { directory.isDirectory }.getOrDefault(false)) return false

        val primary = Environment.getExternalStorageDirectory()
        if (path == primary.absolutePath || path.startsWith(primary.absolutePath + File.separator)) {
            return runCatching {
                Environment.getExternalStorageState(primary) == Environment.MEDIA_MOUNTED
            }.getOrDefault(false)
        }

        val manager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val volume = runCatching { manager?.storageVolumes }.getOrNull()
            .orEmpty()
            .firstOrNull { volume ->
                val root = volumePath(volume) ?: return@firstOrNull false
                path == root || path.startsWith(root + File.separator)
            }
        if (volume != null) {
            return runCatching { volume.state == Environment.MEDIA_MOUNTED }.getOrDefault(false)
        }
        if (path.startsWith("/storage/")) return false
        return runCatching { directory.listFiles() != null }.getOrDefault(false)
    }

    private fun writable(directory: File): Boolean {
        if (!directory.exists() && !directory.mkdirs()) return false
        if (!directory.isDirectory) return false
        val probe = File(directory, ".write-test")
        return try {
            if (probe.exists()) probe.delete()
            probe.createNewFile() && probe.delete()
        } catch (error: Exception) {
            false
        }
    }

    private fun removableVolumes(context: Context): List<File> {
        if (Build.VERSION.SDK_INT < 24) return emptyList()
        val manager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            ?: return emptyList()
        val volumes = runCatching { manager.storageVolumes }.getOrDefault(emptyList())
        return volumes.mapNotNull { volume ->
            if (volume.isPrimary) return@mapNotNull null
            val path = volumePath(volume) ?: return@mapNotNull null
            val root = File(path)
            if (root.isDirectory && root.canRead()) root else null
        }
    }

    private fun volumePath(volume: StorageVolume): String? {
        if (Build.VERSION.SDK_INT >= 30) {
            return runCatching { volume.directory?.absolutePath }.getOrNull()
        }
        val reflected = runCatching {
            val method = StorageVolume::class.java.getMethod("getPath")
            method.invoke(volume) as? String
        }.getOrNull()
        if (!reflected.isNullOrBlank()) return reflected
        val uuid = volume.uuid ?: return null
        return "/storage/$uuid"
    }
}
