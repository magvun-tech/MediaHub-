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
            val fallback = File(context.getExternalFilesDir(null), "Torrents")
            fallback.mkdirs()
            return Location(
                fallback,
                "Нет разрешения на запись. Файлы сохраняются во внутреннюю папку приложения.",
                needsPermission = true
            )
        }

        val removable = removableVolume(context)
        if (removable != null) {
            val directory = File(removable, "MediaHubTorrents")
            directory.mkdirs()
            if (directory.isDirectory && directory.canWrite()) {
                return Location(directory, freeSpaceWarning(directory), needsPermission = false)
            }
        }

        val public = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val directory = File(public, "MediaHubTorrents")
        directory.mkdirs()
        return Location(
            directory,
            "USB-накопитель не найден. Загрузки идут во внутреннюю память.",
            needsPermission = false
        )
    }

    private fun removableVolume(context: Context): File? {
        if (Build.VERSION.SDK_INT < 24) return null
        val manager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager ?: return null
        val volumes = runCatching { manager.storageVolumes }.getOrDefault(emptyList())
        for (volume in volumes) {
            if (volume.isPrimary) continue
            val path = volumePath(volume) ?: continue
            val root = File(path)
            if (root.isDirectory && root.canWrite()) return root
        }
        return null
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
