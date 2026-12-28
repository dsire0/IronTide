package com.example.haptics

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.battle.BattleEvent

/**
 * Synchronizes Android tactile feedback with visual & stereo naval battle events.
 * Uses priority throttling so overlapping explosions never choke the vibrator motor.
 */
class NavalHaptics(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile
    private var enabled = true
    private var lastTriggerMs = 0L
    private var lastPriority = 0

    fun setEnabled(isEnabled: Boolean) {
        enabled = isEnabled
        if (!isEnabled) {
            cancel()
        } else {
            val vib = vibrator ?: return
            if (vib.hasVibrator()) vibrateOneShot(vib, 22L, 130)
        }
    }

    fun dispatch(events: List<BattleEvent>) {
        if (!enabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (events.isEmpty()) return

        var chosen: BattleEvent? = null
        var priority = 0
        for (e in events) {
            val p = eventPriority(e)
            if (p > priority) {
                priority = p
                chosen = e
            }
        }
        val event = chosen ?: return

        val now = SystemClock.elapsedRealtime()
        val cooldownMs = when {
            priority >= 5 -> 90L
            priority >= 4 -> 110L
            priority >= 3 -> 140L
            else -> 220L
        }
        if (now - lastTriggerMs < cooldownMs && priority <= lastPriority) return

        lastTriggerMs = now
        lastPriority = priority

        when (event) {
            is BattleEvent.MagazineDetonation -> vibrateWaveform(
                vib,
                longArrayOf(0, 90, 35, 140, 45, 180),
                intArrayOf(0, 235, 0, 255, 0, 200)
            )
            is BattleEvent.ShipSinkingBlast -> {
                if (event.finalBlast) {
                    vibrateWaveform(vib, longArrayOf(0, 75, 40, 120, 45, 160), intArrayOf(0, 220, 0, 255, 0, 180))
                } else {
                    vibrateWaveform(vib, longArrayOf(0, 55, 35, 95), intArrayOf(0, 190, 0, 240))
                }
            }
            is BattleEvent.ImpactExplosion -> {
                if (event.isShipHit) {
                    val amp = (130 + event.intensity * 125).toInt().coerceIn(80, 255)
                    val ms = (40 + event.intensity * 42).toLong()
                    vibrateOneShot(vib, ms, amp)
                } else {
                    vibrateOneShot(vib, 26L, 100)
                }
            }
            is BattleEvent.HardpointDestroyed -> vibrateWaveform(
                vib,
                longArrayOf(0, 42, 28, 70),
                intArrayOf(0, 200, 0, 245)
            )
            is BattleEvent.CannonFired -> vibrateOneShot(vib, if (event.heavy) 34L else 20L, if (event.heavy) 165 else 110)
            is BattleEvent.MortarFired -> vibrateOneShot(vib, 44L, 170)
            is BattleEvent.TorpedoLaunched -> vibrateOneShot(vib, 24L, 95)
            is BattleEvent.RocketLaunched -> vibrateWaveform(
                vib,
                longArrayOf(0, 18, 22, 18, 22, 22),
                intArrayOf(0, 120, 0, 140, 0, 110)
            )
            is BattleEvent.ThunderRumble -> vibrateWaveform(
                vib,
                longArrayOf(0, 40, 30, 80, 40, 55),
                intArrayOf(0, 70, 0, 105, 0, 55)
            )
            is BattleEvent.WaterSplash -> vibrateOneShot(vib, 16L, 65)
            is BattleEvent.AaFired -> vibrateOneShot(vib, 10L, 48)
            is BattleEvent.ModeSwitched -> vibrateOneShot(vib, 24L, 140)
            is BattleEvent.WeatherSwitched -> vibrateOneShot(vib, 20L, 120)
        }
    }

    fun cancel() {
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
            // Ignore cancellation errors on restricted devices
        }
    }

    private fun eventPriority(e: BattleEvent): Int = when (e) {
        is BattleEvent.MagazineDetonation -> 6
        is BattleEvent.ShipSinkingBlast -> 5
        is BattleEvent.HardpointDestroyed -> 5
        is BattleEvent.ImpactExplosion -> if (e.isShipHit) 4 else 2
        is BattleEvent.MortarFired -> 3
        is BattleEvent.CannonFired -> if (e.heavy) 3 else 2
        is BattleEvent.RocketLaunched -> 3
        is BattleEvent.TorpedoLaunched -> 2
        is BattleEvent.ModeSwitched -> 4
        is BattleEvent.WeatherSwitched -> 4
        is BattleEvent.ThunderRumble -> 2
        is BattleEvent.WaterSplash -> 1
        is BattleEvent.AaFired -> 1
    }

    private fun vibrateOneShot(vib: Vibrator, durationMs: Long, amplitude: Int) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val safeAmp = if (vib.hasAmplitudeControl()) amplitude.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                vib.vibrate(VibrationEffect.createOneShot(durationMs, safeAmp))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        } catch (_: Exception) {
            // Gracefully ignore if device disallows vibration
        }
    }

    private fun vibrateWaveform(vib: Vibrator, timings: LongArray, amplitudes: IntArray) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (vib.hasAmplitudeControl()) {
                    vib.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
                } else {
                    vib.vibrate(VibrationEffect.createWaveform(timings, -1))
                }
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(timings, -1)
            }
        } catch (_: Exception) {
            // Gracefully ignore if device disallows vibration
        }
    }
}
