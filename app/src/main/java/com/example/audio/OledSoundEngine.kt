package com.example.audio

import com.example.battle.BattleEvent
import com.example.battle.DopplerCue
import com.example.battle.MunitionKind
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Dedicated OLED Ambient Sound Engine with deep stereo sub-bass cannons,
 * wide two-pole velvety surf, and silky stereo Doppler glides.
 */
class OledSoundEngine : ModeSoundEngine {

    private enum class VoiceKind {
        CANNON, EXPLOSION, HARDPOINT_BLAST, MAGAZINE_BLAST, ROCKET, MORTAR, AA_POP, SPLASH, THUNDER, CHIME
    }

    private class AmbientVoice(
        val kind: VoiceKind,
        val durationSec: Float,
        val intensity: Float,
        val panL: Float,
        val panR: Float,
        var ageSec: Float = 0f,
        var phaseA: Float = 0f,
        var phaseB: Float = 0f,
        var lp1: Float = 0f,
        var lp2: Float = 0f
    )

    private class DopplerSlot(
        var phase: Float = 0f,
        var smoothedFreq: Float = 360f,
        var smoothedGain: Float = 0f,
        var smoothedPan: Float = 0.5f,
        var airMix: Float = 0.25f,
        var airLp1: Float = 0f,
        var airLp2: Float = 0f
    )

    private val twoPi = (2.0 * PI).toFloat()
    private val voices = ArrayList<AmbientVoice>(18)
    private val dopplerSlots = Array(2) { DopplerSlot() }
    private var prng = 0x2468ACE1
    private var oceanPhaseA = 0f
    private var oceanPhaseB = 0f
    private var oceanLp1L = 0f
    private var oceanLp2L = 0f
    private var oceanLp1R = 0f
    private var oceanLp2R = 0f
    private var oceanSubPhase = 0f

    override fun reset() {
        voices.clear()
        for (s in dopplerSlots) s.smoothedGain = 0f
    }

    override fun enqueue(event: BattleEvent) {
        when (event) {
            is BattleEvent.CannonFired -> addVoice(VoiceKind.CANNON, if (event.heavy) 0.72f else 0.48f, if (event.heavy) 0.98f else 0.75f, event.xNorm)
            is BattleEvent.RocketLaunched -> addVoice(VoiceKind.ROCKET, 0.72f, 0.78f, event.xNorm)
            is BattleEvent.MortarFired -> addVoice(VoiceKind.MORTAR, 0.65f, 0.9f, event.xNorm)
            is BattleEvent.TorpedoLaunched -> addVoice(VoiceKind.SPLASH, 0.62f, 0.75f, event.xNorm)
            is BattleEvent.AaFired -> addVoice(VoiceKind.AA_POP, 0.12f, 0.38f, event.xNorm)
            is BattleEvent.ImpactExplosion -> addVoice(
                VoiceKind.EXPLOSION,
                if (event.isShipHit) 0.92f else 0.50f,
                event.intensity,
                event.xNorm
            )
            is BattleEvent.HardpointDestroyed -> addVoice(VoiceKind.HARDPOINT_BLAST, 1.05f, 1.15f, event.xNorm)
            is BattleEvent.MagazineDetonation -> addVoice(VoiceKind.MAGAZINE_BLAST, 1.95f, 1.40f, event.xNorm)
            is BattleEvent.WaterSplash -> addVoice(VoiceKind.SPLASH, 0.56f, event.intensity * 0.68f, event.xNorm)
            is BattleEvent.ShipSinkingBlast -> addVoice(
                VoiceKind.EXPLOSION,
                if (event.finalBlast) 1.55f else 1.05f,
                if (event.finalBlast) 1.3f else 1.08f,
                event.xNorm
            )
            is BattleEvent.ThunderRumble -> addVoice(VoiceKind.THUNDER, 2.1f, event.intensity * 0.95f, event.xNorm)
            is BattleEvent.ModeSwitched -> addVoice(VoiceKind.CHIME, 0.32f, 0.55f, 0.85f)
            is BattleEvent.WeatherSwitched -> addVoice(VoiceKind.CHIME, 0.36f, 0.50f, 0.15f)
        }
    }

