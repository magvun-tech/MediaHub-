package ru.proektor.mediahub.ui

import java.util.Locale

object CategoryCatalog {

    const val ADULT = "18+"
    const val OTHER = "Прочее"

    private val aliases = LinkedHashMap<String, String>()

    private val order = listOf(
        "Кино",
        "Сериалы",
        "Документальное",
        "Природа",
        "Спокойное",
        "Наука",
        "Путешествия",
        "Новости",
        "Политика",
        "Спорт",
        "Дети",
        "Музыка",
        "Развлечения",
        "Юмор",
        "Культура",
        "Образование",
        "Стиль жизни",
        "Кулинария",
        "Семья",
        "Авто",
        "Погода",
        "Бизнес",
        "Классика",
        "Анимация",
        "Религия",
        "Шопинг",
        "Общее",
        OTHER
    )

    private val rank = order.withIndex().associate { it.value to it.index }

    init {
        alias(
            "Кино",
            "movies",
            "movie",
            "film",
            "films",
            "cinema",
            "vod movies",
            "vod movies (en)",
            "кино",
            "фильмы",
            "кинопоказ",
            "кинопремьера",
            "премьера"
        )
        alias(
            "Сериалы",
            "series",
            "tv series",
            "soap",
            "soap opera",
            "drama",
            "сериалы",
            "сериал",
            "дорамы"
        )
        alias(
            "Документальное",
            "documentary",
            "documentaries",
            "documentaries (en)",
            "docu",
            "docs",
            "документальное",
            "документальные",
            "документалка",
            "познавательное",
            "научно-популярное"
        )
        alias(
            "Природа",
            "outdoor",
            "nature",
            "wildlife",
            "animal",
            "animals",
            "природа",
            "животные",
            "живая природа",
            "охота",
            "рыбалка",
            "охота и рыбалка"
        )
        alias(
            "Спокойное",
            "relax",
            "relaxation",
            "calm",
            "спокойное",
            "релакс"
        )
        alias("Наука", "science", "наука", "научное")
        alias("Путешествия", "travel", "travel+adventure", "путешествия", "туризм")
        alias("Новости", "news", "новости")
        alias(
            "Политика",
            "legislative",
            "politics",
            "политика",
            "законодательство"
        )
        alias("Спорт", "sport", "sports", "спорт")
        alias("Дети", "kids", "children", "детям", "дети", "детский", "детское")
        alias("Музыка", "music", "музыка")
        alias("Развлечения", "entertainment", "show", "shows", "развлечения", "шоу")
        alias("Юмор", "comedy", "humor", "humour", "юмор", "комедия", "комедии")
        alias("Культура", "culture", "культура", "искусство")
        alias(
            "Образование",
            "education",
            "educational",
            "образование",
            "образовательное",
            "просвещение"
        )
        alias("Стиль жизни", "lifestyle", "life style", "стиль жизни", "лайфстайл")
        alias("Кулинария", "cooking", "food", "cuisine", "кулинария", "еда", "кухня")
        alias("Семья", "family", "семья", "семейное", "семейный")
        alias("Авто", "auto", "automotive", "cars", "авто", "автомобили")
        alias("Погода", "weather", "погода")
        alias("Бизнес", "business", "бизнес", "деловой")
        alias("Классика", "classic", "classics", "классика")
        alias(
            "Анимация",
            "animation",
            "animated",
            "cartoon",
            "cartoons",
            "анимация",
            "мультфильмы",
            "мультики"
        )
        alias(
            "Религия",
            "religious",
            "religion",
            "религия",
            "духовное",
            "православие"
        )
        alias("Шопинг", "shop", "shopping", "магазин", "шопинг", "телемагазин")
        alias("Общее", "general", "public", "общее", "общий", "общие", "эфир")
        alias(
            OTHER,
            "undefined",
            "other",
            "others",
            "misc",
            "channels",
            "каналы",
            "test",
            "тест",
            "прочее",
            "другое",
            "разное"
        )
        alias(
            ADULT,
            "xxx",
            "adult",
            "adults",
            "18+",
            "18 plus",
            "erotic",
            "erotica",
            "porn",
            "porno",
            "adult movies",
            "xxx movies",
            "эротика",
            "эротические фильмы",
            "для взрослых",
            "взрослое",
            "взрослые"
        )
    }

    private fun alias(label: String, vararg names: String) {
        names.forEach { aliases[it.lowercase(Locale.ROOT)] = label }
    }

    fun labels(raw: String): List<String> =
        raw.split(';')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { label(it) }
            .distinct()

    fun isAdult(groups: Collection<String>): Boolean =
        groups.any { labels(it).contains(ADULT) }

    fun label(raw: String): String {
        val clean = raw.trim()
        if (clean.isBlank()) return OTHER
        return aliases[clean.lowercase(Locale.ROOT)] ?: clean
    }

    fun sorted(labels: Collection<String>): List<String> =
        labels.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedWith(
                compareBy<String>(
                    { if (it == ADULT) Int.MAX_VALUE else rank[it] ?: (rank[OTHER] ?: 0) + 1 },
                    { it.lowercase(Locale.ROOT) }
                )
            )
            .toList()
}
