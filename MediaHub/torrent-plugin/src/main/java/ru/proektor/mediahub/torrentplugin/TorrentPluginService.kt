package ru.proektor.mediahub.torrentplugin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import ru.proektor.torrentplugin.api.TorrentPluginContract
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class TorrentPluginService : Service() {

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var engine: TorrentEngine
    @Volatile private var server: TorrentWebServer? = null
    @Volatile private var started = false
    @Volatile private var pin = ""
    @Volatile private var serviceError = ""
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var screenReceiverRegistered = false
    @Volatile private var modeDesired = false

    private val storageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            runCatching { executor.execute { runCatching { engine.onStorageChanged() } } }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            runCatching { executor.execute { recoverAfterWake() } }
        }
    }

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) {
            val target = message.replyTo
            val what = message.what
            when (what) {
                TorrentPluginContract.MSG_STATUS -> runCatching {
                    executor.execute { reply(target, what) }
                }

                TorrentPluginContract.MSG_LIBRARY -> runCatching {
                    executor.execute { reply(target, what, includeFiles = true) }
                }

                TorrentPluginContract.MSG_START -> {
                    startTorrentSession()
                    reply(target, what)
                }

                TorrentPluginContract.MSG_STOP -> {
                    serviceError = ""
                    clearStorageError()
                    persistModeDesired(false)
                    stopTorrentSessionInternal()
                    reply(target, what)
                    stopSelf()
                }

                TorrentPluginContract.MSG_ADD -> {
                    val link = message.data?.getString(TorrentPluginContract.KEY_LINK).orEmpty()
                    executeCommand(target, what) { engine.add(link) }
                }

                TorrentPluginContract.MSG_SELECT_FILES -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    val indexes = message.data
                        ?.getIntArray(TorrentPluginContract.KEY_FILE_INDEXES)
                        ?.toSet()
                        .orEmpty()
                    val start = message.data?.getBoolean(TorrentPluginContract.KEY_START) ?: true
                    executeCommand(target, what) { engine.selectFiles(hash, indexes, start) }
                }

                TorrentPluginContract.MSG_PAUSE -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    executeCommand(target, what) { engine.pause(hash) }
                }

                TorrentPluginContract.MSG_RESUME -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    executeCommand(target, what) { engine.resume(hash) }
                }

                TorrentPluginContract.MSG_REMOVE -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    executeCommand(target, what) { engine.remove(hash) }
                }

                TorrentPluginContract.MSG_DELETE_FILES -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    executeCommand(target, what) { engine.deleteFiles(hash) }
                }

                TorrentPluginContract.MSG_DELETE_ALL -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    executeCommand(target, what) { engine.deleteAll(hash) }
                }

                TorrentPluginContract.MSG_RELOAD_STORAGE -> {
                    if (!started) {
                        reply(target, what)
                    } else {
                        runCatching {
                            executor.execute {
                                engine.stop()
                                engine.start()
                                reply(target, what)
                            }
                        }
                    }
                }
            }
        }
    }

    private val messenger = Messenger(handler)

    override fun onCreate() {
        super.onCreate()
        engine = TorrentEngine(this)
        serviceError = loadStorageError()
        modeDesired = loadModeDesired()
        engine.onStorageLost = {
            runCatching { executor.execute { failTorrentSession(STORAGE_LOST_MESSAGE) } }
        }
        registerStorageReceiver()
        registerNetworkMonitor()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == TorrentPluginContract.ACTION_STOP) {
            stopTorrentSession()
            return START_NOT_STICKY
        }
        startTorrentSession()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        runCatching { unregisterReceiver(storageReceiver) }
        unregisterScreenReceiver()
        networkCallback?.let { callback ->
            runCatching {
                (getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
                    ?.unregisterNetworkCallback(callback)
            }
        }
        networkCallback = null
        stopTorrentSessionInternal()
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun startTorrentSession() {
        if (started) return
        started = true
        pin = loadOrCreatePin()
        serviceError = ""
        clearStorageError()
        persistModeDesired(true)

        startForeground(NOTIFICATION_ID, buildNotification())
        acquireLocks()
        registerScreenReceiver()

        executor.execute {
            engine.start()
            if (!started) {
                engine.stop()
                return@execute
            }
            if (!engine.isRunning()) {
                failTorrentSession(
                    engine.errorMessage().ifBlank { NO_STORAGE_MESSAGE }
                )
                return@execute
            }
            val candidate = startServer()
            server = candidate
            if (!started) {
                candidate?.stop()
                server = null
                return@execute
            }
            if (candidate == null) {
                serviceError = "Не удалось открыть порт для web-интерфейса"
            }
            updateNotification()
        }
    }

    private fun failTorrentSession(message: String) {
        if (!started) return
        serviceError = message
        persistStorageError(message)
        persistModeDesired(false)
        stopTorrentSessionInternal()
        stopSelf()
    }

    private fun stopTorrentSession() {
        serviceError = ""
        clearStorageError()
        persistModeDesired(false)
        if (!started) {
            stopSelf()
            return
        }
        stopTorrentSessionInternal()
        stopSelf()
    }

    private fun stopTorrentSessionInternal() {
        started = false
        unregisterScreenReceiver()
        server?.stop()
        server = null
        runCatching { engine.stop() }
        releaseLocks()
        runCatching { stopForeground(true) }
    }

    private fun recoverAfterWake() {
        if (!started) return
        if (!engine.isRunning()) {
            engine.start()
            if (!engine.isRunning()) {
                failTorrentSession(engine.errorMessage().ifBlank { NO_STORAGE_MESSAGE })
                return
            }
        }
        val current = server
        if (current == null || !current.isAlive()) {
            current?.stop()
            val candidate = startServer()
            server = candidate
            if (candidate == null) {
                serviceError = "Не удалось открыть порт для web-интерфейса"
            }
        }
        refreshNetwork()
        updateNotification()
    }

    private fun refreshNetwork() {
        server?.invalidateHost()
        engine.reopenNetwork()
    }

    private fun registerNetworkMonitor() {
        val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runCatching { executor.execute { refreshNetwork() } }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                runCatching { executor.execute { refreshNetwork() } }
            }

            override fun onLost(network: Network) {
                runCatching { executor.execute { server?.invalidateHost() } }
            }
        }
        networkCallback = callback
        runCatching { connectivity.registerDefaultNetworkCallback(callback) }
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            registerReceiver(screenReceiver, filter)
            screenReceiverRegistered = true
        }
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        screenReceiverRegistered = false
        runCatching { unregisterReceiver(screenReceiver) }
    }

    private fun loadModeDesired(): Boolean {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_MODE_ENABLED, false)) return false
        return prefs.getInt(KEY_MODE_BOOT_COUNT, -1) == currentBootCount()
    }

    private fun persistModeDesired(enabled: Boolean) {
        modeDesired = enabled
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MODE_ENABLED, enabled)
            .putInt(KEY_MODE_BOOT_COUNT, currentBootCount())
            .apply()
    }

    private fun currentBootCount(): Int =
        Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)

    private fun loadOrCreatePin(): String {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = SimpleDateFormat(DAY_FORMAT, Locale.US).format(Date())
        val savedPin = prefs.getString(KEY_PIN, "").orEmpty()
        val savedDay = prefs.getString(KEY_PIN_DAY, "").orEmpty()
        if (savedDay == today && PIN_PATTERN.matches(savedPin)) return savedPin
        val generated = String.format(Locale.US, "%06d", SecureRandom().nextInt(1_000_000))
        prefs.edit()
            .putString(KEY_PIN, generated)
            .putString(KEY_PIN_DAY, today)
            .apply()
        return generated
    }

    private fun loadStorageError(): String =
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_ERROR, "")
            .orEmpty()

    private fun registerStorageReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        runCatching { registerReceiver(storageReceiver, filter) }
    }

    private fun persistStorageError(message: String) {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_ERROR, message)
            .apply()
    }

    private fun clearStorageError() {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_ERROR)
            .apply()
    }

    private fun startServer(): TorrentWebServer? {
        for (port in PORT_RANGE) {
            val candidate = TorrentWebServer(applicationContext, port, pin, engine)
            try {
                candidate.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                return candidate
            } catch (error: Throwable) {
                candidate.stop()
            }
        }
        return null
    }

    private fun executeCommand(target: Messenger?, what: Int, command: () -> Unit) {
        runCatching {
            executor.execute {
                val error = runCatching { command() }.exceptionOrNull()
                handler.post {
                    reply(target, what, error?.message)
                }
            }
        }
    }

    private fun reply(
        target: Messenger?,
        what: Int,
        error: String? = null,
        includeFiles: Boolean = false
    ) {
        if (target == null) return
        val bundle = Bundle().apply {
            putString(TorrentPluginContract.KEY_STATUS, statusJson(includeFiles))
            if (!error.isNullOrBlank()) {
                putString(TorrentPluginContract.KEY_ERROR, error)
            }
        }
        val response = Message.obtain(null, what).apply {
            data = bundle
        }
        runCatching { target.send(response) }
    }

    private fun statusJson(includeFiles: Boolean = false): String {
        val data = JSONObject(engine.statusJson(includeFiles))
        val engineError = data.optString("error")
        val error = listOf(engineError, serviceError)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
        data.put("running", started)
        data.put("desiredRunning", modeDesired)
        data.put("webUrl", server?.lanUrl.orEmpty())
        data.put("localUrl", server?.localUrl.orEmpty())
        data.put("stream", TorrentStreamExperiment.ENABLED)
        data.put("pin", pin)
        data.put("error", error)
        data.put("pluginApiVersion", TorrentPluginContract.API_VERSION)
        return data.toString()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Торрент-режим",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Загрузка торрентов на диск"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val stop = PendingIntent.getService(
            this,
            0,
            Intent(this, TorrentPluginService::class.java)
                .setAction(TorrentPluginContract.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Торрент-режим включён")
            .setContentText("Загрузки на диск. Web UI на телефоне.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Остановить", stop)
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun acquireLocks() {
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$WAKELOCK_TAG:torrent").apply {
            setReferenceCounted(false)
            acquire()
        }

        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        wifiLock = runCatching {
            wifi?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "$WAKELOCK_TAG:wifi")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
    }

    private fun releaseLocks() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
        runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
        wifiLock = null
    }

    private companion object {
        const val CHANNEL_ID = "torrent_mode"
        const val NOTIFICATION_ID = 1042
        const val WAKELOCK_TAG = "MediaHubTorrent"
        const val PREFS_NAME = "torrent_plugin"
        const val KEY_PIN = "web_pin"
        const val KEY_PIN_DAY = "web_pin_day"
        const val KEY_LAST_ERROR = "last_storage_error"
        const val KEY_MODE_ENABLED = "mode_enabled"
        const val KEY_MODE_BOOT_COUNT = "mode_boot_count"
        const val NO_STORAGE_MESSAGE =
            "Внешний накопитель не найден. Подключите SSD и включите торрент-режим снова."
        const val STORAGE_LOST_MESSAGE =
            "Накопитель отключён — торрент-режим выключен. Подключите SSD и включите режим снова."
        const val DAY_FORMAT = "yyyyMMdd"
        val PIN_PATTERN = Regex("\\d{6}")
        val PORT_RANGE = 8080..8090
    }
}
