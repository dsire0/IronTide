package com.example.audio

import com.example.battle.BattleEvent
import com.example.battle.DopplerCue
import com.example.battle.MunitionKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Dedicated 16-Bit Retro Sound Engine (YM2612 FM + SPC700 Wavetable-inspired)
 * with full stereo spatial panning and left-to-right FM Doppler flybys.
 */
class SixteenBitSoundEngine : ModeSoundEngine {

    private enum class VoiceKind {
        CANNON, EXPLOSION, HARDPOINT_BLAST, MAGAZINE_BLAST, ROCKET, MORTAR, AA_POP, SPLASH, THUNDER, CHIME
    }

    private class FmVoice(
        val kind: VoiceKind,
        val durationSec: Float,
        val intensity: Float,
        val panL: Float,
        val panR: Float,
        var ageSec: Float = 0f,
        var carrierPhase: Float = 0f,
        var modPhase: Float = 0f,
        var lpState: Float = 0f
    )

    private class DopplerSlot(
        var phaseA: Float = 0f,
        var phaseB: Float = 0f,
        var modPhase: Float = 0f,
        var smoothedFreq: Float = 440f,
        var smoothedGain: Float = 0f,
        var smoothedPan: Float = 0.5f,
        var fmIndex: Float = 1.2f,
        var noiseMix: Float = 0.1f,
        var lpNoise: Float = 0f
    )

    private val twoPi = (2.0 * PI).toFloat()
    private val voices = ArrayList<FmVoice>(18)
    private val dopplerSlots = Array(2) { DopplerSlot() }
    private var prng = 0x13579BDF
    private var oceanPhaseA = 0f
    private var oceanPhaseB = 0f
    private var oceanLp1L = 0f
    private var oceanLp2L = 0f
    private var oceanLp1R = 0f
    private var oceanLp2R = 0f

    override fun reset() {
        voices.clear()
        for (s in dopplerSlots) s.smoothedGain = 0f
    }

    override fun enqueue(event: BattleEvent) {
        when (event) {
            is BattleEvent.CannonFired -> addVoice(VoiceKind.CANNON, if (event.heavy) 0.54f else 0.36f, if (event.heavy) 0.98f else 0.75f, event.xNorm)
            is BattleEvent.RocketLaunched -> addVoice(VoiceKind.ROCKET, 0.65f, 0.85f, event.xNorm)
            is BattleEvent.MortarFired -> addVoice(VoiceKind.MORTAR, 0.56f, 0.9f, event.xNorm)
            is BattleEvent.TorpedoLaunched -> addVoice(VoiceKind.SPLASH, 0.55f, 0.80f, event.xNorm)
            is BattleEvent.AaFired -> addVoice(VoiceKind.AA_POP, 0.11f, 0.44f, event.xNorm)
            is BattleEvent.ImpactExplosion -> addVoice(
                VoiceKind.EXPLOSION,
                if (event.isShipHit) 0.72f else 0.42f,
                event.intensity,
                event.xNorm
            )
            is BattleEvent.HardpointDestroyed -> addVoice(VoiceKind.HARDPOINT_BLAST, 0.88f, 1.15f, event.xNorm)
            is BattleEvent.MagazineDetonation -> addVoice(VoiceKind.MAGAZINE_BLAST, 1.55f, 1.38f, event.xNorm)
            is BattleEvent.WaterSplash -> addVoice(VoiceKind.SPLASH, 0.44f, event.intensity * 0.75f, event.xNorm)
            is BattleEvent.ShipSinkingBlast -> addVoice(
                VoiceKind.EXPLOSION,
                if (event.finalBlast) 1.25f else 0.85f,
                if (event.finalBlast) 1.3f else 1.1f,
                event.xNorm
            )
            is BattleEvent.ThunderRumble -> addVoice(VoiceKind.THUNDER, 1.65f, event.intensity * 0.9f, event.xNorm)
            is BattleEvent.ModeSwitched -> addVoice(VoiceKind.CHIME, 0.28f, 0.7f, 0.85f)
            is BattleEvent.WeatherSwitched -> addVoice(VoiceKind.CHIME, 0.30f, 0.55f, 0.15f)
        }
    }

