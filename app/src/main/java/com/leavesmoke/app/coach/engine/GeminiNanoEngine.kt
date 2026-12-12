package com.leavesmoke.app.coach.engine

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Progress of the one-time Gemini Nano download managed by Android AICore. */
sealed interface NanoDownload {
    data class Started(val totalBytes: Long) : NanoDownload
    data class Progress(val downloadedBytes: Long) : NanoDownload
    data object Completed : NanoDownload
    data class Failed(val message: String) : NanoDownload
}

/**
 * Gemini Nano through ML Kit GenAI Prompt API. Runs in Android AICore on supported phones; the
 * prompt never leaves the device. Every call is guarded: on unsupported phones the ML Kit classes
 * can throw at any point, and we simply report "not available".
 */
class GeminiNanoEngine : CoachEngine {
    override val kind = EngineKind.GEMINI_NANO

    private val mutex = Mutex()
    @Volatile private var model: GenerativeModel? = null
    @Volatile private var clientFailed = false

    private fun client(): GenerativeModel? {
        if (clientFailed) return null
        model?.let { return it }
        return try {
            Generation.getClient().also { model = it }
        } catch (t: Throwable) {
            clientFailed = true
            null
        }
    }

    /** Raw [FeatureStatus] value, or null when the API is missing on this phone. */
    private suspend fun featureStatus(): Int? = try {
        client()?.checkStatus()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        null
    }

    override suspend fun status(): EngineStatus = when (featureStatus()) {
        FeatureStatus.AVAILABLE -> EngineStatus(true, "Ready on this phone")
        FeatureStatus.DOWNLOADABLE -> EngineStatus(
            false, "Supported on this phone. Needs a one-time download by Android.", downloadable = true,
        )
        FeatureStatus.DOWNLOADING -> EngineStatus(false, "Android is downloading it in the background", downloading = true)
        FeatureStatus.UNAVAILABLE -> EngineStatus(false, "Not supported on this phone")
        else -> EngineStatus(false, "Not supported on this phone")
    }

    /** Asks AICore to download Gemini Nano. Only model weights are downloaded; nothing is uploaded. */
    fun download(): Flow<NanoDownload> = flow {
        val c = client()
        if (c == null) {
            emit(NanoDownload.Failed("Gemini Nano is not supported on this phone."))
            return@flow
        }
        c.download().collect { s ->
            when (s) {
                is DownloadStatus.DownloadStarted -> emit(NanoDownload.Started(s.bytesToDownload))
                is DownloadStatus.DownloadProgress -> emit(NanoDownload.Progress(s.totalBytesDownloaded))
                is DownloadStatus.DownloadCompleted -> emit(NanoDownload.Completed)
                is DownloadStatus.DownloadFailed -> emit(NanoDownload.Failed(s.e.message ?: "Download failed."))
            }
        }
    }.catch { t ->
        if (t is CancellationException) throw t
        emit(NanoDownload.Failed(t.message ?: "Download failed."))
    }

    override suspend fun generate(system: String, prompt: String): String = mutex.withLock {
        val c = client() ?: throw CoachEngineException("Gemini Nano is not available.")
        try {
            val request = GenerateContentRequest.Builder(TextPart("$system\n\n$prompt")).apply {
                temperature = 0.6f
                topK = 20
                maxOutputTokens = 256
            }.build()
            val response = c.generateContent(request)
            response.candidates.firstOrNull()?.text?.trim().orEmpty()
                .ifEmpty { throw CoachEngineException("Gemini Nano returned no text.") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CoachEngineException) {
            throw e
        } catch (t: Throwable) {
            throw CoachEngineException("Gemini Nano could not answer right now.", t)
        }
    }

    override fun close() {
        val m = model
        model = null
        try { m?.close() } catch (_: Throwable) {}
    }
}
