package ru.proektor.mediahub.online

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class OnlineHttp {

    private val cookieJar = SessionCookieJar()

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    fun get(url: HttpUrl, headers: Map<String, String> = emptyMap()): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")

        headers.forEach { (name, value) ->
            request.header(name, value)
        }

        client.newCall(request.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw OnlineException("HTTP ${response.code}")
            }

            val body = response.body ?: throw OnlineException("Пустой ответ")
            if (body.contentLength() > MAX_BYTES) {
                throw OnlineException("Ответ слишком большой")
            }

            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0

            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_BYTES) {
                        throw OnlineException("Ответ слишком большой")
                    }
                    output.write(buffer, 0, read)
                }
            }

            return output.toString(Charsets.UTF_8.name())
        }
    }

    fun cookieHeader(url: HttpUrl): String? {
        val cookies = cookieJar.loadForRequest(url)
        if (cookies.isEmpty()) return null
        return cookies.joinToString("; ") { "${it.name}=${it.value}" }
    }

    private class SessionCookieJar : CookieJar {

        private val store = ConcurrentHashMap<String, Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val now = System.currentTimeMillis()
            cookies.forEach { cookie ->
                val key = key(cookie)
                if (cookie.expiresAt <= now) {
                    store.remove(key)
                } else {
                    store[key] = cookie
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            val expired = mutableListOf<String>()
            val result = mutableListOf<Cookie>()

            store.forEach { (key, cookie) ->
                if (cookie.expiresAt <= now) {
                    expired += key
                } else if (cookie.matches(url)) {
                    result += cookie
                }
            }

            expired.forEach(store::remove)
            return result
        }

        private fun key(cookie: Cookie): String =
            "${cookie.domain}|${cookie.path}|${cookie.name}"
    }

    companion object {
        private const val USER_AGENT = "MediaHub/0.1"
        private const val MAX_BYTES = 2 * 1024 * 1024
    }
}
