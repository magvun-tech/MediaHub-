package ru.proektor.mediahub.data

import android.graphics.drawable.Drawable

data class Channel(
    val id: String,
    val name: String,
    val url: String,
    val logo: String?,
    val group: String,
    val groups: List<String> = listOf(group),
    val playlistId: String = ""
)

data class Video(
    val uri: String,
    val title: String,
    val duration: Long,
    val size: Long,
    val dateAdded: Long
)

enum class FileKind { VOLUME, FOLDER, VIDEO }

data class FileEntry(
    val path: String,
    val name: String,
    val kind: FileKind,
    val detail: String = ""
)

data class AppEntry(
    val packageName: String,
    val label: String,
    val icon: Drawable
)

data class ResumeItem(
    val key: String,
    val title: String,
    val url: String,
    val position: Long,
    val duration: Long,
    val updatedAt: Long
)

data class FolderTracks(
    val audioKey: String,
    val audioLanguage: String,
    val audioIndex: Int,
    val subtitles: Boolean,
    val subtitleKey: String,
    val subtitleLanguage: String,
    val subtitleIndex: Int
)
