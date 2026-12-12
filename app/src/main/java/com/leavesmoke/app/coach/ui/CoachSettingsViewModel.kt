package com.leavesmoke.app.coach.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.coach.engine.CoachEngineSelector
import com.leavesmoke.app.coach.engine.CoachEngines
import com.leavesmoke.app.coach.engine.DeviceCapability
import com.leavesmoke.app.coach.engine.EngineKind
import com.leavesmoke.app.coach.engine.EnginePreference
import com.leavesmoke.app.coach.engine.EngineStatus
import com.leavesmoke.app.coach.engine.NanoDownload
import com.leavesmoke.app.coach.model.DownloadState
import com.leavesmoke.app.coach.model.ModelDownloader
import com.leavesmoke.app.coach.model.ModelFiles
import com.leavesmoke.app.data.prefs.UserPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class ModelFileUi(val path: String, val name: String, val sizeBytes: Long)

data class EngineStatuses(
    val nano: EngineStatus? = null,
    val local: EngineStatus? = null,
    val autoKind: EngineKind? = null,
)

sealed interface NanoDownloadUi {
    data class Running(val downloaded: Long, val total: Long) : NanoDownloadUi
    data object Done : NanoDownloadUi
    data class Failed(val message: String) : NanoDownloadUi
}

data class ImportUi(val copied: Long, val total: Long)

class CoachSettingsViewModel(private val c: AppContainer) : ViewModel() {
    private val context = c.appContext
    private val nano = CoachEngines.nano()
    private val local = CoachEngines.local(context, c.prefsStore)

    val prefs: StateFlow<UserPrefs?> = c.prefsStore.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val ram: DeviceCapability.RamCheck = DeviceCapability.ramCheck(context)
    val download: StateFlow<DownloadState> = ModelDownloader.state

    private val _statuses = MutableStateFlow(EngineStatuses())
    val statuses: StateFlow<EngineStatuses> = _statuses.asStateFlow()

    private val _models = MutableStateFlow<List<ModelFileUi>>(emptyList())
    val models: StateFlow<List<ModelFileUi>> = _models.asStateFlow()

    private val _activeModelPath = MutableStateFlow<String?>(null)
    val activeModelPath: StateFlow<String?> = _activeModelPath.asStateFlow()

    private val _nanoDownload = MutableStateFlow<NanoDownloadUi?>(null)
    val nanoDownload: StateFlow<NanoDownloadUi?> = _nanoDownload.asStateFlow()

    private val _importing = MutableStateFlow<ImportUi?>(null)
    val importing: StateFlow<ImportUi?> = _importing.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var importJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val files = ModelFiles.list(context)
            _models.value = files.map { ModelFileUi(it.absolutePath, it.name, it.length()) }
            _activeModelPath.value = ModelFiles.resolveModelPath(context, c.prefsStore.current().localModelPath)
            val n = runCatching { nano.status() }.getOrElse { EngineStatus(false, "Not supported on this phone") }
            val l = runCatching { local.status() }.getOrElse { EngineStatus(false, "Not available") }
            _statuses.value = EngineStatuses(
                nano = n,
                local = l,
                autoKind = CoachEngineSelector.choose(EnginePreference.AUTO, n.available, l.available),
            )
        }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { c.prefsStore.update { it.copy(aiCoachEnabled = enabled) } }
    }

    fun setPreference(pref: EnginePreference) {
        viewModelScope.launch { c.prefsStore.update { it.copy(aiEnginePreference = pref.name) } }
    }

    fun clearMessage() {
        _message.value = null
    }

    // ---- Gemini Nano ----

    fun downloadNano() {
        if (_nanoDownload.value is NanoDownloadUi.Running) return
        _nanoDownload.value = NanoDownloadUi.Running(0, -1)
        viewModelScope.launch {
            var total = -1L
            nano.download().collect { d ->
                _nanoDownload.value = when (d) {
                    is NanoDownload.Started -> { total = d.totalBytes; NanoDownloadUi.Running(0, total) }
                    is NanoDownload.Progress -> NanoDownloadUi.Running(d.downloadedBytes, total)
                    NanoDownload.Completed -> NanoDownloadUi.Done
                    is NanoDownload.Failed -> NanoDownloadUi.Failed(d.message)
                }
            }
            if (_nanoDownload.value is NanoDownloadUi.Running) _nanoDownload.value = NanoDownloadUi.Done
            refresh()
        }
    }

    // ---- Local model ----

    /** Returns an explanation if the download cannot start, else null. */
    fun startDownload(url: String, wifiOnly: Boolean): String? {
        val u = url.trim()
        if (!u.startsWith("https://")) return "Please enter a link that starts with https://"
        if (!ram.ok) return ram.message
        if (!ModelFiles.isOnline(context)) return "You're offline right now. Connect to the internet and try again."
        if (wifiOnly && !ModelFiles.isOnUnmeteredNetwork(context)) {
            return "You're not on Wi-Fi right now. Connect to Wi-Fi, or turn off \"Wi-Fi only\" to use mobile data."
        }
        ModelDownloader.start(context, u) { file -> onModelReady(file) }
        return null
    }

    fun cancelDownload() = ModelDownloader.cancel()

    fun acknowledgeDownload() {
        ModelDownloader.acknowledge()
        refresh()
    }

    fun isOnWifi(): Boolean = ModelFiles.isOnUnmeteredNetwork(context)

    fun importModel(uri: Uri) {
        if (importJob?.isActive == true) return
        importJob = viewModelScope.launch {
            _importing.value = ImportUi(0, -1)
            try {
                val file = ModelFiles.import(context, uri) { copied, total -> _importing.value = ImportUi(copied, total) }
                onModelReady(file)
                _message.value = "Imported ${file.name}." +
                    if (!file.name.endsWith(".task") && !file.name.endsWith(".bin")) " This app works best with .task model files." else ""
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _message.value = t.message ?: "Could not import that file."
            } finally {
                _importing.value = null
                refresh()
            }
        }
    }

    fun cancelImport() {
        importJob?.cancel()
    }

    private suspend fun onModelReady(file: File) {
        c.prefsStore.update { it.copy(localModelPath = file.absolutePath) }
        local.close()
        local.resetFailure()
        refresh()
    }

    fun useModel(path: String) {
        viewModelScope.launch {
            local.close()
            local.resetFailure()
            c.prefsStore.update { it.copy(localModelPath = path) }
            refresh()
        }
    }

    fun deleteModel(path: String) {
        viewModelScope.launch {
            local.close()
            val ok = ModelFiles.delete(File(path))
            val prefsPath = c.prefsStore.current().localModelPath
            if (prefsPath == path || prefsPath == null) {
                val next = ModelFiles.list(context).firstOrNull()?.absolutePath
                c.prefsStore.update { it.copy(localModelPath = next) }
            }
            _message.value = if (ok) "Model deleted." else "Could not delete that file."
            refresh()
        }
    }
}
