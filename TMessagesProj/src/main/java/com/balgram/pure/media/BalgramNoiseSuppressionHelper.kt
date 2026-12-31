package com.balgram.pure.media

import android.annotation.SuppressLint
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.config.BalgramConfig.NoiseSuppressionLevel
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp

/**
 * Isolated helper for microphone noise suppression across voice messages,
 * round video notes, and VoIP calls.
 *
 * Maps [BalgramConfig.NoiseSuppressionLevel] to real DSP behavior:
 * - LOW (25%): keeps raw AudioSource (no aggressive OEM hardware NS), 80 Hz high-pass,
 *   35% RNNoise wet/dry mix, gentle noise gate (-48 dBFS, floor 0.55).
 * - MEDIUM (50%): VOICE_COMMUNICATION + hardware NS/AEC, 100 Hz high-pass,
 *   65% RNNoise wet/dry mix, balanced noise gate (-42 dBFS, floor 0.35).
 * - STRONG (75%): VOICE_COMMUNICATION + hardware NS/AEC, 120 Hz high-pass,
 *   90% RNNoise wet/dry mix, strong noise gate (-37 dBFS, floor 0.20).
 * - MAX (100%): VOICE_COMMUNICATION + hardware NS/AEC, 140 Hz high-pass,
 *   100% RNNoise wet mix, aggressive noise gate (-32 dBFS, floor 0.08).
 *
 * All platform audio-effect calls are wrapped in try/catch to stay completely safe on OEM ROMs.
 */
object BalgramNoiseSuppressionHelper {

    private data class DspParams(
        val useHardwareNs: Boolean,
        val highPassHz: Float,
        val rnnoiseWet: Float,
        val gateThreshold: Float,
        val gateFloor: Float
    )

    internal class DspState {
        var hpPrevX: Float = 0f
        var hpPrevY: Float = 0f
        var env: Float = 0f
        var gain: Float = 1f
        var dryScratch: ShortArray? = null
    }

    class SessionHandle internal constructor(
        private var noiseSuppressor: NoiseSuppressor?,
        private var echoCanceler: AcousticEchoCanceler?,
        internal val level: NoiseSuppressionLevel
    ) {
        internal val dsp = DspState()

        fun release() {
            val ns = noiseSuppressor
            noiseSuppressor = null
            if (ns != null) {
                try {
                    ns.enabled = false
                } catch (_: Throwable) {
                }
                try {
                    ns.release()
                } catch (_: Throwable) {
                }
            }
            val aec = echoCanceler
            echoCanceler = null
            if (aec != null) {
                try {
                    aec.enabled = false
                } catch (_: Throwable) {
                }
                try {
                    aec.release()
                } catch (_: Throwable) {
                }
            }
            dsp.dryScratch = null
        }
    }

    private fun paramsFor(level: NoiseSuppressionLevel): DspParams = when (level) {
        NoiseSuppressionLevel.LOW -> DspParams(
            useHardwareNs = false,
            highPassHz = 80f,
            rnnoiseWet = 0.35f,
            gateThreshold = 130f,   // ~ -48 dBFS
            gateFloor = 0.55f
        )
        NoiseSuppressionLevel.MEDIUM -> DspParams(
            useHardwareNs = true,
            highPassHz = 100f,
            rnnoiseWet = 0.65f,
            gateThreshold = 260f,   // ~ -42 dBFS
            gateFloor = 0.35f
        )
        NoiseSuppressionLevel.STRONG -> DspParams(
            useHardwareNs = true,
            highPassHz = 120f,
            rnnoiseWet = 0.90f,
            gateThreshold = 460f,   // ~ -37 dBFS
            gateFloor = 0.20f
        )
        NoiseSuppressionLevel.MAX -> DspParams(
            useHardwareNs = true,
            highPassHz = 140f,
            rnnoiseWet = 1.00f,
            gateThreshold = 820f,   // ~ -32 dBFS
            gateFloor = 0.08f
        )
    }

    @JvmStatic
    fun isEnabled(): Boolean = BalgramConfig.isInitialized() && BalgramConfig.isNoiseSuppressionEnabled()

    @JvmStatic
    fun getCurrentLevel(): NoiseSuppressionLevel =
        if (BalgramConfig.isInitialized()) BalgramConfig.getNoiseSuppressionLevel() else NoiseSuppressionLevel.MEDIUM

