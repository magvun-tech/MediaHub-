package ru.proektor.torrentplugin.api

object TorrentPluginContract {

    const val API_VERSION = 4

    const val ACTION_PLUGIN = "ru.proektor.mediahub.plugin.TORRENT"
    const val ACTION_START = "ru.proektor.mediahub.plugin.TORRENT_START"
    const val ACTION_STOP = "ru.proektor.mediahub.plugin.TORRENT_STOP"
    const val ACTION_PERMISSION = "ru.proektor.mediahub.plugin.TORRENT_PERMISSION"

    const val PACKAGE = "ru.proektor.mediahub.torrentplugin"
    const val SERVICE = "ru.proektor.mediahub.torrentplugin.TorrentPluginService"
    const val PERMISSION_ACTIVITY = "ru.proektor.mediahub.torrentplugin.PluginPermissionActivity"

    const val PERMISSION = "ru.proektor.mediahub.permission.TORRENT_PLUGIN"

    const val MSG_STATUS = 101
    const val MSG_START = 102
    const val MSG_STOP = 103
    const val MSG_ADD = 104
    const val MSG_PAUSE = 105
    const val MSG_RESUME = 106
    const val MSG_REMOVE = 107
    const val MSG_RELOAD_STORAGE = 108
    const val MSG_DELETE_FILES = 109
    const val MSG_DELETE_ALL = 110
    const val MSG_LIBRARY = 111
    const val MSG_SELECT_FILES = 112

    const val KEY_STATUS = "status"
    const val KEY_ERROR = "error"
    const val KEY_LINK = "link"
    const val KEY_HASH = "hash"
    const val KEY_FILE_INDEXES = "file_indexes"
    const val KEY_START = "start"
}