    override fun renderChunk(outStereo: ShortArray, sampleRate: Int, dopplerCues: List<DopplerCue>, stormFactor: Float) {
        val dt = 1f / sampleRate
        val frames = outStereo.size / 2
        updateDopplerTargets(dopplerCues)

        for (i in 0 until frames) {
            oceanPhaseA = (oceanPhaseA + dt * 0.10f) % 1f
            oceanPhaseB = (oceanPhaseB + dt * 0.19f) % 1f
            oceanSubPhase = (oceanSubPhase + dt * 36f) % 1f
            val swellL = 0.55f + 0.30f * sin(oceanPhaseA * twoPi) + 0.15f * sin(oceanPhaseB * twoPi)
            val swellR = 0.55f + 0.30f * sin((oceanPhaseA + 0.25f) * twoPi) + 0.15f * sin((oceanPhaseB + 0.35f) * twoPi)
            val cutL = 0.018f + swellL * 0.028f + stormFactor * 0.032f
            val cutR = 0.018f + swellR * 0.028f + stormFactor * 0.032f
            val nL = nextNoise()
            val nR = nextNoise()
            oceanLp1L += (nL - oceanLp1L) * cutL
            oceanLp2L += (oceanLp1L - oceanLp2L) * cutL
            oceanLp1R += (nR - oceanLp1R) * cutR
            oceanLp2R += (oceanLp1R - oceanLp2R) * cutR
            val deepBed = sin(oceanSubPhase * twoPi) * 0.024f * ((swellL + swellR) * 0.5f)
            val baseGain = 0.19f + stormFactor * 0.09f
            var mixL = (oceanLp2L * 1.65f + deepBed) * baseGain * (0.65f + swellL * 0.55f)
            var mixR = (oceanLp2R * 1.65f + deepBed) * baseGain * (0.65f + swellR * 0.55f)

            for (slot in dopplerSlots) {
                if (slot.smoothedGain <= 0.003f) continue
                slot.phase = (slot.phase + slot.smoothedFreq * dt) % 1f
                val tone = sin(slot.phase * twoPi) * 0.8f + sin(slot.phase * 2f * twoPi) * 0.2f
                val n = nextNoise()
                slot.airLp1 += (n - slot.airLp1) * 0.12f
                slot.airLp2 += (slot.airLp1 - slot.airLp2) * 0.12f
                val s = (tone * (1f - slot.airMix) + slot.airLp2 * slot.airMix * 2.2f) * slot.smoothedGain
                mixL += s * StereoPan.leftGain(slot.smoothedPan)
                mixR += s * StereoPan.rightGain(slot.smoothedPan)
            }

            var idx = voices.size - 1
            while (idx >= 0) {
                val v = voices[idx]
                v.ageSec += dt
                if (v.ageSec >= v.durationSec) {
                    voices.removeAt(idx)
                } else {
                    val s = sampleVoice(v, dt)
                    mixL += s * v.panL
                    mixR += s * v.panR
                }
                idx--
            }

            outStereo[i * 2] = saturateOled(mixL)
            outStereo[i * 2 + 1] = saturateOled(mixR)
        }
    }

