package com.kona.mediadownloader

import com.kona.mediadownloader.ui.AppWatermark
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kona.mediadownloader.ui.KonaRoot
import com.kona.mediadownloader.ui.KonaTheme
import com.kona.mediadownloader.ui.MainViewModel

class MainActivity : AppCompatActivity() {
    private val activityVm: MainViewModel by viewModels()

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)

        val firstLaunch = savedInstanceState == null
        setContent {
            val vm: MainViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()

            androidx.compose.runtime.LaunchedEffect(settings.language) {
                val tag = settings.language
                val targetLocales = if (tag == "system") {
                    androidx.core.os.LocaleListCompat.getEmptyLocaleList()
                } else {
                    androidx.core.os.LocaleListCompat.forLanguageTags(tag)
                }
                if (androidx.appcompat.app.AppCompatDelegate.getApplicationLocales() != targetLocales) {
                    androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(targetLocales)
                }
            }

            // Status/navigation bar icons follow the app theme (dark icons on the light theme).
            val darkBars = when (settings.theme) {
                "light" -> false
                "system" -> androidx.compose.foundation.isSystemInDarkTheme()
                else -> true
            }
            androidx.compose.runtime.LaunchedEffect(darkBars) {
                val t = android.graphics.Color.TRANSPARENT
                val style = if (darkBars) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            KonaTheme(settings.theme, settings.palette, neu = settings.neumorphic) {
                androidx.compose.foundation.layout.Box {
                    KonaRoot(vm)
                    // First-run setup: language, country, extra countries and their station libraries.
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    var setup by androidx.compose.runtime.saveable.rememberSaveable {
                        androidx.compose.runtime.mutableStateOf(!com.kona.mediadownloader.playback.CountryLibrary.isOnboarded(ctx))
                    }
                    if (setup) {
                        com.kona.mediadownloader.ui.OnboardingScreen { setup = false }
                        AppWatermark(systemBars = true)
                    }
                    // Brief logo on a cold start only; the app underneath is already usable.
                    if (firstLaunch) com.kona.mediadownloader.ui.KonaSplashOverlay()
                    com.kona.mediadownloader.ui.VolumeHudHost()
                }
            }
        }
        // A share/view intent that launched the activity is handled once (not again after rotation).
        if (savedInstanceState == null) intent?.let { pending = it }
    }

    private var pending: Intent? = null

    // The volume keys show the app's glass bar instead of the phone's one.
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean =
        com.kona.mediadownloader.ui.VolumeHud.onKey(this, keyCode) || super.onKeyDown(keyCode, event)

    /** The orientation chosen in the settings or in the player also holds for the main screens. */
    override fun onResume() {
        super.onResume()
        com.kona.mediadownloader.playback.PlayerPrefs.applyOrientation(this, onlyIfChosen = true)
    }

    override fun onPostResume() {
        super.onPostResume()
        pending?.let { activityVm.handleIntent(it); pending = null }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pending = intent
    }
}
