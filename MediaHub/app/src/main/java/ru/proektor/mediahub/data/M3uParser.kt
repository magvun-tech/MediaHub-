package ru.proektor.mediahub.data

import java.util.Locale

object M3uParser {

    private val doubleQuoted = Regex("""([A-Za-z0-9_-]+)\s*=\s*"([^"]*)"""")
    private val singleQuoted = Regex("""([A-Za-z0-9_-]+)\s*=\s*'([^']*)'""")

    fun parse(content: String): List<Channel> {
        val text = content.removePrefix("\uFEFF")
        val result = LinkedHashMap<String, Channel>()
        var pending: Channel? = null
        var group = "Каналы"
        var index = 0

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            when {
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val attrs = attributes(line)
                    val title = afterComma(line).ifBlank { attrs["tvg-name"].orEmpty() }
                    val name = title.ifBlank { "Канал ${index + 1}" }
                    val streamId = attrs["tvg-id"].orEmpty().ifBlank { line }
                    val id = streamId.ifBlank { name }
                    val logo = attrs["tvg-logo"].orEmpty().ifBlank { null }
                    val groupName = attrs["group-title"].orEmpty().ifBlank { group }
                    val groups = groupName.split(';')
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .ifEmpty { listOf("Каналы") }
                    pending = Channel(
                        id = id,
                        name = name,
                        url = "",
                        logo = logo,
                        group = groups.first(),
                        groups = groups
                    )
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    group = line.substringAfter(':').trim().ifBlank { "Каналы" }
                }

                line.startsWith("#") -> Unit

                else -> {
                    val channel = pending
                    if (channel != null) {
                        val uniqueId = if (result.containsKey(channel.id)) {
                            "${channel.id}#$index"
                        } else {
                            channel.id
                        }
                        result[uniqueId] = channel.copy(id = uniqueId, url = line)
                        pending = null
                        index++
                    }
                }
            }
        }

        return result.values.toList()
    }

    private fun attributes(line: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        doubleQuoted.findAll(line).forEach { map[it.groupValues[1].lowercase(Locale.ROOT)] = it.groupValues[2] }
        singleQuoted.findAll(line).forEach { map.putIfAbsent(it.groupValues[1].lowercase(Locale.ROOT), it.groupValues[2]) }
        return map
    }

    private fun afterComma(line: String): String {
        var quoted = false
        var quoteChar = ' '
        line.forEachIndexed { position, char ->
            when {
                char == '"' || char == '\'' -> {
                    if (!quoted) {
                        quoted = true
                        quoteChar = char
                    } else if (char == quoteChar) {
                        quoted = false
                    }
                }

                char == ',' && !quoted -> {
                    return line.substring(position + 1).trim()
                }
            }
        }
        return ""
    }
}
