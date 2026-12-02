package ru.proektor.mediahub.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.proektor.mediahub.MainActivity
import ru.proektor.mediahub.PlayerActivity
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.Prefs
import ru.proektor.mediahub.data.TorrentDownloads
import ru.proektor.mediahub.data.TorrentDownloads.Item as DownloadItem
import ru.proektor.mediahub.data.TorrentDownloads.State as DownloadState
import ru.proektor.mediahub.data.TorrentPluginClient
import ru.proektor.mediahub.util.QrCode
import ru.proektor.mediahub.util.formatRuntime
import ru.proektor.mediahub.util.formatSize
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private const val LARGE_TORRENT_BYTES = 10L * 1024 * 1024 * 1024

class TorrentsFragment : Fragment() {

    private lateinit var prefs: Prefs
    private lateinit var client: TorrentPluginClient
    private lateinit var pluginState: TextView
    private lateinit var modeState: TextView
    private lateinit var toggle: Button
    private lateinit var permission: Button
    private lateinit var webUrl: TextView
    private lateinit var pin: TextView
    private lateinit var qr: ImageView
    private lateinit var savePath: TextView
    private lateinit var warning: TextView
    private lateinit var error: TextView
    private lateinit var list: LinearLayout
    private lateinit var empty: TextView
    private lateinit var libraryState: TextView
    private lateinit var actionsHint: TextView
    private lateinit var openFolder: Button
    private lateinit var sheet: View
    private lateinit var sheetTitle: TextView
    private lateinit var sheetMeta: TextView
    private lateinit var sheetButtons: List<Button>
    private lateinit var groupSheet: View
    private lateinit var groupTitle: TextView
    private lateinit var groupMeta: TextView
    private lateinit var groupScroll: MaxHeightScrollView
    private lateinit var groupList: LinearLayout
    private lateinit var groupClose: Button

    private var pluginInstalled = false
    private var running = false
    private var lastBindAttempt = 0L
    private var permissionRequested = false
    private var downloadsFolder: File? = null
    private var lastSavePath = ""
    private var records: List<TorrentDownloads.TorrentRecord> = emptyList()
    private val fileCache = HashMap<String, List<TorrentDownloads.TorrentFile>>()
    private var lastLibraryRequest = 0L
    private var libraryLoading = false
    private var diskEntries: List<TorrentDownloads.DiskEntry> = emptyList()
    private var diskLoaded = false
    private var diskRootSignature = ""
    private var items: List<DownloadItem> = emptyList()
    private var duplicateTitles: Set<String> = emptySet()
    private var renderSignature = ""
    private var pendingRender = false
    private var focusedKey: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_torrents, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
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
        qr = view.findViewById(R.id.qrCode)
        savePath = view.findViewById(R.id.savePath)
        warning = view.findViewById(R.id.warning)
        error = view.findViewById(R.id.error)
        list = view.findViewById(R.id.torrentList)
        empty = view.findViewById(R.id.empty)
        libraryState = view.findViewById(R.id.libraryState)
        actionsHint = view.findViewById(R.id.actionsHint)
        openFolder = view.findViewById(R.id.openFolder)
        sheet = view.findViewById(R.id.sheet)
        sheetTitle = view.findViewById(R.id.sheetTitle)
        sheetMeta = view.findViewById(R.id.sheetMeta)
        sheetButtons = listOf(
            view.findViewById(R.id.sheetAction1),
            view.findViewById(R.id.sheetAction2),
            view.findViewById(R.id.sheetAction3),
            view.findViewById(R.id.sheetAction4)
        )
        groupSheet = view.findViewById(R.id.groupSheet)
        groupTitle = view.findViewById(R.id.groupTitle)
        groupMeta = view.findViewById(R.id.groupMeta)
        groupScroll = view.findViewById(R.id.groupScroll)
        groupList = view.findViewById(R.id.groupList)
        groupClose = view.findViewById(R.id.groupClose)

