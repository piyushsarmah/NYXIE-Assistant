package com.nyxie.companion

import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import com.nyxie.companion.network.NyxieClient
import com.nyxie.companion.ui.screens.HomeScreen
import com.nyxie.companion.ui.screens.PairingScreen

class MainActivity : ComponentActivity() {
    private lateinit var client: NyxieClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        applyImmersiveFullscreen()
        client = NyxieClient(applicationContext)
        client.connectControl()

        setContent {
            val theme by client.theme.collectAsState()
            val hosts by client.hosts.collectAsState()
            val activeHost by client.activeHost.collectAsState()
            var showPairing by remember { mutableStateOf(activeHost == null) }

            MaterialTheme(
                colorScheme = if (theme.isLight) {
                    lightColorScheme(
                        primary = theme.primary,
                        secondary = theme.secondary,
                        background = theme.background,
                        surface = theme.surface,
                        onBackground = theme.text,
                        onSurface = theme.text,
                    )
                } else {
                    darkColorScheme(
                        primary = theme.primary,
                        secondary = theme.secondary,
                        background = theme.background,
                        surface = theme.surface,
                        onBackground = theme.text,
                        onSurface = theme.text,
                    )
                }
            ) {
                if (showPairing) {
                    PairingScreen(
                        client = client,
                        theme = theme,
                        hosts = hosts,
                        activeHost = activeHost,
                        onDone = { showPairing = false },
                    )
                } else {
                    HomeScreen(
                        client = client,
                        onOpenPairing = { showPairing = true },
                        onToggleOrientation = {
                            requestedOrientation = when (requestedOrientation) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                                else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::client.isInitialized) client.onAppForeground()
    }

    override fun onPause() {
        super.onPause()
        if (::client.isInitialized) client.onAppBackground()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullscreen()
    }

    private fun applyImmersiveFullscreen() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
