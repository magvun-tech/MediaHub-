package ru.proektor.mediahub.ui

import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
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
import ru.proektor.mediahub.util.formatSize
import java.util.Locale

class TorrentsFragment : Fragment() {

    private lateinit var client: TorrentPluginClient
    private lateinit var pluginState: TextView
    private lateinit var modeState: TextView
    private lateinit var toggle: Button
    private lateinit var permission: Button
    private lateinit var webUrl: TextView
    private lateinit var pin: TextView
    private lateinit var savePath: TextView
    private lateinit var warning: TextView
    private lateinit var error: TextView
    private lateinit var list: LinearLayout
    private lateinit var empty: TextView

    private var pluginInstalled = false
    private var running = false
    private var lastBindAttempt = 0L
    private var permissionRequested = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_torrents, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        client = TorrentPluginClient(requireContext())
        client.onStatus = { raw, pluginError ->
            if (isAdded) {
                viewLifecycleOwner.lifecycleScope.launch {
                    renderStatus(raw, pluginError)
                }
            }
        }

        pluginState = view.findViewById(R.id.pluginState)
        modeState = view.findViewById(R.id.modeState)
        toggle = view.findViewById(R.id.toggleMode)
        permission = view.findViewById(R.id.permission)
        webUrl = view.findViewById(R.id.webUrl)
        pin = view.findViewById(R.id.pin)
        savePath = view.findViewById(R.id.savePath)
        warning = view.findViewById(R.id.warning)
        error = view.findViewById(R.id.error)
        list = view.findViewById(R.id.torrentList)
        empty = view.findViewById(R.id.empty)

