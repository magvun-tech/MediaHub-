package ru.proektor.mediahub.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import ru.proektor.mediahub.R

class TracksDialog(
    context: Context,
    private val player: Player,
    fileName: String,
    private val onChanged: () -> Unit
) : Dialog(context, R.style.Theme_MediaHub_Dialog) {

    private val name = fileName
    private lateinit var audioList: LinearLayout
    private lateinit var textList: LinearLayout
    private var focusType = C.TRACK_TYPE_AUDIO
    private var focusIndex = 0

    private val playerListener = object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) {
            if (isShowing) rebuild()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.dialog_tracks)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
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

        findViewById<TextView>(R.id.trackFile).text = name
        audioList = findViewById(R.id.audioList)
        textList = findViewById(R.id.textList)

        val maxHeight = dp(300)
        findViewById<MaxHeightScrollView>(R.id.audioScroll).maxHeight = maxHeight
        findViewById<MaxHeightScrollView>(R.id.textScroll).maxHeight = maxHeight

        findViewById<View>(R.id.trackRoot).setOnClickListener { dismiss() }
        findViewById<View>(R.id.trackPanel).setOnClickListener { }
        findViewById<Button>(R.id.trackDone).setOnClickListener { dismiss() }

        rebuild(initial = true)
    }

    override fun onStart() {
        super.onStart()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        player.addListener(playerListener)
    }

    override fun onStop() {
        player.removeListener(playerListener)
        super.onStop()
    }

    private fun rebuild(initial: Boolean = false) {
        audioList.removeAllViews()
        textList.removeAllViews()

        val tracks = player.currentTracks
        val parameters = player.trackSelectionParameters
        val audioOptions = TrackCatalog.options(tracks, C.TRACK_TYPE_AUDIO)
        val textOptions = TrackCatalog.options(tracks, C.TRACK_TYPE_TEXT)
        val audioAuto = parameters.overrides.values.none { it.type == C.TRACK_TYPE_AUDIO }
        val textOff = TrackCatalog.selected(tracks, C.TRACK_TYPE_TEXT) == null

        if (initial) {
            focusType = C.TRACK_TYPE_AUDIO
            focusIndex = if (audioAuto) {
                0
            } else {
                (TrackCatalog.selected(tracks, C.TRACK_TYPE_AUDIO)?.typeIndex ?: 0) + 1
            }
        }

        val audioRows = ArrayList<View>()
        audioRows.add(
            row(
                context.getString(R.string.player_audio_auto),
                selected = audioAuto,
                action = { selectAudioAuto() }
            )
        )
        audioOptions.forEach { option ->
            audioRows.add(
                row(option.label, option.selected) { selectAudio(option) }
            )
        }

        val textRows = ArrayList<View>()
        textRows.add(
            row(
                context.getString(R.string.player_subtitles_off),
                selected = textOff,
                action = { disableSubtitles() }
            )
        )
        textOptions.forEach { option ->
            textRows.add(
                row(option.label, option.selected) { selectText(option) }
            )
        }

        audioRows.forEach { audioList.addView(it) }
        textRows.forEach { textList.addView(it) }

        val target = if (focusType == C.TRACK_TYPE_AUDIO) {
            audioRows.getOrNull(focusIndex)
        } else {
            textRows.getOrNull(focusIndex)
        }
        target?.post {
            if (isShowing) target.requestFocus()
        }
    }

    private fun row(text: String, selected: Boolean, action: () -> Unit): TextView {
        val view = TextView(context)
        view.id = View.generateViewId()
        view.text = if (selected) "✓   $text" else "     $text"
        view.textSize = 15f
        view.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
        view.background = ContextCompat.getDrawable(context, R.drawable.bg_button)
        view.gravity = Gravity.CENTER_VERTICAL
        view.setPadding(dp(14), dp(10), dp(14), dp(10))
        view.isFocusable = true
        view.isClickable = true
        view.maxLines = 2
        view.ellipsize = TextUtils.TruncateAt.END
        view.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) }
        view.setOnClickListener { action() }
        return view
    }

    private fun selectAudio(option: TrackOption) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(
                TrackSelectionOverride(option.group.mediaTrackGroup, option.index)
            )
            .build()
        afterChange(C.TRACK_TYPE_AUDIO, option.typeIndex + 1)
    }

    private fun selectAudioAuto() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .build()
        afterChange(C.TRACK_TYPE_AUDIO, 0)
    }

    private fun selectText(option: TrackOption) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(
                TrackSelectionOverride(option.group.mediaTrackGroup, option.index)
            )
            .build()
        afterChange(C.TRACK_TYPE_TEXT, option.typeIndex + 1)
    }

    private fun disableSubtitles() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        afterChange(C.TRACK_TYPE_TEXT, 0)
    }

    private fun afterChange(type: Int, index: Int) {
        focusType = type
        focusIndex = index
        onChanged()
        rebuild()
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
