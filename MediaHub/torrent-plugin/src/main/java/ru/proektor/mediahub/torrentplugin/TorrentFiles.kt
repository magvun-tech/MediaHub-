package ru.proektor.mediahub.torrentplugin

import java.io.File

object TorrentFiles {

    fun delete(
        root: File,
        files: List<StoredFile>,
        sharedPaths: Set<String>
    ): List<String> {
        if (files.isEmpty()) return emptyList()
        if (!root.isDirectory) return files.map { it.path }

        val failed = ArrayList<String>()
        files.forEach { stored ->
            if (stored.path in sharedPaths) return@forEach
            val file = safeChild(root, stored.path)
            if (file == null) {
                failed += stored.path
                return@forEach
            }
            if (!deleteWithRetry(file)) {
                failed += stored.path
                return@forEach
            }
            deleteEmptyParents(file.parentFile, root)
        }
        return failed
    }

    private fun deleteWithRetry(file: File): Boolean {
        if (!file.exists()) return true
        repeat(DELETE_ATTEMPTS) { attempt ->
            if (!file.exists()) return true
            if (file.delete()) return true
            if (attempt < DELETE_ATTEMPTS - 1) {
                try {
                    Thread.sleep(DELETE_RETRY_DELAY_MS)
                } catch (error: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return !file.exists()
                }
            }
        }
        return !file.exists()
    }

    private const val DELETE_ATTEMPTS = 5
    private const val DELETE_RETRY_DELAY_MS = 80L

    fun safeChild(root: File, relative: String): File? {
        if (relative.isBlank()) return null
        val target = File(relative)
        if (target.isAbsolute) return null
        val rootPath = runCatching { root.canonicalFile }.getOrNull() ?: return null
        val child = runCatching { File(rootPath, relative).canonicalFile }.getOrNull() ?: return null
        if (child == rootPath) return null
        if (!child.path.startsWith(rootPath.path + File.separator)) return null
        return child
    }

    private fun deleteEmptyParents(start: File?, root: File) {
        var directory = start
        while (directory != null && directory != root) {
            if (!directory.delete()) return
            directory = directory.parentFile
        }
    }
}
