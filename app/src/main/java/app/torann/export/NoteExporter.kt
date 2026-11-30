package app.torann.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import app.torann.data.Annotation
import app.torann.data.TorannDatabase
import app.torann.ui.notes.QuickTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** Queries notes, builds the CSV, writes it to cache/exports and returns a shareable Uri. */
object NoteExporter {

    const val WINDOW_MINUTES = 5

    /** [tag] null = all notes; otherwise only notes carrying that tag id. */
    suspend fun filter(ctx: Context, since: Long, tag: String?): List<Annotation> = withContext(Dispatchers.IO) {
        TorannDatabase.getInstance(ctx).annotationDao().listSince(since)
            .filter { tag == null || tag in it.tagList }
    }

    suspend fun export(
        ctx: Context, notes: List<Annotation>, includeWindow: Boolean, tag: String?
    ): Uri = withContext(Dispatchers.IO) {
        val dao = TorannDatabase.getInstance(ctx).noiseMeasurementDao()
        val windowMs = WINDOW_MINUTES * 60_000L
        val rows = notes.map { n ->
            ExportRow(
                timestamp = n.timestamp,
                tagIds = n.tagList,
                tagLabels = n.tagList.map { QuickTag.label(it) },
                text = n.text,
                levelAtNote = n.decibelLevel,
                latitude = n.latitude,
                longitude = n.longitude,
                window = if (includeWindow)
                    NoteCsv.window(dao.levelsBetween(n.timestamp - windowMs, n.timestamp + windowMs))
                else null
            )
        }
        val csv = NoteCsv.build(rows, includeWindow, WINDOW_MINUTES, ZoneId.systemDefault())

        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // keep only the latest export
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val tagPart = tag?.let { "-" + it.removePrefix(QuickTag.CUSTOM_PREFIX).lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-') }.orEmpty()
        val file = File(dir, "torann-notes$tagPart-$stamp.csv")
        // UTF-8 BOM so Excel shows accents/emoji correctly.
        file.writeBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + csv.toByteArray(Charsets.UTF_8))
        FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
    }

    fun shareIntent(uri: Uri, subject: String): Intent =
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            subject
        )
}
