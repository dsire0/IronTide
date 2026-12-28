package com.example.audio

import com.example.battle.BattleEvent
import com.example.battle.DopplerCue
import com.example.battle.MunitionKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Dedicated 8-Bit Retro Sound Engine (NES 2A03 APU architecture) with stereo spatial panning
 * and left-to-right Doppler ordnance sweeps.
 */
class EightBitSoundEngine : ModeSoundEngine {

    private enum class VoiceKind {
        CANNON, EXPLOSION, HARDPOINT_BLAST, MAGAZINE_BLAST, ROCKET, MORTAR, AA_POP, SPLASH, THUNDER, CHIME
    }

    private class Voice(
        val kind: VoiceKind,
        val durationSec: Float,
        val intensity: Float,
        val panL: Float,
        val panR: Float,
        var ageSec: Float = 0f,
        var phaseA: Float = 0f,
        var phaseB: Float = 0f,
        var noiseHold: Int = 0,
        var noiseVal: Float = 0f
    )

    private class DopplerSlot(
        var phase: Float = 0f,
        var smoothedFreq: Float = 440f,
        var smoothedGain: Float = 0f,
        var smoothedPan: Float = 0.5f,
        var duty: Float = 0.25f,
        var noiseMix: Float = 0f,
        var noiseHold: Int = 0,
        var noiseVal: Float = 0f
    )

    private val voices = ArrayList<Voice>(18)
    private val dopplerSlots = Array(2) { DopplerSlot() }
    private var lfsr = 0x4001
    private var oceanPhaseA = 0f
    private var oceanPhaseB = 0f
    private var oceanLpL = 0f
    private var oceanLpR = 0f
    private var oceanHold = 0
    private var oceanRaw = 0f

    override fun reset() {
        voices.clear()
        for (s in dopplerSlots) s.smoothedGain = 0f
    }

    override fun enqueue(event: BattleEvent) {
        when (event) {
            is BattleEvent.CannonFired -> addVoice(VoiceKind.CANNON, if (event.heavy) 0.42f else 0.28f, if (event.heavy) 0.95f else 0.72f, event.xNorm)
            is BattleEvent.RocketLaunched -> addVoice(VoiceKind.ROCKET, 0.56f, 0.8f, event.xNorm)
            is BattleEvent.MortarFired -> addVoice(VoiceKind.MORTAR, 0.46f, 0.85f, event.xNorm)
            is BattleEvent.TorpedoLaunched -> addVoice(VoiceKind.SPLASH, 0.45f, 0.75f, event.xNorm)
            is BattleEvent.AaFired -> addVoice(VoiceKind.AA_POP, 0.09f, 0.42f, event.xNorm)
            is BattleEvent.ImpactExplosion -> addVoice(
                VoiceKind.EXPLOSION,
                if (event.isShipHit) 0.58f else 0.36f,
                event.intensity,
                event.xNorm
            )
            is BattleEvent.HardpointDestroyed -> addVoice(VoiceKind.HARDPOINT_BLAST, 0.72f, 1.1f, event.xNorm)
            is BattleEvent.MagazineDetonation -> addVoice(VoiceKind.MAGAZINE_BLAST, 1.35f, 1.35f, event.xNorm)
            is BattleEvent.WaterSplash -> addVoice(VoiceKind.SPLASH, 0.34f, event.intensity * 0.72f, event.xNorm)
            is BattleEvent.ShipSinkingBlast -> addVoice(
                VoiceKind.EXPLOSION,
                if (event.finalBlast) 1.05f else 0.75f,
                if (event.finalBlast) 1.25f else 1.05f,
                event.xNorm
            )
            is BattleEvent.ThunderRumble -> addVoice(VoiceKind.THUNDER, 1.35f, event.intensity * 0.85f, event.xNorm)
            is BattleEvent.ModeSwitched -> addVoice(VoiceKind.CHIME, 0.20f, 0.65f, 0.85f)
            is BattleEvent.WeatherSwitched -> addVoice(VoiceKind.CHIME, 0.24f, 0.55f, 0.15f)
        }
    }

