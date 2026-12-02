package ru.proektor.mediahub.torrentplugin

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class StoredFile(
    val path: String,
    val size: Long,
    val index: Int = -1,
    val wanted: Boolean = true
)

data class StoredTorrent(
    val hash: String,
    val magnet: String,
    val name: String,
    val addedAt: Long,
    val paused: Boolean,
    val torrentPath: String = "",
    val savePath: String = "",
    val files: List<StoredFile> = emptyList(),
    val detached: Boolean = false,
    val finished: Boolean = false,
    val awaitingSelection: Boolean = false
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
                    val torrentPath = item.optString("torrentPath")
                    if (hash.isBlank()) continue
                    if (magnet.isBlank() && !File(torrentPath).isFile) continue
                    add(
                        StoredTorrent(
                            hash = hash,
                            magnet = magnet,
                            name = item.optString("name"),
                            addedAt = item.optLong("addedAt"),
                            paused = item.optBoolean("paused"),
                            torrentPath = torrentPath,
                            savePath = item.optString("savePath"),
                            files = readFiles(item.optJSONArray("files")),
                            detached = item.optBoolean("detached"),
                            finished = item.optBoolean("finished"),
                            awaitingSelection = item.optBoolean("awaitingSelection")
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
                    .put("torrentPath", item.torrentPath)
                    .put("savePath", item.savePath)
                    .put("files", writeFiles(item.files))
                    .put("detached", item.detached)
                    .put("finished", item.finished)
                    .put("awaitingSelection", item.awaitingSelection)
            )
        }
        prefs.edit().putString(KEY_TORRENTS, array.toString()).apply()
    }

    private fun readFiles(array: JSONArray?): List<StoredFile> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val path = item.optString("path")
                if (path.isBlank()) continue
                add(
                    StoredFile(
                        path = path,
                        size = item.optLong("size"),
                        index = item.optInt("index", index),
                        wanted = item.optBoolean("wanted", true)
                    )
                )
            }
        }
    }

    private fun writeFiles(files: List<StoredFile>): JSONArray {
        val array = JSONArray()
        files.forEach { file ->
            array.put(
                JSONObject()
                    .put("path", file.path)
                    .put("size", file.size)
                    .put("index", file.index)
                    .put("wanted", file.wanted)
            )
        }
        return array
    }

    companion object {
        private const val KEY_TORRENTS = "torrents"
    }
}
