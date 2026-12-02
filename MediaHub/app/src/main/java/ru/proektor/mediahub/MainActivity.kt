package ru.proektor.mediahub

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.FocusFinder
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.Fragment
import ru.proektor.mediahub.data.BackgroundTheme
import ru.proektor.mediahub.data.BeachActivity
import ru.proektor.mediahub.data.Prefs
import ru.proektor.mediahub.ui.AppTheme
import ru.proektor.mediahub.ui.AppsFragment
import ru.proektor.mediahub.ui.FilesFragment
import ru.proektor.mediahub.ui.HomeFragment
import ru.proektor.mediahub.ui.IptvFragment
import ru.proektor.mediahub.ui.SettingsFragment
import ru.proektor.mediahub.ui.TorrentsFragment
import ru.proektor.mediahub.ui.background.PixelBackgroundView

class MainActivity : AppCompatActivity() {

    private lateinit var tabs: List<TextView>
    private lateinit var prefs: Prefs
    private lateinit var background: PixelBackgroundView
    private lateinit var topBar: View
    private lateinit var contentRoot: View
    private var currentTab = 0
    private var pendingFolder: String? = null
    private var scene = BackgroundTheme.DARK
    private var activity = BeachActivity.KITE
    private var debugActivity: BeachActivity? = null
    private var debugScene: BackgroundTheme? = null
    private var appliedAccent = 0
    private var screensaverOn = false
    private var pendingAccent = false
    private var focusBeforeIdle: View? = null
    private var idleTimeoutMs = IDLE_MS
    private val autoHandler = Handler(Looper.getMainLooper())
    private val idleHandler = Handler(Looper.getMainLooper())

    private val idleRunnable = Runnable { enterScreensaver() }

