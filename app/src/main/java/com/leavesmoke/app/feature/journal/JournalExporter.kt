package com.leavesmoke.app.feature.journal

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.leavesmoke.app.data.db.JournalEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId

/** Writes export files into cacheDir/exports/ and shares them through the app's FileProvider. */
object ShareFiles {
    fun exportsDir(context: Context): File = File(context.cacheDir, "exports").apply { mkdirs() }

    /** Opens the system share sheet for [file]. Returns false if no app can receive it. */
    fun share(context: Context, file: File, mimeType: String, chooserTitle: String): Boolean {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, chooserTitle).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser); true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

object JournalExporter {

    suspend fun writeText(context: Context, entries: List<JournalEntry>, now: Long = System.currentTimeMillis()): File =
        withContext(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            val file = File(ShareFiles.exportsDir(context), "leave-smoke-journal-${JournalExportFormat.fileStamp(now, zone)}.txt")
            file.writeText(JournalExportFormat.toText(entries, zone, now))
            file
        }

    private data class Placed(val text: String, val paint: Paint, val height: Float, val rule: Boolean = false)

    suspend fun writePdf(context: Context, entries: List<JournalEntry>, now: Long = System.currentTimeMillis()): File =
        withContext(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            val pageW = 595 // A4 at 72 dpi
            val pageH = 842
            val margin = 48f
            val footer = 24f
            val contentW = pageW - margin * 2
            val contentH = pageH - margin * 2 - footer

            fun paint(size: Float, bold: Boolean = false, color: Int = Color.BLACK) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                this.color = color
                typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            }
            val title = paint(20f, bold = true, color = Color.rgb(0x2E, 0x7D, 0x5B))
            val subtitle = paint(10f, color = Color.DKGRAY)
            val heading = paint(13f, bold = true)
            val meta = paint(10f, color = Color.rgb(0x55, 0x55, 0x55))
            val body = paint(11f)
            val rulePaint = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.8f }

            val placed = ArrayList<Placed>()
            for (line in JournalExportFormat.lines(entries, zone, now)) {
                when (line.style) {
                    JournalExportFormat.Style.SPACER -> placed.add(Placed("", body, 8f))
                    JournalExportFormat.Style.RULE -> placed.add(Placed("", rulePaint, 18f, rule = true))
                    else -> {
                        val p = when (line.style) {
                            JournalExportFormat.Style.TITLE -> title
                            JournalExportFormat.Style.SUBTITLE -> subtitle
                            JournalExportFormat.Style.HEADING -> heading
                            JournalExportFormat.Style.META -> meta
                            else -> body
                        }
                        val lh = p.fontSpacing * 1.15f
                        JournalExportFormat.wrap(line.text, contentW) { p.measureText(it) }.forEach { placed.add(Placed(it, p, lh)) }
                    }
                }
            }

            val pages = JournalExportFormat.paginate(placed.map { it.height }, contentH)
            val doc = PdfDocument()
            try {
                pages.forEachIndexed { index, range ->
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create())
                    val canvas = page.canvas
                    var y = margin
                    for (i in range) {
                        val item = placed[i]
                        if (item.rule) {
                            val ry = y + item.height / 2
                            canvas.drawLine(margin, ry, pageW - margin, ry, item.paint)
                        } else if (item.text.isNotEmpty()) {
                            canvas.drawText(item.text, margin, y - item.paint.ascent(), item.paint)
                        }
                        y += item.height
                    }
                    val footerText = "Page ${index + 1} of ${pages.size}"
                    canvas.drawText(footerText, pageW - margin - meta.measureText(footerText), pageH - margin / 2, meta)
                    doc.finishPage(page)
                }
                val file = File(ShareFiles.exportsDir(context), "leave-smoke-journal-${JournalExportFormat.fileStamp(now, zone)}.pdf")
                file.outputStream().use { doc.writeTo(it) }
                file
            } finally {
                doc.close()
            }
        }
}
