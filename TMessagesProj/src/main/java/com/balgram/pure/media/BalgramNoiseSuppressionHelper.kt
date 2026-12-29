package com.balgram.pure.media

import android.annotation.SuppressLint
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import com.balgram.pure.config.BalgramConfig

/**
 * Isolated helper for hardware/system microphone noise suppression across voice messages,
 * round video notes, and VoIP calls. All platform audio-effect calls are wrapped in try/catch
 * to stay completely safe on OEM ROMs with buggy AudioEffect implementations.
 */
object BalgramNoiseSuppressionHelper {

    class SessionHandle internal constructor(
        private var noiseSuppressor: NoiseSuppressor?,
        private var echoCanceler: AcousticEchoCanceler?
    ) {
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
        }
    }

    @JvmStatic
    fun isEnabled(): Boolean = BalgramConfig.isInitialized() && BalgramConfig.isNoiseSuppressionEnabled()

    @JvmStatic
    fun isSystemNoiseSuppressorAvailable(): Boolean {
        return try {
            NoiseSuppressor.isAvailable()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Creates an AudioRecord using VOICE_COMMUNICATION when noise suppression is enabled,
     * falling back cleanly to [fallbackSource] if the device rejects VOICE_COMMUNICATION.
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
        if (isEnabled()) {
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
     * Attaches system NoiseSuppressor (and AcousticEchoCanceler when available) to [audioRecord].
     * Always returns null if the toggle is disabled or unsupported.
     */
    @JvmStatic
    fun attach(audioRecord: AudioRecord?): SessionHandle? {
        if (audioRecord == null || !isEnabled()) return null
        val sessionId = try {
            audioRecord.audioSessionId
        } catch (_: Throwable) {
            return null
        }
        if (sessionId <= 0) return null

        var ns: NoiseSuppressor? = null
        var aec: AcousticEchoCanceler? = null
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
        return if (ns != null || aec != null) SessionHandle(ns, aec) else null
    }

    @JvmStatic
    fun releaseQuietly(handle: SessionHandle?) {
        handle?.release()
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