    private val autoTick = object : Runnable {
        override fun run() {
            if (!syncTheme()) {
                autoHandler.postDelayed(this, AUTO_CHECK_MS)
            }
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            Prefs.KEY_BACKGROUND_ENABLED -> onBackgroundChanged()
            Prefs.KEY_BACKGROUND_DIM, Prefs.KEY_BACKGROUND_ANIMATED -> applyBackground()
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            showTab(currentTab)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        val initial = resolve()
        activity = initial.activity
        scene = initial.scene
        setTheme(R.style.Theme_MediaHub)
        super.onCreate(savedInstanceState)
        appliedAccent = AppTheme.accentOverlay(scene)
        AppTheme.applyAccent(theme, scene)

        setContentView(R.layout.activity_main)
        background = findViewById(R.id.background)
        topBar = findViewById(R.id.topBar)
        contentRoot = findViewById(R.id.contentRoot)
        applyBackground()
        prefs.registerListener(prefsListener)
        hideSystemBars()

        tabs = listOf(
            findViewById(R.id.tabHome),
            findViewById(R.id.tabTv),
            findViewById(R.id.tabFiles),
            findViewById(R.id.tabTorrents),
            findViewById(R.id.tabApps),
            findViewById(R.id.tabSettings)
        )

        tabs.forEachIndexed { index, tab ->
            tab.setOnClickListener { showTab(index) }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentTab != 0) {
                    showTab(0)
                    tabs[0].requestFocus()
                } else {
                    finish()
                }
            }
        })

        val tab = savedInstanceState?.getInt(KEY_TAB, 0) ?: 0
        showTab(tab)
        tabs.getOrNull(tab)?.requestFocus()
        handleIntent(intent)
        requestVideoPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (syncTheme()) return
        applyBackground()
        background.resume()
        scheduleAutoCheck()
        scheduleIdle()
    }

    override fun onPause() {
        autoHandler.removeCallbacks(autoTick)
        idleHandler.removeCallbacks(idleRunnable)
        leaveScreensaverForPause()
        background.pause()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_TAB, currentTab)
        super.onSaveInstanceState(outState)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        if (this::prefs.isInitialized) {
            prefs.unregisterListener(prefsListener)
        }
        super.onDestroy()
    }

    fun openTab(index: Int) {
        showTab(index)
        tabs.getOrNull(index)?.requestFocus()
    }

    fun openFolder(path: String) {
        pendingFolder = path
        openTab(TAB_FILES)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (screensaverOn) {
                wakeFromScreensaver()
                return true
            }
            scheduleIdle()
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            val focus = currentFocus
            if (focus != null && !isInside(focus, topBar) && !isModalFocus(focus)) {
                val root = window.decorView as ViewGroup
                val next = FocusFinder.getInstance()
                    .findNextFocus(root, focus, View.FOCUS_UP)
                if (next != null && isInside(next, topBar)) {
                    tabs.getOrNull(currentTab)?.requestFocus()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (screensaverOn) {
            wakeFromScreensaver()
        } else {
            scheduleIdle()
        }
    }

    private fun isInside(view: View, parent: View): Boolean {
        var current: View? = view
        while (current != null) {
            if (current === parent) return true
            current = current.parent as? View
        }
        return false
    }

    private fun isModalFocus(focus: View?): Boolean {
        var current: View? = focus
        while (current != null) {
            if (current.tag == TAG_MODAL) return true
            current = current.parent as? View
        }
        return false
    }

    private fun showTab(index: Int) {
        val safeIndex = index.coerceIn(0, tabs.lastIndex)
        currentTab = safeIndex
        prefs.lastTab = safeIndex
        tabs.forEachIndexed { tabIndex, tab ->
            tab.isSelected = tabIndex == safeIndex
        }

        val fragment: Fragment = when (safeIndex) {
            0 -> HomeFragment()
            1 -> IptvFragment()
            TAB_FILES -> FilesFragment.newInstance(pendingFolder)
            3 -> TorrentsFragment()
            4 -> AppsFragment()
            else -> SettingsFragment()
        }
        pendingFolder = null

        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.container, fragment)
            .commit()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null || !BuildConfig.DEBUG) return

        when (intent.getStringExtra(EXTRA_TAB)?.lowercase()) {
            "home" -> openTab(0)
            "tv", "iptv" -> openTab(1)
            "files" -> openTab(TAB_FILES)
            "torrents" -> openTab(TAB_TORRENTS)
            "apps" -> openTab(4)
            "settings" -> openTab(5)
        }

        val folder = intent.getStringExtra(EXTRA_FOLDER)
        if (!folder.isNullOrBlank()) {
            openFolder(folder)
        }

        val play = intent.getStringExtra(EXTRA_PLAY)
        val title = intent.getStringExtra(EXTRA_PLAY_TITLE).orEmpty()
        if (!play.isNullOrBlank()) {
            startPlayer(play, title, play)
        } else if (intent.getBooleanExtra(EXTRA_RESUME, false)) {
            prefs.resumeItems().firstOrNull()?.let { startPlayer(it.url, it.title, it.key) }
        }

        val forcedActivity = intent.getStringExtra(EXTRA_ACTIVITY)?.let { BeachActivity.fromId(it) }
        val forcedScene = intent.getStringExtra(EXTRA_SCENE)?.let { id ->
            BackgroundTheme.values().firstOrNull { it.id == id }
        }
        if (forcedActivity != null || forcedScene != null) {
            if (forcedActivity != null) debugActivity = forcedActivity
            if (forcedScene != null) debugScene = forcedScene
            val next = resolve()
            scene = next.scene
            activity = next.activity
            appliedAccent = AppTheme.accentOverlay(next.scene)
            applyBackground(next.scene, next.activity)
        }

        val idle = intent.getStringExtra(EXTRA_IDLE)?.toLongOrNull()
        if (idle != null && idle in 1_000L..IDLE_MS) {
            idleTimeoutMs = idle
            scheduleIdle()
        }

        intent.removeExtra(EXTRA_TAB)
        intent.removeExtra(EXTRA_FOLDER)
        intent.removeExtra(EXTRA_PLAY)
        intent.removeExtra(EXTRA_PLAY_TITLE)
        intent.removeExtra(EXTRA_RESUME)
        intent.removeExtra(EXTRA_ACTIVITY)
        intent.removeExtra(EXTRA_SCENE)
        intent.removeExtra(EXTRA_IDLE)
    }

    private fun startPlayer(url: String, title: String, key: String) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_URL, url)
                .putExtra(PlayerActivity.EXTRA_TITLE, title)
                .putExtra(PlayerActivity.EXTRA_KEY, key)
        )
    }

    private fun onBackgroundChanged() {
        if (!prefs.backgroundEnabled && screensaverOn) {
            leaveScreensaverForPause()
        }
        if (!syncTheme()) {
            scheduleAutoCheck()
            scheduleIdle()
        }
    }

    private fun scheduleAutoCheck() {
        autoHandler.removeCallbacks(autoTick)
        if (prefs.backgroundEnabled && debugActivity == null && debugScene == null) {
            autoHandler.postDelayed(autoTick, AUTO_CHECK_MS)
        }
    }

    private data class Resolved(
        val scene: BackgroundTheme,
        val activity: BeachActivity
    )

    private fun resolve(): Resolved {
        if (debugActivity != null || debugScene != null) {
            val moment = AppTheme.momentForNow()
            return Resolved(
                scene = debugScene ?: moment.scene,
                activity = debugActivity ?: moment.activity
            )
        }
        if (!prefs.backgroundEnabled) {
            return Resolved(BackgroundTheme.DARK, activity)
        }
        val moment = AppTheme.momentForNow()
        return Resolved(moment.scene, moment.activity)
    }

    private fun applyBackground(
        resolved: BackgroundTheme = scene,
        act: BeachActivity = activity
    ) {
        scene = resolved
        activity = act
        background.setScene(resolved)
        background.setActivity(act)
        background.dimLevel = prefs.backgroundDim
        background.animated = prefs.backgroundAnimated && animationsEnabled()
        background.visibility = if (resolved == BackgroundTheme.DARK) View.GONE else View.VISIBLE
    }

    private fun syncTheme(): Boolean {
        val next = resolve()
        if (next.scene == scene && next.activity == activity) return false

        if (AppTheme.accentOverlay(next.scene) != appliedAccent) {
            if (screensaverOn) {
                pendingAccent = true
                applyBackground(next.scene, next.activity)
                return false
            }
            recreate()
            return true
        }
        applyBackground(next.scene, next.activity)
        return false
    }

    private fun scheduleIdle() {
        idleHandler.removeCallbacks(idleRunnable)
        if (!screensaverOn && prefs.backgroundEnabled && scene != BackgroundTheme.DARK) {
            idleHandler.postDelayed(idleRunnable, idleTimeoutMs)
        }
    }

    private fun enterScreensaver() {
        if (screensaverOn || !prefs.backgroundEnabled || scene == BackgroundTheme.DARK) return
        if (isModalFocus(currentFocus)) {
            idleHandler.postDelayed(idleRunnable, idleTimeoutMs)
            return
        }

        focusBeforeIdle = currentFocus
        screensaverOn = true
        currentFocus?.clearFocus()
        contentRoot.visibility = View.GONE
        topBar.visibility = View.GONE
        background.screensaver = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun wakeFromScreensaver() {
        if (!screensaverOn) return
        restoreUi()

        if (pendingAccent) {
            pendingAccent = false
            recreate()
            return
        }

        val focus = focusBeforeIdle
        focusBeforeIdle = null
        if (focus != null && focus.isShown) {
            focus.requestFocus()
        } else {
            tabs.getOrNull(currentTab)?.requestFocus()
        }
        scheduleIdle()
    }

    private fun leaveScreensaverForPause() {
        if (!screensaverOn) return
        restoreUi()
        pendingAccent = false
        focusBeforeIdle = null
    }

    private fun restoreUi() {
        screensaverOn = false
        contentRoot.visibility = View.VISIBLE
        topBar.visibility = View.VISIBLE
        background.screensaver = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun animationsEnabled(): Boolean =
        Settings.Global.getFloat(
            contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) > 0f

    private fun requestVideoPermission() {
        val permissions = when {
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
            Build.VERSION.SDK_INT >= 29 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        }

        val missing = permissions.any {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing) {
            permissionLauncher.launch(permissions)
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    companion object {
        const val TAB_FILES = 2
        const val TAB_TORRENTS = 3
        private const val KEY_TAB = "main_tab"
        private const val EXTRA_TAB = "mediahub.tab"
        private const val EXTRA_FOLDER = "mediahub.folder"
        private const val EXTRA_PLAY = "mediahub.play"
        private const val EXTRA_PLAY_TITLE = "mediahub.title"
        private const val EXTRA_RESUME = "mediahub.resume"
        private const val EXTRA_ACTIVITY = "mediahub.activity"
        private const val EXTRA_SCENE = "mediahub.scene"
        private const val EXTRA_IDLE = "mediahub.idle"
        private const val AUTO_CHECK_MS = 60 * 1000L
        private const val IDLE_MS = 5 * 60 * 1000L
        private const val TAG_MODAL = "modal"
    }
}
