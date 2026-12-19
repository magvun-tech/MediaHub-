package ru.proektor.mediahub.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.proektor.mediahub.MainActivity
import ru.proektor.mediahub.PlayerActivity
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.FileBrowser
import ru.proektor.mediahub.data.FileEntry
import ru.proektor.mediahub.data.FileKind
import ru.proektor.mediahub.data.Prefs
import ru.proektor.mediahub.data.StorageAccess
import java.io.File

class FilesFragment : Fragment() {

    private lateinit var prefs: Prefs
    private lateinit var adapter: FileAdapter
    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private lateinit var count: TextView
    private lateinit var path: TextView
    private lateinit var hint: TextView
    private lateinit var refresh: ImageButton
    private lateinit var up: ImageButton
    private lateinit var moveHere: Button
    private lateinit var moveCancel: Button
    private lateinit var modeHint: TextView
    private lateinit var sheet: View
    private lateinit var sheetTitle: TextView
    private lateinit var sheetMeta: TextView
    private lateinit var sheetActions: List<Button>

    private var entries: List<FileEntry> = emptyList()
    private var currentDir: File? = null
    private var moveSource: FileEntry? = null
    private var focusPath: String? = null
    private var sheetReturnPath: String? = null
    private var busy = false
    private var loadToken = 0
    private var launchRoot: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_files, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())

        list = view.findViewById(R.id.list)
        empty = view.findViewById(R.id.empty)
        count = view.findViewById(R.id.count)
        path = view.findViewById(R.id.path)
        hint = view.findViewById(R.id.hint)
        refresh = view.findViewById(R.id.refresh)
        up = view.findViewById(R.id.up)
        moveHere = view.findViewById(R.id.moveHere)
        moveCancel = view.findViewById(R.id.moveCancel)
        modeHint = view.findViewById(R.id.modeHint)
        sheet = view.findViewById(R.id.sheet)
        sheetTitle = view.findViewById(R.id.sheetTitle)
        sheetMeta = view.findViewById(R.id.sheetMeta)
        sheetActions = listOf(
            view.findViewById(R.id.sheetAction1),
            view.findViewById(R.id.sheetAction2),
            view.findViewById(R.id.sheetAction3),
            view.findViewById(R.id.sheetAction4)
        )

        list.layoutManager = GridLayoutManager(requireContext(), spanCount())
        adapter = FileAdapter(
            onClick = { openEntry(it) },
            onLongClick = { showFileActions(it) }
        )
        list.adapter = adapter

        refresh.setOnClickListener { load() }
        up.setOnClickListener { navigateUp() }
        moveHere.setOnClickListener { performMove() }
        moveCancel.setOnClickListener { cancelMove() }
        sheet.setOnClickListener { hideSheet() }

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when {
                        sheet.visibility == View.VISIBLE -> hideSheet()
                        moveSource != null -> cancelMove()
                        currentDir != null -> {
                            if (!returnAtLaunchRoot()) navigateUp()
                        }
                        else -> {
                            if (!returnToOrigin()) {
                                isEnabled = false
                                requireActivity().onBackPressedDispatcher.onBackPressed()
                            }
                        }
                    }
                }
            }
        )

        launchRoot = arguments?.getString(ARG_PATH)
            ?.let { runCatching { File(it).canonicalPath }.getOrNull() }
        val initial = arguments?.getString(ARG_PATH)
            ?.let(::File)
            ?.takeIf { it.isDirectory && it.canRead() }
        val lastFolder = prefs.lastFolder
        currentDir = if (initial != null) {
            prefs.lastFolder = initial.absolutePath
            initial
        } else if (lastFolder.isBlank()) {
            null
        } else {
            File(lastFolder).takeIf { it.isDirectory && it.canRead() }
        }
        if (currentDir == null) prefs.lastFolder = ""

        load(focusAfter = false)
    }

    private fun load(focusAfter: Boolean = true) {
        val token = ++loadToken
        val context = requireContext()

        viewLifecycleOwner.lifecycleScope.launch {
            if (!hasReadAccess()) {
                showPermissionDenied()
                return@launch
            }

            val directory = currentDir
            val items = withContext(Dispatchers.IO) {
                if (directory == null) {
                    FileBrowser.volumeEntries(context)
                } else {
                    FileBrowser.list(directory)
                }
            }

            if (token != loadToken || !isAdded) return@launch

            if (directory != null && !directory.isDirectory) {
                currentDir = null
                prefs.lastFolder = ""
                focusPath = null
                load(focusAfter)
                return@launch
            }

            render(items, focusAfter)
        }
    }

    private fun render(items: List<FileEntry>, focusAfter: Boolean) {
        val visible = if (moveSource != null) {
            items.filter { it.kind != FileKind.VIDEO }
        } else {
            items
        }

        entries = visible
        adapter.submit(visible)
        renderHeader(visible)

        val hasItems = visible.isNotEmpty()
        empty.visibility = if (hasItems) View.GONE else View.VISIBLE
        empty.text = emptyText()

        if (focusAfter) focusList(visible)
    }

    private fun renderHeader(items: List<FileEntry>) {
        val folders = items.count { it.kind == FileKind.FOLDER }
        val files = items.count { it.kind == FileKind.VIDEO }
        val moving = moveSource

        path.text = currentDir?.let { FileBrowser.displayPath(requireContext(), it.absolutePath) }
            ?: getString(R.string.files_volumes)
        count.text = when {
            currentDir == null -> getString(R.string.files_count_volumes, items.size)
            moving != null -> getString(R.string.files_count_folders, folders)
            else -> getString(R.string.files_count_entries, folders, files)
        }
        up.visibility = if (currentDir == null) View.INVISIBLE else View.VISIBLE

        val movingMode = moving != null
        path.visibility = if (movingMode) View.GONE else View.VISIBLE
        modeHint.visibility = if (movingMode) View.VISIBLE else View.GONE
        if (moving != null) {
            modeHint.text = getString(R.string.files_move_mode, moving.name)
        }
        count.visibility = if (movingMode) View.GONE else View.VISIBLE
        hint.visibility =
            if (!movingMode && currentDir != null) View.VISIBLE else View.GONE
        refresh.visibility = if (movingMode) View.GONE else View.VISIBLE
        moveHere.visibility =
            if (movingMode && currentDir != null) View.VISIBLE else View.GONE
        moveCancel.visibility = if (movingMode) View.VISIBLE else View.GONE
    }

    private fun emptyText(): CharSequence = when {
        moveSource != null -> getString(R.string.files_empty_folders)
        currentDir == null -> getString(R.string.files_empty_volumes)
        else -> getString(R.string.files_empty_folder)
    }

    private fun spanCount(): Int {
        val widthDp = requireContext().resources.configuration.screenWidthDp
        if (widthDp <= 0) return 2
        return (widthDp / 300).coerceIn(2, 4)
    }

    private fun showPermissionDenied() {
        entries = emptyList()
        adapter.submit(emptyList())
        count.text = ""
        count.visibility = View.GONE
        path.text = getString(R.string.files_volumes)
        path.visibility = View.VISIBLE
        up.visibility = View.INVISIBLE
        hint.visibility = View.GONE
        modeHint.visibility = View.GONE
        refresh.visibility = View.VISIBLE
        moveHere.visibility = View.GONE
        moveCancel.visibility = View.GONE
        empty.visibility = View.VISIBLE
        empty.text = getString(R.string.files_permission)
        refresh.requestFocus()
    }

    private fun focusList(items: List<FileEntry>) {
        if (sheet.visibility == View.VISIBLE) return

        if (items.isEmpty()) {
            list.post {
                if (sheet.visibility == View.VISIBLE) return@post
                val target = when {
                    moveSource != null -> moveCancel
                    currentDir != null -> up
                    else -> refresh
                }
                target.requestFocus()
            }
            return
        }

        val targetPath = focusPath
        focusPath = null
        val position = targetPath
            ?.let { path -> items.indexOfFirst { it.path == path } }
            ?.takeIf { it >= 0 }
            ?: 0

        list.post {
            (list.layoutManager as? GridLayoutManager)?.scrollToPositionWithOffset(position, 0)
            list.post {
                list.layoutManager?.findViewByPosition(position)?.requestFocus()
            }
        }
    }

    private fun openEntry(entry: FileEntry) {
        when (entry.kind) {
            FileKind.VIDEO -> openPlayer(entry)
            FileKind.FOLDER, FileKind.VOLUME -> openFolder(File(entry.path))
        }
    }

    private fun openFolder(directory: File) {
        if (!directory.isDirectory) {
            toast(R.string.files_not_found)
            load()
            return
        }
        focusPath = null
        currentDir = directory
        prefs.lastFolder = directory.absolutePath
        load()
    }

    private fun navigateUp() {
        val directory = currentDir ?: return
        if (returnAtLaunchRoot()) return
        val isVolumeRoot = FileBrowser.volumes(requireContext())
            .any { it.path == directory.absolutePath }
        val parent = directory.parentFile

        if (isVolumeRoot || parent == null) {
            if (!returnToOrigin()) showVolumes()
            return
        }

        focusPath = directory.absolutePath
        currentDir = parent
        prefs.lastFolder = parent.absolutePath
        load()
    }

    private fun returnAtLaunchRoot(): Boolean {
        val root = launchRoot ?: return false
        val current = currentDir ?: return false
        val currentPath = runCatching { current.canonicalPath }.getOrNull() ?: return false
        if (currentPath != root) return false
        return returnToOrigin()
    }

    private fun returnToOrigin(): Boolean =
        (activity as? MainActivity)?.returnFromFolder() == true

    private fun showVolumes() {
        focusPath = null
        currentDir = null
        prefs.lastFolder = ""
        load()
    }

    private fun openPlayer(entry: FileEntry) {
        val file = File(entry.path)
        if (!file.isFile) {
            toast(R.string.files_not_found)
            load()
            return
        }

        startActivity(
            Intent(requireContext(), PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_URL, Uri.fromFile(file).toString())
                .putExtra(PlayerActivity.EXTRA_TITLE, file.nameWithoutExtension)
                .putExtra(PlayerActivity.EXTRA_KEY, "file:${file.absolutePath}")
        )
    }

    private fun showFileActions(entry: FileEntry) {
        sheetReturnPath = entry.path
        showSheet(
            title = entry.name,
            meta = entry.detail,
            actions = listOf(
                SheetAction(getString(R.string.files_open)) { openPlayer(entry) },
                SheetAction(getString(R.string.files_move)) { startMove(entry) },
                SheetAction(getString(R.string.files_delete)) { confirmDelete(entry) },
                SheetAction(getString(R.string.files_cancel)) { }
            )
        )
    }

    private fun confirmDelete(entry: FileEntry) {
        sheetReturnPath = entry.path
        val folder = entry.kind == FileKind.FOLDER
        showSheet(
            title = getString(
                if (folder) R.string.files_delete_folder_title else R.string.files_delete_title
            ),
            meta = getString(
                if (folder) R.string.files_delete_folder_message else R.string.files_delete_message,
                entry.name
            ),
            actions = listOf(
                SheetAction(getString(R.string.files_cancel)) { },
                SheetAction(getString(R.string.files_delete)) { deleteFile(entry) }
            )
        )
    }

    private fun deleteFile(entry: FileEntry) {
        if (!hasWriteAccess()) {
            toast(R.string.files_write_permission)
            return
        }
        val folder = entry.kind == FileKind.FOLDER

        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    StorageAccess.delete(File(entry.path))
                }
            }
            if (!isAdded) return@launch

            result.onSuccess { deleted ->
                if (deleted) {
                    prefs.removeResume("file:${entry.path}")
                    toast(if (folder) R.string.files_folder_deleted else R.string.files_deleted)
                } else {
                    toast(
                        if (folder) R.string.files_folder_delete_failed
                        else R.string.files_delete_failed
                    )
                }
                load()
            }.onFailure {
                toast(
                    if (folder) R.string.files_folder_delete_failed
                    else R.string.files_delete_failed
                )
                load()
            }
        }
    }

    private fun startMove(entry: FileEntry) {
        if (!hasWriteAccess()) {
            toast(R.string.files_write_permission)
            return
        }
        moveSource = entry
        focusPath = null
        load()
    }

    private fun cancelMove() {
        if (moveSource == null) return
        moveSource = null
        load()
    }

    private fun performMove() {
        val source = moveSource ?: return
        val target = currentDir ?: return
        if (busy) return

        val file = File(source.path)
        if (file.parentFile?.absolutePath == target.absolutePath) {
            toast(R.string.files_move_same)
            return
        }

        busy = true
        moveHere.isEnabled = false
        modeHint.text = getString(R.string.files_moving)

        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { StorageAccess.move(file, target) }
            }
            busy = false
            if (!isAdded) return@launch
            moveHere.isEnabled = true

            result.onSuccess { moved ->
                prefs.removeResume("file:${source.path}")
                toast(getString(R.string.files_moved, moved.name))
                moveSource = null
                focusPath = moved.absolutePath
                load()
            }.onFailure { error ->
                toast(getString(R.string.files_move_failed, error.message.orEmpty()))
                load()
            }
        }
    }

    private data class SheetAction(val label: String, val action: () -> Unit)

    private fun showSheet(title: String, meta: String, actions: List<SheetAction>) {
        sheetTitle.text = title
        sheetMeta.text = meta
        sheetMeta.visibility = if (meta.isBlank()) View.GONE else View.VISIBLE

        sheetActions.forEachIndexed { index, button ->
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

        val visible = sheetActions.filter { it.visibility == View.VISIBLE }
        visible.forEachIndexed { index, button ->
            button.nextFocusUpId = visible[(index - 1 + visible.size) % visible.size].id
            button.nextFocusDownId = visible[(index + 1) % visible.size].id
            button.nextFocusLeftId = button.id
            button.nextFocusRightId = button.id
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
        val returnPath = sheetReturnPath
        sheetReturnPath = null
        sheet.post {
            if (sheet.visibility == View.VISIBLE) return@post
            val position = returnPath
                ?.let { path -> entries.indexOfFirst { it.path == path } }
                ?: -1
            val target = if (position >= 0) {
                list.layoutManager?.findViewByPosition(position)
            } else {
                null
            }
            (target ?: list).requestFocus()
        }
    }

    private fun hasReadAccess(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(
            requireContext(),
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasWriteAccess(): Boolean {
        if (Build.VERSION.SDK_INT > 28) return true
        return ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun toast(message: String) {
        if (!isAdded) return
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    private fun toast(resId: Int) {
        toast(getString(resId))
    }

    companion object {
        private const val ARG_PATH = "path"

        fun newInstance(path: String? = null): FilesFragment = FilesFragment().apply {
            if (!path.isNullOrBlank()) {
                arguments = Bundle().apply { putString(ARG_PATH, path) }
            }
        }
    }
}
