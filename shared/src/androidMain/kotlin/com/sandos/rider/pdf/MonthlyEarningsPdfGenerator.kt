package com.sandos.rider.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.sandos.rider.shared.R
import com.sandos.rider.data.api.MonthlyStatement
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.util.Format
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Draws the statement onto an A4 PdfDocument page and exposes it through the statements FileProvider. */
class MonthlyEarningsPdfGenerator(private val context: Context) : StatementExporter {

    override suspend fun export(statement: MonthlyStatement, lang: Lang): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val problems = StatementPdfContent.validate(statement)
                if (problems.isNotEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException(problems.joinToString("; ")))
                }
                val dir = File(context.cacheDir, "statements").also { it.mkdirs() }
                val target = File(dir, StatementPdfContent.fileName(statement))
                val tmp = File(dir, target.name + ".tmp")
                val doc = PdfDocument()
                try {
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
                    draw(page.canvas, statement, lang)
                    doc.finishPage(page)
                    FileOutputStream(tmp).use { doc.writeTo(it) }
                } finally {
                    doc.close()
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                target.setLastModified(System.currentTimeMillis())
                prune(dir)
                Result.success(
                    FileProvider.getUriForFile(context, context.packageName + ".statements", target).toString(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    private fun prune(dir: File) {
        val files = dir.listFiles() ?: return
        files.filter { it.name.endsWith(".tmp") }.forEach { it.delete() }
        files.filter { it.name.endsWith(".pdf") }
            .sortedByDescending { it.lastModified() }
            .drop(KEEP_FILES)
            .forEach { it.delete() }
    }

    private fun font(res: Int): Typeface =
        try { ResourcesCompat.getFont(context, res) } catch (_: Throwable) { null } ?: Typeface.DEFAULT

    private fun draw(canvas: Canvas, s: MonthlyStatement, lang: Lang) {
        val bold = font(R.font.plus_jakarta_sans_bold)
        val regular = font(R.font.plus_jakarta_sans_regular)
        val ember = Color.rgb(0xE8, 0x50, 0x1A)
        val ink = Color.rgb(0x1B, 0x17, 0x14)
        val muted = Color.rgb(0x6B, 0x62, 0x59)
        val hair = Color.rgb(0xDD, 0xD6, 0xCE)

        fun paint(tf: Typeface, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT, tnum: Boolean = false) =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf; textSize = size; this.color = color; textAlign = align
                if (tnum) fontFeatureSettings = "tnum"
            }

        // Header band
        canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 112f, Paint().apply { color = ember })
        canvas.drawText("Sandos Rider", MARGIN, 52f, paint(bold, 26f, Color.WHITE))
        val titleEn = RiderStrings.get(Lang.EN, S.STATEMENT_TITLE)
        canvas.drawText(titleEn, MARGIN, 76f, paint(regular, 13f, Color.WHITE))
        if (lang == Lang.TA) {
            canvas.drawText(RiderStrings.get(Lang.TA, S.STATEMENT_TITLE), MARGIN, 96f, paint(regular, 12f, Color.WHITE))
        }

        val rows = StatementPdfContent.rows(s, lang)
        val info = rows.take(StatementPdfContent.INFO_ROWS)
        val table = rows.drop(StatementPdfContent.INFO_ROWS)
        val labelPaint = paint(regular, 12f, muted)
        val valuePaint = paint(bold, 12f, ink, Paint.Align.RIGHT, tnum = true)
        val valueMax = CONTENT_W * 0.6f

        // Rider / month block
        var y = 152f
        info.forEach { r ->
            canvas.drawText(r.label, MARGIN, y, labelPaint)
            val v = TextUtils.ellipsize(r.value, TextPaint(valuePaint), valueMax, TextUtils.TruncateAt.END).toString()
            canvas.drawText(v, PAGE_W - MARGIN, y, valuePaint)
            y += 22f
        }
        y += 4f
        val hairPaint = Paint().apply { color = hair; strokeWidth = 0.6f }
        canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, hairPaint)
        y += 26f

        // Table
        table.forEach { r ->
            if (r.emphasis) {
                canvas.drawRect(MARGIN, y - 20f, PAGE_W - MARGIN, y + 10f, Paint().apply { color = Color.rgb(0xFB, 0xE9, 0xDF) })
                canvas.drawText(r.label, MARGIN + 8f, y, paint(bold, 14f, ink))
                canvas.drawText(r.value, PAGE_W - MARGIN - 8f, y, paint(bold, 15f, ember, Paint.Align.RIGHT, tnum = true))
            } else {
                canvas.drawText(r.label, MARGIN + 8f, y, labelPaint)
                canvas.drawText(r.value, PAGE_W - MARGIN - 8f, y, valuePaint)
            }
            y += 14f
            canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, hairPaint)
            y += 20f
        }

        // Footer
        val gen = SimpleDateFormat("d MMM yyyy", Locale.US)
            .format(Date(if (s.generatedAtEpochMs > 0) s.generatedAtEpochMs else System.currentTimeMillis()))
        val fp = paint(regular, 9.5f, muted, Paint.Align.CENTER)
        val cx = PAGE_W / 2f
        canvas.drawLine(MARGIN, 770f, PAGE_W - MARGIN, 770f, hairPaint)
        canvas.drawText(
            "Sandos Partner Earnings Statement · Generated $gen · System-generated, no signature required",
            cx, 790f, fp,
        )
        if (lang == Lang.TA) {
            canvas.drawText(
                "Sandos Partner வருமான அறிக்கை · உருவாக்கிய தேதி $gen · கணினி உருவாக்கியது, கையெழுத்து தேவையில்லை",
                cx, 806f, fp,
            )
        }
    }

    private fun TextPaint(p: Paint) = android.text.TextPaint(p)

    private companion object {
        const val PAGE_W = 595
        const val PAGE_H = 842
        const val MARGIN = 40f
        const val CONTENT_W = PAGE_W - 2 * MARGIN
        const val KEEP_FILES = 5
    }
}
