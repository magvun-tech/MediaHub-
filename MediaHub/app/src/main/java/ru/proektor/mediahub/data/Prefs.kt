package ru.proektor.mediahub.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("mediahub", Context.MODE_PRIVATE)

    init {
        migratePlaylists()
        dropRetiredPlaylists()
        migrateBackground()
        migrateTabs()
    }

    var playlists: List<Playlist>
        get() {
            val raw = sp.getString(KEY_PLAYLISTS, "").orEmpty()
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        val item = array.getJSONObject(i)
                        val url = item.optString("url")
                        if (url.isBlank()) continue
                        add(
                            Playlist(
                                id = item.optString("id").ifBlank { url },
                                name = item.optString("name").ifBlank { "Плейлист" },
                                url = url,
                                adult = item.optBoolean("adult", false)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
        set(value) {
            val array = JSONArray()
            value.forEach { playlist ->
                array.put(
                    JSONObject()
                        .put("id", playlist.id)
                        .put("name", playlist.name)
                        .put("url", playlist.url)
                        .put("adult", playlist.adult)
                )
            }
            sp.edit().putString(KEY_PLAYLISTS, array.toString()).apply()
        }

    var lastPlaylist: String
        get() = sp.getString("last_playlist", "").orEmpty()
        set(value) = sp.edit().putString("last_playlist", value).apply()

    var lastFolder: String
        get() = sp.getString("last_folder", "").orEmpty()
        set(value) = sp.edit().putString("last_folder", value).apply()

    var autostart: Boolean
        get() = sp.getBoolean("autostart", true)
        set(value) = sp.edit().putBoolean("autostart", value).apply()

    var lastTab: Int
        get() = sp.getInt(KEY_LAST_TAB, 0)
        set(value) = sp.edit().putInt(KEY_LAST_TAB, value).apply()

    var lastIptvSource: String
        get() = sp.getString(KEY_LAST_IPTV_SOURCE, "").orEmpty()
        set(value) = sp.edit().putString(KEY_LAST_IPTV_SOURCE, value).apply()

    var lastIptvCategory: String
        get() = sp.getString(KEY_LAST_IPTV_CATEGORY, "").orEmpty()
        set(value) = sp.edit().putString(KEY_LAST_IPTV_CATEGORY, value).apply()

    var lastSettingsSection: String
        get() = sp.getString(KEY_LAST_SETTINGS_SECTION, "").orEmpty()
        set(value) = sp.edit().putString(KEY_LAST_SETTINGS_SECTION, value).apply()

    var backgroundEnabled: Boolean
        get() = sp.getBoolean(KEY_BACKGROUND_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_BACKGROUND_ENABLED, value).apply()

    var backgroundDim: Int
        get() = sp.getInt(KEY_BACKGROUND_DIM, 1).coerceIn(0, 2)
        set(value) = sp.edit().putInt(KEY_BACKGROUND_DIM, value.coerceIn(0, 2)).apply()

    var backgroundAnimated: Boolean
        get() = sp.getBoolean(KEY_BACKGROUND_ANIMATED, true)
        set(value) = sp.edit().putBoolean(KEY_BACKGROUND_ANIMATED, value).apply()

    var backgroundStyle: BackgroundStyle
        get() = BackgroundStyle.fromId(sp.getString(KEY_BACKGROUND_STYLE, null))
        set(value) = sp.edit().putString(KEY_BACKGROUND_STYLE, value.id).apply()

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        sp.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        sp.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun loadChannels(): List<Channel> {
        val raw = lastPlaylist
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    val group = o.optString("group")
                    add(
                        Channel(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            url = o.optString("url"),
                            logo = o.optString("logo").takeIf { it.isNotBlank() },
                            group = group,
                            groups = readGroups(o, group),
                            playlistId = o.optString("playlistId")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveChannels(channels: List<Channel>) {
        val array = JSONArray()
        channels.forEach { channel ->
            val groups = JSONArray()
            channel.groups.forEach { groups.put(it) }
            array.put(
                JSONObject()
                    .put("id", channel.id)
                    .put("name", channel.name)
                    .put("url", channel.url)
                    .put("logo", channel.logo ?: "")
                    .put("group", channel.group)
                    .put("groups", groups)
                    .put("playlistId", channel.playlistId)
            )
        }
        lastPlaylist = array.toString()
    }

    private fun readGroups(o: JSONObject, group: String): List<String> {
        val array = o.optJSONArray("groups")
        val groups = if (array != null) {
            buildList {
                for (i in 0 until array.length()) {
                    val value = array.optString(i).trim()
                    if (value.isNotBlank()) add(value)
                }
            }
        } else {
            group.split(';').map { it.trim() }.filter { it.isNotBlank() }
        }
        return groups.ifEmpty { listOf(group.ifBlank { "Каналы" }) }
    }

    fun removePlaylist(id: String) = removePlaylists(setOf(id))

    private fun removePlaylists(ids: Set<String>) {
        val channels = loadChannels()
        val removedChannelIds = channels
            .filter { it.playlistId in ids }
            .map { it.id }
            .toSet()

        playlists = playlists.filterNot { it.id in ids }
        saveChannels(channels.filterNot { it.playlistId in ids })

        if (removedChannelIds.isNotEmpty()) {
            sp.edit().putStringSet("favorites", favorites() - removedChannelIds).apply()
            saveResumeItems(resumeItems().filterNot { it.key in removedChannelIds })
        }
    }

    private fun dropRetiredPlaylists() {
        val retired = playlists.map { it.id }.filter { it in RecommendedPlaylists.retiredIds }.toSet()
        if (retired.isNotEmpty()) removePlaylists(retired)
    }

    fun hideAdultPlaylist(id: String) {
        val channels = loadChannels()
        if (channels.none { it.playlistId == id }) return

        saveChannels(
            channels.map { channel ->
                if (channel.playlistId == id && ADULT_GROUP !in channel.groups) {
                    channel.copy(groups = channel.groups + ADULT_GROUP)
                } else {
                    channel
                }
            }
        )
    }

    fun clearChannels() {
        lastPlaylist = ""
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

    fun deadChannels(): Map<String, Long> {
        val raw = sp.getString(KEY_DEAD_CHANNELS, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key ->
                    val checkedAt = obj.optLong(key)
                    if (checkedAt > 0) put(key, checkedAt)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveDeadChannels(channels: Map<String, Long>) {
        val trimmed = if (channels.size <= MAX_DEAD_CHANNELS) {
            channels
        } else {
            channels.entries
                .sortedByDescending { it.value }
                .take(MAX_DEAD_CHANNELS)
                .associate { it.key to it.value }
        }
        val obj = JSONObject()
        trimmed.forEach { (key, checkedAt) -> obj.put(key, checkedAt) }
        sp.edit().putString(KEY_DEAD_CHANNELS, obj.toString()).apply()
    }

    fun markChannelDead(url: String) {
        val key = ChannelChecker.statusKey(url)
        val current = deadChannels()
        if (key in current) return
        saveDeadChannels(current + (key to System.currentTimeMillis()))
    }

    fun markChannelAlive(url: String) {
        val key = ChannelChecker.statusKey(url)
        val current = deadChannels()
        if (key !in current) return
        saveDeadChannels(current - key)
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

    fun watchedVideos(): Set<String> = watchedList().toSet()

    private fun watchedList(): List<String> {
        val raw = sp.getString(KEY_WATCHED, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val key = array.optString(i)
                    if (key.isNotBlank()) add(key)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun markWatched(key: String) {
        if (key.isBlank()) return
        val current = watchedList().toMutableList()
        if (current.lastOrNull() == key) return
        current.remove(key)
        current.add(key)
        while (current.size > MAX_WATCHED_VIDEOS) current.removeAt(0)
        saveWatched(current)
    }

    fun removeWatched(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val current = watchedList()
        val kept = current.filterNot { it in keys }
        if (kept.size == current.size) return
        saveWatched(kept)
    }

    private fun saveWatched(keys: Collection<String>) {
        val array = JSONArray()
        keys.forEach { array.put(it) }
        sp.edit().putString(KEY_WATCHED, array.toString()).apply()
    }

    fun lastPart(itemKey: String): String =
        lastPartsJson().optJSONObject(itemKey)?.optString("path").orEmpty()

    fun saveLastPart(itemKey: String, path: String) {
        if (itemKey.isBlank() || path.isBlank()) return
        val root = lastPartsJson()
        if (root.optJSONObject(itemKey)?.optString("path") == path) return

        root.put(
            itemKey,
            JSONObject()
                .put("path", path)
                .put("updatedAt", System.currentTimeMillis())
        )

        if (root.length() > MAX_LAST_PARTS) {
            root.keys().asSequence()
                .map { key -> key to (root.optJSONObject(key)?.optLong("updatedAt") ?: 0L) }
                .sortedByDescending { it.second }
                .drop(MAX_LAST_PARTS)
                .forEach { root.remove(it.first) }
        }

        sp.edit().putString(KEY_LAST_PARTS, root.toString()).apply()
    }

    private fun lastPartsJson(): JSONObject {
        val raw = sp.getString(KEY_LAST_PARTS, "").orEmpty()
        if (raw.isBlank()) return JSONObject()
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    fun clearHistory() {
        sp.edit().remove("resume").remove(KEY_WATCHED).remove(KEY_LAST_PARTS).apply()
    }

    private fun migrateTabs() {
        if (sp.getBoolean(KEY_TABS_ONLINE, false)) return

        val index = sp.getInt(KEY_LAST_TAB, 0)
        if (index >= 2) {
            sp.edit().putInt(KEY_LAST_TAB, index + 1).apply()
        }
        sp.edit().putBoolean(KEY_TABS_ONLINE, true).apply()
    }

    private fun migrateBackground() {
        if (sp.contains(KEY_BACKGROUND_ENABLED)) {
            if (sp.contains(KEY_LEGACY_BACKGROUND_THEME)) {
                sp.edit().remove(KEY_LEGACY_BACKGROUND_THEME).apply()
            }
            return
        }

        val legacy = sp.getString(KEY_LEGACY_BACKGROUND_THEME, null)
        val enabled = legacy == null || legacy != BackgroundTheme.DARK.id
        sp.edit()
            .putBoolean(KEY_BACKGROUND_ENABLED, enabled)
            .remove(KEY_LEGACY_BACKGROUND_THEME)
            .apply()
    }

    private fun migratePlaylists() {
        if (sp.contains(KEY_PLAYLISTS)) return

        val legacyUrl = sp.getString(KEY_LEGACY_PLAYLIST_URL, "").orEmpty().trim()
        val migrated = if (legacyUrl.isBlank()) {
            emptyList()
        } else {
            listOf(Playlist(LEGACY_PLAYLIST_ID, "Мой плейлист", legacyUrl))
        }

        playlists = migrated
        if (migrated.isNotEmpty()) {
            val oldChannels = loadChannels()
            saveChannels(oldChannels.map { it.copy(playlistId = LEGACY_PLAYLIST_ID) })

            val oldIds = oldChannels.map { it.id }.toSet()
            if (oldIds.isNotEmpty()) {
                val favorites = favorites().map { id ->
                    if (id in oldIds) "$LEGACY_PLAYLIST_ID:$id" else id
                }.toSet()
                sp.edit().putStringSet("favorites", favorites).apply()

                val resume = resumeItems()
                if (resume.any { it.key in oldIds }) {
                    saveResumeItems(
                        resume.map { item ->
                            if (item.key in oldIds) {
                                item.copy(key = "$LEGACY_PLAYLIST_ID:${item.key}")
                            } else {
                                item
                            }
                        }
                    )
                }
            }
        } else {
            clearChannels()
        }
        sp.edit()
            .remove(KEY_LEGACY_PLAYLIST_URL)
            .remove(KEY_PLAYLIST_DRAFT)
            .apply()
    }

    companion object {
        const val KEY_BACKGROUND_ENABLED = "background_enabled"
        const val KEY_BACKGROUND_DIM = "background_dim"
        const val KEY_BACKGROUND_ANIMATED = "background_animated"
        const val KEY_BACKGROUND_STYLE = "background_style"
        private const val KEY_LEGACY_BACKGROUND_THEME = "background_theme"
        private const val KEY_LAST_TAB = "last_tab"
        private const val KEY_TABS_ONLINE = "tabs_online"
        private const val KEY_LAST_IPTV_SOURCE = "last_iptv_source"
        private const val KEY_LAST_IPTV_CATEGORY = "last_iptv_category"
        private const val KEY_LAST_SETTINGS_SECTION = "last_settings_section"
        private const val KEY_PLAYLISTS = "playlists"
        private const val KEY_LEGACY_PLAYLIST_URL = "playlist_url"
        private const val KEY_PLAYLIST_DRAFT = "playlist_draft"
        private const val LEGACY_PLAYLIST_ID = "legacy"
        private const val ADULT_GROUP = "18+"
        private const val MAX_TRACK_FOLDERS = 200
        private const val KEY_DEAD_CHANNELS = "dead_channels"
        private const val MAX_DEAD_CHANNELS = 3000
        private const val KEY_WATCHED = "watched_videos"
        private const val MAX_WATCHED_VIDEOS = 2000
        private const val KEY_LAST_PARTS = "last_parts"
        private const val MAX_LAST_PARTS = 300
    }
}
