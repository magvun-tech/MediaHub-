package ru.proektor.mediahub.data

import android.content.Context
import android.media.MediaMetadataRetriever
import java.io.File

object MediaDurations {

    private const val PREFS = "media_durations"
    private val memory = HashMap<String, Long>()

    fun get(context: Context, file: File): Long {
        if (!file.isFile || file.length() <= 0L) return 0L
        val key = key(file)
        memory[key]?.let { return it }

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(key, null)?.toLongOrNull()
        if (saved != null && saved > 0L) {
            memory[key] = saved
            return saved
        }

        val duration = probe(file)
        if (duration > 0L) {
            memory[key] = duration
            prefs.edit().putString(key, duration.toString()).apply()
        }
        return duration
    }

    private fun key(file: File): String =
        "${file.absolutePath}|${file.length()}|${file.lastModified()}"

    private fun probe(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        } catch (error: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }
}