        toggle.setOnClickListener { toggleMode() }
        permission.setOnClickListener {
            if (client.openPermissionScreen()) {
                permissionRequested = true
            } else {
                Toast.makeText(requireContext(), R.string.torrents_plugin_error, Toast.LENGTH_SHORT)
                    .show()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    if (client.connected) {
                        client.requestStatus()
                    } else {
                        maybeReconnect()
                    }
                    delay(1_000)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        pluginInstalled = client.installed
        lastBindAttempt = SystemClock.elapsedRealtime()
        if (pluginInstalled) {
            if (!client.connect { requestStatus() }) {
                pluginState.text = getString(R.string.torrents_plugin_error)
                modeState.text = ""
                toggle.isEnabled = false
            }
        } else {
            renderMissing()
        }
    }

    override fun onResume() {
        super.onResume()
        if (permissionRequested) {
            permissionRequested = false
            client.connect {
                client.reloadStorage()
                requestStatus()
            }
        }
    }

    override fun onStop() {
        client.disconnect()
        super.onStop()
    }

    override fun onDestroyView() {
        client.onStatus = null
        client.disconnect()
        super.onDestroyView()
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
            toggle.isEnabled = true
            renderOff()
            return
        }

        if (!client.connected) {
            client.connect { requestStatus() }
        }
        val started = client.startMode()
        if (!started) {
            Toast.makeText(
                requireContext(),
                R.string.torrents_toggle_failed,
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        modeState.text = getString(R.string.torrents_mode_starting)
        toggle.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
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
            pluginState.text = getString(R.string.torrents_plugin_error)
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
            pluginState.text = getString(R.string.torrents_plugin_error)
            modeState.text = ""
            error.text = pluginError?.let { getString(R.string.torrents_error, it) }.orEmpty()
            return
        }

        render(json)
        if (!pluginError.isNullOrBlank()) {
            error.text = getString(R.string.torrents_error, pluginError)
        }
    }

    private fun renderOff() {
        pluginState.text = getString(R.string.torrents_plugin_ready)
        modeState.text = getString(R.string.torrents_mode_off)
        toggle.text = getString(R.string.torrents_enable)
        toggle.isEnabled = true
        webUrl.text = ""
        pin.text = ""
        savePath.text = ""
        warning.text = ""
        error.text = ""
        permission.visibility = View.GONE
        list.removeAllViews()
        empty.visibility = View.GONE
    }

    private fun render(json: JSONObject) {
        running = json.optBoolean("running", false)
        val statusError = json.optString("error")
        pluginState.text = getString(R.string.torrents_plugin_ready)
        modeState.text = when {
            !running -> getString(R.string.torrents_mode_off)
            statusError.isNotBlank() -> getString(R.string.torrents_mode_error)
            json.optString("webUrl").isBlank() -> getString(R.string.torrents_mode_starting)
            else -> getString(R.string.torrents_mode_on)
        }
        toggle.text = getString(
            if (running) R.string.torrents_disable else R.string.torrents_enable
        )
        toggle.isEnabled = true

        val url = json.optString("webUrl")
        webUrl.text = if (running && url.isNotBlank()) {
            getString(R.string.torrents_web_hint, url)
        } else {
            ""
        }

        val pinValue = json.optString("pin")
        pin.text = if (running && pinValue.isNotBlank()) {
            getString(R.string.torrents_pin, pinValue)
        } else {
            ""
        }

        val path = json.optString("savePath")
        savePath.text = if (path.isNotBlank()) {
            getString(R.string.torrents_save_path, path)
        } else {
            ""
        }

        warning.text = json.optString("warning")
        error.text = if (statusError.isBlank()) "" else getString(R.string.torrents_error, statusError)
        permission.visibility = if (json.optBoolean("needsStoragePermission")) {
            View.VISIBLE
        } else {
            View.GONE
        }

        val torrents = json.optJSONArray("torrents")
        list.removeAllViews()
        empty.visibility = if (torrents == null || torrents.length() == 0) {
            View.VISIBLE
        } else {
            View.GONE
        }

        if (torrents != null) {
            for (index in 0 until torrents.length()) {
                val item = torrents.optJSONObject(index) ?: continue
                list.addView(createRow(item))
            }
        }
    }

    private fun createRow(item: JSONObject): View {
        val row = layoutInflater.inflate(R.layout.item_torrent_plugin, list, false)
        row.findViewById<TextView>(R.id.name).text = item.optString("name")
            .ifBlank { item.optString("hash") }

        val progress = item.optDouble("progress", 0.0).coerceIn(0.0, 1.0)
        row.findViewById<ProgressBar>(R.id.progress).progress = (progress * 1000).toInt()

        val meta = buildList {
            add(stateLabel(item))
            add(String.format(Locale.ROOT, "%.1f%%", progress * 100))
            formatSize(item.optLong("size")).takeIf { it.isNotBlank() }?.let(::add)
            rate(item.optLong("downloadRate")).takeIf { it.isNotBlank() }?.let(::add)
            add(getString(R.string.torrents_peers, item.optInt("peers"), item.optInt("seeds")))
        }
        row.findViewById<TextView>(R.id.meta).text = meta.joinToString(" · ")
        return row
    }

    private fun stateLabel(item: JSONObject): String {
        if (item.optString("error").isNotBlank()) {
            return getString(R.string.torrents_error, item.optString("error"))
        }
        if (item.optBoolean("finished")) return getString(R.string.torrents_finished)
        if (!item.optBoolean("metadata")) return getString(R.string.torrents_metadata)
        return when (item.optString("state")) {
            "paused" -> getString(R.string.torrents_paused)
            "checking_files", "checking_resume_data" -> getString(R.string.torrents_checking)
            "downloading_metadata" -> getString(R.string.torrents_metadata)
            "seeding", "finished" -> getString(R.string.torrents_finished)
            "downloading" -> getString(R.string.torrents_downloading)
            else -> getString(R.string.torrents_waiting)
        }
    }

    private fun rate(bytes: Long): String {
        if (bytes <= 0) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1) {
            String.format(Locale.ROOT, "%.1f МБ/с", mb)
        } else {
            String.format(Locale.ROOT, "%.0f КБ/с", bytes / 1024.0)
        }
    }

    private fun renderMissing() {
        running = false
        pluginState.text = getString(R.string.torrents_plugin_missing)
        modeState.text = ""
        toggle.text = getString(R.string.torrents_enable)
        toggle.isEnabled = false
        permission.visibility = View.GONE
        webUrl.text = ""
        pin.text = ""
        savePath.text = ""
        warning.text = ""
        error.text = ""
        list.removeAllViews()
        empty.visibility = View.GONE
    }
}
