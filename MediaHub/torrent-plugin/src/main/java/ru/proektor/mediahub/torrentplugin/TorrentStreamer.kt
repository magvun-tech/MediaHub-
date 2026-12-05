package ru.proektor.mediahub.torrentplugin

import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Locale

data class StreamFile(
    val hash: String,
    val index: Int,
    val relativePath: String,
    val file: File,
    val size: Long,
    val fileOffset: Long,
    val firstPiece: Int,
    val pieceLength: Int
)

private const val STREAM_READ_TIMEOUT_MS = 30_000L

object TorrentStreamExperiment {

    const val ENABLED = true
    const val PATH = "/api/stream"

    private const val PRELOAD_BYTES = 4L * 1024 * 1024
    private const val PRELOAD_TIMEOUT_MS = 15_000L
    private val INFO_HASH = Regex("(?i)[a-f0-9]{40}")

    fun serve(engine: TorrentEngine, session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        val hash = session.parameters["hash"]?.firstOrNull().orEmpty()
        val index = session.parameters["index"]?.firstOrNull()?.toIntOrNull() ?: -1
        if (!INFO_HASH.matches(hash) || index < 0) {
            return error(NanoHTTPD.Response.Status.BAD_REQUEST, "Неверный hash или index")
        }

        val stream = engine.prepareStream(hash, index)
            ?: return error(NanoHTTPD.Response.Status.NOT_FOUND, "Файл недоступен для потока")
        if (stream.size <= 0L) {
            return error(NanoHTTPD.Response.Status.NOT_FOUND, "Пустой файл")
        }

        val range = parseRange(session.headers["range"], stream.size)
        if (range != null && range.start >= stream.size) {
            return error(
                NanoHTTPD.Response.Status.RANGE_NOT_SATISFIABLE,
                "Range not satisfiable"
            ).apply {
                addHeader("Content-Range", "bytes */${stream.size}")
            }
        }

        val start = range?.start ?: 0L
        val end = range?.end ?: (stream.size - 1L)
        val length = end - start + 1L

        val body = if (session.method == NanoHTTPD.Method.GET) {
            TorrentStreamInput(engine, hash, index, stream.file, start, length)
        } else {
            null
        }

        if (body != null && engine.streamAvailable(hash, index, start) <= 0L) {
            engine.awaitStreamBytes(
                hash,
                index,
                start,
                minOf(PRELOAD_BYTES, length),
                PRELOAD_TIMEOUT_MS
            )
        }

        val status = if (range != null) {
            NanoHTTPD.Response.Status.PARTIAL_CONTENT
        } else {
            NanoHTTPD.Response.Status.OK
        }
        return try {
            NanoHTTPD.newFixedLengthResponse(status, mimeType(stream.file.name), body, length).apply {
                addHeader("Accept-Ranges", "bytes")
                addHeader("Cache-Control", "no-store")
                if (range != null) {
                    addHeader("Content-Range", "bytes $start-$end/${stream.size}")
                }
            }
        } catch (error: Throwable) {
            body?.close()
            throw error
        }
    }

    private fun error(status: NanoHTTPD.Response.IStatus, message: String): NanoHTTPD.Response =
        NanoHTTPD.newFixedLengthResponse(status, "text/plain; charset=utf-8", message).apply {
            addHeader("Cache-Control", "no-store")
        }

    private fun parseRange(header: String?, size: Long): ByteRange? {
        if (header == null || !header.startsWith("bytes=", ignoreCase = true)) return null
        val spec = header.substringAfter('=').substringBefore(',').trim()
        val dash = spec.indexOf('-')
        if (dash < 0) return null
        val first = spec.substring(0, dash).trim()
        val last = spec.substring(dash + 1).trim()

        val start: Long
        val end: Long
        if (first.isEmpty()) {
            val suffix = last.toLongOrNull() ?: return null
            if (suffix <= 0L) return null
            start = (size - suffix).coerceAtLeast(0L)
            end = size - 1L
        } else {
            start = first.toLongOrNull() ?: return null
            if (start >= size) return ByteRange(start, size - 1L)
            end = if (last.isEmpty()) {
                size - 1L
            } else {
                (last.toLongOrNull() ?: return null).coerceAtMost(size - 1L)
            }
        }

        if (start < 0L || end < start) return null
        return ByteRange(start, end)
    }

    private fun mimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "ts", "m2ts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "wmv" -> "video/x-ms-wmv"
        "mpg", "mpeg" -> "video/mpeg"
        else -> "application/octet-stream"
    }

    private data class ByteRange(val start: Long, val end: Long)
}

private class TorrentStreamInput(
    private val engine: TorrentEngine,
    private val hash: String,
    private val index: Int,
    private val file: File,
    private val start: Long,
    private val length: Long
) : InputStream() {

    private var position = start
    private var remaining = length
    private var availableUntil = start
    private var access: RandomAccessFile? = null
    private var closed = false

    init {
        engine.streamOpened(hash, index, start)
    }

    override fun read(): Int {
        val one = ByteArray(1)
        val read = read(one, 0, 1)
        return if (read < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (closed) throw IOException("Поток закрыт")
        if (len == 0) return 0
        if (remaining <= 0L) return -1

        if (position >= availableUntil) {
            var available = engine.streamAvailable(hash, index, position)
            if (available <= 0L) {
                engine.steerStream(hash, index, position)
                available = engine.awaitStreamBytes(
                    hash,
                    index,
                    position,
                    1L,
                    STREAM_READ_TIMEOUT_MS
                )
            }
            if (available <= 0L) throw IOException("Нет данных от торрента")
            availableUntil = position + available
        }

        val want = minOf(len.toLong(), remaining, availableUntil - position).toInt().coerceAtLeast(1)
        val source = access ?: RandomAccessFile(file, "r").also { access = it }
        source.seek(position)
        val read = source.read(b, off, want)
        if (read <= 0) throw IOException("Не удалось прочитать файл торрента")
        position += read
        remaining -= read
        return read
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { access?.close() }
        access = null
        engine.streamClosed(hash, index)
    }
}
