package ru.proektor.mediahub.ui

import android.os.SystemClock
import android.view.View
import android.widget.Button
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
    private val savePath: TextView = root.findViewById(R.id.torrentSavePath)
    private val warning: TextView = root.findViewById(R.id.torrentWarning)
    private val error: TextView = root.findViewById(R.id.torrentError)

    private var pluginInstalled = false
    private var running = false
    private var lastBindAttempt = 0L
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
                if (pluginInstalled) {
                    if (!client.connect { requestStatus() }) {
                        pluginState.text = fragment.getString(R.string.torrents_plugin_error)
                        modeState.text = ""
                        toggle.isEnabled = false
                    }
                } else {
                    renderMissing()
                }

                while (isActive) {
                    if (client.connected) {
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
        modeState.text = fragment.getString(R.string.torrents_mode_starting)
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

    private fun maybeReconnect() {
        if (!pluginInstalled) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastBindAttempt < 5_000L) return
        lastBindAttempt = now
        if (!client.connect { requestStatus() }) {
            pluginState.text = fragment.getString(R.string.torrents_plugin_error)
            modeState.text = ""
        }
    }

    private fun renderStatus(raw: String?, pluginError: String?) {
        if (!pluginInstalled) {
            renderMissing()
            return
        }

        val json = raw?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (json == null) {
            pluginState.text = fragment.getString(R.string.torrents_plugin_error)
            modeState.text = ""
            error.text = pluginError?.let {
                fragment.getString(R.string.torrents_error, it)
            }.orEmpty()
            return
        }

        render(json)
        if (!pluginError.isNullOrBlank()) {
            error.text = fragment.getString(R.string.torrents_error, pluginError)
        }
    }

    private fun render(json: JSONObject) {
        running = json.optBoolean("running", false)
        val statusError = json.optString("error")
        pluginState.text = fragment.getString(R.string.torrents_plugin_ready)
        modeState.text = when {
            !running -> fragment.getString(R.string.torrents_mode_off)
            statusError.isNotBlank() -> fragment.getString(R.string.torrents_mode_error)
            json.optString("webUrl").isBlank() -> fragment.getString(R.string.torrents_mode_starting)
            else -> fragment.getString(R.string.torrents_mode_on)
        }
        toggle.text = fragment.getString(
            if (running) R.string.torrents_disable else R.string.torrents_enable
        )
        toggle.isEnabled = true

        val url = json.optString("webUrl")
        webUrl.text = if (running && url.isNotBlank()) {
            fragment.getString(R.string.torrents_web_hint, url)
        } else {
            ""
        }

        val pinValue = json.optString("pin")
        pin.text = if (running && pinValue.isNotBlank()) {
            fragment.getString(R.string.torrents_pin, pinValue)
        } else {
            ""
        }

        val path = json.optString("savePath")
        savePath.text = if (path.isNotBlank()) {
            fragment.getString(R.string.torrents_save_path, path)
        } else {
            ""
        }

        warning.text = json.optString("warning")
        error.text = if (statusError.isBlank()) {
            ""
        } else {
            fragment.getString(R.string.torrents_error, statusError)
        }
        permission.visibility = if (json.optBoolean("needsStoragePermission")) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun renderOff() {
        pluginState.text = fragment.getString(R.string.torrents_plugin_ready)
        modeState.text = fragment.getString(R.string.torrents_mode_off)
        toggle.text = fragment.getString(R.string.torrents_enable)
        toggle.isEnabled = true
        webUrl.text = ""
        pin.text = ""
        savePath.text = ""
        warning.text = ""
        error.text = ""
        permission.visibility = View.GONE
    }

    private fun renderMissing() {
        running = false
        pluginState.text = fragment.getString(R.string.torrents_plugin_missing)
        modeState.text = ""
        toggle.text = fragment.getString(R.string.torrents_enable)
        toggle.isEnabled = false
        permission.visibility = View.GONE
        webUrl.text = ""
        pin.text = ""
        savePath.text = ""
        warning.text = ""
        error.text = ""
    }
}
