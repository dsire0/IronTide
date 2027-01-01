package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.battle.BattleEvent
import com.example.battle.DopplerCue
import com.example.battle.MunitionKind
import com.example.battle.VisualAudioMode
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** Common stereo DSP contract implemented independently by the 8-Bit, 16-Bit, and OLED sound engines. */
interface ModeSoundEngine {
    fun enqueue(event: BattleEvent)
    fun reset()
    /** Writes interleaved 16-bit stereo PCM (L, R, L, R...) into [outStereo]. */
    fun renderChunk(outStereo: ShortArray, sampleRate: Int, dopplerCues: List<DopplerCue>, stormFactor: Float)
}

/** Equal-power stereo panner mapping normalized screen X (0 = left, 1 = right) to L/R gains. */
object StereoPan {
    private const val HALF_PI = (PI * 0.5).toFloat()

    fun leftGain(xNorm: Float): Float = cos(xNorm.coerceIn(0.06f, 0.94f) * HALF_PI)
    fun rightGain(xNorm: Float): Float = sin(xNorm.coerceIn(0.06f, 0.94f) * HALF_PI)
}

object DopplerMath {
    /**
     * Pure Doppler frequency curve for flying munitions crossing the center horizon (xNorm = 0.5).
     * Shifts pitch up while approaching center, down while receding past center.
     */
    fun computeFrequency(
        baseHz: Float,
        xNorm: Float,
        vxNorm: Float,
        speedNorm: Float
    ): Float {
        val signedDist = xNorm - 0.5f
        val dir = if (vxNorm >= 0f) 1f else -1f
        val relativePos = signedDist * dir
        val shiftDepth = (0.28f + speedNorm * 0.22f).coerceIn(0.22f, 0.58f)
        val curve = -(relativePos / (abs(relativePos) + 0.14f))
        val factor = (1f + curve * shiftDepth).coerceIn(0.42f, 1.65f)
        return (baseHz * factor).coerceIn(70f, 3600f)
    }

    /** Listener proximity gain peaking as a munition streaks across the center sea channel. */
    fun computeGain(xNorm: Float): Float {
        val dist = abs(xNorm - 0.5f)
        return exp(-dist * dist * 16f).coerceIn(0f, 1f)
    }

    /** Selects the top 2 munitions currently passing near the center horizon. */
    fun pickTopTwo(cues: List<DopplerCue>): Pair<DopplerCue?, DopplerCue?> {
        var first: DopplerCue? = null
        var second: DopplerCue? = null
        var best1 = -1f
        var best2 = -1f
        for (c in cues) {
            val gain = computeGain(c.xNorm)
            if (gain < 0.08f) continue
            val weight = when (c.kind) {
                MunitionKind.ROCKET -> 1.35f
                MunitionKind.MORTAR, MunitionKind.BOMB -> 1.20f
                MunitionKind.AP_SHELL -> 1.10f
                MunitionKind.HE_SALVO -> 0.95f
                MunitionKind.TORPEDO, MunitionKind.AA_FLAK, MunitionKind.AIR_TRACER -> 0f
            }
            val score = gain * weight
            if (score > best1) {
                second = first
                best2 = best1
                first = c
                best1 = score
            } else if (score > best2) {
                second = c
                best2 = score
            }
        }
        return first to second
    }
}

/**
 * Streams interleaved stereo PCM from whichever dedicated sound engine matches the active
 * VisualAudioMode (8-Bit Retro NES APU, 16-Bit Retro FM/Wavetable, or OLED Sub-Bass Ambient).
 */
class NavalAudioRouter {

    companion object {
        const val SAMPLE_RATE = 32000 // Preferred rate; falls back to 44100/48000 Hz on strict phone HALs
        private val FALLBACK_SAMPLE_RATES = intArrayOf(SAMPLE_RATE, 44100, 48000)
        private const val CHUNK_FRAMES = 512
    }

    private val eightBitEngine = EightBitSoundEngine()
    private val sixteenBitEngine = SixteenBitSoundEngine()
    private val oledEngine = OledSoundEngine()

    private val activeModeRef = AtomicReference(VisualAudioMode.EIGHT_BIT_RETRO)
    private val muted = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    private val eventQueue = ConcurrentLinkedQueue<BattleEvent>()
    private val dopplerRef = AtomicReference<List<DopplerCue>>(emptyList())
    @Volatile private var stormLevel = 0.3f

