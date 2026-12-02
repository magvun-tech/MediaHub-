package ru.proektor.mediahub.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.Playlist
import java.util.UUID

class PlaylistDialog(
    context: Context,
    private val existing: Playlist?,
    private val onSave: (Playlist) -> Unit
) : Dialog(context, R.style.Theme_MediaHub_Dialog) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.dialog_playlist)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        window?.let { dialogWindow ->
            WindowCompat.setDecorFitsSystemWindows(dialogWindow, false)
            WindowInsetsControllerCompat(dialogWindow, dialogWindow.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        setCanceledOnTouchOutside(false)

        val root = findViewById<android.view.View>(R.id.playlistRoot)
        val panel = findViewById<android.view.View>(R.id.playlistPanel)
        val title = findViewById<TextView>(R.id.playlistTitle)
        val nameInput = findViewById<EditText>(R.id.playlistNameInput)
        val urlInput = findViewById<EditText>(R.id.playlistUrlInput)
        val adultInput = findViewById<CheckBox>(R.id.playlistAdult)

        root.setOnClickListener { dismiss() }
        panel.setOnClickListener { }

        title.setText(
            if (existing == null) R.string.settings_playlist_new
            else R.string.settings_playlist_edit
        )
        nameInput.setText(existing?.name.orEmpty())
        urlInput.setText(existing?.url.orEmpty())
        adultInput.isChecked = existing?.adult == true

        findViewById<Button>(R.id.playlistCancel).setOnClickListener { dismiss() }
        findViewById<Button>(R.id.playlistSave).setOnClickListener {
            save(nameInput, urlInput, adultInput)
        }
        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                save(nameInput, urlInput, adultInput)
                true
            } else {
                false
            }
        }

        urlInput.requestFocus()
        urlInput.setSelection(urlInput.text.length)
    }

    private fun save(nameInput: EditText, urlInput: EditText, adultInput: CheckBox) {
        val url = urlInput.text.toString().trim()
        if (!isValidUrl(url)) {
            urlInput.error = context.getString(R.string.settings_playlist_invalid_url)
            urlInput.requestFocus()
            return
        }

        val name = nameInput.text.toString().trim().ifBlank { defaultName(url) }
        val playlist = Playlist(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = name,
            url = url,
            adult = adultInput.isChecked
        )
        onSave(playlist)
        dismiss()
    }

    private fun isValidUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("file://")
    }

    private fun defaultName(url: String): String {
        val uri = Uri.parse(url)
        val host = uri.host?.removePrefix("www.")
        if (!host.isNullOrBlank()) return host

        val file = uri.lastPathSegment?.substringBeforeLast('.')
        return file?.takeIf { it.isNotBlank() } ?: "Плейлист"
    }
}
