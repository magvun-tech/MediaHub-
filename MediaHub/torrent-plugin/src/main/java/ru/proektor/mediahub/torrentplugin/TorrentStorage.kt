package ru.proektor.mediahub.torrentplugin

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.core.content.ContextCompat
import java.io.File

object TorrentStorage {

    private const val FOLDER = "MediaHubTorrents"

    data class Location(
        val directory: File,
        val warning: String?,
        val needsPermission: Boolean
    )

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED

    fun resolve(context: Context): Location {
        if (!hasPermission(context)) {
            val fallback = File(context.getExternalFilesDir(null) ?: context.filesDir, FOLDER)
            fallback.mkdirs()
            return Location(
                fallback,
                "Нет разрешения на запись. Файлы сохраняются во внутреннюю папку приложения.",
                needsPermission = true
            )
        }

        val volumes = removableVolumes(context)
        volumes.forEach { root ->
            val directory = File(root, FOLDER)
            if (writable(directory)) {
                return Location(directory, freeSpaceWarning(directory), needsPermission = false)
            }
        }

        val appDirs = context.getExternalFilesDirs(null).filterNotNull()
        for (root in volumes) {
            val appDir = appDirs.firstOrNull { it.absolutePath.startsWith(root.absolutePath + File.separator) }
                ?: continue
            val directory = File(appDir, FOLDER)
            if (writable(directory)) {
                return Location(
                    directory,
                    "Прямая запись на USB-накопитель недоступна. Файлы сохраняются в папку приложения на нём.",
                    needsPermission = false
                )
            }
        }

        val public = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val directory = File(public, FOLDER)
        directory.mkdirs()
        val warning = if (volumes.isEmpty()) {
            "USB-накопитель не найден. Загрузки идут во внутреннюю память."
        } else {
            "USB-накопитель найден, но запись недоступна. Загрузки идут во внутреннюю память."
        }
        return Location(directory, warning, needsPermission = false)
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

    private fun freeSpaceWarning(directory: File): String? {
        val free = runCatching { StatFs(directory.absolutePath).availableBytes }.getOrDefault(0L)
        return if (free in 1 until 512L * 1024L * 1024L) {
            "На накопителе меньше 512 МБ свободного места."
        } else {
            null
        }
    }
}
