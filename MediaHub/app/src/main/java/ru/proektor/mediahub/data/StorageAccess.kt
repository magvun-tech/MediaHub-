package ru.proektor.mediahub.data

import java.io.File
import java.io.IOException

object StorageAccess {

    fun delete(file: File): Boolean = file.isFile && file.delete()

    fun move(file: File, targetDirectory: File): File {
        if (!file.isFile) throw IOException("Файл не найден")
        if (!targetDirectory.isDirectory) throw IOException("Папка не найдена")
        return FileBrowser.move(file, targetDirectory)
    }
}
