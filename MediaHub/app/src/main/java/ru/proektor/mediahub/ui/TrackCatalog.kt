package ru.proektor.mediahub.ui

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Tracks
import java.util.Locale

data class TrackOption(
    val group: Tracks.Group,
    val index: Int,
    val key: String,
    val language: String,
    val label: String,
    val typeIndex: Int,
    val selected: Boolean
)

object TrackCatalog {

    fun options(tracks: Tracks, type: Int): List<TrackOption> {
        val result = ArrayList<TrackOption>()
        var typeIndex = 0
        tracks.groups.forEach { group ->
            if (group.type != type) return@forEach
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                result.add(
                    TrackOption(
                        group = group,
                        index = i,
                        key = keyOf(format),
                        language = languageOf(format),
                        label = labelOf(format, type),
                        typeIndex = typeIndex,
                        selected = group.isTrackSelected(i)
                    )
                )
                typeIndex++
            }
        }
        return result
    }

    fun selected(tracks: Tracks, type: Int): TrackOption? =
        options(tracks, type).firstOrNull { it.selected }

    fun choose(
        tracks: Tracks,
        type: Int,
        key: String,
        language: String,
        index: Int
    ): TrackOption? {
        val candidates = options(tracks, type)
        if (candidates.isEmpty()) return null

        if (key.any { it.isLetterOrDigit() }) {
            candidates.firstOrNull { it.key == key }?.let { return it }
        }
        if (language.isNotBlank()) {
            candidates.firstOrNull { it.language == language }?.let { return it }
        }
        return candidates.getOrNull(index) ?: candidates.first()
    }

    fun keyOf(format: Format): String =
        "${languageOf(format)}|${format.label.orEmpty().trim().lowercase(Locale.ROOT)}"

    fun labelOf(format: Format, type: Int): String {
        val name = format.label?.takeIf { it.isNotBlank() }
            ?: languageName(format.language)
            ?: "Дорожка"
        if (type == C.TRACK_TYPE_TEXT) return name

        val channels = channelName(format.channelCount)
        return if (channels.isBlank()) name else "$name, $channels"
    }

    private fun languageOf(format: Format): String =
        format.language.orEmpty().trim().lowercase(Locale.ROOT)

    private fun channelName(count: Int): String = when (count) {
        1 -> "моно"
        2 -> "стерео"
        6 -> "5.1"
        8 -> "7.1"
        else -> ""
    }

    private fun languageName(language: String?): String? {
        val code = language.orEmpty().trim().lowercase(Locale.ROOT)
        return when (code) {
            "ru", "rus" -> "Русский"
            "uk", "ukr" -> "Украинский"
            "en", "eng" -> "Английский"
            "de", "deu", "ger" -> "Немецкий"
            "fr", "fra", "fre" -> "Французский"
            "es", "spa" -> "Испанский"
            "it", "ita" -> "Итальянский"
            "pl", "pol" -> "Польский"
            "tr", "tur" -> "Турецкий"
            "ja", "jpn" -> "Японский"
            "ko", "kor" -> "Корейский"
            "zh", "chi", "zho" -> "Китайский"
            else -> code.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT)
        }
    }
}
