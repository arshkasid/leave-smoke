package com.leavesmoke.app.feature.journal

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.domain.JournalTags
import com.leavesmoke.app.domain.SafetyScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Editable fields of an entry. Compared with the initial snapshot to detect unsaved changes. */
data class EditorForm(
    val mood: Int? = null,
    val cravingLevel: Int? = null,
    val text: String = "",
    val tags: List<String> = emptyList(),
    val photoUri: String? = null,
    val voiceUri: String? = null,
)

data class EditorUiState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val isNew: Boolean = true,
    val prompt: JournalPrompt? = null,
    val dailyMode: Boolean = false,
    val form: EditorForm = EditorForm(),
    val initial: EditorForm = EditorForm(),
    val createdAt: Long? = null,
    val linkLabel: String? = null,
    val recording: Boolean = false,
    val recordingMs: Long = 0,
    val playing: Boolean = false,
    val voiceDurationMs: Long = 0,
    val photoBusy: Boolean = false,
    val saving: Boolean = false,
    val countryCode: String = "IN",
) {
    val dirty: Boolean get() = !loading && (form != initial || recording)
}

sealed interface EditorEvent {
    data class Message(val text: String, val openSettings: Boolean = false) : EditorEvent
    data class Saved(val level: SafetyScanner.Level, val medical: Boolean) : EditorEvent
    data object Deleted : EditorEvent
}

