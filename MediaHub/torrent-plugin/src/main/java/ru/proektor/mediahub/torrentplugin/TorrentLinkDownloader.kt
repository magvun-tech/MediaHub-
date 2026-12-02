package ru.proektor.mediahub.torrentplugin

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal const val MAX_TORRENT_SIZE = 32L * 1024 * 1024

class TorrentLinkDownloader {

    fun fetch(url: String): ByteArray = try {
        request(url)
    } catch (error: IllegalArgumentException) {
        throw error
    } catch (error: IOException) {
        throw IllegalArgumentException("Не удалось скачать .torrent по ссылке")
    }

    fun fileName(url: String): String {
        val path = runCatching { URL(url).path }.getOrDefault("")
        return path.substringAfterLast('/').substringBefore('?').ifBlank { "download.torrent" }
    }

    private fun request(url: String): ByteArray {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            val connection = open(current)
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IllegalArgumentException("Ссылка перенаправляет без адреса")
                    current = URL(URL(current), location).toString()
                } else if (code !in 200..299) {
                    throw IllegalArgumentException("Сервер вернул HTTP $code")
                } else {
                    return readBody(connection)
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IllegalArgumentException("Слишком много перенаправлений")
    }

    private fun open(url: String): HttpURLConnection {
        val parsed = runCatching { URL(url) }.getOrNull()
            ?: throw IllegalArgumentException("Некорректная ссылка")
        if (!parsed.protocol.equals("http", ignoreCase = true) &&
            !parsed.protocol.equals("https", ignoreCase = true)
        ) {
            throw IllegalArgumentException("Поддерживаются только http и https")
        }
        return (parsed.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT
            readTimeout = READ_TIMEOUT
            setRequestProperty("User-Agent", "MediaHub Torrent")
            setRequestProperty("Accept", "application/x-bittorrent,*/*")
        }
    }

    private fun readBody(connection: HttpURLConnection): ByteArray {
        if (connection.contentLengthLong > MAX_TORRENT_SIZE) {
            throw IllegalArgumentException("Файл больше 32 МБ")
        }
        connection.inputStream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_TORRENT_SIZE) {
                    throw IllegalArgumentException("Файл больше 32 МБ")
                }
                output.write(buffer, 0, read)
            }
            return output.toByteArray()
        }
    }

    companion object {
        private const val MAX_REDIRECTS = 3
        private const val CONNECT_TIMEOUT = 10_000
        private const val READ_TIMEOUT = 20_000
        private const val BUFFER_SIZE = 16 * 1024
    }
}
