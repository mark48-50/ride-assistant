package com.example.rideassistant.ui

import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Hosts the Compose app. It is edge to edge with the status bar hidden, as the Java dashboard was,
 * and asks for the highest refresh rate up to 120 Hz while it is on screen.
 */
class RideActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0),
            navigationBarStyle = SystemBarStyle.dark(0),
        )
        setContent { RideApp() }
    }

    override fun onResume() {
        super.onResume()
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
        requestHighRefreshRate()
    }

    private fun requestHighRefreshRate() {
        @Suppress("DEPRECATION")
        val display: Display = (if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay) ?: return
        var rate = 0f
        for (mode in display.supportedModes) {
            val supported = mode.refreshRate
            if (supported <= 120.1f && supported > 60.1f) rate = Math.max(rate, supported)
        }
        val attributes: WindowManager.LayoutParams = window.attributes
        if (attributes.preferredRefreshRate != rate) {
            attributes.preferredRefreshRate = rate
            window.attributes = attributes
        }
    }
}
