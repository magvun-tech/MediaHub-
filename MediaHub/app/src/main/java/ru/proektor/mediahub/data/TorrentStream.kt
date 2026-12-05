package ru.proektor.mediahub.data

import android.net.Uri

object TorrentStream {

    const val ENABLED = true
    private const val PATH = "/api/stream"

    fun enabled(supported: Boolean): Boolean = ENABLED && supported

    fun url(baseUrl: String, pin: String, hash: String, fileIndex: Int): String? {
        if (!ENABLED) return null
        val base = baseUrl.trimEnd('/')
        if (!base.startsWith("http://") && !base.startsWith("https://")) return null
        if (pin.isBlank() || hash.isBlank() || fileIndex < 0) return null
        return Uri.parse(base + PATH).buildUpon()
            .appendQueryParameter("pin", pin)
            .appendQueryParameter("hash", hash)
            .appendQueryParameter("index", fileIndex.toString())
            .build()
            .toString()
    }

    fun key(hash: String, fileIndex: Int): String = "stream:$hash:$fileIndex"
}