class JournalEditorViewModel(
    private val c: AppContainer,
    private val entryId: Long?,
    private val cravingId: Long?,
    private val slipId: Long?,
    private val promptId: String?,
) : ViewModel() {
    private val dao = c.db.journalDao()
    private val context = c.appContext

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private val _events = Channel<EditorEvent>(Channel.BUFFERED)
    val events: Flow<EditorEvent> = _events.receiveAsFlow()

    private var existing: JournalEntry? = null
    private var linkedCravingId: Long? = cravingId
    private var linkedSlipId: Long? = slipId

    /** Media files created during this editing session (deleted again unless the entry is saved). */
    private val sessionMedia = mutableSetOf<String>()
    private var finished = false

    private val recorder = VoiceRecorder(context)
    private val player = VoicePlayer()
    private var timerJob: Job? = null

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val prefs = runCatching { c.prefsStore.current() }.getOrNull()
        val country = prefs?.countryCode ?: "IN"
        if (entryId != null) {
            val e = dao.byId(entryId)
            if (e == null) {
                _state.update { it.copy(loading = false, notFound = true, countryCode = country) }
                return
            }
            existing = e
            linkedCravingId = e.linkedCravingId
            linkedSlipId = e.linkedSlipId
            val form = EditorForm(e.mood, e.cravingLevel, e.text, e.tags, e.photoUri, e.voiceUri)
            _state.update {
                it.copy(
                    loading = false, isNew = false, prompt = JournalPrompts.byId(e.promptId),
                    dailyMode = e.promptId == JournalPrompts.DAILY, form = form, initial = form,
                    createdAt = e.createdAt, linkLabel = linkLabel(), countryCode = country,
                )
            }
            loadVoiceDuration(e.voiceUri)
        } else {
            val prompt = JournalPrompts.byId(promptId)
            val daily = promptId == JournalPrompts.DAILY
            val tags = buildList {
                if (cravingId != null || promptId == JournalPrompts.CRAVING) add("craving")
                if (slipId != null || promptId == JournalPrompts.SLIP) add("slip")
            }.filter { it in JournalTags.all }
            val form = EditorForm(mood = if (daily) null else 3, tags = tags)
            _state.update {
                it.copy(
                    loading = false, isNew = true, prompt = prompt, dailyMode = daily,
                    form = form, initial = form, linkLabel = linkLabel(), countryCode = country,
                )
            }
        }
    }

    private suspend fun linkLabel(): String? {
        val zone = ZoneId.systemDefault()
        fun at(ts: Long): String {
            val dt = Instant.ofEpochMilli(ts).atZone(zone)
            val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(dt)
            return if (dt.toLocalDate() == LocalDate.now(zone)) "at $time"
            else "on " + DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(dt) + ", " + time
        }
        linkedCravingId?.let { id ->
            val cr = runCatching { c.db.cravingDao().byId(id) }.getOrNull()
            return if (cr != null) "Linked to your craving ${at(cr.timestamp)}" else "Linked to a craving"
        }
        linkedSlipId?.let { id ->
            val s = runCatching { c.db.slipDao().byId(id) }.getOrNull()
            return if (s != null) "Linked to your slip ${at(s.timestamp)}" else "Linked to a slip"
        }
        return null
    }

    private fun loadVoiceDuration(ref: String?) {
        if (ref == null) { _state.update { it.copy(voiceDurationMs = 0) }; return }
        viewModelScope.launch {
            val d = withContext(Dispatchers.IO) { JournalMedia.durationMs(ref) }
            _state.update { it.copy(voiceDurationMs = d) }
        }
    }

    private fun updateForm(transform: (EditorForm) -> EditorForm) = _state.update { it.copy(form = transform(it.form)) }

    fun setMood(m: Int) = updateForm { it.copy(mood = m.coerceIn(1, 5)) }
    fun setCraving(level: Int?) = updateForm { it.copy(cravingLevel = level?.coerceIn(0, 5)) }
    fun setText(t: String) = updateForm { it.copy(text = t) }
    fun toggleTag(tag: String) = updateForm { f -> f.copy(tags = if (tag in f.tags) f.tags - tag else f.tags + tag) }

    /** Drops a media reference from the form: session files are deleted now, saved ones on save. */
    private fun dropRef(ref: String?) {
        if (ref != null && ref in sessionMedia) {
            sessionMedia.remove(ref)
            JournalMedia.delete(context, ref)
        }
    }

    fun attachPhoto(uri: Uri) {
        _state.update { it.copy(photoBusy = true) }
        viewModelScope.launch {
            try {
                val ref = JournalMedia.importPhoto(context, uri)
                sessionMedia.add(ref)
                val old = _state.value.form.photoUri
                updateForm { it.copy(photoUri = ref) }
                dropRef(old)
            } catch (e: Exception) {
                _events.send(EditorEvent.Message("That photo could not be added. Please try another one."))
            } finally {
                _state.update { it.copy(photoBusy = false) }
            }
        }
    }

    fun removePhoto() {
        val old = _state.value.form.photoUri
        updateForm { it.copy(photoUri = null) }
        dropRef(old)
    }

    fun startRecording() {
        if (recorder.isRecording) return
        stopPlayback()
        try {
            recorder.start(MAX_VOICE_MS) { viewModelScope.launch { stopRecording() } }
        } catch (e: Exception) {
            viewModelScope.launch { _events.send(EditorEvent.Message("The microphone could not be started. Is another app using it?")) }
            return
        }
        val started = System.currentTimeMillis()
        _state.update { it.copy(recording = true, recordingMs = 0) }
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                _state.update { it.copy(recordingMs = System.currentTimeMillis() - started) }
                delay(250)
            }
        }
    }

    fun stopRecording() {
        if (!recorder.isRecording) return
        timerJob?.cancel()
        val elapsed = _state.value.recordingMs
        val file = recorder.stop()
        _state.update { it.copy(recording = false) }
        if (file == null) {
            viewModelScope.launch { _events.send(EditorEvent.Message("That recording was too short. Hold on a little longer and try again.")) }
            return
        }
        val ref = file.absolutePath
        sessionMedia.add(ref)
        val old = _state.value.form.voiceUri
        updateForm { it.copy(voiceUri = ref) }
        dropRef(old)
        _state.update { it.copy(voiceDurationMs = elapsed) }
        loadVoiceDuration(ref)
    }

    fun togglePlayback() {
        if (_state.value.playing) { stopPlayback(); return }
        val path = JournalMedia.fileOf(_state.value.form.voiceUri)?.absolutePath ?: return
        try {
            player.play(path) { _state.update { it.copy(playing = false) } }
            _state.update { it.copy(playing = true) }
        } catch (e: Exception) {
            viewModelScope.launch { _events.send(EditorEvent.Message("This voice note could not be played.")) }
        }
    }

    private fun stopPlayback() {
        player.stop()
        _state.update { it.copy(playing = false) }
    }

    fun deleteVoice() {
        stopPlayback()
        val old = _state.value.form.voiceUri
        updateForm { it.copy(voiceUri = null) }
        dropRef(old)
        _state.update { it.copy(voiceDurationMs = 0) }
    }

    fun save() {
        val s = _state.value
        if (s.saving || s.loading || s.notFound) return
        if (s.recording) stopRecording()
        val form = _state.value.form
        val mood = form.mood
        if (mood == null) {
            viewModelScope.launch { _events.send(EditorEvent.Message("How are you feeling? Pick a mood to save your check-in.")) }
            return
        }
        if (!s.dailyMode && form.text.isBlank() && form.photoUri == null && form.voiceUri == null) {
            viewModelScope.launch { _events.send(EditorEvent.Message("Write a few words, or add a photo or voice note, to save this entry.")) }
            return
        }
        stopPlayback()
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val text = form.text.trim()
                val old = existing
                if (old == null) {
                    dao.insert(
                        JournalEntry(
                            createdAt = now, updatedAt = now, mood = mood, cravingLevel = form.cravingLevel,
                            text = text, promptId = promptId?.takeIf { JournalPrompts.byId(it) != null },
                            tags = form.tags, photoUri = form.photoUri, voiceUri = form.voiceUri,
                            linkedCravingId = linkedCravingId, linkedSlipId = linkedSlipId,
                        ),
                    )
                } else {
                    dao.update(
                        old.copy(
                            updatedAt = now, mood = mood, cravingLevel = form.cravingLevel, text = text,
                            tags = form.tags, photoUri = form.photoUri, voiceUri = form.voiceUri,
                        ),
                    )
                    // Remove media that was detached from the saved entry.
                    if (old.photoUri != form.photoUri) JournalMedia.delete(context, old.photoUri)
                    if (old.voiceUri != form.voiceUri) JournalMedia.delete(context, old.voiceUri)
                }
                finished = true
                sessionMedia.clear()
                _state.update { it.copy(saving = false, initial = form) }
                _events.send(EditorEvent.Saved(SafetyScanner.scan(text), SafetyScanner.isMedicalEmergency(text)))
            } catch (e: Exception) {
                _state.update { it.copy(saving = false) }
                _events.send(EditorEvent.Message("Your entry could not be saved. Please try again."))
            }
        }
    }

    fun delete() {
        val e = existing ?: return
        stopPlayback()
        recorder.stopAndDiscard()
        viewModelScope.launch {
            try {
                dao.delete(e)
                JournalMedia.delete(context, e.photoUri)
                JournalMedia.delete(context, e.voiceUri)
                finished = true
                sessionMedia.forEach { JournalMedia.delete(context, it) }
                sessionMedia.clear()
                _events.send(EditorEvent.Deleted)
            } catch (ex: Exception) {
                _events.send(EditorEvent.Message("The entry could not be deleted. Please try again."))
            }
        }
    }

    override fun onCleared() {
        timerJob?.cancel()
        recorder.stopAndDiscard()
        player.stop()
        // Leaving without saving: remove photos/voice notes that were only added in this session.
        if (!finished) sessionMedia.forEach { JournalMedia.delete(context, it) }
        super.onCleared()
    }

    companion object {
        const val MAX_VOICE_MS = 5 * 60 * 1000
    }
}
