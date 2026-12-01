package ru.proektor.mediahub.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("mediahub", Context.MODE_PRIVATE)

    var playlistUrl: String
        get() = sp.getString("playlist_url", "").orEmpty()
        set(value) = sp.edit().putString("playlist_url", value).apply()

    var lastPlaylist: String
        get() = sp.getString("last_playlist", "").orEmpty()
        set(value) = sp.edit().putString("last_playlist", value).apply()

    var lastFolder: String
        get() = sp.getString("last_folder", "").orEmpty()
        set(value) = sp.edit().putString("last_folder", value).apply()

    var autostart: Boolean
        get() = sp.getBoolean("autostart", true)
        set(value) = sp.edit().putBoolean("autostart", value).apply()

    fun loadChannels(): List<Channel> {
        val raw = lastPlaylist
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    add(
                        Channel(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            url = o.optString("url"),
                            logo = o.optString("logo").takeIf { it.isNotBlank() },
                            group = o.optString("group")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveChannels(channels: List<Channel>) {
        val array = JSONArray()
        channels.forEach { channel ->
            array.put(
                JSONObject()
                    .put("id", channel.id)
                    .put("name", channel.name)
                    .put("url", channel.url)
                    .put("logo", channel.logo ?: "")
                    .put("group", channel.group)
            )
        }
        lastPlaylist = array.toString()
    }

    fun favorites(): Set<String> = sp.getStringSet("favorites", emptySet()).orEmpty().toSet()

    fun isFavorite(id: String): Boolean = favorites().contains(id)

    fun toggleFavorite(id: String): Boolean {
        val current = favorites().toMutableSet()
        val added = if (current.contains(id)) {
            current.remove(id)
            false
        } else {
            current.add(id)
            true
        }
        sp.edit().putStringSet("favorites", current).apply()
        return added
    }

    fun resumeItems(): List<ResumeItem> {
        val raw = sp.getString("resume", "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    add(
                        ResumeItem(
                            key = o.optString("key"),
                            title = o.optString("title"),
                            url = o.optString("url"),
                            position = o.optLong("position"),
                            duration = o.optLong("duration"),
                            updatedAt = o.optLong("updatedAt")
                        )
                    )
                }
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    fun resumePosition(key: String): Long =
        resumeItems().firstOrNull { it.key == key }?.position ?: 0L

    fun saveResume(item: ResumeItem) {
        val items = resumeItems().filterNot { it.key == item.key }.toMutableList()
        items.add(0, item)
        saveResumeItems(items.take(20))
    }

    fun removeResume(key: String) {
        saveResumeItems(resumeItems().filterNot { it.key == key })
    }

    fun folderTracks(folder: String): FolderTracks? {
        val entry = folderTracksJson().optJSONObject(folder) ?: return null
        return runCatching {
            FolderTracks(
                audioKey = entry.optString("audioKey"),
                audioLanguage = entry.optString("audioLanguage"),
                audioIndex = entry.optInt("audioIndex"),
                subtitles = entry.optBoolean("subtitles"),
                subtitleKey = entry.optString("subtitleKey"),
                subtitleLanguage = entry.optString("subtitleLanguage"),
                subtitleIndex = entry.optInt("subtitleIndex")
            )
        }.getOrNull()
    }

    fun saveFolderTracks(folder: String, tracks: FolderTracks) {
        if (folderTracks(folder) == tracks) return

        val root = folderTracksJson()
        root.put(
            folder,
            JSONObject()
                .put("audioKey", tracks.audioKey)
                .put("audioLanguage", tracks.audioLanguage)
                .put("audioIndex", tracks.audioIndex)
                .put("subtitles", tracks.subtitles)
                .put("subtitleKey", tracks.subtitleKey)
                .put("subtitleLanguage", tracks.subtitleLanguage)
                .put("subtitleIndex", tracks.subtitleIndex)
                .put("updatedAt", System.currentTimeMillis())
        )

        if (root.length() > MAX_TRACK_FOLDERS) {
            root.keys().asSequence()
                .map { key -> key to (root.optJSONObject(key)?.optLong("updatedAt") ?: 0L) }
                .sortedByDescending { it.second }
                .drop(MAX_TRACK_FOLDERS)
                .forEach { root.remove(it.first) }
        }

        sp.edit().putString("folder_tracks", root.toString()).apply()
    }

    private fun folderTracksJson(): JSONObject {
        val raw = sp.getString("folder_tracks", "").orEmpty()
        if (raw.isBlank()) return JSONObject()
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    private fun saveResumeItems(items: List<ResumeItem>) {
        val array = JSONArray()
        items.forEach { resume ->
            array.put(
                JSONObject()
                    .put("key", resume.key)
                    .put("title", resume.title)
                    .put("url", resume.url)
                    .put("position", resume.position)
                    .put("duration", resume.duration)
                    .put("updatedAt", resume.updatedAt)
            )
        }
        sp.edit().putString("resume", array.toString()).apply()
    }

    fun clearHistory() {
        sp.edit().remove("resume").apply()
    }

    private companion object {
        const val MAX_TRACK_FOLDERS = 200
    }
}
