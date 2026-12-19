package ru.proektor.mediahub.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import ru.proektor.mediahub.AutostartAccessibilityService
import ru.proektor.mediahub.BuildConfig
import ru.proektor.mediahub.MainActivity
import ru.proektor.mediahub.PlayerActivity
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.BackgroundStyle
import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.BeachActivity
import ru.proektor.mediahub.data.Playlist
import ru.proektor.mediahub.data.PlaylistLoader
import ru.proektor.mediahub.data.Prefs
import ru.proektor.mediahub.data.RecommendedPlaylists
import ru.proektor.mediahub.util.HomeNav

class SettingsFragment : Fragment() {

    private lateinit var prefs: Prefs
    private lateinit var playlistList: LinearLayout
    private lateinit var playlistEmpty: TextView
    private lateinit var status: TextView
    private lateinit var refreshButton: Button
    private lateinit var scroll: ScrollView
    private lateinit var torrentPanel: TorrentModePanel
    private var categories: Map<SettingsCategory, TextView> = emptyMap()
    private var sections: Map<SettingsCategory, View> = emptyMap()
    private var selectedCategory = SettingsCategory.GENERAL
    private var settingsBackCallback: OnBackPressedCallback? = null

    private var playlists: List<Playlist> = emptyList()
    private var loading = false
    private var refreshQueued = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_settings, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        playlists = prefs.playlists

        playlistList = view.findViewById(R.id.playlistList)
        playlistEmpty = view.findViewById(R.id.playlistEmpty)
        status = view.findViewById(R.id.status)
        refreshButton = view.findViewById(R.id.refreshPlaylists)
        scroll = view.findViewById(R.id.settingsScroll)

        categories = mapOf(
            SettingsCategory.GENERAL to view.findViewById(R.id.catGeneral),
            SettingsCategory.BACKGROUND to view.findViewById(R.id.catBackground),
            SettingsCategory.CAST to view.findViewById(R.id.catCast),
            SettingsCategory.PLAYLISTS to view.findViewById(R.id.catPlaylists),
            SettingsCategory.TORRENT to view.findViewById(R.id.catTorrent)
        )
        sections = mapOf(
            SettingsCategory.GENERAL to view.findViewById(R.id.sectionGeneral),
            SettingsCategory.BACKGROUND to view.findViewById(R.id.sectionBackground),
            SettingsCategory.CAST to view.findViewById(R.id.sectionCast),
            SettingsCategory.PLAYLISTS to view.findViewById(R.id.sectionPlaylists),
            SettingsCategory.TORRENT to view.findViewById(R.id.sectionTorrent)
        )
        categories.forEach { (category, chip) ->
            chip.setOnClickListener { selectCategory(category) }
        }
        torrentPanel = TorrentModePanel(this, view) {
            (activity as? MainActivity)?.openTab(MainActivity.TAB_TORRENTS)
        }
        selectCategory(restoreCategory())

