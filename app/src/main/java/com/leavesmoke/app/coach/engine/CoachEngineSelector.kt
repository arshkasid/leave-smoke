package com.leavesmoke.app.coach.engine

import android.content.Context
import com.leavesmoke.app.coach.model.ModelFiles
import com.leavesmoke.app.data.prefs.PrefsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Result of choosing an engine for the next replies. */
data class EngineSelection(
    val engine: CoachEngine?,
    val kind: EngineKind,
    val preference: EnginePreference,
    /** Friendly note when the preferred engine is not usable and we fell back. */
    val note: String? = null,
)

/**
 * Chooses the engine from the user's preference. AUTO order: Gemini Nano if available, then a local
 * model if a model file exists (and the phone has enough memory), then the offline rules coach.
 */
class CoachEngineSelector(
    private val nano: CoachEngine,
    private val local: CoachEngine,
) {
    suspend fun select(preference: String?): EngineSelection {
        val pref = EnginePreference.from(preference)
        val nanoOk = pref in setOf(EnginePreference.AUTO, EnginePreference.GEMINI_NANO) && safeAvailable(nano)
        val localOk = (pref == EnginePreference.LOCAL_MODEL || (pref == EnginePreference.AUTO && !nanoOk)) && safeAvailable(local)
        val kind = choose(pref, nanoOk, localOk)
        if (kind != EngineKind.LOCAL_MODEL) local.close()
        val engine = when (kind) {
            EngineKind.GEMINI_NANO -> nano
            EngineKind.LOCAL_MODEL -> local
            EngineKind.RULES -> null
        }
        val note = when {
            pref == EnginePreference.GEMINI_NANO && kind == EngineKind.RULES ->
                "Gemini Nano isn't ready on this phone, so the offline coach is answering."
            pref == EnginePreference.LOCAL_MODEL && kind == EngineKind.RULES ->
                "The local model isn't ready, so the offline coach is answering."
            else -> null
        }
        return EngineSelection(engine, kind, pref, note)
    }

    private suspend fun safeAvailable(e: CoachEngine): Boolean = try { e.isAvailable() } catch (t: Throwable) { false }

    companion object {
        /** Pure selection rule, unit tested. */
        fun choose(pref: EnginePreference, nanoAvailable: Boolean, localAvailable: Boolean): EngineKind = when (pref) {
            EnginePreference.AUTO -> when {
                nanoAvailable -> EngineKind.GEMINI_NANO
                localAvailable -> EngineKind.LOCAL_MODEL
                else -> EngineKind.RULES
            }
            EnginePreference.GEMINI_NANO -> if (nanoAvailable) EngineKind.GEMINI_NANO else EngineKind.RULES
            EnginePreference.LOCAL_MODEL -> if (localAvailable) EngineKind.LOCAL_MODEL else EngineKind.RULES
            EnginePreference.RULES -> EngineKind.RULES
        }
    }
}

/** Process-wide engine instances, so a loaded model is shared between screens. */
object CoachEngines {
    @Volatile private var nanoEngine: GeminiNanoEngine? = null
    @Volatile private var localEngine: LocalModelEngine? = null

    fun nano(): GeminiNanoEngine = nanoEngine ?: synchronized(this) {
        nanoEngine ?: GeminiNanoEngine().also { nanoEngine = it }
    }

    fun local(context: Context, prefsStore: PrefsStore): LocalModelEngine = localEngine ?: synchronized(this) {
        localEngine ?: LocalModelEngine(context.applicationContext) {
            ModelFiles.resolveModelPath(context.applicationContext, prefsStore.current().localModelPath)
        }.also { localEngine = it }
    }

    fun selector(context: Context, prefsStore: PrefsStore) = CoachEngineSelector(nano(), local(context, prefsStore))

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var nanoDownloadRequested = false

    /**
     * If Gemini Nano is supported but not downloaded yet, asks Android to fetch it once per app run
     * (Wi-Fi only). Only model weights are downloaded; nothing is uploaded.
     */
    fun maybeDownloadNano(context: Context, preference: EnginePreference) {
        if (nanoDownloadRequested) return
        if (preference != EnginePreference.AUTO && preference != EnginePreference.GEMINI_NANO) return
        nanoDownloadRequested = true
        scope.launch {
            try {
                val status = nano().status()
                if (status.downloadable && ModelFiles.isOnUnmeteredNetwork(context.applicationContext)) {
                    nano().download().collect { }
                }
            } catch (_: Throwable) {
            }
        }
    }
}
