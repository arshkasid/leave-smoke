package com.leavesmoke.app.coach.engine

import android.app.ActivityManager
import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import com.google.mediapipe.tasks.genai.llminference.PromptTemplates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Device memory check for running a local model. */
object DeviceCapability {
    /** Phones sold as "6 GB" report a bit less than 6e9 bytes, so the bar sits at ~5.5 GB. */
    const val MIN_RAM_BYTES = 5_500_000_000L

    data class RamCheck(val totalBytes: Long) {
        val ok: Boolean get() = totalBytes >= MIN_RAM_BYTES
        val message: String
            get() = if (ok) {
                "This phone has about ${formatGb(totalBytes)} of memory, enough for a local model."
            } else {
                "This phone has about ${formatGb(totalBytes)} of memory. Local models need about 6 GB to run " +
                    "smoothly, so the offline coach will answer instead."
            }
    }

    fun ramCheck(context: Context): RamCheck = try {
        val am = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        RamCheck(info.totalMem)
    } catch (t: Throwable) {
        RamCheck(0L)
    }

    fun formatGb(bytes: Long): String = String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
}

/**
 * A local LLM (MediaPipe LLM Inference, `.task` file) stored in app-private storage. The model is
 * loaded lazily on first use, runs on [Dispatchers.Default] and is released by [close].
 */
class LocalModelEngine(
    private val context: Context,
    /** Returns the path of the model file to use, or null if none. */
    private val modelPath: suspend () -> String?,
) : CoachEngine {
    override val kind = EngineKind.LOCAL_MODEL

    private val mutex = Mutex()
    private var llm: LlmInference? = null
    private var loadedPath: String? = null
    @Volatile private var closeWhenIdle = false
    @Volatile private var failedPath: String? = null
    @Volatile private var failedReason: String? = null

    private suspend fun resolvePath(): String? {
        val p = modelPath() ?: return null
        val f = File(p)
        return if (f.isFile && f.length() > 0) f.absolutePath else null
    }

    override suspend fun status(): EngineStatus {
        val ram = DeviceCapability.ramCheck(context)
        if (!ram.ok) return EngineStatus(false, ram.message)
        val path = resolvePath() ?: return EngineStatus(false, "No model yet. Download or import one below.")
        if (path == failedPath) {
            return EngineStatus(false, "This model file could not be loaded. ${failedReason ?: ""}".trim())
        }
        return EngineStatus(true, "Ready: ${File(path).name}")
    }

    override suspend fun generate(system: String, prompt: String): String = withContext(Dispatchers.Default) {
        val path = resolvePath() ?: throw CoachEngineException("No local model file found.")
        if (!DeviceCapability.ramCheck(context).ok) throw CoachEngineException("Not enough memory for a local model.")
        mutex.withLock {
            try {
                val engine = ensureLoaded(path)
                val family = ModelFamily.fromFileName(path)
                val options = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                    .setTopK(40)
                    .setTopP(0.95f)
                    .setTemperature(0.7f)
                    .apply { family.templates()?.let { setPromptTemplates(it) } }
                    .build()
                val session = LlmInferenceSession.createFromOptions(engine, options)
                try {
                    session.addQueryChunk("$system\n\n$prompt")
                    family.clean(session.generateResponse().orEmpty())
                        .ifBlank { throw CoachEngineException("The local model returned no text.") }
                } finally {
                    try { session.close() } catch (_: Throwable) {}
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CoachEngineException) {
                throw e
            } catch (t: Throwable) {
                throw CoachEngineException("The local model could not answer right now.", t)
            } finally {
                if (closeWhenIdle) release()
            }
        }
    }

    private fun ensureLoaded(path: String): LlmInference {
        llm?.let { if (loadedPath == path) return it }
        release()
        return try {
            val options = LlmInference.LlmInferenceOptions.builder()
                .setModelPath(path)
                .setMaxTokens(MAX_TOKENS)
                .setMaxTopK(64)
                .setPreferredBackend(LlmInference.Backend.CPU)
                .build()
            LlmInference.createFromOptions(context, options).also {
                llm = it
                loadedPath = path
                failedPath = null
                failedReason = null
            }
        } catch (t: Throwable) {
            failedPath = path
            failedReason = "It may be damaged or in a format this app does not support."
            throw CoachEngineException("The local model could not be loaded.", t)
        }
    }

    private fun release() {
        closeWhenIdle = false
        val l = llm
        llm = null
        loadedPath = null
        try { l?.close() } catch (_: Throwable) {}
    }

    /** Frees model memory now, or right after the current generation finishes. */
    override fun close() {
        if (mutex.tryLock()) {
            try { release() } finally { mutex.unlock() }
        } else {
            closeWhenIdle = true
        }
    }

    /** Forgets a previous load failure, e.g. after the user imports a new file. */
    fun resetFailure() {
        failedPath = null
        failedReason = null
    }

    companion object {
        /** Total tokens (input + output). Small models from litert-community ship with a 1280 KV cache. */
        const val MAX_TOKENS = 1280
    }
}

/** Chat template handling for common small on-device model families. */
enum class ModelFamily {
    QWEN, GEMMA, OTHER;

    fun templates(): PromptTemplates? = when (this) {
        QWEN -> PromptTemplates.builder()
            .setSystemPrefix("<|im_start|>system\n").setSystemSuffix("<|im_end|>\n")
            .setUserPrefix("<|im_start|>user\n").setUserSuffix("<|im_end|>\n")
            .setModelPrefix("<|im_start|>assistant\n").setModelSuffix("<|im_end|>\n")
            .build()
        GEMMA -> PromptTemplates.builder()
            .setSystemPrefix("<start_of_turn>user\n").setSystemSuffix("<end_of_turn>\n")
            .setUserPrefix("<start_of_turn>user\n").setUserSuffix("<end_of_turn>\n")
            .setModelPrefix("<start_of_turn>model\n").setModelSuffix("<end_of_turn>\n")
            .build()
        OTHER -> null
    }

    fun clean(text: String): String = SPECIAL_TOKENS.fold(text) { acc, t -> acc.replace(t, "") }.trim()

    companion object {
        private val SPECIAL_TOKENS = listOf(
            "<|im_end|>", "<|im_start|>", "<|endoftext|>", "<end_of_turn>", "<start_of_turn>", "<eos>", "<bos>",
        )

        fun fromFileName(path: String): ModelFamily {
            val n = File(path).name.lowercase()
            return when {
                "qwen" in n -> QWEN
                "gemma" in n -> GEMMA
                else -> OTHER
            }
        }
    }
}
