package ru.proektor.mediahub.torrentplugin

import android.content.Context
import java.io.File
import java.io.FileOutputStream

class TorrentResumeStore(context: Context) {

    private val directory = File(context.filesDir, "resume")

    fun load(hash: String): ByteArray? {
        if (!HASH_PATTERN.matches(hash)) return null
        val file = file(hash)
        if (!file.isFile) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    fun save(hash: String, data: ByteArray) {
        if (data.isEmpty() || !HASH_PATTERN.matches(hash)) return
        directory.mkdirs()
        val target = file(hash)
        val temp = File(directory, "${hash.lowercase()}.tmp")
        FileOutputStream(temp).use { stream ->
            stream.write(data)
            runCatching { stream.fd.sync() }
        }
        if (!temp.renameTo(target)) {
            temp.delete()
            throw IllegalStateException("Не удалось сохранить resume-данные")
        }
    }

    fun delete(hash: String) {
        if (!HASH_PATTERN.matches(hash)) return
        file(hash).delete()
        File(directory, "${hash.lowercase()}.tmp").delete()
    }

    private fun file(hash: String): File =
        File(directory, "${hash.lowercase()}.fastresume")

    private companion object {
        val HASH_PATTERN = Regex("[a-fA-F0-9]{40}")
    }
}
