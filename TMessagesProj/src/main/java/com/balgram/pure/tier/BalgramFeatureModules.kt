package com.balgram.pure.tier

import android.content.Context
import android.view.ViewGroup
import java.io.File

/**
 * Feature-module contracts and no-op stub implementations prepared for the Stage 6
 * `src/full/` and `src/lite/` source-set split.
 *
 * Wave 1-3 code interacts strictly with these interfaces via [BalgramFeatureRegistry]
 * so `lite` builds can swap in zero-overhead no-ops without `BuildConfig.IS_LITE` checks.
 */

// ---------------------------------------------------------------------------
// AI Assistant
// ---------------------------------------------------------------------------
interface AiFeatureModule {
    val isAvailable: Boolean
    fun openAssistantSheet(context: Context, initialText: String? = null): Boolean
}

object NoOpAiFeatureModule : AiFeatureModule {
    override val isAvailable: Boolean = false
    override fun openAssistantSheet(context: Context, initialText: String?): Boolean = false
}

// ---------------------------------------------------------------------------
// Speech (STT / TTS)
// ---------------------------------------------------------------------------
interface SpeechFeatureModule {
    val isSttAvailable: Boolean
    val isTtsAvailable: Boolean
    fun transcribeAudio(context: Context, audioFile: File, onResult: (String?) -> Unit)
    fun speakText(context: Context, text: String): Boolean
    fun stopSpeaking()
}

object NoOpSpeechFeatureModule : SpeechFeatureModule {
    override val isSttAvailable: Boolean = false
    override val isTtsAvailable: Boolean = false
    override fun transcribeAudio(context: Context, audioFile: File, onResult: (String?) -> Unit) {
        onResult(null)
    }
    override fun speakText(context: Context, text: String): Boolean = false
    override fun stopSpeaking() = Unit
}

// ---------------------------------------------------------------------------
// Document Viewers (PDF / HTML)
// ---------------------------------------------------------------------------
interface DocumentViewerFeatureModule {
    val isPdfViewerAvailable: Boolean
    val isHtmlViewerAvailable: Boolean
    fun openPdf(context: Context, file: File, title: String? = null): Boolean
    fun openHtml(context: Context, file: File, title: String? = null): Boolean
}

object NoOpDocumentViewerFeatureModule : DocumentViewerFeatureModule {
    override val isPdfViewerAvailable: Boolean = false
    override val isHtmlViewerAvailable: Boolean = false
    override fun openPdf(context: Context, file: File, title: String?): Boolean = false
    override fun openHtml(context: Context, file: File, title: String?): Boolean = false
}

// ---------------------------------------------------------------------------
// Music Recap
// ---------------------------------------------------------------------------
interface MusicRecapFeatureModule {
    val isAvailable: Boolean
    fun recordTrackPlay(trackId: String, artist: String, title: String, durationMs: Long)
    fun openRecapScreen(context: Context): Boolean
}

object NoOpMusicRecapFeatureModule : MusicRecapFeatureModule {
    override val isAvailable: Boolean = false
    override fun recordTrackPlay(trackId: String, artist: String, title: String, durationMs: Long) = Unit
    override fun openRecapScreen(context: Context): Boolean = false
}

// ---------------------------------------------------------------------------
// Seasonal Particles & Overlay
// ---------------------------------------------------------------------------
interface SeasonalParticlesFeatureModule {
    val isAvailable: Boolean
    fun attachOverlay(container: ViewGroup): Boolean
    fun detachOverlay(container: ViewGroup)
}

object NoOpSeasonalParticlesFeatureModule : SeasonalParticlesFeatureModule {
    override val isAvailable: Boolean = false
    override fun attachOverlay(container: ViewGroup): Boolean = false
    override fun detachOverlay(container: ViewGroup) = Unit
}

// ---------------------------------------------------------------------------
// Registry
// ---------------------------------------------------------------------------
object BalgramFeatureRegistry {
    @Volatile
    private var aiModule: AiFeatureModule = NoOpAiFeatureModule

    @Volatile
    private var speechModule: SpeechFeatureModule = NoOpSpeechFeatureModule

    @Volatile
    private var documentViewerModule: DocumentViewerFeatureModule = NoOpDocumentViewerFeatureModule

    @Volatile
    private var musicRecapModule: MusicRecapFeatureModule = NoOpMusicRecapFeatureModule

    @Volatile
    private var seasonalParticlesModule: SeasonalParticlesFeatureModule = NoOpSeasonalParticlesFeatureModule

    @JvmStatic
    fun ai(): AiFeatureModule = aiModule

    @JvmStatic
    fun setAi(module: AiFeatureModule) {
        aiModule = module
    }

    @JvmStatic
    fun speech(): SpeechFeatureModule = speechModule

    @JvmStatic
    fun setSpeech(module: SpeechFeatureModule) {
        speechModule = module
    }

    @JvmStatic
    fun documentViewers(): DocumentViewerFeatureModule = documentViewerModule

    @JvmStatic
    fun setDocumentViewers(module: DocumentViewerFeatureModule) {
        documentViewerModule = module
    }

    @JvmStatic
    fun musicRecap(): MusicRecapFeatureModule = musicRecapModule

    @JvmStatic
    fun setMusicRecap(module: MusicRecapFeatureModule) {
        musicRecapModule = module
    }

    @JvmStatic
    fun seasonalParticles(): SeasonalParticlesFeatureModule = seasonalParticlesModule

    @JvmStatic
    fun setSeasonalParticles(module: SeasonalParticlesFeatureModule) {
        seasonalParticlesModule = module
    }

    @JvmStatic
    fun resetToNoOps() {
        aiModule = NoOpAiFeatureModule
        speechModule = NoOpSpeechFeatureModule
        documentViewerModule = NoOpDocumentViewerFeatureModule
        musicRecapModule = NoOpMusicRecapFeatureModule
        seasonalParticlesModule = NoOpSeasonalParticlesFeatureModule
    }
}
