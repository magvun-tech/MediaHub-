package ru.proektor.mediahub.data

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class ChannelProbe { ALIVE, DEAD, UNKNOWN }

object ChannelChecker {

    private const val USER_AGENT = "MediaHub/0.1"
    private const val MAX_MANIFEST_BYTES = 512L * 1024
    private const val KEY_BYTES = 8

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(false)
        .build()

    fun statusKey(url: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        return hash.take(KEY_BYTES).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    fun probe(url: String): ChannelProbe {
        val target = url.trim()
        if (target.isEmpty()) return ChannelProbe.DEAD

        val scheme = target.substringBefore(':', "").lowercase(Locale.ROOT)
        return when (scheme) {
            "file" -> if (fileAvailable(target)) ChannelProbe.ALIVE else ChannelProbe.DEAD
            "http", "https" -> httpProbe(target)
            else -> ChannelProbe.DEAD
        }
    }

    private fun fileAvailable(url: String): Boolean = runCatching {
        val uri = URI(url)
        val file = uri.path?.let { File(it) } ?: return false
        file.isFile && file.length() > 0
    }.getOrDefault(false)

    private fun httpProbe(url: String): ChannelProbe = try {
        client.newCall(request(url)).execute().use { response ->
            when {
                response.code == 429 || response.code in 500..599 -> ChannelProbe.UNKNOWN
                !response.isSuccessful -> ChannelProbe.DEAD
                else -> bodyProbe(response)
            }
        }
    } catch (error: Exception) {
        ChannelProbe.DEAD
    }

    private fun bodyProbe(response: okhttp3.Response): ChannelProbe {
        val body = response.body ?: return ChannelProbe.DEAD
        val mime = body.contentType()?.toString()?.lowercase(Locale.ROOT).orEmpty()
        if (mime.startsWith("text/html") || mime.startsWith("application/xhtml")) {
            return ChannelProbe.DEAD
        }

        val path = response.request.url.encodedPath.lowercase(Locale.ROOT)
        if (mime.contains("mpegurl") || path.endsWith(".m3u8")) {
            val manifest = response.peekBody(MAX_MANIFEST_BYTES).string()
            val lines = manifest.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()
            if (lines.firstOrNull()?.removePrefix("\uFEFF") != "#EXTM3U") return ChannelProbe.DEAD
            return if (lines.any { !it.startsWith("#") }) ChannelProbe.ALIVE else ChannelProbe.DEAD
        }

        val source = body.source()
        return if (source.request(1)) ChannelProbe.ALIVE else ChannelProbe.DEAD
    }

    private fun request(url: String): Request = Request.Builder()
        .url(url)
        .header("User-Agent", USER_AGENT)
        .header("Accept", "*/*")
        .build()
}