        toggle.setOnClickListener { toggleMode() }
        openFolder.setOnClickListener { openDownloadsFolder() }
        permission.setOnClickListener {
            if (client.openPermissionScreen()) {
                permissionRequested = true
            } else {
                Toast.makeText(requireContext(), R.string.torrents_plugin_error, Toast.LENGTH_SHORT)
                    .show()
            }
        }

        sheet.setOnClickListener { hideSheet() }
        view.findViewById<View>(R.id.sheetPanel).setOnClickListener { }
        groupSheet.setOnClickListener { hideGroupSheet() }
        view.findViewById<View>(R.id.groupPanel).setOnClickListener { }
        groupClose.setOnClickListener { hideGroupSheet() }

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when {
                        groupSheet.visibility == View.VISIBLE -> hideGroupSheet()
                        sheet.visibility == View.VISIBLE -> hideSheet()
                        else -> {
                            isEnabled = false
                            requireActivity().onBackPressedDispatcher.onBackPressed()
                        }
                    }
                }
            }
        )

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var tick = 0
                while (isActive) {
                    if (client.connected) {
                        client.requestStatus()
                    } else {
                        maybeReconnect()
                    }
                    if (tick % 2 == 0) {
                        refreshLibrary(scanDisk = tick % 5 == 0)
                    }
                    delay(1_000)
                    tick++
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        pluginInstalled = client.installed
        lastBindAttempt = SystemClock.elapsedRealtime()
        if (pluginInstalled) {
            if (!client.connect {
                    client.requestStatus()
                    client.requestLibrary()
                }
            ) {
                pluginState.text = getString(R.string.torrents_plugin_error)
                setText(modeState, "")
                toggle.isEnabled = false
            }
        } else {
            renderMissing()
            refreshLibrary(scanDisk = true)
        }
    }

    override fun onResume() {
        super.onResume()
        if (permissionRequested) {
            permissionRequested = false
            client.connect {
                client.reloadStorage()
                client.requestStatus()
                client.requestLibrary()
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
            client.connect {
                client.requestStatus()
                client.requestLibrary()
            }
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
            client.requestStatus()
            client.requestLibrary()
        }
    }

    private fun maybeReconnect() {
        if (!pluginInstalled) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastBindAttempt < 5_000L) return
        lastBindAttempt = now
        if (!client.connect {
                client.requestStatus()
                client.requestLibrary()
            }
        ) {
            pluginState.text = getString(R.string.torrents_plugin_error)
            setText(modeState, "")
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
            setText(modeState, "")
            setText(error, pluginError?.let { getString(R.string.torrents_error, it) }.orEmpty())
            QrCode.show(qr, "")
            return
        }

        records = TorrentDownloads.parseTorrents(json, fileCache)
        renderHeader(json, pluginError)
        requestMissingLibraries(json)
        refreshLibrary(scanDisk = false)
    }

    private fun requestMissingLibraries(json: JSONObject) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastLibraryRequest < 2_000L) return
        val torrents = json.optJSONArray("torrents") ?: return
        for (index in 0 until torrents.length()) {
            val item = torrents.optJSONObject(index) ?: continue
            if (item.has("files")) continue
            if (!item.optBoolean("metadata")) continue
            val hash = item.optString("hash")
            if (hash.isNotBlank() && fileCache[hash].isNullOrEmpty()) {
                lastLibraryRequest = now
                client.requestLibrary()
                return
            }
        }
    }

    private fun renderHeader(json: JSONObject, pluginError: String?) {
        running = json.optBoolean("running", false)
        val statusError = json.optString("error")
        pluginState.text = getString(R.string.torrents_plugin_ready)
        setText(
            modeState,
            when {
                !running -> getString(R.string.torrents_mode_off)
                statusError.isNotBlank() -> getString(R.string.torrents_mode_error)
                json.optString("webUrl").isBlank() -> getString(R.string.torrents_mode_starting)
                else -> getString(R.string.torrents_mode_on)
            }
        )
        toggle.text = getString(
            if (running) R.string.torrents_disable else R.string.torrents_enable
        )
        toggle.isEnabled = true

        val url = json.optString("webUrl")
        setText(
            webUrl,
            if (running && url.isNotBlank()) {
                getString(R.string.torrents_web_hint, url)
            } else {
                ""
            }
        )

        val pinValue = json.optString("pin")
        setText(
            pin,
            if (running && pinValue.isNotBlank()) {
                getString(R.string.torrents_pin, pinValue)
            } else {
                ""
            }
        )
        QrCode.show(qr, if (running) QrCode.loginLink(url, pinValue) else "")

        val path = json.optString("savePath")
        if (path.isNotBlank()) lastSavePath = path
        setText(
            savePath,
            if (path.isNotBlank()) {
                getString(R.string.torrents_save_path, path)
            } else {
                ""
            }
        )

        setText(warning, json.optString("warning"))
        setText(
            error,
            when {
                !pluginError.isNullOrBlank() -> getString(R.string.torrents_error, pluginError)
                statusError.isBlank() -> ""
                else -> getString(R.string.torrents_error, statusError)
            }
        )
        permission.visibility = if (json.optBoolean("needsStoragePermission")) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun refreshLibrary(scanDisk: Boolean) {
        if (libraryLoading || !isAdded) return
        libraryLoading = true
        val context = requireContext().applicationContext
        val currentRecords = records
        val preferred = lastSavePath
        viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val roots = TorrentDownloads.roots(context, preferred, currentRecords)
                val rootSignature = roots.joinToString("|") { it.absolutePath }
                val disk = if (scanDisk || !diskLoaded || rootSignature != diskRootSignature) {
                    TorrentDownloads.mergeDisk(
                        roots.flatMap { root -> TorrentDownloads.scan(context, root) }
                    )
                } else {
                    diskEntries
                }
                val fallback = preferred.ifBlank {
                    roots.firstOrNull()?.absolutePath.orEmpty()
                }
                val built = TorrentDownloads.build(context, currentRecords, disk, fallback)
                LibraryResult(disk, roots, built, rootSignature)
            }
            libraryLoading = false
            if (!isAdded) return@launch
            diskEntries = result.disk
            diskLoaded = true
            diskRootSignature = result.rootSignature
            val preferredRoot = preferred.takeIf { it.isNotBlank() }
                ?: currentRecords.firstOrNull { it.savePath.isNotBlank() }?.savePath
            downloadsFolder = result.roots.firstOrNull {
                it.absolutePath == preferredRoot
            } ?: result.roots.firstOrNull()
            renderLibrary(result.items)
        }
    }

    private fun renderLibrary(newItems: List<DownloadItem>, force: Boolean = false) {
        items = newItems
        duplicateTitles = newItems.groupingBy { it.title.lowercase(Locale.ROOT) }
            .eachCount()
            .filterValues { it > 1 }
            .keys
        if (sheet.visibility == View.VISIBLE || groupSheet.visibility == View.VISIBLE) {
            pendingRender = true
            return
        }
        val signature = newItems.joinToString("|") {
            listOf(
                it.key,
                it.state.name,
                it.title,
                it.progress,
                it.size,
                it.presentSize,
                it.duration,
                it.location,
                it.error,
                it.downloadRate
            ).joinToString(":")
        }
        if (!force && signature == renderSignature) return
        renderSignature = signature

        val focused = (activity?.currentFocus?.tag as? String) ?: focusedKey
        list.removeAllViews()
        newItems.forEach { item ->
            list.addView(createRow(item))
        }

        empty.visibility = if (newItems.isEmpty()) View.VISIBLE else View.GONE
        empty.text = when {
            downloadsFolder == null && newItems.isEmpty() ->
                getString(R.string.torrents_no_root)
            newItems.isEmpty() -> getString(R.string.torrents_empty)
            else -> ""
        }
        openFolder.visibility = if (downloadsFolder?.isDirectory == true) {
            View.VISIBLE
        } else {
            View.GONE
        }
        actionsHint.visibility = if (newItems.isEmpty()) View.GONE else View.VISIBLE
        libraryState.text = summary(newItems)

        if (focused != null) {
            list.findViewWithTag<View>(focused)?.requestFocus()
        }
    }

    private fun summary(items: List<DownloadItem>): String {
        val loading = items.count {
            it.state == DownloadState.DOWNLOADING ||
                it.state == DownloadState.CHECKING ||
                it.state == DownloadState.METADATA
        }
        val paused = items.count {
            it.state == DownloadState.PAUSED || it.state == DownloadState.WAITING
        }
        val ready = items.count { it.state == DownloadState.READY }
        val disk = items.count { it.state == DownloadState.FILE_ONLY }
        val text = getString(R.string.torrents_summary, loading, paused, ready, disk)
        val size = formatSize(items.sumOf { it.size })
        return if (size.isBlank()) {
            text
        } else {
            getString(R.string.torrents_summary_size, text, size)
        }
    }

    private fun createRow(item: DownloadItem): View {
        val row = layoutInflater.inflate(R.layout.item_torrent_download, list, false)
        row.tag = item.key
        row.setOnClickListener { openItem(item) }
        row.setOnLongClickListener {
            showActions(item)
            true
        }

        val icon = row.findViewById<ImageView>(R.id.icon)
        val iconColor = when (item.state) {
            DownloadState.ERROR, DownloadState.MISSING_FILES -> R.color.danger
            DownloadState.READY -> R.color.accent
            DownloadState.DOWNLOADING, DownloadState.CHECKING, DownloadState.METADATA ->
                R.color.accent
            else -> R.color.text_muted
        }
        icon.setImageResource(iconFor(item))
        ImageViewCompat.setImageTintList(
            icon,
            ColorStateList.valueOf(ContextCompat.getColor(requireContext(), iconColor))
        )

        row.findViewById<TextView>(R.id.name).text = item.title
        row.findViewById<TextView>(R.id.meta).text = itemMeta(item)

        val progress = row.findViewById<ProgressBar>(R.id.progress)
        val showProgress = item.state == DownloadState.DOWNLOADING ||
            item.state == DownloadState.PAUSED ||
            item.state == DownloadState.CHECKING ||
            item.state == DownloadState.METADATA
        progress.visibility = if (showProgress && item.progress > 0.0) View.VISIBLE else View.GONE
        progress.progress = (item.progress * 1000).roundToInt().coerceIn(0, 1000)

        val note = row.findViewById<TextView>(R.id.note)
        if (
            item.size >= LARGE_TORRENT_BYTES &&
            item.state != DownloadState.READY &&
            item.state != DownloadState.FILE_ONLY
        ) {
            note.visibility = View.VISIBLE
            note.text = getString(R.string.torrents_large_warning, formatSize(item.size))
        } else {
            note.visibility = View.GONE
        }
        return row
    }

    private fun iconFor(item: DownloadItem): Int = when (item.state) {
        DownloadState.DOWNLOADING, DownloadState.CHECKING, DownloadState.METADATA ->
            R.drawable.ic_download
        DownloadState.PAUSED -> R.drawable.ic_stop
        DownloadState.READY -> if (item.directory) R.drawable.ic_folder else R.drawable.ic_check
        DownloadState.FILE_ONLY -> if (item.directory) R.drawable.ic_folder else R.drawable.ic_play
        DownloadState.DETACHED -> R.drawable.ic_download
        DownloadState.MISSING_FILES, DownloadState.ERROR -> R.drawable.ic_stop
        DownloadState.WAITING -> R.drawable.ic_download
    }

    private fun itemMeta(item: DownloadItem): String {
        val parts = mutableListOf<String>()
        parts += stateLabel(item)
        if (item.state == DownloadState.ERROR && item.error.isNotBlank()) {
            parts += item.error
        }
        if (
            item.state == DownloadState.DOWNLOADING ||
            item.state == DownloadState.PAUSED ||
            item.state == DownloadState.CHECKING ||
            item.state == DownloadState.METADATA
        ) {
            if (item.progress > 0.0) {
                parts += String.format(Locale.ROOT, "%.0f%%", item.progress * 100)
            }
            rate(item.downloadRate).takeIf { it.isNotBlank() }?.let(parts::add)
        }

        kindLabel(item).takeIf { it.isNotBlank() }?.let(parts::add)
        formatSize(item.size).takeIf { it.isNotBlank() }?.let(parts::add)
        formatRuntime(item.duration).takeIf { it.isNotBlank() }?.let(parts::add)
        if (
            item.location.isNotBlank() &&
            (item.state == DownloadState.FILE_ONLY ||
                item.title.lowercase(Locale.ROOT) in duplicateTitles)
        ) {
            parts += item.location
        }
        return parts.joinToString(" · ")
    }

    private fun kindLabel(item: DownloadItem): String {
        if (item.episodeCount > 0) {
            val parts = mutableListOf(getString(R.string.torrents_series))
            parts += resources.getQuantityString(
                R.plurals.torrents_episode_count,
                item.episodeCount,
                item.episodeCount
            )
            if (item.seasonCount > 1) {
                parts += resources.getQuantityString(
                    R.plurals.torrents_season_count,
                    item.seasonCount,
                    item.seasonCount
                )
            }
            return parts.joinToString(" · ")
        }
        return when {
            item.videoCount > 1 -> getString(R.string.torrents_video_count, item.videoCount)
            item.videoCount == 1 -> getString(R.string.torrents_movie)
            else -> getString(R.string.torrents_video)
        }
    }

    private fun stateLabel(item: DownloadItem): String = when (item.state) {
        DownloadState.ERROR -> getString(R.string.torrents_state_error)
        DownloadState.MISSING_FILES -> getString(R.string.torrents_state_missing)
        DownloadState.DETACHED -> getString(R.string.torrents_state_detached)
        DownloadState.FILE_ONLY -> getString(R.string.torrents_state_file_only)
        DownloadState.READY -> getString(R.string.torrents_finished)
        DownloadState.PAUSED -> getString(R.string.torrents_paused)
        DownloadState.CHECKING -> getString(R.string.torrents_checking)
        DownloadState.METADATA -> getString(R.string.torrents_metadata)
        DownloadState.DOWNLOADING -> getString(R.string.torrents_downloading)
        DownloadState.WAITING -> getString(R.string.torrents_waiting)
    }

    private fun openItem(item: DownloadItem) {
        val present = item.parts.filter { it.present }
        when {
            item.state == DownloadState.DETACHED || present.isEmpty() -> showActions(item)
            item.parts.size > 1 -> showGroup(item)
            else -> playPart(item, present.first())
        }
    }

    private fun showActions(item: DownloadItem) {
        val present = item.parts.filter { it.present }
        val actions = ArrayList<SheetAction>()
        if (present.isNotEmpty()) {
            if (item.parts.size > 1) {
                actions += SheetAction(getString(R.string.torrents_open_group)) { showGroup(item) }
            } else {
                actions += SheetAction(getString(R.string.torrents_play)) {
                    playPart(item, present.first())
                }
            }
        }

        val hash = item.hash
        if (hash != null) {
            when (item.state) {
                DownloadState.DOWNLOADING,
                DownloadState.CHECKING,
                DownloadState.METADATA,
                DownloadState.WAITING -> {
                    actions += SheetAction(getString(R.string.torrents_pause)) {
                        pause(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_delete_files)) {
                        confirmDeleteFiles(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_delete_all)) {
                        confirmDeleteAll(item)
                    }
                }

                DownloadState.PAUSED -> {
                    actions += SheetAction(getString(R.string.torrents_resume)) {
                        resume(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_delete_files)) {
                        confirmDeleteFiles(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_delete_all)) {
                        confirmDeleteAll(item)
                    }
                }

                DownloadState.READY -> {
                    actions += SheetAction(getString(R.string.torrents_delete_files)) {
                        confirmDeleteFiles(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_forget)) {
                        confirmForget(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_delete_all)) {
                        confirmDeleteAll(item)
                    }
                }

                DownloadState.DETACHED -> {
                    actions += SheetAction(getString(R.string.torrents_download_again)) {
                        resume(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_forget)) {
                        confirmForget(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_delete_all)) {
                        confirmDeleteAll(item)
                    }
                }

                DownloadState.MISSING_FILES, DownloadState.ERROR -> {
                    actions += SheetAction(getString(R.string.torrents_download_again)) {
                        resume(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_delete_all)) {
                        confirmDeleteAll(item)
                    }
                }

                DownloadState.FILE_ONLY -> {
                }
            }
        } else {
            if (item.parts.size > 1) {
                actions += SheetAction(getString(R.string.torrents_open_group)) { showGroup(item) }
            }
            actions += SheetAction(
                getString(
                    if (item.directory) {
                        R.string.torrents_delete_folder
                    } else {
                        R.string.torrents_delete_file
                    }
                )
            ) {
                confirmDeleteDisk(item)
            }
            actions += SheetAction(getString(R.string.torrents_open_folder)) {
                openFolderPath(item.path)
            }
        }

        if (actions.size < 4) {
            actions += SheetAction(getString(R.string.files_cancel)) { }
        }
        showSheet(item, actions.take(4))
    }

    private fun showSheet(item: DownloadItem, actions: List<SheetAction>) {
        focusedKey = item.key
        sheetTitle.text = item.title
        sheetMeta.text = itemMeta(item)
        sheetMeta.visibility = if (sheetMeta.text.isBlank()) View.GONE else View.VISIBLE

        sheetButtons.forEachIndexed { index, button ->
            val action = actions.getOrNull(index)
            if (action == null) {
                button.visibility = View.GONE
            } else {
                button.visibility = View.VISIBLE
                button.text = action.label
                button.setOnClickListener {
                    hideSheet()
                    action.action()
                }
            }
        }

        val visible = sheetButtons.filter { it.visibility == View.VISIBLE }
        visible.forEachIndexed { index, button ->
            button.nextFocusUpId = visible[(index - 1 + visible.size) % visible.size].id
            button.nextFocusDownId = visible[(index + 1) % visible.size].id
        }
        sheet.visibility = View.VISIBLE
        sheet.post {
            if (sheet.visibility == View.VISIBLE) {
                visible.firstOrNull()?.requestFocus()
            }
        }
    }

    private fun hideSheet() {
        sheet.visibility = View.GONE
        focusedKey?.let { key ->
            list.post {
                if (sheet.visibility != View.VISIBLE) {
                    val target = list.findViewWithTag<View>(key) ?: list.getChildAt(0)
                    target?.requestFocus()
                }
            }
        }
        if (pendingRender) {
            pendingRender = false
            renderLibrary(items, force = true)
        }
    }

    private fun showGroup(item: DownloadItem) {
        focusedKey = item.key
        groupTitle.text = item.title
        groupMeta.text = itemMeta(item)
        groupList.removeAllViews()

        item.parts.forEach { part ->
            groupList.addView(createGroupRow(item, part))
        }

        groupScroll.maxHeight = (resources.displayMetrics.heightPixels * 0.45f).toInt()
        groupSheet.visibility = View.VISIBLE
        groupSheet.post {
            if (groupSheet.visibility != View.VISIBLE) return@post
            val target = groupList.getChildAt(0) ?: groupClose
            target.requestFocus()
        }
    }

    private fun createGroupRow(item: DownloadItem, part: TorrentDownloads.Part): View {
        val row = layoutInflater.inflate(R.layout.item_torrent_group_file, groupList, false)
        val icon = row.findViewById<ImageView>(R.id.icon)
        icon.setImageResource(if (part.present) R.drawable.ic_play else R.drawable.ic_download)
        ImageViewCompat.setImageTintList(
            icon,
            ColorStateList.valueOf(
                ContextCompat.getColor(
                    requireContext(),
                    if (part.present) R.color.accent else R.color.text_muted
                )
            )
        )
        row.findViewById<TextView>(R.id.name).text = part.title

        val meta = mutableListOf<String>()
        if (!part.present) {
            meta += getString(R.string.torrents_no_files)
        }
        formatSize(part.size).takeIf { it.isNotBlank() }?.let(meta::add)
        formatRuntime(part.duration).takeIf { it.isNotBlank() }?.let(meta::add)
        row.findViewById<TextView>(R.id.meta).text = meta.joinToString(" · ")

        row.setOnClickListener {
            if (!part.present) {
                Toast.makeText(
                    requireContext(),
                    R.string.torrents_no_files,
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            playPart(item, part)
            hideGroupSheet()
        }
        return row
    }

    private fun hideGroupSheet() {
        groupSheet.visibility = View.GONE
        focusedKey?.let { key ->
            list.post {
                if (groupSheet.visibility != View.VISIBLE) {
                    val target = list.findViewWithTag<View>(key) ?: list.getChildAt(0)
                    target?.requestFocus()
                }
            }
        }
        if (pendingRender) {
            pendingRender = false
            renderLibrary(items, force = true)
        }
    }

    private fun playPart(item: DownloadItem, part: TorrentDownloads.Part) {
        val file = File(part.path)
        if (!file.isFile) {
            Toast.makeText(requireContext(), R.string.torrents_no_files, Toast.LENGTH_SHORT).show()
            refreshLibrary(scanDisk = true)
            return
        }
        val title = if (item.parts.size == 1) item.title else part.title
        startActivity(
            Intent(requireContext(), PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_URL, Uri.fromFile(file).toString())
                .putExtra(PlayerActivity.EXTRA_TITLE, title)
                .putExtra(PlayerActivity.EXTRA_KEY, "file:${file.absolutePath}")
        )
    }

    private fun ensureConnected(): Boolean {
        if (client.connected) return true
        toast(R.string.torrents_plugin_error)
        return false
    }

    private fun pause(item: DownloadItem) {
        val hash = item.hash ?: return
        if (!ensureConnected()) return
        client.pause(hash)
        toast(R.string.torrents_paused_toast)
        scheduleRefresh()
    }

    private fun resume(item: DownloadItem) {
        val hash = item.hash ?: return
        if (!ensureConnected()) return
        client.resume(hash)
        toast(R.string.torrents_resumed_toast)
        scheduleRefresh()
    }

    private fun confirmDeleteFiles(item: DownloadItem) {
        val hash = item.hash ?: return
        ConfirmDialog(
            requireContext(),
            getString(R.string.torrents_delete_files_title),
            getString(
                R.string.torrents_delete_files_message,
                formatSize(item.size).ifBlank { getString(R.string.torrents_video) }
            ),
            getString(R.string.torrents_delete_files)
        ) {
            if (ensureConnected()) {
                client.deleteFiles(hash)
                toast(R.string.torrents_deleting)
                scheduleRefresh()
            }
        }.show()
    }

    private fun confirmForget(item: DownloadItem) {
        val hash = item.hash ?: return
        ConfirmDialog(
            requireContext(),
            getString(R.string.torrents_forget_title),
            getString(R.string.torrents_forget_message),
            getString(R.string.torrents_forget)
        ) {
            if (ensureConnected()) {
                client.remove(hash)
                toast(R.string.torrents_forgotten)
                scheduleRefresh()
            }
        }.show()
    }

    private fun confirmDeleteAll(item: DownloadItem) {
        val hash = item.hash ?: return
        ConfirmDialog(
            requireContext(),
            getString(R.string.torrents_delete_all_title),
            getString(
                R.string.torrents_delete_all_message,
                formatSize(item.size).ifBlank { getString(R.string.torrents_video) }
            ),
            getString(R.string.torrents_delete_all)
        ) {
            if (ensureConnected()) {
                client.deleteAll(hash)
                toast(R.string.torrents_deleting)
                scheduleRefresh()
            }
        }.show()
    }

    private fun confirmDeleteDisk(item: DownloadItem) {
        val isDirectory = File(item.path).isDirectory
        ConfirmDialog(
            requireContext(),
            getString(R.string.torrents_delete_file_title),
            getString(R.string.torrents_delete_file_message, item.title),
            getString(
                if (isDirectory) R.string.torrents_delete_folder else R.string.torrents_delete_file
            )
        ) {
            deleteDisk(item)
        }.show()
    }

    private fun deleteDisk(item: DownloadItem) {
        if (!isInsideDownloads(item.path)) {
            toast(R.string.torrents_delete_failed, item.path)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                val file = File(item.path)
                if (file.isDirectory) file.deleteRecursively() else file.delete()
            }
            if (!isAdded) return@launch
            if (deleted) {
                prefs.removeResume("file:${item.path}")
                item.parts.forEach { prefs.removeResume("file:${it.path}") }
                toast(R.string.torrents_deleted)
                refreshLibrary(scanDisk = true)
            } else {
                toast(R.string.torrents_delete_failed, item.path)
            }
        }
    }

    private fun isInsideDownloads(path: String): Boolean {
        val file = runCatching { File(path).canonicalFile }.getOrNull() ?: return false
        val roots = TorrentDownloads.roots(requireContext(), lastSavePath, records)
        return roots.any { root ->
            val rootPath = runCatching { root.canonicalFile }.getOrNull() ?: return@any false
            file.path != rootPath.path && file.path.startsWith(rootPath.path + File.separator)
        }
    }

    private fun scheduleRefresh() {
        viewLifecycleOwner.lifecycleScope.launch {
            delay(700)
            if (!isAdded) return@launch
            client.requestStatus()
            client.requestLibrary()
            refreshLibrary(scanDisk = true)
        }
    }

    private fun openDownloadsFolder() {
        val folder = downloadsFolder ?: lastSavePath.takeIf { it.isNotBlank() }?.let(::File)
        if (folder == null || !folder.isDirectory) {
            Toast.makeText(
                requireContext(),
                R.string.torrents_open_folder_failed,
                Toast.LENGTH_SHORT
            ).show()
            refreshLibrary(scanDisk = true)
            return
        }
        openFolderPath(folder.absolutePath)
    }

    private fun openFolderPath(path: String) {
        val activity = activity as? MainActivity
        if (activity == null) {
            Toast.makeText(
                requireContext(),
                R.string.torrents_open_folder_failed,
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        activity.openFolder(path)
    }

    private fun renderOff() {
        pluginState.text = getString(R.string.torrents_plugin_ready)
        setText(modeState, getString(R.string.torrents_mode_off))
        toggle.text = getString(R.string.torrents_enable)
        toggle.isEnabled = true
        setText(webUrl, "")
        setText(pin, "")
        QrCode.show(qr, "")
        setText(warning, "")
        setText(error, "")
        permission.visibility = View.GONE
        refreshLibrary(scanDisk = false)
    }

    private fun renderMissing() {
        running = false
        pluginState.text = getString(R.string.torrents_plugin_missing)
        setText(modeState, "")
        toggle.text = getString(R.string.torrents_enable)
        toggle.isEnabled = false
        permission.visibility = View.GONE
        setText(webUrl, "")
        setText(pin, "")
        QrCode.show(qr, "")
        setText(savePath, "")
        setText(warning, "")
        setText(error, "")
        records = emptyList()
        fileCache.clear()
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

    private fun toast(res: Int) {
        Toast.makeText(requireContext(), res, Toast.LENGTH_SHORT).show()
    }

    private fun toast(res: Int, value: String) {
        Toast.makeText(requireContext(), getString(res, value), Toast.LENGTH_SHORT).show()
    }

    private fun setText(view: TextView, text: CharSequence) {
        view.text = text
        view.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
    }

    private data class SheetAction(val label: String, val action: () -> Unit)

    private data class LibraryResult(
        val disk: List<TorrentDownloads.DiskEntry>,
        val roots: List<File>,
        val items: List<DownloadItem>,
        val rootSignature: String
    )
}
