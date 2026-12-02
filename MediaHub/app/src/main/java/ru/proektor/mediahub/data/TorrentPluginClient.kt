package ru.proektor.mediahub.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import ru.proektor.torrentplugin.api.TorrentPluginContract

class TorrentPluginClient(private val context: Context) {

    var onStatus: ((String?, String?) -> Unit)? = null

    private var serviceMessenger: Messenger? = null
    private var connection: ServiceConnection? = null
    private var pluginPackage: String? = null

    private val incoming = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) {
            val status = message.data?.getString(TorrentPluginContract.KEY_STATUS)
            val error = message.data?.getString(TorrentPluginContract.KEY_ERROR)
            onStatus?.invoke(status, error)
        }
    })

    val installed: Boolean
        get() = findPackage() != null

    val connected: Boolean
        get() = serviceMessenger != null

    fun findPackage(): String? {
        if (pluginPackage != null) return pluginPackage
        val intent = Intent(TorrentPluginContract.ACTION_PLUGIN)
        val services = runCatching {
            context.packageManager.queryIntentServices(intent, 0)
        }.getOrDefault(emptyList())
        val declared = services.firstOrNull {
            it.serviceInfo.permission == TorrentPluginContract.PERMISSION
        }
        val known = services.firstOrNull {
            it.serviceInfo.packageName == TorrentPluginContract.PACKAGE
        }
        pluginPackage = (declared ?: known)?.serviceInfo?.packageName
        return pluginPackage
    }

    fun connect(onConnected: () -> Unit): Boolean {
        if (serviceMessenger != null) {
            onConnected()
            return true
        }
        val packageName = findPackage() ?: return false
        if (connection != null) {
            disconnect()
        }

        val intent = Intent(TorrentPluginContract.ACTION_PLUGIN).setComponent(
            ComponentName(packageName, TorrentPluginContract.SERVICE)
        )
        val serviceConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (service == null) return
                serviceMessenger = Messenger(service)
                onConnected()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                serviceMessenger = null
            }
        }
        connection = serviceConnection
        return runCatching {
            context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
    }

    fun disconnect() {
        connection?.let { runCatching { context.unbindService(it) } }
        connection = null
        serviceMessenger = null
    }

    fun startMode(): Boolean {
        val packageName = findPackage() ?: return false
        val intent = Intent(TorrentPluginContract.ACTION_START).setComponent(
            ComponentName(packageName, TorrentPluginContract.SERVICE)
        )
        return runCatching {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            true
        }.getOrDefault(false)
    }

    fun stopMode() {
        if (serviceMessenger != null) {
            send(TorrentPluginContract.MSG_STOP, null)
            return
        }
        val packageName = findPackage()
        if (packageName != null) {
            runCatching {
                context.stopService(
                    Intent(TorrentPluginContract.ACTION_STOP).setComponent(
                        ComponentName(packageName, TorrentPluginContract.SERVICE)
                    )
                )
            }
        }
    }

    fun requestStatus() {
        send(TorrentPluginContract.MSG_STATUS, null)
    }

    fun requestLibrary() {
        send(TorrentPluginContract.MSG_LIBRARY, null)
    }

    fun addMagnet(link: String) {
        send(TorrentPluginContract.MSG_ADD, Bundle().apply {
            putString(TorrentPluginContract.KEY_LINK, link)
        })
    }

    fun selectFiles(hash: String, indexes: Set<Int>, start: Boolean) {
        send(TorrentPluginContract.MSG_SELECT_FILES, Bundle().apply {
            putString(TorrentPluginContract.KEY_HASH, hash)
            putIntArray(TorrentPluginContract.KEY_FILE_INDEXES, indexes.toIntArray())
            putBoolean(TorrentPluginContract.KEY_START, start)
        })
    }

    fun pause(hash: String) {
        sendCommand(TorrentPluginContract.MSG_PAUSE, hash)
    }

    fun resume(hash: String) {
        sendCommand(TorrentPluginContract.MSG_RESUME, hash)
    }

    fun remove(hash: String) {
        sendCommand(TorrentPluginContract.MSG_REMOVE, hash)
    }

    fun deleteFiles(hash: String) {
        sendCommand(TorrentPluginContract.MSG_DELETE_FILES, hash)
    }

    fun deleteAll(hash: String) {
        sendCommand(TorrentPluginContract.MSG_DELETE_ALL, hash)
    }

    fun reloadStorage() {
        send(TorrentPluginContract.MSG_RELOAD_STORAGE, null)
    }

    fun openPermissionScreen(): Boolean {
        val packageName = findPackage() ?: return false
        val intent = Intent().setComponent(
            ComponentName(packageName, TorrentPluginContract.PERMISSION_ACTIVITY)
        )
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun sendCommand(what: Int, hash: String) {
        send(what, Bundle().apply {
            putString(TorrentPluginContract.KEY_HASH, hash)
        })
    }

    private fun send(what: Int, data: Bundle?) {
        val messenger = serviceMessenger ?: return
        val message = Message.obtain(null, what).apply {
            this.data = data
            replyTo = incoming
        }
        try {
            messenger.send(message)
        } catch (error: RemoteException) {
            serviceMessenger = null
        }
    }
}
