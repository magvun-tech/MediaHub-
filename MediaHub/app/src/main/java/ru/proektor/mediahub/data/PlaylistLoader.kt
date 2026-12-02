package ru.proektor.mediahub.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.coroutines.cancellation.CancellationException

data class PlaylistFetch(
    val playlist: Playlist,
    val channels: List<Channel>,
    val error: String?
)

object PlaylistLoader {

    suspend fun load(playlists: List<Playlist>): List<PlaylistFetch> = coroutineScope {
        val limit = Semaphore(MAX_PARALLEL)
        playlists.map { playlist ->
            async(Dispatchers.IO) {
                limit.withPermit { fetch(playlist) }
            }
        }.awaitAll()
    }

    fun combine(results: List<PlaylistFetch>, cached: List<Channel>): List<Channel> {
        val failedIds = results.filter { it.error != null }.map { it.playlist.id }.toSet()
        val loaded = results.filter { it.error == null }.flatMap { it.channels }
        return loaded + cached.filter { it.playlistId in failedIds }
    }

    private fun fetch(playlist: Playlist): PlaylistFetch {
        if (playlist.url.isBlank()) {
            return PlaylistFetch(playlist, emptyList(), "Пустая ссылка")
        }

        return try {
            val channels = MediaRepository.fetchPlaylist(playlist.url).map { channel ->
                val groups = if (playlist.adult) {
                    (channel.groups + ADULT_GROUP).distinct()
                } else {
                    channel.groups
                }
                channel.copy(
                    id = "${playlist.id}:${channel.id}",
                    groups = groups,
                    playlistId = playlist.id
                )
            }
            PlaylistFetch(playlist, channels, null)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            PlaylistFetch(playlist, emptyList(), error.message ?: "Ошибка загрузки")
        }
    }

    private const val ADULT_GROUP = "18+"
    private const val MAX_PARALLEL = 3
}
