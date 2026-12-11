package ru.proektor.mediahub.data

enum class BackgroundStyle(val id: String) {
    BEACH("beach"),
    QUIDDITCH("quidditch"),
    UNDERWATER("underwater");

    companion object {
        fun fromId(id: String?): BackgroundStyle =
            values().firstOrNull { it.id == id } ?: BEACH
    }
}
