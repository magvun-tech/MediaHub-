package ru.proektor.mediahub.torrentplugin

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class StoredTorrent(
    val hash: String,
    val magnet: String,
    val name: String,
    val addedAt: Long,
    val paused: Boolean
)

class TorrentStore(context: Context) {

    private val prefs = context.getSharedPreferences("torrent_plugin", Context.MODE_PRIVATE)

    fun load(): List<StoredTorrent> {
        val raw = prefs.getString(KEY_TORRENTS, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val hash = item.optString("hash")
                    val magnet = item.optString("magnet")
                    if (hash.isBlank() || magnet.isBlank()) continue
                    add(
                        StoredTorrent(
                            hash = hash,
                            magnet = magnet,
                            name = item.optString("name"),
                            addedAt = item.optLong("addedAt"),
                            paused = item.optBoolean("paused")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(items: Collection<StoredTorrent>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("hash", item.hash)
                    .put("magnet", item.magnet)
                    .put("name", item.name)
                    .put("addedAt", item.addedAt)
                    .put("paused", item.paused)
            )
        }
        prefs.edit().putString(KEY_TORRENTS, array.toString()).apply()
    }

    companion object {
        private const val KEY_TORRENTS = "torrents"
    }
}