    @JvmStatic
    fun isSystemNoiseSuppressorAvailable(): Boolean {
        return try {
            NoiseSuppressor.isAvailable()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Creates an AudioRecord using VOICE_COMMUNICATION when noise suppression is enabled
     * at MEDIUM+ strength, falling back cleanly to [fallbackSource] on LOW or if unsupported.
     */
    @JvmStatic
    @SuppressLint("MissingPermission")
    fun createAudioRecord(
        fallbackSource: Int,
        sampleRate: Int,
        channelConfig: Int,
        audioFormat: Int,
        bufferSize: Int
    ): AudioRecord {
        if (isEnabled() && paramsFor(getCurrentLevel()).useHardwareNs) {
            try {
                val rec = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    sampleRate,
                    channelConfig,
                    audioFormat,
                    bufferSize
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    return rec
                }
                try {
                    rec.release()
                } catch (_: Throwable) {
                }
            } catch (_: Throwable) {
            }
        }
        return AudioRecord(fallbackSource, sampleRate, channelConfig, audioFormat, bufferSize)
    }

    /**
     * Creates a per-session handle holding the active [NoiseSuppressionLevel], DSP filter state,
     * and optional system NoiseSuppressor / AcousticEchoCanceler (attached at MEDIUM+ strength).
     * Always returns null if the toggle is disabled.
     */
    @JvmStatic
    fun attach(audioRecord: AudioRecord?): SessionHandle? {
        if (audioRecord == null || !isEnabled()) return null
        val level = getCurrentLevel()
        val params = paramsFor(level)

        var ns: NoiseSuppressor? = null
        var aec: AcousticEchoCanceler? = null
        if (params.useHardwareNs) {
            val sessionId = try {
                audioRecord.audioSessionId
            } catch (_: Throwable) {
                0
            }
            if (sessionId > 0) {
                try {
                    if (NoiseSuppressor.isAvailable()) {
                        ns = NoiseSuppressor.create(sessionId)
                        if (ns != null) {
                            ns.enabled = true
                        }
                    }
                } catch (_: Throwable) {
                    try {
                        ns?.release()
                    } catch (_: Throwable) {
                    }
                    ns = null
                }
                try {
                    if (AcousticEchoCanceler.isAvailable()) {
                        aec = AcousticEchoCanceler.create(sessionId)
                        if (aec != null) {
                            aec.enabled = true
                        }
                    }
                } catch (_: Throwable) {
                    try {
                        aec?.release()
                    } catch (_: Throwable) {
                    }
                    aec = null
                }
            }
        }
        return SessionHandle(ns, aec, level)
    }

    @JvmStatic
    fun releaseQuietly(handle: SessionHandle?) {
        handle?.release()
    }

    /**
     * Captures dry 16-bit PCM samples before RNNoise runs so [applyWetDryAndDsp] can blend
     * according to the user's selected strength. Zero allocation after first frame.
     */
    @JvmStatic
    fun copyPcmToDry(handle: SessionHandle?, buffer: ByteBuffer?, byteCount: Int) {
        if (handle == null || buffer == null || byteCount <= 1) return
        val samples = byteCount ushr 1
        val savedOrder = buffer.order()
        try {
            buffer.order(ByteOrder.LITTLE_ENDIAN)
            var dry = handle.dsp.dryScratch
            if (dry == null || dry.size < samples) {
                dry = ShortArray(samples)
                handle.dsp.dryScratch = dry
            }
            for (i in 0 until samples) {
                dry[i] = buffer.getShort(i shl 1)
            }
        } catch (_: Throwable) {
        } finally {
            buffer.order(savedOrder)
        }
    }

    /**
     * Applies wet/dry RNNoise mix plus sample-rate-aware high-pass & soft noise gate in place.
     * Safe no-op when [handle] is null (i.e. balGram suppression is OFF).
     */
    @JvmStatic
    fun applyWetDryAndDsp(
        handle: SessionHandle?,
        buffer: ByteBuffer?,
        byteCount: Int,
        sampleRate: Int
    ) {
        if (handle == null || buffer == null || byteCount <= 1 || sampleRate <= 0) return
        val params = paramsFor(handle.level)
        val dry = handle.dsp.dryScratch
        val samples = byteCount ushr 1
        val savedOrder = buffer.order()
        try {
            buffer.order(ByteOrder.LITTLE_ENDIAN)
            processBufferInternal(
                dsp = handle.dsp,
                params = params,
                buffer = buffer,
                samples = samples,
                sampleRate = sampleRate,
                drySamples = dry,
                wetMix = if (dry != null && dry.size >= samples) params.rnnoiseWet else 1.0f
            )
        } catch (_: Throwable) {
        } finally {
            buffer.order(savedOrder)
        }
    }

    /**
     * Standalone in-place DSP noise suppression for pipelines without RNNoise
     * (MediaController legacy voice recorder, CameraView, RoundVideoCodecRecorder).
     * Uses absolute ByteBuffer index access so position/limit remain untouched.
     */
    @JvmStatic
    fun processPcm(
        handle: SessionHandle?,
        buffer: ByteBuffer?,
        byteCount: Int,
        sampleRate: Int
    ) {
        if (handle == null || buffer == null || byteCount <= 1 || sampleRate <= 0) return
        val params = paramsFor(handle.level)
        val samples = byteCount ushr 1
        val savedOrder = buffer.order()
        try {
            buffer.order(ByteOrder.LITTLE_ENDIAN)
            processBufferInternal(
                dsp = handle.dsp,
                params = params,
                buffer = buffer,
                samples = samples,
                sampleRate = sampleRate,
                drySamples = null,
                wetMix = 1.0f
            )
        } catch (_: Throwable) {
        } finally {
            buffer.order(savedOrder)
        }
    }

    private fun processBufferInternal(
        dsp: DspState,
        params: DspParams,
        buffer: ByteBuffer,
        samples: Int,
        sampleRate: Int,
        drySamples: ShortArray?,
        wetMix: Float
    ) {
        val sr = sampleRate.toFloat()
        // 1st-order high-pass coefficient: alpha = RC / (RC + dt)
        val hpAlpha = (1f / (1f + (2f * PI.toFloat() * params.highPassHz) / sr)).coerceIn(0.85f, 0.998f)
        // Smooth envelope follower (~5ms attack, ~80ms release) and gain smoothing (~4ms attack, ~100ms release)
        val envAttack = exp(-1f / (sr * 0.005f))
        val envRelease = exp(-1f / (sr * 0.080f))
        val gainAttack = exp(-1f / (sr * 0.004f))
        val gainRelease = exp(-1f / (sr * 0.100f))

        var prevX = dsp.hpPrevX
        var prevY = dsp.hpPrevY
        var env = dsp.env
        var gain = dsp.gain
        val dryMix = 1f - wetMix
        val threshold = params.gateThreshold
        val floor = params.gateFloor

        for (i in 0 until samples) {
            val offset = i shl 1
            val wet = buffer.getShort(offset).toFloat()
            val mixed = if (drySamples != null && wetMix < 0.999f) {
                drySamples[i].toFloat() * dryMix + wet * wetMix
            } else {
                wet
            }

            // High-pass filter to remove low-frequency rumble/wind
            val hp = hpAlpha * (prevY + mixed - prevX)
            prevX = mixed
            prevY = hp

            // Smooth noise gate (soft attenuation, never hard zero clipping)
            val mag = abs(hp)
            val envCoeff = if (mag > env) envAttack else envRelease
            env = env * envCoeff + mag * (1f - envCoeff)

            val targetGain = if (env >= threshold) {
                1f
            } else {
                val ratio = (env / threshold).coerceIn(0f, 1f)
                floor + (1f - floor) * ratio * ratio
            }
            val gCoeff = if (targetGain > gain) gainAttack else gainRelease
            gain = gain * gCoeff + targetGain * (1f - gCoeff)

            val out = (hp * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            buffer.putShort(offset, out.toShort())
        }

        dsp.hpPrevX = prevX
        dsp.hpPrevY = prevY
        dsp.env = env
        dsp.gain = gain
    }

    @JvmStatic
    fun resolveVoipEnableNs(sysNsAvailable: Boolean, serverUseSystemNs: Boolean): Boolean {
        if (isEnabled()) return true
        return !(sysNsAvailable && serverUseSystemNs)
    }

    @JvmStatic
    fun resolveAudioRecorderV2NoiseSuppression(stockEnabled: Boolean): Boolean {
        return stockEnabled || isEnabled()
    }

    @JvmStatic
    fun resolveAudioRecorderV2NoiseSuppression(
        stockValue: org.telegram.utils.recorder.audio.AudioRecordingSession.NoiseSuppression
    ): org.telegram.utils.recorder.audio.AudioRecordingSession.NoiseSuppression {
        return if (isEnabled()) {
            org.telegram.utils.recorder.audio.AudioRecordingSession.NoiseSuppression.RNNOISE
        } else {
            stockValue
        }
    }
}
