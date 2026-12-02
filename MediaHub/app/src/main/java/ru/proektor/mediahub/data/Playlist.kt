package ru.proektor.mediahub.data

data class Playlist(
    val id: String,
    val name: String,
    val url: String,
    val adult: Boolean = false
)