        val backCallback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (selectedCategory != SettingsCategory.GENERAL) {
                    selectCategory(SettingsCategory.GENERAL)
                    categories[SettingsCategory.GENERAL]?.requestFocus()
                } else {
                    isEnabled = false
                    requireActivity().onBackPressedDispatcher.onBackPressed()
                }
            }
        }
        settingsBackCallback = backCallback
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)

        val autostart = view.findViewById<Button>(R.id.autostart)
        updateAutostart(autostart)
        autostart.setOnClickListener {
            toggleAutostart(autostart)
        }

        val openMenu = view.findViewById<Button>(R.id.openMenu)
        openMenu.setOnClickListener { openStandardMenu() }

        view.findViewById<Button>(R.id.openMiracast).setOnClickListener {
            openMiracast()
        }

        view.findViewById<Button>(R.id.addPlaylist).setOnClickListener {
            PlaylistDialog(requireContext(), null, ::savePlaylist).show()
        }
        view.findViewById<Button>(R.id.addRecommended).setOnClickListener {
            addRecommended()
        }
        refreshButton.setOnClickListener { refreshChannels() }

        bindAppearance(view)

        view.findViewById<Button>(R.id.test).setOnClickListener { testPlayer() }
        view.findViewById<Button>(R.id.clearHistory).setOnClickListener {
            prefs.clearHistory()
            Toast.makeText(requireContext(), R.string.settings_history_cleared, Toast.LENGTH_SHORT)
                .show()
        }

        view.findViewById<TextView>(R.id.version).text =
            getString(R.string.settings_version, BuildConfig.VERSION_NAME)

        renderPlaylists()
    }

    private fun restoreCategory(): SettingsCategory =
        SettingsCategory.values().firstOrNull { it.name == prefs.lastSettingsSection }
            ?: SettingsCategory.GENERAL

    private fun selectCategory(category: SettingsCategory) {
        selectedCategory = category
        prefs.lastSettingsSection = category.name
        settingsBackCallback?.isEnabled = true
        categories.forEach { (item, chip) ->
            chip.isSelected = item == category
        }
        sections.forEach { (item, section) ->
            section.visibility = if (item == category) View.VISIBLE else View.GONE
        }
        scroll.smoothScrollTo(0, 0)
    }

    private fun renderPlaylists() {
        playlistList.removeAllViews()
        playlistEmpty.visibility = if (playlists.isEmpty()) View.VISIBLE else View.GONE

        playlists.forEach { playlist ->
            val row = layoutInflater.inflate(R.layout.item_playlist, playlistList, false)
            row.tag = playlist.id
            row.findViewById<TextView>(R.id.name).text = if (playlist.adult) {
                getString(R.string.settings_playlist_adult_badge, playlist.name)
            } else {
                playlist.name
            }
            row.findViewById<TextView>(R.id.url).text = playlist.url
            row.setOnClickListener { editPlaylist(playlist) }
            row.setOnLongClickListener {
                confirmDelete(playlist)
                true
            }
            playlistList.addView(row)
        }

        updateStatus()
    }

    private fun editPlaylist(playlist: Playlist) {
        PlaylistDialog(requireContext(), playlist, ::savePlaylist).show()
    }

    private fun savePlaylist(playlist: Playlist) {
        val next = playlists.toMutableList()
        val index = next.indexOfFirst { it.id == playlist.id }
        if (next.any { it.id != playlist.id && it.url == playlist.url }) {
            Toast.makeText(
                requireContext(),
                R.string.settings_playlist_duplicate,
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (index >= 0) {
            next[index] = playlist
        } else {
            next.add(playlist)
        }

        prefs.playlists = next
        playlists = next
        if (playlist.adult) {
            prefs.hideAdultPlaylist(playlist.id)
        }
        renderPlaylists()
        focusPlaylist(playlist.id)
        refreshChannels()
    }

    private fun addRecommended() {
        val knownUrls = playlists.map { it.url }.toSet()
        val added = RecommendedPlaylists.items.filterNot { it.url in knownUrls }
        if (added.isEmpty()) {
            Toast.makeText(
                requireContext(),
                R.string.settings_playlists_present,
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val next = playlists + added
        prefs.playlists = next
        playlists = next
        renderPlaylists()
        focusPlaylist(added.first().id)
        Toast.makeText(
            requireContext(),
            getString(R.string.settings_playlists_added, added.size),
            Toast.LENGTH_SHORT
        ).show()
        refreshChannels()
    }

    private fun focusPlaylist(id: String) {
        playlistList.post {
            playlistList.findViewWithTag<View>(id)?.requestFocus()
        }
    }

    private fun confirmDelete(playlist: Playlist) {
        ConfirmDialog(
            requireContext(),
            getString(R.string.settings_playlist_delete_title),
            getString(R.string.settings_playlist_delete_message, playlist.name),
            getString(R.string.settings_playlist_delete)
        ) {
            prefs.removePlaylist(playlist.id)
            playlists = prefs.playlists
            renderPlaylists()
            if (playlists.isEmpty()) {
                prefs.clearChannels()
                status.text = ""
            } else {
                refreshChannels()
            }
            playlistList.post {
                (playlistList.getChildAt(0) ?: view?.findViewById(R.id.addPlaylist))
                    ?.requestFocus()
            }
        }.show()
    }

    private fun updateStatus() {
        if (loading) return
        status.text = if (playlists.isEmpty()) {
            ""
        } else {
            getString(
                R.string.settings_playlists_status,
                playlists.size,
                prefs.loadChannels().size
            )
        }
    }

    private fun refreshChannels() {
        if (loading) {
            refreshQueued = true
            return
        }
        if (playlists.isEmpty()) {
            prefs.clearChannels()
            updateStatus()
            return
        }

        loading = true
        refreshButton.isEnabled = false
        status.text = getString(R.string.settings_playlists_loading)

        val snapshot = playlists
        viewLifecycleOwner.lifecycleScope.launch {
            val cached = prefs.loadChannels()
            val results = PlaylistLoader.load(snapshot)
            val changed = playlists != snapshot
            if (!changed && results.any { it.error == null }) {
                prefs.saveChannels(PlaylistLoader.combine(results, cached))
            }

            loading = false
            if (!isAdded) return@launch
            refreshButton.isEnabled = true

            if (!changed) {
                val failures = results.count { it.error != null }
                val count = prefs.loadChannels().size
                status.text = if (failures == 0) {
                    getString(R.string.settings_playlists_status, snapshot.size, count)
                } else {
                    getString(
                        R.string.settings_playlists_status_errors,
                        snapshot.size,
                        count,
                        failures
                    )
                }
            }

            if (refreshQueued || changed) {
                refreshQueued = false
                refreshChannels()
            }
        }
    }

    private fun updateAutostart(button: Button) {
        button.setText(
            if (isAutostartOn()) R.string.settings_autostart_on
            else R.string.settings_autostart_off
        )
    }

    private fun isAutostartOn(): Boolean =
        prefs.autostart && AutostartAccessibilityService.isEnabled(requireContext())

    private fun toggleAutostart(button: Button) {
        val context = requireContext()

        if (isAutostartOn()) {
            prefs.autostart = false
            updateAutostart(button)
            Toast.makeText(context, R.string.settings_autostart_disabled, Toast.LENGTH_SHORT)
                .show()
            return
        }

        if (!AutostartAccessibilityService.isEnabled(context)) {
            Toast.makeText(context, R.string.settings_autostart_needs_service, Toast.LENGTH_LONG)
                .show()
            return
        }

        prefs.autostart = true
        updateAutostart(button)
        Toast.makeText(context, R.string.settings_autostart_enabled, Toast.LENGTH_SHORT).show()
    }

    private fun openStandardMenu() {
        if (!HomeNav.openStandardMenu(requireContext())) {
            Toast.makeText(requireContext(), R.string.settings_open_menu_failed, Toast.LENGTH_SHORT)
                .show()
        }
    }

    private fun openMiracast() {
        val context = requireContext()
        val intent = miracastLaunchIntent()
        if (intent == null) {
            Toast.makeText(context, R.string.settings_miracast_missing, Toast.LENGTH_LONG).show()
            return
        }
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, R.string.settings_miracast_missing, Toast.LENGTH_LONG).show()
        }
    }

    private fun miracastLaunchIntent(): Intent? {
        val manager = requireContext().packageManager
        val categories = listOf(
            Intent.CATEGORY_LEANBACK_LAUNCHER,
            Intent.CATEGORY_LAUNCHER
        )
        for (category in categories) {
            val query = Intent(Intent.ACTION_MAIN)
                .addCategory(category)
                .setPackage(MIRACAST_PACKAGE)
            val activity = manager.queryIntentActivities(query, 0).firstOrNull() ?: continue
            return Intent(Intent.ACTION_MAIN)
                .addCategory(category)
                .setClassName(activity.activityInfo.packageName, activity.activityInfo.name)
        }
        val main = manager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).setPackage(MIRACAST_PACKAGE),
            0
        ).firstOrNull()
        if (main != null) {
            return Intent(Intent.ACTION_MAIN)
                .setClassName(main.activityInfo.packageName, main.activityInfo.name)
        }
        return manager.getLaunchIntentForPackage(MIRACAST_PACKAGE)
    }

    private fun testPlayer() {
        startActivity(
            Intent(requireContext(), PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_URL, TEST_STREAM)
                .putExtra(PlayerActivity.EXTRA_TITLE, "Тест: Big Buck Bunny")
                .putExtra(PlayerActivity.EXTRA_KEY, "test-stream")
        )
    }

    private fun bindAppearance(root: View) {
        val toggle = root.findViewById<Button>(R.id.backgroundToggle)
        updateBackgroundToggle(toggle)
        toggle.setOnClickListener {
            prefs.backgroundEnabled = !prefs.backgroundEnabled
            updateBackgroundToggle(toggle)
            updateBackgroundCaption(root)
        }

        val animation = root.findViewById<Button>(R.id.animation)
        updateAnimation(animation)
        animation.setOnClickListener {
            prefs.backgroundAnimated = !prefs.backgroundAnimated
            updateAnimation(animation)
        }

        val styleChips = mapOf(
            BackgroundStyle.BEACH to root.findViewById<TextView>(R.id.styleBeach),
            BackgroundStyle.QUIDDITCH to root.findViewById<TextView>(R.id.styleQuidditch)
        )
        styleChips.forEach { (style, chip) ->
            chip.isSelected = prefs.backgroundStyle == style
            chip.setOnClickListener {
                if (prefs.backgroundStyle == style) {
                    (activity as? MainActivity)?.showScreensaver()
                    updateBackgroundToggle(toggle)
                    updateBackgroundCaption(root)
                    return@setOnClickListener
                }
                prefs.backgroundStyle = style
                styleChips.forEach { (value, view) -> view.isSelected = value == style }
                updateBackgroundCaption(root)
            }
        }

        val dimChips = mapOf(
            0 to root.findViewById<TextView>(R.id.dimSoft),
            1 to root.findViewById<TextView>(R.id.dimMedium),
            2 to root.findViewById<TextView>(R.id.dimStrong)
        )
        dimChips.forEach { (level, chip) ->
            chip.isSelected = prefs.backgroundDim == level
            chip.setOnClickListener {
                prefs.backgroundDim = level
                dimChips.forEach { (value, view) -> view.isSelected = value == level }
            }
        }

        updateBackgroundCaption(root)
    }

    private fun updateBackgroundToggle(button: Button) {
        button.setText(
            if (prefs.backgroundEnabled) R.string.settings_background_on
            else R.string.settings_background_off
        )
    }

    private fun updateBackgroundCaption(root: View) {
        val text = when {
            !prefs.backgroundEnabled -> getString(R.string.background_caption_default)
            prefs.backgroundStyle == BackgroundStyle.QUIDDITCH ->
                getString(R.string.background_caption_quidditch)
            else -> {
                val moment = AppTheme.momentForNow()
                getString(
                    R.string.background_caption,
                    getString(backgroundTimeName(moment.scene)),
                    getString(backgroundActivityName(moment.activity))
                )
            }
        }
        root.findViewById<TextView>(R.id.themeCaption).text = text
    }

    private fun backgroundTimeName(scene: BackgroundTheme): Int = when (scene) {
        BackgroundTheme.DANDY_DAWN -> R.string.background_time_dawn
        BackgroundTheme.DANDY_SUNSET -> R.string.background_time_sunset
        BackgroundTheme.DANDY_NIGHT -> R.string.background_time_night
        else -> R.string.background_time_day
    }

    private fun backgroundActivityName(activity: BeachActivity): Int = when (activity) {
        BeachActivity.STARS -> R.string.background_activity_stars
        BeachActivity.SLEEP -> R.string.background_activity_sleep
        BeachActivity.SUNRISE -> R.string.background_activity_sunrise
        BeachActivity.KITE -> R.string.background_activity_kite
        BeachActivity.RUN -> R.string.background_activity_run
        BeachActivity.SANDCASTLE -> R.string.background_activity_sandcastle
        BeachActivity.SWIM -> R.string.background_activity_swim
        BeachActivity.FRISBEE -> R.string.background_activity_frisbee
        BeachActivity.PICNIC -> R.string.background_activity_picnic
        BeachActivity.LOG -> R.string.background_activity_log
        BeachActivity.FISHING -> R.string.background_activity_fishing
        BeachActivity.BOAT -> R.string.background_activity_boat
        BeachActivity.CAMPFIRE -> R.string.background_activity_campfire
        BeachActivity.DANCE -> R.string.background_activity_dance
    }

    private fun updateAnimation(button: Button) {
        button.setText(
            if (prefs.backgroundAnimated) R.string.settings_animation_on
            else R.string.settings_animation_off
        )
    }

    override fun onResume() {
        super.onResume()
        view?.findViewById<Button>(R.id.autostart)?.let { updateAutostart(it) }
        view?.let { root ->
            root.findViewById<Button>(R.id.backgroundToggle)?.let { updateBackgroundToggle(it) }
            root.findViewById<TextView>(R.id.styleBeach)?.isSelected =
                prefs.backgroundStyle == BackgroundStyle.BEACH
            root.findViewById<TextView>(R.id.styleQuidditch)?.isSelected =
                prefs.backgroundStyle == BackgroundStyle.QUIDDITCH
            updateBackgroundCaption(root)
        }
    }

    override fun onDestroyView() {
        if (::torrentPanel.isInitialized) {
            torrentPanel.dispose()
        }
        super.onDestroyView()
    }

    companion object {
        private const val TEST_STREAM = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
        private const val MIRACAST_PACKAGE = "cn.formovie.fengos.miracast"
    }
}

private enum class SettingsCategory {
    GENERAL,
    BACKGROUND,
    CAST,
    PLAYLISTS,
    TORRENT
}
