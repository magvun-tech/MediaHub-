package ru.proektor.mediahub.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

object MediaRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val excludedPackages = setOf(
        "com.android.settings",
        "com.android.tv.settings",
        "com.android.systemui",
        "com.android.providers.settings",
        "com.android.shell",
        "com.android.documentsui",
        "com.formovie.gsettings",
        "com.formovie.fmsettings",
        "com.fengmi.fmsettings",
        "com.mitv.tvhome.pub",
        "ca.dstudio.atvlauncher.pro"
    )

    fun fetchPlaylist(url: String): List<Channel> {
        if (url.startsWith("file://")) {
            val path = Uri.parse(url).path ?: throw IOException("Некорректный путь")
            val body = java.io.File(path).readText()
            if (body.isBlank()) throw IOException("Пустой файл")
            return M3uParser.parse(body)
        }

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "MediaHub/0.1")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) {
                throw IOException("Пустой ответ")
            }
            return M3uParser.parse(body)
        }
    }

    fun loadVideos(context: Context): List<Video> {
        if (!hasVideoPermission(context)) return emptyList()

        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED
        )

        val videos = ArrayList<Video>()
        val cursor: Cursor? = context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )

        cursor?.use { c ->
            val idColumn = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameColumn = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val durationColumn = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeColumn = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val dateColumn = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)

            while (c.moveToNext()) {
                val id = c.getLong(idColumn)
                val title = c.getString(nameColumn).orEmpty().substringBeforeLast('.')
                val uri = Uri.withAppendedPath(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    id.toString()
                )
                videos.add(
                    Video(
                        uri = uri.toString(),
                        title = title.ifBlank { "Видео" },
                        duration = c.getLong(durationColumn),
                        size = c.getLong(sizeColumn),
                        dateAdded = c.getLong(dateColumn)
                    )
                )
            }
        }

        return videos
    }

    fun loadApps(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, AppEntry>()

        val launcherPackages = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            0
        ).map { it.activityInfo.packageName }.toSet()

        val intents = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        )

        intents.forEach { intent ->
            val resolved = pm.queryIntentActivities(intent, 0)
            for (info in resolved) {
                val packageName = info.activityInfo.packageName
                if (packageName == context.packageName) continue
                if (packageName in excludedPackages) continue
                if (packageName in launcherPackages) continue
                if (packageName.startsWith("ru.ivi")) continue
                if (packageName.startsWith("ru.wink")) continue
                if (packageName.startsWith("com.wink")) continue
                if (found.containsKey(packageName)) continue

                val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(packageName)
                val icon = runCatching { info.loadIcon(pm) }.getOrNull() ?: continue
                found[packageName] = AppEntry(packageName, label, icon)
            }
        }

        return found.values.sortedBy { it.label.lowercase() }
    }

    private fun hasVideoPermission(context: Context): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
