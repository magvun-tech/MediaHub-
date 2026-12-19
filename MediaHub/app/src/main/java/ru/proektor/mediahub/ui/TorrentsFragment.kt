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
import android.widget.CheckBox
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
import ru.proektor.mediahub.data.TorrentStream
import ru.proektor.mediahub.util.QrCode
import ru.proektor.mediahub.util.formatRuntime
import ru.proektor.mediahub.util.formatSize
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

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
    private lateinit var selectSheet: View
    private lateinit var selectTitle: TextView
    private lateinit var selectMeta: TextView
    private lateinit var selectScroll: MaxHeightScrollView
    private lateinit var selectList: LinearLayout
    private lateinit var selectAll: Button
    private lateinit var selectNone: Button
    private lateinit var selectStart: Button
    private lateinit var selectClose: Button

    private var selectHash: String? = null
    private var selectMetaBase = ""
    private var selectFiles: List<TorrentDownloads.TorrentFile> = emptyList()
    private var selectDraft: MutableSet<Int> = mutableSetOf()

    private var pluginInstalled = false
    private var running = false
    private var streamSupported = false
    private var streamBaseUrl = ""
    private var streamPin = ""
    private var lastBindAttempt = 0L
    private var permissionRequested = false
    private var downloadsFolder: File? = null
    private var lastSavePath = ""
    private var records: List<TorrentDownloads.TorrentRecord> = emptyList()
    private val fileCache = sharedFileCache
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
    private var watchedKeys: Set<String> = emptySet()
    private var statusLoaded = false
    private var lastRestoreAttempt = 0L
    private var lastStatusAt = 0L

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
            view.findViewById(R.id.sheetAction4),
            view.findViewById(R.id.sheetAction5)
        )
        groupSheet = view.findViewById(R.id.groupSheet)
        groupTitle = view.findViewById(R.id.groupTitle)
        groupMeta = view.findViewById(R.id.groupMeta)
        groupScroll = view.findViewById(R.id.groupScroll)
        groupList = view.findViewById(R.id.groupList)
        groupClose = view.findViewById(R.id.groupClose)
        selectSheet = view.findViewById(R.id.selectSheet)
        selectTitle = view.findViewById(R.id.selectTitle)
        selectMeta = view.findViewById(R.id.selectMeta)
        selectScroll = view.findViewById(R.id.selectScroll)
        selectList = view.findViewById(R.id.selectList)
        selectAll = view.findViewById(R.id.selectAll)
        selectNone = view.findViewById(R.id.selectNone)
        selectStart = view.findViewById(R.id.selectStart)
        selectClose = view.findViewById(R.id.selectClose)

        pluginInstalled = client.installed
        if (pluginInstalled && cachedStatus == null) {
            empty.visibility = View.GONE
            libraryState.text = getString(R.string.torrents_connecting)
        }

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
        selectSheet.setOnClickListener { hideSelectSheet() }
        view.findViewById<View>(R.id.selectPanel).setOnClickListener { }
        selectAll.setOnClickListener { setSelectAll(true) }
        selectNone.setOnClickListener { setSelectAll(false) }
        selectStart.setOnClickListener { startSelectedFiles() }
        selectClose.setOnClickListener { hideSelectSheet() }

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (dismissModal()) return
                    isEnabled = false
                    requireActivity().onBackPressedDispatcher.onBackPressed()
                }
            }
        )

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var tick = 0
                while (isActive) {
                    val now = SystemClock.elapsedRealtime()
                    if (client.connected && now - lastStatusAt > STATUS_TIMEOUT_MS) {
                        lastStatusAt = now
                        markPluginStale()
                        client.disconnect()
                        maybeReconnect(force = true)
                    } else if (client.connected) {
                        client.requestStatus()
                    } else {
                        maybeReconnect()
                    }
                    if (tick % 2 == 0) {
                        refreshLibrary(scanDisk = tick % 30 == 0)
                    }
                    if (tick % 5 == 0) {
                        client.requestLibrary()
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
        lastStatusAt = lastBindAttempt
        if (pluginInstalled) {
            cachedStatus?.let { renderStatus(it, null) }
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
        focusLastGroupPart()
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

    private fun maybeReconnect(force: Boolean = false) {
        if (!pluginInstalled) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastBindAttempt < 5_000L) return
        lastBindAttempt = now
        if (!client.connect {
                client.requestStatus()
                client.requestLibrary()
            }
        ) {
            pluginState.text = getString(R.string.torrents_plugin_error)
            setText(modeState, "")
            toggle.isEnabled = false
        }
    }

    private fun markPluginStale() {
        pluginState.text = getString(R.string.torrents_plugin_error)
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
            pluginState.text = getString(R.string.torrents_plugin_error)
            setText(modeState, "")
            setText(error, pluginError?.let { getString(R.string.torrents_error, it) }.orEmpty())
            QrCode.show(qr, "")
            return
        }

        records = TorrentDownloads.parseTorrents(json, fileCache)
        cachedStatus = raw
        statusLoaded = true
        renderHeader(json, pluginError)
        if (!pluginError.isNullOrBlank()) {
            toast(R.string.torrents_error, pluginError)
        }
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
        val restoreDesired = !running && json.optBoolean("desiredRunning", false)
        streamSupported = TorrentStream.enabled(json.optBoolean("stream", false))
        streamPin = json.optString("pin")
        streamBaseUrl = json.optString("localUrl").ifBlank {
            localUrlFrom(json.optString("webUrl"))
        }
        val statusError = json.optString("error")
        pluginState.text = ""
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
        val freeSpace = json.optLong("freeSpace")
        val totalSpace = json.optLong("totalSpace")
        setText(
            savePath,
            if (freeSpace > 0L && totalSpace > 0L) {
                getString(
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
        if (restoreDesired) restoreMode()
    }

    private fun restoreMode() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRestoreAttempt < RESTORE_RETRY_MS) return
        lastRestoreAttempt = now
        client.startMode()
    }

    private fun refreshLibrary(scanDisk: Boolean) {
        if (libraryLoading || !isAdded) return
        if (pluginInstalled && !statusLoaded) return
        libraryLoading = true
        val context = requireContext().applicationContext
        val currentRecords = records
        val preferred = lastSavePath
        viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val roots = TorrentDownloads.roots(context, preferred, currentRecords)
                val rootSignature = roots.joinToString("|") { it.absolutePath }
                val skipPaths = TorrentDownloads.claimedPaths(currentRecords, preferred)
                val disk = if (scanDisk || !diskLoaded || rootSignature != diskRootSignature) {
                    TorrentDownloads.mergeDisk(
                        roots.flatMap { root -> TorrentDownloads.scan(context, root, skipPaths) }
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
        if (selectSheet.visibility == View.VISIBLE) {
            pendingRender = true
            return
        }
        if (groupSheet.visibility == View.VISIBLE) {
            updateGroupRows()
            pendingRender = true
            return
        }
        if (sheet.visibility == View.VISIBLE) {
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
                it.wantedSize,
                it.done,
                it.presentSize,
                it.duration,
                it.location,
                it.error,
                it.downloadRate,
                it.seeds,
                it.peers,
                it.awaitingSelection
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
        val base = if (size.isBlank()) {
            text
        } else {
            getString(R.string.torrents_summary_size, text, size)
        }
        val speed = rate(items.sumOf { it.downloadRate })
        return if (speed.isBlank()) {
            base
        } else {
            getString(R.string.torrents_summary_speed, base, speed)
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
        val showProgress = item.hash != null && (
            item.state == DownloadState.DOWNLOADING ||
                item.state == DownloadState.PAUSED ||
                item.state == DownloadState.CHECKING ||
                item.state == DownloadState.METADATA ||
                item.state == DownloadState.WAITING
            )
        progress.visibility = if (showProgress) View.VISIBLE else View.GONE
        progress.progress = (item.progress * 1000).roundToInt().coerceIn(0, 1000)

        val note = row.findViewById<TextView>(R.id.note)
        val noteText = if (item.awaitingSelection) {
            getString(R.string.torrents_awaiting_selection)
        } else {
            ""
        }
        note.visibility = if (noteText.isBlank()) View.GONE else View.VISIBLE
        note.text = noteText
        return row
    }

    fun dismissModal(): Boolean {
        if (!::selectSheet.isInitialized) return false
        return when {
            selectSheet.visibility == View.VISIBLE -> {
                hideSelectSheet()
                true
            }
            groupSheet.visibility == View.VISIBLE -> {
                hideGroupSheet()
                true
            }
            sheet.visibility == View.VISIBLE -> {
                hideSheet()
                true
            }
            else -> false
        }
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
        val active = item.state == DownloadState.DOWNLOADING ||
            item.state == DownloadState.PAUSED ||
            item.state == DownloadState.CHECKING ||
            item.state == DownloadState.METADATA ||
            item.state == DownloadState.WAITING
        if (active) {
            parts += String.format(Locale.ROOT, "%.0f%%", item.progress * 100)
            val wanted = item.wantedSize.takeIf { it > 0L }
            when {
                wanted == null -> Unit
                item.done > 0L -> parts += getString(
                    R.string.torrents_progress_of,
                    formatSize(item.done),
                    formatSize(wanted)
                )
                else -> formatSize(wanted).takeIf { it.isNotBlank() }?.let(parts::add)
            }
            rate(item.downloadRate).takeIf { it.isNotBlank() }?.let(parts::add)
            if (
                item.state == DownloadState.DOWNLOADING ||
                item.state == DownloadState.WAITING ||
                item.state == DownloadState.CHECKING ||
                item.state == DownloadState.METADATA
            ) {
                parts += getString(R.string.torrents_peers, item.seeds, item.peers)
            }
        }

        kindLabel(item).takeIf { it.isNotBlank() }?.let(parts::add)
        if (active) {
            if (item.wantedSize > 0L && item.size > item.wantedSize) {
                parts += getString(
                    R.string.torrents_selected_size,
                    formatSize(item.wantedSize),
                    formatSize(item.size)
                )
            }
        } else if (item.wantedSize > 0L && item.size > item.wantedSize) {
            parts += getString(
                R.string.torrents_selected_size,
                formatSize(item.wantedSize),
                formatSize(item.size)
            )
        } else {
            formatSize(item.size).takeIf { it.isNotBlank() }?.let(parts::add)
        }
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
        fun addPlay() {
            if (present.isEmpty()) return
            if (item.parts.size > 1) {
                actions += SheetAction(getString(R.string.torrents_open_group)) { showGroup(item) }
            } else {
                actions += SheetAction(getString(R.string.torrents_play)) {
                    playPart(item, present.first())
                }
            }
        }
        fun addSelection() {
            if (!canSelectFiles(item)) return
            actions += SheetAction(getString(R.string.torrents_select_files)) {
                showFileSelection(item)
            }
        }
        fun addStream() {
            if (present.isNotEmpty()) return
            val streamable = item.parts.filter { streamPartAvailable(item, it) }
            if (streamable.isEmpty()) return
            if (streamable.size == 1) {
                actions += SheetAction(getString(R.string.torrents_stream_now)) {
                    streamPart(item, streamable.first())
                }
            } else {
                actions += SheetAction(getString(R.string.torrents_stream_choose)) {
                    showGroup(item)
                }
            }
        }

        if (item.hash == null) {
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
        } else if (item.awaitingSelection) {
            addStream()
            addPlay()
            addSelection()
            actions += SheetAction(getString(R.string.torrents_download_all)) {
                resume(item)
            }
            actions += SheetAction(getString(R.string.torrents_delete_all)) {
                confirmDeleteAll(item)
            }
        } else {
            when (item.state) {
                DownloadState.DOWNLOADING,
                DownloadState.CHECKING,
                DownloadState.METADATA,
                DownloadState.WAITING -> {
                    addStream()
                    addPlay()
                    actions += SheetAction(getString(R.string.torrents_pause)) {
                        pause(item)
                    }
                    addSelection()
                    actions += SheetAction(getString(R.string.torrents_delete_files)) {
                        confirmDeleteFiles(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_delete_all)) {
                        confirmDeleteAll(item)
                    }
                }

                DownloadState.PAUSED -> {
                    addStream()
                    addPlay()
                    actions += SheetAction(getString(R.string.torrents_resume)) {
                        resume(item)
                    }
                    addSelection()
                    actions += SheetAction(getString(R.string.torrents_delete_files)) {
                        confirmDeleteFiles(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_delete_all)) {
                        confirmDeleteAll(item)
                    }
                }

                DownloadState.READY -> {
                    addPlay()
                    addSelection()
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
                    addSelection()
                    actions += SheetAction(getString(R.string.torrents_forget)) {
                        confirmForget(item)
                    }
                    actions += SheetAction(getString(R.string.torrents_delete_all)) {
                        confirmDeleteAll(item)
                    }
                }

                DownloadState.MISSING_FILES, DownloadState.ERROR -> {
                    addStream()
                    actions += SheetAction(getString(R.string.torrents_download_again)) {
                        resume(item)
                    }
                    addSelection()
                    actions += SheetAction(getString(R.string.torrents_delete_all)) {
                        confirmDeleteAll(item)
                    }
                }

                DownloadState.FILE_ONLY -> {
                }
            }
        }

        if (actions.size < 5) {
            actions += SheetAction(getString(R.string.files_cancel)) { }
        }
        showSheet(item, actions.take(5))
    }

    private fun canSelectFiles(item: DownloadItem): Boolean {
        val hash = item.hash ?: return false
        return records.firstOrNull { it.hash == hash }?.files?.isNotEmpty() == true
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
            button.nextFocusLeftId = button.id
            button.nextFocusRightId = button.id
        }
        sheet.visibility = View.VISIBLE
        sheet.post {
            if (sheet.visibility == View.VISIBLE) {
                visible.firstOrNull()?.requestFocusFromTouch()
            }
        }
    }

    private fun hideSheet() {
        sheet.visibility = View.GONE
        focusedKey?.let { key ->
            list.post {
                if (selectSheet.visibility != View.VISIBLE &&
                    groupSheet.visibility != View.VISIBLE &&
                    sheet.visibility != View.VISIBLE
                ) {
                    val target = list.findViewWithTag<View>(key) ?: list.getChildAt(0)
                    target?.requestFocusFromTouch()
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
        refreshWatchedKeys()

        item.parts.forEach { part ->
            groupList.addView(createGroupRow(item, part))
        }

        bindGroupFocus()
        groupScroll.scrollTo(0, 0)
        groupScroll.maxHeight = (resources.displayMetrics.heightPixels * 0.45f).toInt()
        groupSheet.visibility = View.VISIBLE
        groupSheet.post {
            if (groupSheet.visibility != View.VISIBLE) return@post
            val target = groupList.findViewWithTag<View>(prefs.lastPart(item.key))
                ?: groupList.getChildAt(0)
                ?: groupClose
            target.requestFocusFromTouch()
        }
    }

    private fun focusLastGroupPart() {
        if (!::groupSheet.isInitialized || groupSheet.visibility != View.VISIBLE) return
        val item = items.firstOrNull { it.key == focusedKey } ?: return
        val path = prefs.lastPart(item.key)
        if (path.isBlank()) return
        groupSheet.post {
            if (groupSheet.visibility != View.VISIBLE) return@post
            groupList.findViewWithTag<View>(path)?.requestFocusFromTouch()
        }
    }

    private fun bindGroupFocus() {
        val rows = (0 until groupList.childCount).map(groupList::getChildAt)
        rows.forEachIndexed { index, row ->
            if (row.id == View.NO_ID) row.id = View.generateViewId()
            row.nextFocusLeftId = row.id
            row.nextFocusRightId = row.id
            row.nextFocusUpId = if (index > 0) rows[index - 1].id else groupClose.id
            row.nextFocusDownId = if (index < rows.lastIndex) rows[index + 1].id else groupClose.id
        }

        groupClose.nextFocusLeftId = groupClose.id
        groupClose.nextFocusRightId = groupClose.id
        groupClose.nextFocusUpId = rows.lastOrNull()?.id ?: groupClose.id
        groupClose.nextFocusDownId = rows.firstOrNull()?.id ?: groupClose.id
    }

    private fun createGroupRow(item: DownloadItem, part: TorrentDownloads.Part): View {
        val row = layoutInflater.inflate(R.layout.item_torrent_group_file, groupList, false)
        row.tag = part.path
        val canStream = streamPartAvailable(item, part)
        val icon = row.findViewById<ImageView>(R.id.icon)
        icon.setImageResource(if (part.present || canStream) R.drawable.ic_play else R.drawable.ic_download)
        ImageViewCompat.setImageTintList(
            icon,
            ColorStateList.valueOf(
                ContextCompat.getColor(
                    requireContext(),
                    if (part.present || canStream) R.color.accent else R.color.text_muted
                )
            )
        )
        row.findViewById<TextView>(R.id.name).text = part.title
        row.findViewById<TextView>(R.id.meta).text = partMeta(item, part)
        row.findViewById<ImageView>(R.id.watched).visibility =
            if (isPartWatched(item, part)) View.VISIBLE else View.GONE

        val progress = row.findViewById<ProgressBar>(R.id.progress)
        val showProgress = !part.present && part.size > 0L
        progress.visibility = if (showProgress) View.VISIBLE else View.GONE
        progress.progress = (part.progress * 1000).roundToInt().coerceIn(0, 1000)

        row.setOnClickListener {
            when {
                part.present -> playPart(item, part)
                canStream -> streamPart(item, part)
                else -> Toast.makeText(
                    requireContext(),
                    R.string.torrents_no_files,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        return row
    }

    private fun refreshWatchedKeys() {
        watchedKeys = prefs.watchedVideos()
    }

    private fun isPartWatched(item: DownloadItem, part: TorrentDownloads.Part): Boolean {
        if ("file:${part.path}" in watchedKeys) return true
        val hash = item.hash ?: return false
        if (part.index < 0) return false
        return TorrentStream.key(hash, part.index) in watchedKeys
    }

    private fun partMeta(item: DownloadItem, part: TorrentDownloads.Part): String {
        val meta = mutableListOf<String>()
        if (!part.present) {
            if (part.progress > 0.0) {
                meta += String.format(Locale.ROOT, "%.0f%%", part.progress * 100)
            }
            if (part.done > 0L && part.size > 0L) {
                meta += getString(
                    R.string.torrents_progress_of,
                    formatSize(part.done),
                    formatSize(part.size)
                )
            } else {
                formatSize(part.size).takeIf { it.isNotBlank() }?.let(meta::add)
            }
            if (streamPartAvailable(item, part)) {
                meta += getString(R.string.torrents_stream_now)
            } else {
                meta += getString(R.string.torrents_no_files)
            }
        } else {
            formatSize(part.size).takeIf { it.isNotBlank() }?.let(meta::add)
            formatRuntime(part.duration).takeIf { it.isNotBlank() }?.let(meta::add)
        }
        return meta.joinToString(" · ")
    }

    private fun updateGroupRows() {
        val item = items.firstOrNull { it.key == focusedKey } ?: return
        groupTitle.text = item.title
        groupMeta.text = itemMeta(item)
        refreshWatchedKeys()
        item.parts.forEach { part ->
            val row = groupList.findViewWithTag<View>(part.path) ?: return@forEach
            row.findViewById<TextView>(R.id.meta).text = partMeta(item, part)
            row.findViewById<ImageView>(R.id.watched).visibility =
                if (isPartWatched(item, part)) View.VISIBLE else View.GONE
            row.findViewById<ImageView>(R.id.icon).setImageResource(
                if (part.present || streamPartAvailable(item, part)) {
                    R.drawable.ic_play
                } else {
                    R.drawable.ic_download
                }
            )
            val progress = row.findViewById<ProgressBar>(R.id.progress)
            val showProgress = !part.present && part.size > 0L
            progress.visibility = if (showProgress) View.VISIBLE else View.GONE
            progress.progress = (part.progress * 1000).roundToInt().coerceIn(0, 1000)
        }
    }

    private fun showFileSelection(item: DownloadItem) {
        val hash = item.hash ?: return
        val record = records.firstOrNull { it.hash == hash } ?: return
        if (record.files.isEmpty()) {
            toast(R.string.torrents_no_files)
            return
        }

        focusedKey = item.key
        selectHash = hash
        selectFiles = record.files
        selectDraft = record.files
            .filter { it.wanted }
            .map { it.index }
            .toMutableSet()
        selectTitle.text = item.title
        selectMetaBase = itemMeta(item)
        list.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        renderSelectList()

        selectScroll.scrollTo(0, 0)
        selectScroll.maxHeight = (resources.displayMetrics.heightPixels * 0.32f).toInt()
        selectSheet.visibility = View.VISIBLE
        selectSheet.post {
            if (selectSheet.visibility != View.VISIBLE) return@post
            val target = selectList.getChildAt(0) ?: selectStart
            if (!target.requestFocusFromTouch()) selectStart.requestFocusFromTouch()
        }
    }

    private fun renderSelectList() {
        selectList.removeAllViews()
        val rows = ArrayList<View>()
        selectFiles.forEach { file ->
            val row = layoutInflater.inflate(R.layout.item_torrent_select_file, selectList, false)
            row.id = View.generateViewId()
            row.tag = file.index
            val check = row.findViewById<CheckBox>(R.id.check)
            check.isChecked = file.index in selectDraft
            row.findViewById<TextView>(R.id.name).text = file.path
            row.findViewById<TextView>(R.id.meta).text = selectFileMeta(file)
            val progress = row.findViewById<ProgressBar>(R.id.progress)
            progress.progress = (file.progress * 1000).roundToInt().coerceIn(0, 1000)

            row.setOnClickListener {
                if (file.index in selectDraft) {
                    selectDraft.remove(file.index)
                } else {
                    selectDraft.add(file.index)
                }
                check.isChecked = file.index in selectDraft
                updateSelectSummary()
            }
            selectList.addView(row)
            rows += row
        }

        rows.forEachIndexed { index, row ->
            row.nextFocusUpId = if (index > 0) rows[index - 1].id else selectClose.id
            row.nextFocusDownId = if (index < rows.lastIndex) rows[index + 1].id else selectAll.id
            row.nextFocusLeftId = row.id
            row.nextFocusRightId = row.id
        }

        val lastRow = rows.lastOrNull()
        selectAll.nextFocusUpId = lastRow?.id ?: selectAll.id
        selectAll.nextFocusDownId = selectStart.id
        selectAll.nextFocusLeftId = selectNone.id
        selectAll.nextFocusRightId = selectNone.id
        selectNone.nextFocusUpId = lastRow?.id ?: selectNone.id
        selectNone.nextFocusDownId = selectClose.id
        selectNone.nextFocusLeftId = selectAll.id
        selectNone.nextFocusRightId = selectAll.id
        selectStart.nextFocusUpId = selectAll.id
        selectStart.nextFocusDownId = selectStart.id
        selectStart.nextFocusLeftId = selectClose.id
        selectStart.nextFocusRightId = selectClose.id
        selectClose.nextFocusUpId = selectNone.id
        selectClose.nextFocusDownId = rows.firstOrNull()?.id ?: selectClose.id
        selectClose.nextFocusLeftId = selectStart.id
        selectClose.nextFocusRightId = selectStart.id

        updateSelectSummary()
    }

    private fun selectFileMeta(file: TorrentDownloads.TorrentFile): String {
        val parts = mutableListOf<String>()
        if (file.progress >= 1.0) {
            parts += getString(R.string.torrents_finished)
        } else if (file.progress > 0.0) {
            parts += String.format(Locale.ROOT, "%.0f%%", file.progress * 100)
        }
        if (file.done > 0L && file.size > 0L) {
            parts += getString(
                R.string.torrents_progress_of,
                formatSize(file.done),
                formatSize(file.size)
            )
        } else {
            formatSize(file.size).takeIf { it.isNotBlank() }?.let(parts::add)
        }
        return parts.joinToString(" · ")
    }

    private fun updateSelectSummary() {
        val selected = selectFiles.filter { it.index in selectDraft }
        val size = formatSize(selected.sumOf { it.size }).ifBlank { "0 МБ" }
        val summary = getString(
            R.string.torrents_selected_count,
            selected.size,
            selectFiles.size,
            size
        )
        selectMeta.text = if (selectMetaBase.isBlank()) summary else "$selectMetaBase\n$summary"
        selectStart.isEnabled = selected.isNotEmpty()
    }

    private fun setSelectAll(selected: Boolean) {
        selectDraft.clear()
        if (selected) {
            selectFiles.forEach { selectDraft.add(it.index) }
        }
        for (index in 0 until selectList.childCount) {
            val row = selectList.getChildAt(index)
            row.findViewById<CheckBox>(R.id.check).isChecked = selected
        }
        updateSelectSummary()
    }

    private fun startSelectedFiles() {
        val hash = selectHash ?: return
        if (selectDraft.isEmpty()) {
            toast(R.string.torrents_select_empty)
            return
        }
        if (!ensureConnected()) return
        client.selectFiles(hash, selectDraft.toSet(), start = true)
        toast(R.string.torrents_selection_started)
        hideSelectSheet()
        scheduleRefresh()
    }

    private fun hideSelectSheet() {
        selectSheet.visibility = View.GONE
        selectHash = null
        list.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        focusedKey?.let { key ->
            list.post {
                if (selectSheet.visibility != View.VISIBLE &&
                    groupSheet.visibility != View.VISIBLE &&
                    sheet.visibility != View.VISIBLE
                ) {
                    val target = list.findViewWithTag<View>(key) ?: list.getChildAt(0)
                    target?.requestFocusFromTouch()
                }
            }
        }
        if (pendingRender) {
            pendingRender = false
            renderLibrary(items, force = true)
        }
    }

    private fun hideGroupSheet() {
        groupSheet.visibility = View.GONE
        focusedKey?.let { key ->
            list.post {
                if (selectSheet.visibility != View.VISIBLE &&
                    groupSheet.visibility != View.VISIBLE &&
                    sheet.visibility != View.VISIBLE
                ) {
                    val target = list.findViewWithTag<View>(key) ?: list.getChildAt(0)
                    target?.requestFocusFromTouch()
                }
            }
        }
        if (pendingRender) {
            pendingRender = false
            renderLibrary(items, force = true)
        }
    }

    private fun streamPartAvailable(item: DownloadItem, part: TorrentDownloads.Part): Boolean {
        if (!TorrentStream.ENABLED || !streamSupported) return false
        if (item.hash == null || part.index < 0 || part.present) return false
        return when (item.state) {
            DownloadState.ERROR,
            DownloadState.DETACHED,
            DownloadState.FILE_ONLY,
            DownloadState.READY -> false
            else -> true
        }
    }

    private fun streamPart(item: DownloadItem, part: TorrentDownloads.Part) {
        if (!streamPartAvailable(item, part)) {
            toast(R.string.torrents_stream_unavailable)
            return
        }
        val hash = item.hash ?: return
        val url = TorrentStream.url(streamBaseUrl, streamPin, hash, part.index)
        if (url == null) {
            toast(R.string.torrents_stream_unavailable)
            return
        }
        prefs.saveLastPart(item.key, part.path)
        val title = if (item.parts.size == 1) item.title else part.title
        startActivity(
            Intent(requireContext(), PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_URL, url)
                .putExtra(PlayerActivity.EXTRA_TITLE, title)
                .putExtra(PlayerActivity.EXTRA_KEY, TorrentStream.key(hash, part.index))
        )
    }

    private fun playPart(item: DownloadItem, part: TorrentDownloads.Part) {
        val file = File(part.path)
        if (!file.isFile) {
            Toast.makeText(requireContext(), R.string.torrents_no_files, Toast.LENGTH_SHORT).show()
            refreshLibrary(scanDisk = true)
            return
        }
        prefs.saveLastPart(item.key, part.path)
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
            getString(R.string.torrents_delete_files),
            focusCancel = true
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
            getString(R.string.torrents_forget),
            focusCancel = true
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
            getString(R.string.torrents_delete_all),
            focusCancel = true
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
            ),
            focusCancel = true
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
                prefs.removeWatched(
                    buildList {
                        add("file:${item.path}")
                        item.parts.forEach { add("file:${it.path}") }
                    }
                )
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
        pluginState.text = ""
        running = false
        streamSupported = false
        streamBaseUrl = ""
        streamPin = ""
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
        streamSupported = false
        streamBaseUrl = ""
        streamPin = ""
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
        cachedStatus = null
        fileCache.clear()
    }

    private fun localUrlFrom(webUrl: String): String {
        if (webUrl.isBlank()) return ""
        val port = runCatching { Uri.parse(webUrl).port }.getOrDefault(-1)
        return if (port > 0) "http://127.0.0.1:$port" else ""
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

    private companion object {
        private const val RESTORE_RETRY_MS = 5_000L
        private const val STATUS_TIMEOUT_MS = 10_000L
        private var cachedStatus: String? = null
        private val sharedFileCache = HashMap<String, List<TorrentDownloads.TorrentFile>>()
    }
}
