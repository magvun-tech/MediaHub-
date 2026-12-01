package ru.proektor.mediahub

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.Fragment
import ru.proektor.mediahub.ui.AppsFragment
import ru.proektor.mediahub.ui.FilesFragment
import ru.proektor.mediahub.ui.HomeFragment
import ru.proektor.mediahub.ui.IptvFragment
import ru.proektor.mediahub.ui.SettingsFragment

class MainActivity : AppCompatActivity() {

    private lateinit var tabs: List<TextView>
    private var currentTab = 0

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            showTab(currentTab)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        hideSystemBars()

        tabs = listOf(
            findViewById(R.id.tabHome),
            findViewById(R.id.tabTv),
            findViewById(R.id.tabFiles),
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

        showTab(0)
        tabs[0].requestFocus()
        requestVideoPermission()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun showTab(index: Int) {
        currentTab = index
        tabs.forEachIndexed { tabIndex, tab ->
            tab.isSelected = tabIndex == index
        }

        val fragment: Fragment = when (index) {
            0 -> HomeFragment()
            1 -> IptvFragment()
            2 -> FilesFragment()
            3 -> AppsFragment()
            else -> SettingsFragment()
        }

        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.container, fragment)
            .commit()
    }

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
}