    override fun renderChunk(outStereo: ShortArray, sampleRate: Int, dopplerCues: List<DopplerCue>, stormFactor: Float) {
        val dt = 1f / sampleRate
        val frames = outStereo.size / 2
        updateDopplerTargets(dopplerCues)

        for (i in 0 until frames) {
            oceanPhaseA = (oceanPhaseA + dt * 0.12f) % 1f
            oceanPhaseB = (oceanPhaseB + dt * 0.23f) % 1f
            val swellL = 0.55f + 0.30f * sin(oceanPhaseA * twoPi) + 0.15f * sin(oceanPhaseB * twoPi)
            val swellR = 0.55f + 0.30f * sin((oceanPhaseA + 0.22f) * twoPi) + 0.15f * sin((oceanPhaseB + 0.37f) * twoPi)
            val rawL = nextWhiteNoise()
            val rawR = nextWhiteNoise()
            val cutL = 0.032f + swellL * 0.048f + stormFactor * 0.05f
            val cutR = 0.032f + swellR * 0.048f + stormFactor * 0.05f
            oceanLp1L += (rawL - oceanLp1L) * cutL
            oceanLp2L += (oceanLp1L - oceanLp2L) * (cutL * 0.85f)
            oceanLp1R += (rawR - oceanLp1R) * cutR
            oceanLp2R += (oceanLp1R - oceanLp2R) * (cutR * 0.85f)
            val gainBase = 0.18f + stormFactor * 0.11f
            var mixL = (oceanLp2L + (oceanLp1L - oceanLp2L) * 0.45f) * gainBase * (0.65f + swellL * 0.55f)
            var mixR = (oceanLp2R + (oceanLp1R - oceanLp2R) * 0.45f) * gainBase * (0.65f + swellR * 0.55f)

            for (slot in dopplerSlots) {
                if (slot.smoothedGain <= 0.003f) continue
                slot.phaseA = (slot.phaseA + slot.smoothedFreq * dt) % 1f
                slot.phaseB = (slot.phaseB + slot.smoothedFreq * 1.007f * dt) % 1f
                slot.modPhase = (slot.modPhase + slot.smoothedFreq * 2.0f * dt) % 1f
                val mod = sin(slot.modPhase * twoPi) * slot.fmIndex
                val fmTone = (sin(slot.phaseA * twoPi + mod) + 0.5f * sin(slot.phaseB * twoPi)) * 0.65f
                val raw = nextWhiteNoise()
                slot.lpNoise += (raw - slot.lpNoise) * 0.16f
                val s = (fmTone * (1f - slot.noiseMix) + slot.lpNoise * slot.noiseMix * 1.4f) * slot.smoothedGain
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

            outStereo[i * 2] = saturate16Bit(mixL)
            outStereo[i * 2 + 1] = saturate16Bit(mixR)
        }
    }

    private fun saturate16Bit(mix: Float): Short {
        val scaled = (mix * 0.42f).coerceIn(-1.4f, 1.4f)
        val sat = scaled / (1f + abs(scaled) * 0.30f)
        return (sat * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    private fun addVoice(kind: VoiceKind, duration: Float, intensity: Float, xNorm: Float) {
        if (voices.size >= 18) voices.removeAt(0)
        voices.add(FmVoice(kind, duration, intensity, StereoPan.leftGain(xNorm), StereoPan.rightGain(xNorm)))
    }

    private fun nextWhiteNoise(): Float {
        var x = prng
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        prng = x
        return (x.toFloat() / Int.MAX_VALUE.toFloat())
    }

    private fun updateDopplerTargets(cues: List<DopplerCue>) {
        val (c1, c2) = DopplerMath.pickTopTwo(cues)
        val chosen = arrayOf(c1, c2)
        for (i in dopplerSlots.indices) {
            val slot = dopplerSlots[i]
            val cue = chosen[i]
            if (cue == null) {
                slot.smoothedGain *= 0.82f
                if (slot.smoothedGain < 0.004f) slot.smoothedGain = 0f
            } else {
                val baseHz = when (cue.kind) {
                    MunitionKind.ROCKET -> 520f
                    MunitionKind.MORTAR -> 660f
                    MunitionKind.BOMB -> 580f
                    MunitionKind.AP_SHELL -> 360f
                    MunitionKind.HE_SALVO -> 440f
                    else -> 300f
                }
                val targetHz = DopplerMath.computeFrequency(baseHz, cue.xNorm, cue.vxNorm, cue.speedNorm)
                val targetGain = DopplerMath.computeGain(cue.xNorm) * when (cue.kind) {
                    MunitionKind.ROCKET -> 0.34f
                    MunitionKind.MORTAR, MunitionKind.BOMB -> 0.27f
                    else -> 0.21f
                }
                slot.smoothedFreq += (targetHz - slot.smoothedFreq) * 0.32f
                slot.smoothedGain += (targetGain - slot.smoothedGain) * 0.32f
                slot.smoothedPan += (cue.xNorm - slot.smoothedPan) * 0.38f
                slot.fmIndex = when (cue.kind) {
                    MunitionKind.ROCKET -> 2.4f
                    MunitionKind.MORTAR, MunitionKind.BOMB -> 1.3f
                    else -> 1.8f
                }
                slot.noiseMix = if (cue.kind == MunitionKind.ROCKET) 0.34f else 0.12f
            }
        }
    }

    private fun sampleVoice(v: FmVoice, dt: Float): Float {
        val t = (v.ageSec / v.durationSec).coerceIn(0f, 1f)
        val invT = 1f - t
        return when (v.kind) {
            VoiceKind.CANNON -> {
                val carrierHz = 128f * exp(-t * 4.8f) + 34f
                val modHz = carrierHz * 2.73f
                v.carrierPhase = (v.carrierPhase + carrierHz * dt) % 1f
                v.modPhase = (v.modPhase + modHz * dt) % 1f
                val fmIdx = 5.5f * exp(-t * 8.5f)
                val fm = sin(v.carrierPhase * twoPi + sin(v.modPhase * twoPi) * fmIdx)
                val n = nextWhiteNoise()
                v.lpState += (n - v.lpState) * (0.28f * exp(-t * 4f) + 0.03f)
                (fm * invT * 0.72f + v.lpState * exp(-t * 6.5f) * 0.85f) * v.intensity * 0.78f
            }
            VoiceKind.EXPLOSION -> {
                val n = nextWhiteNoise()
                val cutoff = (0.34f * exp(-t * 3.8f) + 0.025f)
                v.lpState += (n - v.lpState) * cutoff
                val cHz = 84f * exp(-t * 2.8f) + 26f
                v.carrierPhase = (v.carrierPhase + cHz * dt) % 1f
                v.modPhase = (v.modPhase + cHz * 3.41f * dt) % 1f
                val rumble = sin(v.carrierPhase * twoPi + sin(v.modPhase * twoPi) * (3.5f * invT))
                val env = (if (t < 0.04f) t / 0.04f else invT * invT)
                (v.lpState * 1.25f + rumble * 0.42f) * env * v.intensity * 0.82f
            }
            VoiceKind.HARDPOINT_BLAST -> {
                val cHz = 210f * exp(-t * 3.5f) + 45f
                v.carrierPhase = (v.carrierPhase + cHz * dt) % 1f
                v.modPhase = (v.modPhase + cHz * 4.17f * dt) % 1f
                val shatter = sin(v.carrierPhase * twoPi + sin(v.modPhase * twoPi) * (7.5f * exp(-t * 4f)))
                val n = nextWhiteNoise()
                v.lpState += (n - v.lpState) * (0.22f * invT + 0.03f)
                (shatter * exp(-t * 3.8f) * 0.55f + v.lpState * invT * 1.15f) * v.intensity * 0.86f
            }
            VoiceKind.MAGAZINE_BLAST -> {
                val n = nextWhiteNoise()
                v.lpState += (n - v.lpState) * (0.28f * exp(-t * 2.4f) + 0.018f)
                val cHz = 62f * exp(-t * 2.1f) + 22f
                v.carrierPhase = (v.carrierPhase + cHz * dt) % 1f
                v.modPhase = (v.modPhase + cHz * 2.83f * dt) % 1f
                val shock = sin(v.carrierPhase * twoPi + sin(v.modPhase * twoPi) * (5.2f * invT))
                val env = if (t < 0.05f) t / 0.05f else invT
                (v.lpState * 1.45f + shock * 0.62f) * env * v.intensity * 0.92f
            }
            VoiceKind.ROCKET -> {
                val env = if (t < 0.1f) t / 0.1f else invT
                val cHz = 280f + 420f * invT * invT
                v.carrierPhase = (v.carrierPhase + cHz * dt) % 1f
                v.modPhase = (v.modPhase + cHz * 1.5f * dt) % 1f
                val fmWhine = sin(v.carrierPhase * twoPi + sin(v.modPhase * twoPi) * 2.2f)
                val n = nextWhiteNoise()
                v.lpState += (n - v.lpState) * (0.26f * invT + 0.06f)
                (v.lpState * 1.1f + fmWhine * 0.28f) * env * v.intensity * 0.58f
            }
            VoiceKind.MORTAR -> {
                val cHz = 165f * exp(-t * 5.2f) + 48f
                v.carrierPhase = (v.carrierPhase + cHz * dt) % 1f
                v.modPhase = (v.modPhase + cHz * 2.0f * dt) % 1f
                val tube = sin(v.carrierPhase * twoPi + sin(v.modPhase * twoPi) * (2.6f * exp(-t * 6f)))
                val n = nextWhiteNoise()
                v.lpState += (n - v.lpState) * 0.18f
                (tube * exp(-t * 4.2f) * 0.78f + v.lpState * exp(-t * 10f) * 0.5f) * v.intensity * 0.72f
            }
            VoiceKind.AA_POP -> {
                val cHz = 520f * exp(-t * 10f) + 120f
                v.carrierPhase = (v.carrierPhase + cHz * dt) % 1f
                v.modPhase = (v.modPhase + cHz * 3.1f * dt) % 1f
                val pop = sin(v.carrierPhase * twoPi + sin(v.modPhase * twoPi) * 3.2f)
                (pop * 0.6f + nextWhiteNoise() * 0.35f) * invT * invT * v.intensity * 0.45f
            }
            VoiceKind.SPLASH -> {
                val n = nextWhiteNoise()
                v.lpState += (n - v.lpState) * (0.20f * invT + 0.04f)
                val env = if (t < 0.08f) t / 0.08f else invT * invT
                v.lpState * 1.25f * env * v.intensity * 0.54f
            }
            VoiceKind.THUNDER -> {
                val n = nextWhiteNoise()
                v.lpState += (n - v.lpState) * 0.045f
                v.carrierPhase = (v.carrierPhase + 46f * dt) % 1f
                val env = if (t < 0.08f) t / 0.08f else invT * invT
                (v.lpState * 1.45f + sin(v.carrierPhase * twoPi) * 0.25f) * env * v.intensity * 0.62f
            }
            VoiceKind.CHIME -> {
                val hz = when {
                    t < 0.33f -> 523.25f
                    t < 0.66f -> 659.25f
                    else -> 783.99f
                }
                v.carrierPhase = (v.carrierPhase + hz * dt) % 1f
                v.modPhase = (v.modPhase + hz * 2.0f * dt) % 1f
                sin(v.carrierPhase * twoPi + sin(v.modPhase * twoPi) * (1.8f * invT)) * invT * 0.36f
            }
        }
    }
}
