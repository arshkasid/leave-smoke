package com.leavesmoke.app.feature.journal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Photo and voice-note storage. Everything lives in filesDir/media/ (never external URIs). */
object JournalMedia {

    fun mediaDir(context: Context): File = File(context.filesDir, "media").apply { mkdirs() }

    /** Resolves a stored photo/voice reference (file:// URI or absolute path) to a file in app storage. */
    fun fileOf(ref: String?): File? {
        if (ref.isNullOrBlank()) return null
        val path = if (ref.startsWith("file:")) Uri.parse(ref).path else if (ref.startsWith("/")) ref else null
        return path?.let { File(it) }
    }

    /** Copies a picked image into app-private storage. Returns the file:// URI string to store. */
    suspend fun importPhoto(context: Context, source: Uri): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val ext = resolver.getType(source)?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "jpg"
        val target = File(mediaDir(context), "photo_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext")
        val input = resolver.openInputStream(source) ?: error("Could not open the selected photo")
        input.use { inp -> target.outputStream().use { out -> inp.copyTo(out) } }
        // Make sure it actually decodes as an image before accepting it.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(target.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            target.delete()
            error("That file does not look like a photo")
        }
        Uri.fromFile(target).toString()
    }

    fun newVoiceFile(context: Context): File =
        File(mediaDir(context), "voice_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.m4a")

    /** Deletes a stored media file, but only if it lives inside filesDir/media/. */
    fun delete(context: Context, ref: String?) {
        val f = fileOf(ref) ?: return
        val dir = mediaDir(context).canonicalPath
        runCatching { if (f.canonicalPath.startsWith(dir)) f.delete() }
    }

    /** Smallest power-of-two sample size that keeps both sides >= [maxPx]. */
    fun sampleSize(width: Int, height: Int, maxPx: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= maxPx && height / (sample * 2) >= maxPx) sample *= 2
        return sample
    }

    /** Decodes a stored photo with sampling and EXIF rotation. Call off the main thread. */
    fun decodeSampled(context: Context, ref: String, maxPx: Int): Bitmap? = runCatching {
        val file = fileOf(ref)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (file != null) BitmapFactory.decodeFile(file.absolutePath, bounds)
        else context.contentResolver.openInputStream(Uri.parse(ref))?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return@runCatching null
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxPx) }
        val bmp = (if (file != null) BitmapFactory.decodeFile(file.absolutePath, opts)
        else context.contentResolver.openInputStream(Uri.parse(ref))?.use { BitmapFactory.decodeStream(it, null, opts) })
            ?: return@runCatching null
        val rotation = file?.let { f ->
            when (ExifInterface(f.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        if (rotation == 0f) bmp
        else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation) }, true)
    }.getOrNull()

    /** Duration of a voice note in milliseconds, or 0 if unknown. Call off the main thread. */
    fun durationMs(ref: String?): Long {
        val f = fileOf(ref) ?: return 0
        if (!f.exists()) return 0
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.absolutePath)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        } catch (_: Exception) {
            0
        } finally {
            runCatching { r.release() }
        }
    }

    fun formatClock(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }
}

/** Loads a down-sampled photo off the main thread. */
@Composable
fun rememberPhoto(ref: String?, maxPx: Int): State<ImageBitmap?> {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(initialValue = null, ref, maxPx) {
        value = if (ref == null) null else withContext(Dispatchers.IO) {
            JournalMedia.decodeSampled(context, ref, maxPx)?.asImageBitmap()
        }
    }
}

/** Thin wrapper around [MediaRecorder] producing AAC in an .m4a container. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    var file: File? = null
        private set

    val isRecording: Boolean get() = recorder != null

    /** Starts recording into a new file in filesDir/media/. [onMaxReached] fires if the limit is hit. */
    fun start(maxDurationMs: Int, onMaxReached: () -> Unit): File {
        stopAndDiscard()
        val out = JournalMedia.newVoiceFile(context)
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setMaxDuration(maxDurationMs)
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onMaxReached()
            }
            r.setOutputFile(out.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            out.delete()
            throw e
        }
        recorder = r
        file = out
        return out
    }

    /** Stops recording. Returns the file, or null if the recording was too short to be valid. */
    fun stop(): File? {
        val r = recorder ?: return null
        recorder = null
        val f = file
        file = null
        val ok = try {
            r.stop(); true
        } catch (_: RuntimeException) {
            false
        } finally {
            r.release()
        }
        if (!ok) { f?.delete(); return null }
        return f
    }

    fun stopAndDiscard() {
        val r = recorder ?: return
        recorder = null
        runCatching { r.stop() }
        r.release()
        file?.delete()
        file = null
    }
}

/** Plays one voice note at a time. */
class VoicePlayer {
    private var player: MediaPlayer? = null

    fun play(path: String, onDone: () -> Unit) {
        stop()
        val p = MediaPlayer()
        try {
            p.setDataSource(path)
            p.setOnCompletionListener { stop(); onDone() }
            p.prepare()
            p.start()
            player = p
        } catch (e: Exception) {
            p.release()
            throw e
        }
    }

    val positionMs: Long get() = runCatching { player?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)

    fun stop() {
        val p = player ?: return
        player = null
        runCatching { if (p.isPlaying) p.stop() }
        p.release()
    }
}