    override fun renderChunk(outStereo: ShortArray, sampleRate: Int, dopplerCues: List<DopplerCue>, stormFactor: Float) {
        val dt = 1f / sampleRate
        val srScale = sampleRate / 22050f
        val frames = outStereo.size / 2
        updateDopplerTargets(dopplerCues)

        for (i in 0 until frames) {
            var mixL = 0f
            var mixR = 0f

            // Subtle stereo ocean bed
            oceanPhaseA = (oceanPhaseA + dt * 0.14f) % 1f
            oceanPhaseB = (oceanPhaseB + dt * 0.27f) % 1f
            val swellL = 0.55f + 0.30f * sin(oceanPhaseA * 2f * PI.toFloat()) + 0.15f * sin(oceanPhaseB * 2f * PI.toFloat())
            val swellR = 0.55f + 0.30f * sin((oceanPhaseA + 0.18f) * 2f * PI.toFloat()) + 0.15f * sin((oceanPhaseB + 0.31f) * 2f * PI.toFloat())
            val period = ((18 - (stormFactor * 7f).toInt() - (swellL * 5f).toInt()).coerceIn(5, 22) * srScale).toInt().coerceAtLeast(3)
            if (--oceanHold <= 0) {
                oceanHold = period
                oceanRaw = nextLfsr()
            }
            val cutL = (0.045f + swellL * 0.055f + stormFactor * 0.05f) / srScale
            val cutR = (0.045f + swellR * 0.055f + stormFactor * 0.05f) / srScale
            oceanLpL += (oceanRaw - oceanLpL) * cutL
            oceanLpR += (oceanRaw - oceanLpR) * cutR
            val baseOceanGain = 0.13f + stormFactor * 0.09f
            mixL += oceanLpL * baseOceanGain * (0.65f + swellL * 0.55f)
            mixR += oceanLpR * baseOceanGain * (0.65f + swellR * 0.55f)

            // Stereo Doppler flyby sweeps
            for (slot in dopplerSlots) {
                if (slot.smoothedGain <= 0.004f) continue
                slot.phase = (slot.phase + slot.smoothedFreq * dt) % 1f
                val tone = nesPulse(slot.phase, slot.duty) * 0.7f + nesTriangle(slot.phase) * 0.3f
                if (--slot.noiseHold <= 0) {
                    slot.noiseHold = (sampleRate / (slot.smoothedFreq * 3.5f)).toInt().coerceIn(2, 32)
                    slot.noiseVal = nextLfsr()
                }
                val s = (tone * (1f - slot.noiseMix) + slot.noiseVal * slot.noiseMix) * slot.smoothedGain
                mixL += s * StereoPan.leftGain(slot.smoothedPan)
                mixR += s * StereoPan.rightGain(slot.smoothedPan)
            }

            // Spatialized battle voices
            var idx = voices.size - 1
            while (idx >= 0) {
                val v = voices[idx]
                v.ageSec += dt
                if (v.ageSec >= v.durationSec) {
                    voices.removeAt(idx)
                } else {
                    val s = sampleVoice(v, dt, srScale)
                    mixL += s * v.panL
                    mixR += s * v.panR
                }
                idx--
            }

            outStereo[i * 2] = quantize8Bit(mixL)
            outStereo[i * 2 + 1] = quantize8Bit(mixR)
        }
    }

