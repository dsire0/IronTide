package com.example

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.ui.BattlefieldScreen
import kotlinx.coroutines.isActive

class MainActivity : ComponentActivity() {

    private val viewModel: BattleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        window.decorView.setBackgroundColor(Color.BLACK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        // Continuous ambient experience: keep screen awake while active
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBarsForAmbientMode()

        setContent {
            val lifecycleOwner = LocalLifecycleOwner.current
            val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
            val showGuide by viewModel.showControlGuide.collectAsStateWithLifecycle()
            val audioMuted by viewModel.audioMuted.collectAsStateWithLifecycle()
            val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                hideSystemBarsForAmbientMode()
                viewModel.onResume()
            }
            LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
                viewModel.onPause()
            }

            // Lock simulation ticks directly to Choreographer vsync (60/90/120Hz)
            LaunchedEffect(lifecycleOwner) {
                lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (isActive) {
                        withFrameNanos { frameTimeNanos ->
                            viewModel.onFrame(frameTimeNanos)
                        }
                    }
                }
            }

            BattlefieldScreen(
                snapshot = snapshot,
                showControlGuide = showGuide,
                audioMuted = audioMuted,
                hapticsEnabled = hapticsEnabled,
                onDismissControlGuide = viewModel::dismissControlGuide,
                onViewportChanged = viewModel::onViewportChanged,
                onCycleMode = viewModel::onCycleMode,
                onToggleWeather = viewModel::onToggleWeather,
                onToggleAudioMute = viewModel::onToggleAudioMute,
                onToggleHaptics = viewModel::onToggleHaptics
            )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBarsForAmbientMode()
        }
    }

    private fun hideSystemBarsForAmbientMode() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
