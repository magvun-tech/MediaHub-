package ru.proektor.mediahub.ui

import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.TorrentPluginClient
import ru.proektor.mediahub.util.QrCode
import ru.proektor.mediahub.util.formatSize

class TorrentModePanel(
    private val fragment: Fragment,
    root: View,
    private val onOpenSection: () -> Unit
) {

    private val context = root.context
    private val client = TorrentPluginClient(context)
    private val pluginState: TextView = root.findViewById(R.id.torrentPluginState)
    private val modeState: TextView = root.findViewById(R.id.torrentModeState)
    private val toggle: Button = root.findViewById(R.id.torrentToggleMode)
    private val permission: Button = root.findViewById(R.id.torrentPermission)
    private val webUrl: TextView = root.findViewById(R.id.torrentWebUrl)
    private val pin: TextView = root.findViewById(R.id.torrentPin)
    private val qr: ImageView = root.findViewById(R.id.qrCode)
    private val savePath: TextView = root.findViewById(R.id.torrentSavePath)
    private val warning: TextView = root.findViewById(R.id.torrentWarning)
    private val error: TextView = root.findViewById(R.id.torrentError)

    private var pluginInstalled = false
    private var running = false
    private var lastBindAttempt = 0L
    private var lastRestoreAttempt = 0L
    private var lastStatusAt = 0L
    private var permissionRequested = false

    init {
        client.onStatus = { raw, pluginError ->
            if (fragment.view != null) {
                fragment.viewLifecycleOwner.lifecycleScope.launch {
                    renderStatus(raw, pluginError)
                }
            }
        }

        toggle.setOnClickListener { toggleMode() }
        permission.setOnClickListener {
            if (client.openPermissionScreen()) {
                permissionRequested = true
            } else {
                Toast.makeText(context, R.string.torrents_plugin_error, Toast.LENGTH_SHORT).show()
            }
        }
        root.findViewById<Button>(R.id.torrentOpenSection).setOnClickListener {
            onOpenSection()
        }

        fragment.viewLifecycleOwner.lifecycleScope.launch {
            fragment.viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                pluginInstalled = client.installed
                lastBindAttempt = SystemClock.elapsedRealtime()
                lastStatusAt = lastBindAttempt
                if (pluginInstalled) {
                    if (!client.connect { requestStatus() }) {
                        pluginState.text = fragment.getString(R.string.torrents_plugin_error)
                        setText(modeState, "")
                        toggle.isEnabled = false
                    }
                } else {
                    renderMissing()
                }

                while (isActive) {
                    val now = SystemClock.elapsedRealtime()
                    if (client.connected && now - lastStatusAt > STATUS_TIMEOUT_MS) {
                        lastStatusAt = now
                        markPluginStale()
                        client.disconnect()
                        maybeReconnect(force = true)
                    } else if (client.connected) {
                        client.requestStatus()
                        if (permissionRequested) {
                            permissionRequested = false
                            client.reloadStorage()
                        }
                    } else {
                        maybeReconnect()
                    }
                    delay(1_000)
                }

                client.disconnect()
            }
        }
    }

    fun dispose() {
        client.onStatus = null
        client.disconnect()
    }

    private fun toggleMode() {
        if (!pluginInstalled) {
            renderMissing()
            return
        }

        if (running) {
            toggle.isEnabled = false
            client.stopMode()
            running = false
            renderOff()
            return
        }

        if (!client.connected) {
            client.connect { requestStatus() }
        }
        if (!client.startMode()) {
            Toast.makeText(context, R.string.torrents_toggle_failed, Toast.LENGTH_SHORT).show()
            return
        }
        setText(modeState, fragment.getString(R.string.torrents_mode_starting))
        toggle.isEnabled = false
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            delay(800)
            toggle.isEnabled = true
            requestStatus()
        }
    }

    private fun requestStatus() {
        if (pluginInstalled && client.connected) {
            client.requestStatus()
        }
    }

    private fun maybeReconnect(force: Boolean = false) {
        if (!pluginInstalled) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastBindAttempt < 5_000L) return
        lastBindAttempt = now
        if (!client.connect { requestStatus() }) {
            pluginState.text = fragment.getString(R.string.torrents_plugin_error)
            setText(modeState, "")
            toggle.isEnabled = false
        }
    }

    private fun markPluginStale() {
        pluginState.text = fragment.getString(R.string.torrents_plugin_error)
        setText(modeState, "")
        setText(webUrl, "")
        setText(pin, "")
        QrCode.show(qr, "")
        toggle.isEnabled = false
    }

    private fun renderStatus(raw: String?, pluginError: String?) {
        lastStatusAt = SystemClock.elapsedRealtime()
        if (!pluginInstalled) {
            renderMissing()
            return
        }

        val json = raw?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (json == null) {
            pluginState.text = fragment.getString(R.string.torrents_plugin_error)
            setText(modeState, "")
            setText(
                error,
                pluginError?.let { fragment.getString(R.string.torrents_error, it) }.orEmpty()
            )
            QrCode.show(qr, "")
            return
        }

        render(json)
        if (!pluginError.isNullOrBlank()) {
            setText(error, fragment.getString(R.string.torrents_error, pluginError))
        }
    }

    private fun render(json: JSONObject) {
        running = json.optBoolean("running", false)
        val restoreDesired = !running && json.optBoolean("desiredRunning", false)
        val statusError = json.optString("error")
        pluginState.text = ""
        setText(
            modeState,
            when {
                !running -> fragment.getString(R.string.torrents_mode_off)
                statusError.isNotBlank() -> fragment.getString(R.string.torrents_mode_error)
                json.optString("webUrl").isBlank() ->
                    fragment.getString(R.string.torrents_mode_starting)
                else -> fragment.getString(R.string.torrents_mode_on)
            }
        )
        toggle.text = fragment.getString(
            if (running) R.string.torrents_disable else R.string.torrents_enable
        )
        toggle.isEnabled = true

        val url = json.optString("webUrl")
        setText(
            webUrl,
            if (running && url.isNotBlank()) {
                fragment.getString(R.string.torrents_web_hint, url)
            } else {
                ""
            }
        )

        val pinValue = json.optString("pin")
        setText(
            pin,
            if (running && pinValue.isNotBlank()) {
                fragment.getString(R.string.torrents_pin, pinValue)
            } else {
                ""
            }
        )
        QrCode.show(qr, if (running) QrCode.loginLink(url, pinValue) else "")

        val freeSpace = json.optLong("freeSpace")
        val totalSpace = json.optLong("totalSpace")
        setText(
            savePath,
            if (freeSpace > 0L && totalSpace > 0L) {
                fragment.getString(
                    R.string.torrents_free_space,
                    formatSize(freeSpace),
                    formatSize(totalSpace)
                )
            } else {
                ""
            }
        )

        setText(warning, json.optString("warning"))
        setText(
            error,
            if (statusError.isBlank()) "" else fragment.getString(
                R.string.torrents_error,
                statusError
            )
        )
        permission.visibility = if (json.optBoolean("needsStoragePermission")) {
            View.VISIBLE
        } else {
            View.GONE
        }
        if (restoreDesired) restoreMode()
    }

    private fun restoreMode() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRestoreAttempt < RESTORE_RETRY_MS) return
        lastRestoreAttempt = now
        client.startMode()
    }

    private fun renderOff() {
        pluginState.text = ""
        setText(modeState, fragment.getString(R.string.torrents_mode_off))
        toggle.text = fragment.getString(R.string.torrents_enable)
        toggle.isEnabled = true
        setText(webUrl, "")
        setText(pin, "")
        QrCode.show(qr, "")
        setText(savePath, "")
        setText(warning, "")
        setText(error, "")
        permission.visibility = View.GONE
    }

    private fun renderMissing() {
        running = false
        pluginState.text = fragment.getString(R.string.torrents_plugin_missing)
        setText(modeState, "")
        toggle.text = fragment.getString(R.string.torrents_enable)
        toggle.isEnabled = false
        permission.visibility = View.GONE
        setText(webUrl, "")
        setText(pin, "")
        QrCode.show(qr, "")
        setText(savePath, "")
        setText(warning, "")
        setText(error, "")
    }

    private fun setText(view: TextView, text: CharSequence) {
        view.text = text
        view.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
    }

    private companion object {
        const val RESTORE_RETRY_MS = 5_000L
        const val STATUS_TIMEOUT_MS = 10_000L
    }
}