    private fun quantize8Bit(mix: Float): Short {
        val clamped = (mix * 0.44f).coerceIn(-1.2f, 1.2f)
        val shaped = clamped / (1f + abs(clamped) * 0.35f)
        // Authentic 7-bit NES DAC quantization step
        val quantized = (shaped * 60f).toInt() / 60f
        return (quantized * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    private fun addVoice(kind: VoiceKind, duration: Float, intensity: Float, xNorm: Float) {
        if (voices.size >= 18) voices.removeAt(0)
        voices.add(Voice(kind, duration, intensity, StereoPan.leftGain(xNorm), StereoPan.rightGain(xNorm)))
    }

    private fun nextLfsr(): Float {
        val bit = (lfsr xor (lfsr shr 1)) and 1
        lfsr = (lfsr shr 1) or (bit shl 14)
        return if ((lfsr and 1) == 1) 1f else -1f
    }

    private fun nesTriangle(phase01: Float): Float {
        val p = phase01 - phase01.toInt()
        val step = (p * 32f).toInt().coerceIn(0, 31)
        val tri = if (step < 16) step else 31 - step
        return (tri / 7.5f) - 1f
    }

    private fun nesPulse(phase01: Float, duty: Float): Float {
        val p = phase01 - phase01.toInt()
        return if (p < duty) 1f else -1f
    }

    private fun updateDopplerTargets(cues: List<DopplerCue>) {
        val (c1, c2) = DopplerMath.pickTopTwo(cues)
        val chosen = arrayOf(c1, c2)
        for (i in dopplerSlots.indices) {
            val slot = dopplerSlots[i]
            val cue = chosen[i]
            if (cue == null) {
                slot.smoothedGain *= 0.80f
                if (slot.smoothedGain < 0.005f) slot.smoothedGain = 0f
            } else {
                val baseHz = when (cue.kind) {
                    MunitionKind.ROCKET -> 480f
                    MunitionKind.MORTAR -> 620f
                    MunitionKind.BOMB -> 540f
                    MunitionKind.AP_SHELL -> 330f
                    MunitionKind.HE_SALVO -> 410f
                    else -> 300f
                }
                val targetHz = DopplerMath.computeFrequency(baseHz, cue.xNorm, cue.vxNorm, cue.speedNorm)
                val targetGain = DopplerMath.computeGain(cue.xNorm) * when (cue.kind) {
                    MunitionKind.ROCKET -> 0.34f
                    MunitionKind.MORTAR, MunitionKind.BOMB -> 0.27f
                    else -> 0.22f
                }
                slot.smoothedFreq += (targetHz - slot.smoothedFreq) * 0.35f
                slot.smoothedGain += (targetGain - slot.smoothedGain) * 0.35f
                slot.smoothedPan += (cue.xNorm - slot.smoothedPan) * 0.40f
                slot.duty = when (cue.kind) {
                    MunitionKind.ROCKET -> 0.125f
                    MunitionKind.MORTAR, MunitionKind.BOMB -> 0.25f
                    else -> 0.5f
                }
                slot.noiseMix = if (cue.kind == MunitionKind.ROCKET) 0.40f else 0.14f
            }
        }
    }

    private fun sampleVoice(v: Voice, dt: Float, srScale: Float): Float {
        val t = (v.ageSec / v.durationSec).coerceIn(0f, 1f)
        val invT = 1f - t
        return when (v.kind) {
            VoiceKind.CANNON -> {
                val freq = 145f * exp(-t * 4.4f) + 36f
                v.phaseA = (v.phaseA + freq * dt) % 1f
                val body = nesTriangle(v.phaseA) * invT * invT
                val noise = clockedNoise(v, ((3 + (t * 20f).toInt()) * srScale).toInt())
                (body * 0.78f + noise * exp(-t * 14f) * 0.65f) * v.intensity * 0.72f
            }
            VoiceKind.EXPLOSION -> {
                val period = ((4 + (t * t * 38f).toInt()).coerceIn(3, 46) * srScale).toInt()
                val noise = clockedNoise(v, period)
                val subFreq = 92f * exp(-t * 3.2f) + 28f
                v.phaseA = (v.phaseA + subFreq * dt) % 1f
                val sub = nesTriangle(v.phaseA) * exp(-t * 4.5f)
                val env = ((invT * invT * 12f).toInt() / 12f)
                (noise * 0.76f + sub * 0.45f) * env * v.intensity * 0.78f
            }
            VoiceKind.HARDPOINT_BLAST -> {
                val metalFreq = if (((t * 18f).toInt() % 2) == 0) 290f * invT + 60f else 175f * invT + 42f
                v.phaseA = (v.phaseA + metalFreq * dt) % 1f
                val clang = nesPulse(v.phaseA, 0.125f) * exp(-t * 5f) * 0.42f
                val noise = clockedNoise(v, ((3 + (t * 30f).toInt()) * srScale).toInt())
                (noise * 0.72f + clang) * invT * v.intensity * 0.85f
            }
            VoiceKind.MAGAZINE_BLAST -> {
                val period = ((3 + (t * t * 52f).toInt()).coerceIn(3, 58) * srScale).toInt()
                val noise = clockedNoise(v, period)
                val subFreq = 68f * exp(-t * 2.2f) + 22f
                v.phaseA = (v.phaseA + subFreq * dt) % 1f
                val sub = nesTriangle(v.phaseA) * exp(-t * 2.6f)
                (noise * 0.80f + sub * 0.65f) * invT * v.intensity * 0.92f
            }
            VoiceKind.ROCKET -> {
                val env = if (t < 0.12f) t / 0.12f else invT
                v.phaseA = (v.phaseA + (320f + 460f * invT * invT) * dt) % 1f
                val whine = nesPulse(v.phaseA, 0.125f) * 0.25f
                val hiss = clockedNoise(v, ((2 + (t * 10f).toInt()) * srScale).toInt())
                (hiss * 0.75f + whine) * env * v.intensity * 0.52f
            }
            VoiceKind.MORTAR -> {
                v.phaseA = (v.phaseA + (190f * exp(-t * 6.5f) + 52f) * dt) % 1f
                val thump = nesTriangle(v.phaseA) * exp(-t * 5.2f)
                v.phaseB = (v.phaseB + (440f + t * 240f) * dt) % 1f
                val whistle = nesPulse(v.phaseB, 0.25f) * (t * invT * 2.2f) * 0.22f
                val pop = clockedNoise(v, (9 * srScale).toInt()) * exp(-t * 16f) * 0.4f
                (thump * 0.72f + whistle + pop) * v.intensity * 0.65f
            }
            VoiceKind.AA_POP -> {
                v.phaseA = (v.phaseA + (680f * exp(-t * 9f) + 160f) * dt) % 1f
                val pulse = nesPulse(v.phaseA, 0.25f)
                val noise = clockedNoise(v, (3 * srScale).toInt())
                (pulse * 0.45f + noise * 0.55f) * invT * invT * v.intensity * 0.45f
            }
            VoiceKind.SPLASH -> {
                val noise = clockedNoise(v, ((3 + (t * 14f).toInt()) * srScale).toInt())
                val env = if (t < 0.1f) t / 0.1f else invT * invT
                noise * env * v.intensity * 0.48f
            }
            VoiceKind.THUNDER -> {
                val noise = clockedNoise(v, ((20 + (t * 28f).toInt()) * srScale).toInt())
                v.phaseA = (v.phaseA + 42f * dt) % 1f
                val sub = nesTriangle(v.phaseA)
                val env = if (t < 0.08f) t / 0.08f else invT * invT
                (noise * 0.72f + sub * 0.28f) * env * v.intensity * 0.52f
            }
            VoiceKind.CHIME -> {
                val hz = if (t < 0.5f) 523.25f else 783.99f
                v.phaseA = (v.phaseA + hz * dt) % 1f
                nesPulse(v.phaseA, 0.25f) * invT * 0.35f
            }
        }
    }

    private fun clockedNoise(v: Voice, periodSamples: Int): Float {
        if (--v.noiseHold <= 0) {
            v.noiseHold = periodSamples.coerceAtLeast(1)
            v.noiseVal = nextLfsr()
        }
        return v.noiseVal
    }
}
