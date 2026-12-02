package ru.proektor.mediahub

import android.Manifest
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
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
    private var currentTab = 0
    private var scene = BackgroundTheme.DARK
    private var appliedAccent = 0
    private val autoHandler = Handler(Looper.getMainLooper())

    private val autoTick = object : Runnable {
        override fun run() {
            if (!syncTheme()) {
                autoHandler.postDelayed(this, AUTO_CHECK_MS)
            }
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            Prefs.KEY_BACKGROUND_THEME -> onBackgroundThemeChanged()
            Prefs.KEY_BACKGROUND_DIM, Prefs.KEY_BACKGROUND_ANIMATED -> applyBackground()
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            showTab(currentTab)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        scene = AppTheme.resolve(BackgroundTheme.fromId(prefs.backgroundTheme))
        setTheme(R.style.Theme_MediaHub)
        super.onCreate(savedInstanceState)
        appliedAccent = AppTheme.accentOverlay(scene)
        AppTheme.applyAccent(theme, scene)

        setContentView(R.layout.activity_main)
        background = findViewById(R.id.background)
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
        requestVideoPermission()
    }

    override fun onResume() {
        super.onResume()
        if (syncTheme()) return
        applyBackground()
        background.resume()
        scheduleAutoCheck()
    }

    override fun onPause() {
        autoHandler.removeCallbacks(autoTick)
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

    private fun showTab(index: Int) {
        val safeIndex = index.coerceIn(0, tabs.lastIndex)
        currentTab = safeIndex
        tabs.forEachIndexed { tabIndex, tab ->
            tab.isSelected = tabIndex == safeIndex
        }

        val fragment: Fragment = when (safeIndex) {
            0 -> HomeFragment()
            1 -> IptvFragment()
            2 -> FilesFragment()
            3 -> TorrentsFragment()
            4 -> AppsFragment()
            else -> SettingsFragment()
        }

        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.container, fragment)
            .commit()
    }

    private fun onBackgroundThemeChanged() {
        if (!syncTheme()) {
            scheduleAutoCheck()
        }
    }

    private fun scheduleAutoCheck() {
        autoHandler.removeCallbacks(autoTick)
        if (BackgroundTheme.fromId(prefs.backgroundTheme) == BackgroundTheme.DANDY_AUTO) {
            autoHandler.postDelayed(autoTick, AUTO_CHECK_MS)
        }
    }

    private fun applyBackground(resolved: BackgroundTheme = scene) {
        scene = resolved
        background.setScene(resolved)
        background.dimLevel = prefs.backgroundDim
        background.animated = prefs.backgroundAnimated && animationsEnabled()
        background.visibility = if (resolved == BackgroundTheme.DARK) View.GONE else View.VISIBLE
    }

    private fun syncTheme(): Boolean {
        val resolved = AppTheme.resolve(BackgroundTheme.fromId(prefs.backgroundTheme))
        if (resolved == scene) return false

        if (AppTheme.accentOverlay(resolved) != appliedAccent) {
            recreate()
            return true
        }
        applyBackground(resolved)
        return false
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
        const val TAB_TORRENTS = 3
        private const val KEY_TAB = "main_tab"
        private const val AUTO_CHECK_MS = 5 * 60 * 1000L
    }
}
