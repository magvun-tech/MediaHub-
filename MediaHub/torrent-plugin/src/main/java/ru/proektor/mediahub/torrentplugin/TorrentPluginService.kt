package ru.proektor.mediahub.torrentplugin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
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
    private var storageManager: StorageManager? = null

    private val storageCallback = object : StorageManager.StorageVolumeCallback() {
        override fun onStateChanged(volume: StorageVolume) {
            runCatching { executor.execute { runCatching { engine.onStorageChanged() } } }
        }
    }

    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) {
            when (message.what) {
                TorrentPluginContract.MSG_STATUS -> reply(message)

                TorrentPluginContract.MSG_LIBRARY -> reply(message, includeFiles = true)

                TorrentPluginContract.MSG_START -> {
                    startTorrentSession()
                    reply(message)
                }

                TorrentPluginContract.MSG_STOP -> {
                    stopTorrentSessionInternal()
                    reply(message)
                    stopSelf()
                }

                TorrentPluginContract.MSG_ADD -> {
                    val link = message.data?.getString(TorrentPluginContract.KEY_LINK).orEmpty()
                    executeCommand(message) { engine.add(link) }
                }

                TorrentPluginContract.MSG_SELECT_FILES -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    val indexes = message.data
                        ?.getIntArray(TorrentPluginContract.KEY_FILE_INDEXES)
                        ?.toSet()
                        .orEmpty()
                    val start = message.data?.getBoolean(TorrentPluginContract.KEY_START) ?: true
                    executeCommand(message) { engine.selectFiles(hash, indexes, start) }
                }

                TorrentPluginContract.MSG_PAUSE -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    executeCommand(message) { engine.pause(hash) }
                }

                TorrentPluginContract.MSG_RESUME -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    executeCommand(message) { engine.resume(hash) }
                }

                TorrentPluginContract.MSG_REMOVE -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    executeCommand(message) { engine.remove(hash) }
                }

                TorrentPluginContract.MSG_DELETE_FILES -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    executeCommand(message) { engine.deleteFiles(hash) }
                }

                TorrentPluginContract.MSG_DELETE_ALL -> {
                    val hash = message.data?.getString(TorrentPluginContract.KEY_HASH).orEmpty()
                    executeCommand(message) { engine.deleteAll(hash) }
                }

                TorrentPluginContract.MSG_RELOAD_STORAGE -> {
                    if (!started) {
                        reply(message)
                    } else {
                        executor.execute {
                            engine.stop()
                            engine.start()
                            reply(message)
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
        storageManager = getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        runCatching {
            storageManager?.registerStorageVolumeCallback(mainExecutor, storageCallback)
        }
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
        runCatching { storageManager?.unregisterStorageVolumeCallback(storageCallback) }
        storageManager = null
        stopTorrentSessionInternal()
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun startTorrentSession() {
        if (started) return
        started = true
        pin = loadOrCreatePin()
        serviceError = ""

        startForeground(NOTIFICATION_ID, buildNotification())
        acquireLocks()

        executor.execute {
            engine.start()
            if (!started) {
                engine.stop()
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

    private fun stopTorrentSession() {
        if (!started) {
            stopSelf()
            return
        }
        stopTorrentSessionInternal()
        stopSelf()
    }

    private fun stopTorrentSessionInternal() {
        started = false
        server?.stop()
        server = null
        runCatching { engine.stop() }
        releaseLocks()
        runCatching { stopForeground(true) }
    }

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

    private fun startServer(): TorrentWebServer? {
        for (port in PORT_RANGE) {
            val candidate = TorrentWebServer(port, pin, engine)
            try {
                candidate.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                return candidate
            } catch (error: Throwable) {
                candidate.stop()
            }
        }
        return null
    }

    private fun executeCommand(message: Message, command: () -> Unit) {
        executor.execute {
            val error = runCatching { command() }.exceptionOrNull()
            handler.post {
                reply(message, error?.message)
            }
        }
    }

    private fun reply(
        request: Message,
        error: String? = null,
        includeFiles: Boolean = false
    ) {
        val target = request.replyTo ?: return
        val bundle = Bundle().apply {
            putString(TorrentPluginContract.KEY_STATUS, statusJson(includeFiles))
            if (!error.isNullOrBlank()) {
                putString(TorrentPluginContract.KEY_ERROR, error)
            }
        }
        val response = Message.obtain(null, request.what).apply {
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
        const val DAY_FORMAT = "yyyyMMdd"
        val PIN_PATTERN = Regex("\\d{6}")
        val PORT_RANGE = 8080..8090
    }
}
