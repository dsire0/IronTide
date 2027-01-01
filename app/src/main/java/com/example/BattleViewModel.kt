package com.example

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.NavalAudioRouter
import com.example.battle.BattleSnapshot
import com.example.battle.NavalBattleEngine
import com.example.battle.VisualAudioMode
import com.example.haptics.NavalHaptics
import com.example.ui.VoxelSpriteBank
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates the autonomous naval fleet simulation, dedicated stereo 8-Bit/16-Bit/OLED
 * sound engines, Android haptics, four invisible corner gestures, and saved user preferences.
 */
class BattleViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val PREFS_NAME = "irontide_prefs"
        private const val KEY_MODE = "visual_audio_mode"
        private const val KEY_AUDIO_MUTED = "audio_muted"
        private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
    }

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val engine = NavalBattleEngine()
    private val audioRouter = NavalAudioRouter()
    private val haptics = NavalHaptics(application.applicationContext)

    private val _audioMuted = MutableStateFlow(prefs.getBoolean(KEY_AUDIO_MUTED, false))
    val audioMuted: StateFlow<Boolean> = _audioMuted.asStateFlow()

    private val _hapticsEnabled = MutableStateFlow(prefs.getBoolean(KEY_HAPTICS_ENABLED, true))
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    private val _snapshot: MutableStateFlow<BattleSnapshot>
    val snapshot: StateFlow<BattleSnapshot>

    private val _showControlGuide = MutableStateFlow(true)
    val showControlGuide: StateFlow<Boolean> = _showControlGuide.asStateFlow()

    private var lastFrameNs: Long = 0L

    init {
        VoxelSpriteBank.preloadAsync(application.applicationContext, viewModelScope)
        val savedModeName = prefs.getString(KEY_MODE, null)
        val restoredMode = savedModeName?.let { name ->
            VisualAudioMode.entries.firstOrNull { it.name == name }
        } ?: VisualAudioMode.EIGHT_BIT_RETRO
        engine.setVisualAudioMode(restoredMode)
        audioRouter.setMode(restoredMode)
        audioRouter.setMuted(_audioMuted.value)
        haptics.setEnabled(_hapticsEnabled.value)

        _snapshot = MutableStateFlow(engine.snapshot())
        snapshot = _snapshot.asStateFlow()
    }

    fun dismissControlGuide() {
        _showControlGuide.value = false
    }

    fun onViewportChanged(widthPx: Float, heightPx: Float) {
        engine.updateViewport(widthPx, heightPx)
        _snapshot.value = engine.snapshot()
    }

    fun onCycleMode() {
        val event = listOf(engine.cycleVisualAudioMode())
        com.example.ui.SixteenBitRenderer.resetVisualState()
        val snap = engine.snapshot()
        prefs.edit().putString(KEY_MODE, snap.visualAudioMode.name).apply()
        _snapshot.value = snap
        audioRouter.updateSceneState(snap.visualAudioMode, event, snap.dopplerCues, snap.stormFactor)
        haptics.dispatch(event)
    }

    fun onToggleWeather() {
        val event = listOf(engine.toggleAtmosphereMode())
        val snap = engine.snapshot()
        _snapshot.value = snap
        audioRouter.updateSceneState(snap.visualAudioMode, event, snap.dopplerCues, snap.stormFactor)
        haptics.dispatch(event)
    }

    fun onToggleAudioMute() {
        val nextMuted = !_audioMuted.value
        _audioMuted.value = nextMuted
        prefs.edit().putBoolean(KEY_AUDIO_MUTED, nextMuted).apply()
        audioRouter.setMuted(nextMuted)
        haptics.dispatch(listOf(com.example.battle.BattleEvent.WeatherSwitched(_snapshot.value.atmosphereMode)))
    }

    fun onToggleHaptics() {
        val nextEnabled = !_hapticsEnabled.value
        _hapticsEnabled.value = nextEnabled
        prefs.edit().putBoolean(KEY_HAPTICS_ENABLED, nextEnabled).apply()
        haptics.setEnabled(nextEnabled)
    }

    fun onFrame(frameTimeNanos: Long) {
        val prevNs = lastFrameNs
        lastFrameNs = frameTimeNanos
        // First frame after resume initializes the vsync baseline without a large delta jump
        val dt = if (prevNs == 0L || frameTimeNanos <= prevNs) {
            1f / 60f
        } else {
            ((frameTimeNanos - prevNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        }

        val events = engine.step(dt)
        val snap = engine.snapshot()
        _snapshot.value = snap

        audioRouter.updateSceneState(snap.visualAudioMode, events, snap.dopplerCues, snap.stormFactor)
        if (events.isNotEmpty()) {
            haptics.dispatch(events)
        }
    }

    fun onResume() {
        lastFrameNs = 0L
        audioRouter.setMode(_snapshot.value.visualAudioMode)
        audioRouter.setMuted(_audioMuted.value)
        audioRouter.start()
    }

    fun onPause() {
        lastFrameNs = 0L
        audioRouter.stop()
        haptics.cancel()
    }

    override fun onCleared() {
        onPause()
        super.onCleared()
    }
}
