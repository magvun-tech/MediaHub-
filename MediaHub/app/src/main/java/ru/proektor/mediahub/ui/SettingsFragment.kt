package ru.proektor.mediahub.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.proektor.mediahub.BuildConfig
import ru.proektor.mediahub.PlayerActivity
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.MediaRepository
import ru.proektor.mediahub.data.Prefs

class SettingsFragment : Fragment() {

    private lateinit var prefs: Prefs
    private lateinit var playlistUrl: EditText
    private lateinit var status: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_settings, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())

        playlistUrl = view.findViewById(R.id.playlistUrl)
        status = view.findViewById(R.id.status)

        val autostart = view.findViewById<Button>(R.id.autostart)
        updateAutostart(autostart)
        autostart.setOnClickListener {
            prefs.autostart = !prefs.autostart
            updateAutostart(autostart)
        }

        playlistUrl.setText(prefs.playlistUrl)

        view.findViewById<Button>(R.id.save).setOnClickListener { save() }
        view.findViewById<Button>(R.id.test).setOnClickListener { testPlayer() }
        view.findViewById<Button>(R.id.clearHistory).setOnClickListener {
            prefs.clearHistory()
            Toast.makeText(requireContext(), R.string.settings_history_cleared, Toast.LENGTH_SHORT)
                .show()
        }
        view.findViewById<Button>(R.id.openMenu).setOnClickListener { openStandardMenu() }

        view.findViewById<TextView>(R.id.version).text =
            getString(R.string.settings_version, BuildConfig.VERSION_NAME)
    }

    private fun updateAutostart(button: Button) {
        button.setText(
            if (prefs.autostart) R.string.settings_autostart_on
            else R.string.settings_autostart_off
        )
    }

    private fun openStandardMenu() {
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun save() {
        val url = playlistUrl.text.toString().trim()
        prefs.playlistUrl = url
        status.text = getString(R.string.settings_saved)
        hideKeyboard()

        if (url.isBlank()) return

        viewLifecycleOwner.lifecycleScope.launch {
            status.text = getString(R.string.iptv_loading)
            runCatching {
                withContext(Dispatchers.IO) { MediaRepository.fetchPlaylist(url) }
            }.onSuccess { channels ->
                prefs.saveChannels(channels)
                status.text = getString(R.string.iptv_count, channels.size)
            }.onFailure { error ->
                status.text = getString(R.string.iptv_error, error.message.orEmpty())
            }
        }
    }

    private fun testPlayer() {
        startActivity(
            Intent(requireContext(), PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_URL, TEST_STREAM)
                .putExtra(PlayerActivity.EXTRA_TITLE, "Тест: Big Buck Bunny")
                .putExtra(PlayerActivity.EXTRA_KEY, "test-stream")
        )
    }

    private fun hideKeyboard() {
        val manager =
            requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        manager.hideSoftInputFromWindow(playlistUrl.windowToken, 0)
    }

    companion object {
        private const val TEST_STREAM = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
    }
}