    private var audioThread: Thread? = null
    @Volatile private var activeTrack: AudioTrack? = null

    fun setMode(mode: VisualAudioMode) {
        activeModeRef.set(mode)
    }

    fun setMuted(isMuted: Boolean) {
        muted.set(isMuted)
        if (isMuted) eventQueue.clear()
    }

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val sessionRunning = AtomicBoolean(true)
        currentSessionFlag = sessionRunning
        audioThread = Thread({ runAudioLoop(sessionRunning) }, "IronTide-Audio-Router").apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
            start()
        }
    }

    @Volatile private var currentSessionFlag: AtomicBoolean? = null

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        currentSessionFlag?.set(false)
        val thread = audioThread
        audioThread = null
        // Only wake/unblock write() here; track.release() runs exclusively on the audio thread's finally block.
        val track = activeTrack
        if (track != null) {
            try {
                track.pause()
                track.flush()
            } catch (_: IllegalStateException) {
                // Track may not be initialized or already stopped
            }
        }
        try {
            thread?.join(300)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        eventQueue.clear()
    }

    fun updateSceneState(
        mode: VisualAudioMode,
        events: List<BattleEvent>,
        dopplerCues: List<DopplerCue>,
        stormFactor: Float
    ) {
        activeModeRef.set(mode)
        stormLevel = stormFactor.coerceIn(0f, 1f)
        dopplerRef.set(dopplerCues)
        if (!muted.get()) {
            for (e in events) {
                eventQueue.offer(e)
            }
        }
    }

    private fun engineFor(mode: VisualAudioMode): ModeSoundEngine = when (mode) {
        VisualAudioMode.EIGHT_BIT_RETRO -> eightBitEngine
        VisualAudioMode.SIXTEEN_BIT_RETRO -> sixteenBitEngine
        VisualAudioMode.OLED -> oledEngine
    }

    private fun openAudioTrack(): Pair<AudioTrack, Int>? {
        for (rate in FALLBACK_SAMPLE_RATES) {
            val minBuf = AudioTrack.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) continue
            val bufBytes = minBuf.coerceAtLeast(CHUNK_FRAMES * 8)
            val built = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Exception) {
                null
            }
            if (built != null) {
                if (built.state == AudioTrack.STATE_INITIALIZED) {
                    return built to rate
                }
                try {
                    built.release()
                } catch (_: Exception) {
                    // Ignore release failure on uninitialized track
                }
            }
        }
        return null
    }

    private fun runAudioLoop(sessionRunning: AtomicBoolean) {
        val opened = openAudioTrack()
        if (opened == null) {
            if (currentSessionFlag === sessionRunning) running.set(false)
            return
        }
        val (track, actualSampleRate) = opened
        activeTrack = track

        try {
            track.play()
            val buffer = ShortArray(CHUNK_FRAMES * 2)
            var lastMode = activeModeRef.get()
            while (sessionRunning.get()) {
                val currentMode = activeModeRef.get()
                if (currentMode != lastMode) {
                    engineFor(lastMode).reset()
                    engineFor(currentMode).reset()
                    lastMode = currentMode
                }
                val activeEngine = engineFor(currentMode)
                if (muted.get()) {
                    eventQueue.clear()
                    buffer.fill(0)
                } else {
                    while (true) {
                        val ev = eventQueue.poll() ?: break
                        activeEngine.enqueue(ev)
                    }
                    activeEngine.renderChunk(buffer, actualSampleRate, dopplerRef.get(), stormLevel)
                }

                val written = try {
                    track.write(buffer, 0, buffer.size, AudioTrack.WRITE_BLOCKING)
                } catch (_: Exception) {
                    break
                }
                if (written < 0) break
            }
        } catch (_: Exception) {
            // AudioTrack play/write failure — exit cleanly
        } finally {
            if (activeTrack === track) activeTrack = null
            if (currentSessionFlag === sessionRunning) running.set(false)
            try {
                track.stop()
            } catch (_: IllegalStateException) {
                // Already stopped
            }
            try {
                track.release()
            } catch (_: Exception) {
                // Ignore
            }
        }
    }
}