    private fun saturateOled(mix: Float): Short {
        val sat = tanh((mix * 0.45f).toDouble()).toFloat()
        return (sat * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    private fun addVoice(kind: VoiceKind, duration: Float, intensity: Float, xNorm: Float) {
        if (voices.size >= 18) voices.removeAt(0)
        voices.add(AmbientVoice(kind, duration, intensity, StereoPan.leftGain(xNorm), StereoPan.rightGain(xNorm)))
    }

    private fun nextNoise(): Float {
        var x = prng
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        prng = x
        return x.toFloat() / Int.MAX_VALUE.toFloat()
    }

    private fun updateDopplerTargets(cues: List<DopplerCue>) {
        val (c1, c2) = DopplerMath.pickTopTwo(cues)
        val chosen = arrayOf(c1, c2)
        for (i in dopplerSlots.indices) {
            val slot = dopplerSlots[i]
            val cue = chosen[i]
            if (cue == null) {
                slot.smoothedGain *= 0.85f
                if (slot.smoothedGain < 0.003f) slot.smoothedGain = 0f
            } else {
                val baseHz = when (cue.kind) {
                    MunitionKind.ROCKET -> 380f
                    MunitionKind.MORTAR -> 520f
                    MunitionKind.BOMB -> 460f
                    MunitionKind.AP_SHELL -> 285f
                    MunitionKind.HE_SALVO -> 340f
                    else -> 260f
                }
                val targetHz = DopplerMath.computeFrequency(baseHz, cue.xNorm, cue.vxNorm, cue.speedNorm)
                val targetGain = DopplerMath.computeGain(cue.xNorm) * when (cue.kind) {
                    MunitionKind.ROCKET -> 0.32f
                    MunitionKind.MORTAR, MunitionKind.BOMB -> 0.25f
                    else -> 0.20f
                }
                slot.smoothedFreq += (targetHz - slot.smoothedFreq) * 0.26f
                slot.smoothedGain += (targetGain - slot.smoothedGain) * 0.26f
                slot.smoothedPan += (cue.xNorm - slot.smoothedPan) * 0.34f
                slot.airMix = if (cue.kind == MunitionKind.ROCKET) 0.50f else 0.28f
            }
        }
    }

    private fun sampleVoice(v: AmbientVoice, dt: Float): Float {
        val t = (v.ageSec / v.durationSec).coerceIn(0f, 1f)
        val invT = 1f - t
        return when (v.kind) {
            VoiceKind.CANNON -> {
                val subHz = 108f * exp(-t * 5.2f) + 32f
                v.phaseA = (v.phaseA + subHz * dt) % 1f
                val sub = sin(v.phaseA * twoPi) * exp(-t * 3.8f)
                val n = nextNoise()
                val cut = 0.15f * exp(-t * 4.5f) + 0.015f
                v.lp1 += (n - v.lp1) * cut
                v.lp2 += (v.lp1 - v.lp2) * cut
                (sub * 0.78f + v.lp2 * 1.6f * exp(-t * 4.5f)) * v.intensity * 0.85f
            }
            VoiceKind.EXPLOSION -> {
                val n = nextNoise()
                val cut = 0.14f * exp(-t * 3.2f) + 0.012f
                v.lp1 += (n - v.lp1) * cut
                v.lp2 += (v.lp1 - v.lp2) * cut
                val subHz = 72f * exp(-t * 2.4f) + 26f
                v.phaseA = (v.phaseA + subHz * dt) % 1f
                val sub = sin(v.phaseA * twoPi) * exp(-t * 2.8f)
                val env = if (t < 0.05f) t / 0.05f else invT * invT
                (v.lp2 * 2.1f + sub * 0.55f) * env * v.intensity * 0.88f
            }
            VoiceKind.HARDPOINT_BLAST -> {
                val subHz = 95f * exp(-t * 3.2f) + 30f
                v.phaseA = (v.phaseA + subHz * dt) % 1f
                v.phaseB = (v.phaseB + (185f * exp(-t * 4f) + 55f) * dt) % 1f
                val body = sin(v.phaseA * twoPi) * 0.65f + sin(v.phaseB * twoPi) * 0.25f
                val n = nextNoise()
                val cut = 0.16f * invT + 0.018f
                v.lp1 += (n - v.lp1) * cut
                v.lp2 += (v.lp1 - v.lp2) * cut
                (body * exp(-t * 3.2f) + v.lp2 * 1.9f * invT) * v.intensity * 0.90f
            }
            VoiceKind.MAGAZINE_BLAST -> {
                val n = nextNoise()
                val cut = 0.12f * exp(-t * 2.1f) + 0.010f
                v.lp1 += (n - v.lp1) * cut
                v.lp2 += (v.lp1 - v.lp2) * cut
                val subHz = 56f * exp(-t * 1.8f) + 22f
                v.phaseA = (v.phaseA + subHz * dt) % 1f
                val sub = sin(v.phaseA * twoPi) * exp(-t * 2.0f)
                val env = if (t < 0.06f) t / 0.06f else invT
                (v.lp2 * 2.4f + sub * 0.80f) * env * v.intensity * 0.96f
            }
            VoiceKind.ROCKET -> {
                val env = if (t < 0.12f) t / 0.12f else invT
                val n = nextNoise()
                val cut = 0.16f * invT + 0.03f
                v.lp1 += (n - v.lp1) * cut
                v.lp2 += (v.lp1 - v.lp2) * cut
                v.phaseA = (v.phaseA + (220f + 260f * invT * invT) * dt) % 1f
                (v.lp2 * 1.85f + sin(v.phaseA * twoPi) * 0.18f) * env * v.intensity * 0.62f
            }
            VoiceKind.MORTAR -> {
                val hz = 135f * exp(-t * 5.0f) + 42f
                v.phaseA = (v.phaseA + hz * dt) % 1f
                val thump = sin(v.phaseA * twoPi) * exp(-t * 4.0f)
                val n = nextNoise()
                v.lp1 += (n - v.lp1) * 0.09f
                (thump * 0.80f + v.lp1 * exp(-t * 8f) * 0.55f) * v.intensity * 0.78f
            }
            VoiceKind.AA_POP -> {
                val hz = 320f * exp(-t * 10f) + 85f
                v.phaseA = (v.phaseA + hz * dt) % 1f
                val n = nextNoise()
                v.lp1 += (n - v.lp1) * 0.18f
                (sin(v.phaseA * twoPi) * 0.55f + v.lp1 * 0.65f) * invT * invT * v.intensity * 0.45f
            }
            VoiceKind.SPLASH -> {
                val n = nextNoise()
                val cut = 0.11f * invT + 0.02f
                v.lp1 += (n - v.lp1) * cut
                v.lp2 += (v.lp1 - v.lp2) * cut
                val env = if (t < 0.1f) t / 0.1f else invT * invT
                v.lp2 * 1.9f * env * v.intensity * 0.58f
            }
            VoiceKind.THUNDER -> {
                val n = nextNoise()
                v.lp1 += (n - v.lp1) * 0.022f
                v.lp2 += (v.lp1 - v.lp2) * 0.022f
                v.phaseA = (v.phaseA + 38f * dt) % 1f
                val env = if (t < 0.10f) t / 0.10f else invT * invT
                (v.lp2 * 2.5f + sin(v.phaseA * twoPi) * 0.30f) * env * v.intensity * 0.72f
            }
            VoiceKind.CHIME -> {
                v.phaseA = (v.phaseA + 293.66f * dt) % 1f
                v.phaseB = (v.phaseB + 440f * dt) % 1f
                (sin(v.phaseA * twoPi) * 0.65f + sin(v.phaseB * twoPi) * 0.35f) * exp(-t * 4.5f) * 0.38f
            }
        }
    }
}
