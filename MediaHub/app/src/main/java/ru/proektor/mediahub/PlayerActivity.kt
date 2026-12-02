package ru.proektor.mediahub

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.FolderTracks
import ru.proektor.mediahub.data.Prefs
import ru.proektor.mediahub.data.ResumeItem
import ru.proektor.mediahub.ui.AppTheme
import ru.proektor.mediahub.ui.TrackCatalog
import ru.proektor.mediahub.ui.TracksDialog
import java.io.File

class PlayerActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var playerView: PlayerView
    private lateinit var titleView: TextView
    private lateinit var errorView: TextView
    private lateinit var loading: ProgressBar
    private var timeBar: DefaultTimeBar? = null

    private var player: ExoPlayer? = null
    private var url: String = ""
    private var title: String = ""
    private var key: String = ""
    private var resumeApplied = false
    private var folder: String? = null
    private var folderTracksApplied = false
    private var applyingTracks = false
    private var saveTracksScheduled = false
    private var tracksDialog: TracksDialog? = null
    private var channelStatus = false
    private var reachedReady = false
    private var deadMarked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val appearance = Prefs(this)
        setTheme(R.style.Theme_MediaHub_Player)
        super.onCreate(savedInstanceState)
        AppTheme.applyAccent(
            theme,
            if (appearance.backgroundEnabled) AppTheme.momentForNow().scene else BackgroundTheme.DARK
        )
        setContentView(R.layout.activity_player)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        prefs = appearance
        playerView = findViewById(R.id.playerView)
        titleView = findViewById(R.id.title)
        errorView = findViewById(R.id.error)
        loading = findViewById(R.id.loading)

        url = intent.getStringExtra(EXTRA_URL).orEmpty()
        title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        key = intent.getStringExtra(EXTRA_KEY).orEmpty().ifBlank { url }
        folder = folderOf(url)
        channelStatus = intent.getBooleanExtra(EXTRA_CHANNEL_STATUS, false)

        if (url.isBlank()) {
            finish()
            return
        }

        titleView.text = title
        loading.visibility = View.VISIBLE

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("MediaHub/0.1")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(40_000)

        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()

        player = exoPlayer
        playerView.player = exoPlayer
        playerView.controllerShowTimeoutMs = 3_500
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
        playerView.setControllerVisibilityListener(
            object : PlayerView.ControllerVisibilityListener {
                override fun onVisibilityChanged(visibility: Int) {
                    if (visibility == View.VISIBLE) focusTimeBar()
                }
            }
        )
        playerView.findViewById<View>(R.id.tracksButton)?.setOnClickListener {
            openTracksDialog()
        }
        playerView.post {
            configureTimeBar()
            focusTimeBar()
        }

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    loading.visibility = View.GONE
                    if (channelStatus && !reachedReady) {
                        reachedReady = true
                        prefs.markChannelAlive(url)
                    }
                    applyResume(exoPlayer)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                loading.visibility = View.GONE
                errorView.visibility = View.VISIBLE
                errorView.text = getString(R.string.player_error, error.message.orEmpty())
                if (channelStatus && !reachedReady && !deadMarked) {
                    deadMarked = true
                    prefs.markChannelDead(url)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                applyFolderTracks(exoPlayer)
            }

            override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
                scheduleSaveTracks(exoPlayer)
            }
        })

        exoPlayer.setMediaItem(MediaItem.fromUri(url))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true

        Handler(Looper.getMainLooper()).postDelayed({
            titleView.animate()
                .alpha(0f)
                .setDuration(200)
                .withEndAction { titleView.visibility = View.GONE }
                .start()
        }, 4_000)

        lifecycleScope.launch {
            while (isActive) {
                delay(5_000)
                savePosition()
            }
        }
    }

    override fun onStop() {
        savePosition()
        player?.let { saveTracks(it) }
        tracksDialog?.dismiss()
        player?.pause()
        super.onStop()
    }

    override fun onDestroy() {
        tracksDialog?.dismiss()
        tracksDialog = null
        playerView.player = null
        player?.release()
        player = null
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SETTINGS) {
            openTracksDialog()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    seekByKey(event)
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                val focused = currentFocus
                if (focused !is Button && focused !is ImageButton) {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        togglePlayPause()
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun openTracksDialog() {
        val exoPlayer = player ?: return
        if (tracksDialog?.isShowing == true) return

        folderTracksApplied = true
        playerView.hideController()

        val dialog = TracksDialog(this, exoPlayer, title) {
            scheduleSaveTracks(exoPlayer)
        }
        dialog.setOnDismissListener {
            tracksDialog = null
            playerView.showController()
        }
        tracksDialog = dialog
        dialog.show()
    }

    private fun configureTimeBar() {
        val bar = playerView.findViewById<DefaultTimeBar>(
            androidx.media3.ui.R.id.exo_progress
        ) ?: return

        timeBar = bar
        bar.isFocusableInTouchMode = true
        bar.setBackgroundResource(R.drawable.bg_timebar_focus)
        bar.setKeyTimeIncrement(SEEK_STEP_MS)
    }

    private fun focusTimeBar() {
        val bar = timeBar ?: return
        bar.post {
            if (bar.isShown) {
                bar.requestFocus()
            }
        }
    }

    private fun seekByKey(event: KeyEvent) {
        val exoPlayer = player ?: return
        val direction = if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1L else 1L
        val target = exoPlayer.currentPosition + direction * seekStepFor(event.repeatCount)
        val duration = exoPlayer.duration
        exoPlayer.seekTo(
            if (duration > 0) target.coerceIn(0, duration) else target.coerceAtLeast(0)
        )
        playerView.showController()
        focusTimeBar()
    }

    private fun togglePlayPause() {
        val exoPlayer = player ?: return
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0)
            exoPlayer.play()
        } else {
            exoPlayer.playWhenReady = !exoPlayer.playWhenReady
        }
        playerView.showController()
        focusTimeBar()
    }

    private fun seekStepFor(repeatCount: Int): Long {
        if (repeatCount < SEEK_ACCELERATION_REPEATS) return SEEK_STEP_MS
        val factor = repeatCount / SEEK_ACCELERATION_REPEATS
        return (SEEK_STEP_MS * (factor + 1)).coerceAtMost(MAX_SEEK_STEP_MS)
    }

    private fun applyResume(exoPlayer: ExoPlayer) {
        if (resumeApplied) return
        resumeApplied = true
        val position = prefs.resumePosition(key)
        if (position < 5_000) return
        val duration = exoPlayer.duration
        if (duration > 0 && position > duration - 10_000) return
        exoPlayer.seekTo(position)
    }

    private fun savePosition() {
        val exoPlayer = player ?: return
        val position = exoPlayer.currentPosition
        val duration = exoPlayer.duration
        if (position < 5_000) return
        prefs.saveResume(
            ResumeItem(
                key = key,
                title = title,
                url = url,
                position = position,
                duration = if (duration > 0) duration else 0L,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun folderOf(url: String): String? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        if (!"file".equals(uri.scheme, ignoreCase = true)) return null
        val path = uri.path ?: return null
        return File(path).parent
    }

    private fun applyFolderTracks(exoPlayer: ExoPlayer) {
        if (folderTracksApplied) return
        val folderPath = folder ?: return
        val tracks = exoPlayer.currentTracks
        if (tracks.groups.isEmpty()) return

        val saved = prefs.folderTracks(folderPath)
        if (saved == null) {
            folderTracksApplied = true
            return
        }

        val audio = TrackCatalog.choose(
            tracks,
            C.TRACK_TYPE_AUDIO,
            saved.audioKey,
            saved.audioLanguage,
            saved.audioIndex
        )
        if (audio == null) {
            folderTracksApplied = true
            return
        }

        val text = if (saved.subtitles) {
            TrackCatalog.choose(
                tracks,
                C.TRACK_TYPE_TEXT,
                saved.subtitleKey,
                saved.subtitleLanguage,
                saved.subtitleIndex
            )
        } else {
            null
        }

        folderTracksApplied = true
        applyingTracks = true
        try {
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
                .setOverrideForType(
                    TrackSelectionOverride(audio.group.mediaTrackGroup, audio.index)
                )

            if (saved.subtitles) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                if (text != null) {
                    builder.setOverrideForType(
                        TrackSelectionOverride(text.group.mediaTrackGroup, text.index)
                    )
                }
            } else {
                builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            }

            exoPlayer.trackSelectionParameters = builder.build()
        } finally {
            applyingTracks = false
        }
    }

    private fun scheduleSaveTracks(exoPlayer: ExoPlayer) {
        if (applyingTracks || folder == null || !folderTracksApplied || saveTracksScheduled) {
            return
        }
        saveTracksScheduled = true
        window.decorView.postDelayed({
            saveTracksScheduled = false
            saveTracks(exoPlayer)
        }, 400)
    }

    private fun saveTracks(exoPlayer: ExoPlayer) {
        if (applyingTracks || !folderTracksApplied) return
        val folderPath = folder ?: return
        val tracks = exoPlayer.currentTracks
        val audio = TrackCatalog.selected(tracks, C.TRACK_TYPE_AUDIO) ?: return
        val text = TrackCatalog.selected(tracks, C.TRACK_TYPE_TEXT)

        prefs.saveFolderTracks(
            folderPath,
            FolderTracks(
                audioKey = audio.key,
                audioLanguage = audio.language,
                audioIndex = audio.typeIndex,
                subtitles = text != null,
                subtitleKey = text?.key.orEmpty(),
                subtitleLanguage = text?.language.orEmpty(),
                subtitleIndex = text?.typeIndex ?: 0
            )
        )
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
        const val EXTRA_KEY = "key"
        const val EXTRA_CHANNEL_STATUS = "channel_status"
        private const val SEEK_STEP_MS = 10_000L
        private const val MAX_SEEK_STEP_MS = 120_000L
        private const val SEEK_ACCELERATION_REPEATS = 10
    }
}
