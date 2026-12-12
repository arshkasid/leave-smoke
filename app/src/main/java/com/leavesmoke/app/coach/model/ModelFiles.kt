package com.leavesmoke.app.coach.model

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/** A suggested downloadable model (ungated, from the litert-community org on Hugging Face). */
data class ModelPreset(val title: String, val url: String, val approxBytes: Long, val note: String)

object ModelPresets {
    val QWEN_0_5B = ModelPreset(
        title = "Qwen2.5 0.5B Instruct",
        url = "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
        approxBytes = 546_660_344L,
        note = "Recommended. About 550 MB, quick replies.",
    )
    val QWEN_1_5B = ModelPreset(
        title = "Qwen2.5 1.5B Instruct",
        url = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
        approxBytes = 1_597_913_616L,
        note = "About 1.6 GB. Smarter, but slower and needs more memory.",
    )
    val all = listOf(QWEN_0_5B, QWEN_1_5B)
    val DEFAULT = QWEN_0_5B
}

/** Model files in app-private storage (`filesDir/models/`). */
object ModelFiles {
    private const val PART_SUFFIX = ".part"
    const val MIN_MODEL_BYTES = 1_000_000L

    fun dir(context: Context): File = File(context.filesDir, "models").apply { mkdirs() }

    fun list(context: Context): List<File> =
        dir(context).listFiles()?.filter { it.isFile && !it.name.endsWith(PART_SUFFIX) }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    /** The preferred path if it still exists, else the newest model file, else null. */
    fun resolveModelPath(context: Context, preferred: String?): String? {
        preferred?.let { val f = File(it); if (f.isFile && f.length() > 0) return f.absolutePath }
        return list(context).firstOrNull()?.absolutePath
    }

    fun delete(file: File): Boolean = file.delete()

    fun sanitizeFileName(name: String?): String {
        val cleaned = name.orEmpty().substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.', '_')
        val base = cleaned.ifEmpty { "model" }.take(120)
        return if ('.' in base) base else "$base.task"
    }

    fun fileNameFromUrl(url: String): String =
        sanitizeFileName(url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/'))

    fun freeBytes(context: Context): Long = try { StatFs(context.filesDir.absolutePath).availableBytes } catch (t: Throwable) { Long.MAX_VALUE }

    /** True on Wi-Fi, Ethernet or any other unmetered connection. */
    fun isOnUnmeteredNetwork(context: Context): Boolean = try {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && (
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            )
    } catch (t: Throwable) {
        false
    }

    fun isOnline(context: Context): Boolean = try {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (t: Throwable) {
        false
    }

    /** Copies a user-picked file (ACTION_OPEN_DOCUMENT) into the models folder. */
    suspend fun import(context: Context, uri: Uri, onProgress: (copied: Long, total: Long) -> Unit): File =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            var name: String? = null
            var size = -1L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
            if (size > 0 && size + 100_000_000L > freeBytes(context)) throw IOException("Not enough free storage for this file.")
            val target = File(dir(context), sanitizeFileName(name))
            val part = File(target.path + PART_SUFFIX)
            try {
                val input = resolver.openInputStream(uri) ?: throw IOException("Could not open the file.")
                input.use { ins ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(256 * 1024)
                        var copied = 0L
                        var lastReport = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = ins.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            copied += n
                            if (copied - lastReport > 4_000_000) { lastReport = copied; onProgress(copied, size) }
                        }
                        onProgress(copied, size)
                    }
                }
                if (part.length() < MIN_MODEL_BYTES) throw IOException("That file is too small to be a model.")
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) throw IOException("Could not save the model file.")
                target
            } finally {
                if (part.exists()) part.delete()
            }
        }
}

/** State of the in-app model download. */
sealed interface DownloadState {
    data object Idle : DownloadState
    data class Running(val fileName: String, val downloaded: Long, val total: Long) : DownloadState {
        val fraction: Float? get() = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else null
    }
    data class Done(val path: String) : DownloadState
    data class Failed(val message: String) : DownloadState
    data object Cancelled : DownloadState
}

/**
 * Downloads a model file over HTTPS into `filesDir/models/`. Lives at process level so the download
 * continues if the user leaves the Settings screen. Only the model is downloaded; nothing is sent.
 */
object ModelDownloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state.asStateFlow()
    private var job: Job? = null

    val isRunning: Boolean get() = _state.value is DownloadState.Running

    fun start(context: Context, url: String, onComplete: suspend (File) -> Unit) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        val fileName = ModelFiles.fileNameFromUrl(url)
        _state.value = DownloadState.Running(fileName, 0, -1)
        job = scope.launch {
            val target = File(ModelFiles.dir(app), fileName)
            val part = File(target.path + ".part")
            var conn: HttpURLConnection? = null
            try {
                val parsed = URL(url.trim())
                if (parsed.protocol != "https") throw IOException("Please use an https:// link.")
                conn = (parsed.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "LeaveSmoke-Android")
                }
                val code = conn.responseCode
                if (code == 401 || code == 403) throw IOException("This model needs a login to download. Try another link.")
                if (code !in 200..299) throw IOException("The server answered with error $code.")
                val total = conn.contentLengthLong
                if (total > 0 && total + 200_000_000L > ModelFiles.freeBytes(app)) {
                    throw IOException("Not enough free storage. This model needs about ${formatBytes(total)}.")
                }
                _state.value = DownloadState.Running(fileName, 0, total)
                conn.inputStream.use { ins ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(256 * 1024)
                        var done = 0L
                        var lastEmit = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = ins.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmit > 250) {
                                lastEmit = now
                                _state.value = DownloadState.Running(fileName, done, total)
                            }
                        }
                        if (total > 0 && done < total) throw IOException("The download was interrupted. Please try again.")
                    }
                }
                if (part.length() < ModelFiles.MIN_MODEL_BYTES) throw IOException("The downloaded file is too small to be a model.")
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) throw IOException("Could not save the model file.")
                onComplete(target)
                _state.value = DownloadState.Done(target.absolutePath)
            } catch (e: kotlinx.coroutines.CancellationException) {
                part.delete()
                _state.value = DownloadState.Cancelled
            } catch (t: Throwable) {
                part.delete()
                _state.value = DownloadState.Failed(friendly(t))
            } finally {
                try { conn?.disconnect() } catch (_: Throwable) {}
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    /** Clears a finished/failed state so the UI goes back to idle. */
    fun acknowledge() {
        if (_state.value !is DownloadState.Running) _state.value = DownloadState.Idle
    }

    private fun friendly(t: Throwable): String = when (t) {
        is java.net.UnknownHostException -> "Couldn't reach the server. Check your internet connection."
        is java.net.SocketTimeoutException -> "The connection timed out. Please try again."
        is java.net.MalformedURLException -> "That doesn't look like a valid link."
        is IOException -> t.message ?: "The download failed. Please try again."
        else -> "The download failed. Please try again."
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> String.format(java.util.Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
        bytes >= 1_000_000L -> "${bytes / 1_000_000} MB"
        else -> "${(bytes / 1000).coerceAtLeast(1)} KB"
    }
}
