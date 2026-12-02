package ru.proektor.mediahub.data

enum class BeachActivity(val id: String) {
    STARS("stars"),
    SLEEP("sleep"),
    SUNRISE("sunrise"),
    KITE("kite"),
    RUN("run"),
    SANDCASTLE("sandcastle"),
    SWIM("swim"),
    FRISBEE("frisbee"),
    PICNIC("picnic"),
    LOG("log"),
    FISHING("fishing"),
    BOAT("boat"),
    CAMPFIRE("campfire"),
    DANCE("dance");

    companion object {
        fun fromId(id: String): BeachActivity? = values().firstOrNull { it.id == id }
    }
}
