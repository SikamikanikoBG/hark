package io.github.sikamikanikobg.hark.report

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.graphics.withTranslation
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.data.Factor
import io.github.sikamikanikobg.hark.data.Night
import io.github.sikamikanikobg.hark.data.short
import io.github.sikamikanikobg.hark.ui.hm
import io.github.sikamikanikobg.hark.ui.label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object Reports {
    private suspend fun share(ctx: Context, name: String, mime: String, write: (File) -> Unit) {
        val file = withContext(Dispatchers.IO) { File(File(ctx.cacheDir, "reports").apply { mkdirs() }, name).also(write) }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        withContext(Dispatchers.Main) {
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    suspend fun shareCsv(ctx: Context, nights: List<Night>) = share(ctx, "hark.csv", "text/csv") { it.writeText(csv(nights)) }

    fun csv(nights: List<Night>): String = buildString {
        append("day,recorded_min,snore_min,light_min,loud_min,very_loud_min,snore_pct,score,peak_db,pauses,longest_pause_s,coughs,talks,feeling,factors,note\n")
        nights.sortedBy { it.startMs }.forEach { n ->
            fun q(s: String) = "\"" + (if (s.firstOrNull() in listOf('=', '+', '-', '@')) "'" else "") + s.replace("\"", "\"\"") + "\""
            append(listOf(n.day, n.recordedMs / 60_000, n.snoreMs / 60_000, n.lightMs / 60_000, n.loudMs / 60_000, n.veryLoudMs / 60_000, Math.round(n.share * 100), n.score, Math.round(n.peakDb), n.pauses, n.longestPauseMs / 1000, n.coughs, n.talks, n.feeling ?: "", q(n.factorList.joinToString(" ")), q(n.note)).joinToString(","))
            append('\n')
        }
    }

    suspend fun sharePdf(ctx: Context, all: List<Night>) = share(ctx, "hark-report.pdf", "application/pdf") { f -> f.outputStream().use { pdf(ctx, all.filter { !it.short }.ifEmpty { all }.take(30).reversed()).apply { writeTo(it) }.close() } }

    private const val W = 595
    private const val HGT = 842
    private const val M = 42f

    fun pdf(ctx: Context, nights: List<Night>): PdfDocument {
        val doc = PdfDocument()
        val res = ctx.resources
        val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(res.configuration.locales[0])
        fun paint(size: Float, bold: Boolean = false, color: Int = Color.BLACK) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
        val grey = Color.rgb(95, 90, 85)
        var no = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(W, HGT, no).create())
        var c: Canvas = page.canvas
        var y = M + 14
        fun para(text: String, p: TextPaint) {
            val l = StaticLayout.Builder.obtain(text, 0, text.length, p, (W - 2 * M).toInt()).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            c.withTranslation(M, y) { l.draw(this) }
            y += l.height
        }
        c.drawText(res.getString(R.string.rep_title), M, y, paint(20f, true)); y += 18
        c.drawText(res.getString(R.string.rep_period, date.format(nights.first().day), date.format(nights.last().day), nights.size), M, y, paint(10.5f, color = grey)); y += 26

        c.drawText(res.getString(R.string.per_night), M, y, paint(10.5f, true)); y += 16
        fun avg(f: (Night) -> Number) = nights.map { f(it).toDouble() }.average()
        val figures = listOf(
            res.getString(R.string.avg_score) to "${Math.round(avg { it.score })}",
            res.getString(R.string.avg_snoring) to "${res.hm(avg { it.snoreMs }.toLong())} (${Math.round(avg { it.share } * 100)}%)",
            res.getString(R.string.avg_pauses) to String.format(res.configuration.locales[0], "%.1f", avg { it.pauses }),
            res.getString(R.string.loudest) to "${Math.round(nights.maxOf { it.peakDb })} dB",
        )
        val col = (W - 2 * M) / figures.size
        figures.forEachIndexed { i, (k, v) -> c.drawText(k, M + i * col, y, paint(9f, color = grey)); c.drawText(v, M + i * col, y + 17, paint(14f, true)) }
        y += 40

        c.drawText(res.getString(R.string.trend_score), M, y, paint(10.5f, true)); y += 8
        val top = maxOf(20, nights.maxOf { it.score }).let { (it + 19) / 20 * 20 }
        val h = 90f; val left = M + 20; val slot = (W - M - left) / nights.size
        for (v in listOf(0, top / 2, top)) {
            val ly = y + h - h * v / top
            c.drawLine(left, ly, W - M, ly, Paint().apply { color = Color.rgb(222, 218, 212); strokeWidth = 0.6f })
            c.drawText("$v", M, ly + 3, paint(8f, color = grey))
        }
        nights.forEachIndexed { i, n -> val w = minOf(slot - 2, 16f); val x = left + i * slot + (slot - w) / 2; c.drawRect(x, y + h - maxOf(1f, h * n.score / top), x + w, y + h, Paint().apply { color = Color.rgb(178, 98, 20) }) }
        y += h + 24

        val cols = listOf(R.string.rep_night to 0f, R.string.score to 78f, R.string.recorded to 150f, R.string.snoring to 208f, R.string.loudest to 290f, R.string.pause to 350f, R.string.rep_marks to 392f)
        fun head() { cols.forEach { (s, x) -> c.drawText(res.getString(s).let { if (s == R.string.score) it.substringBefore(' ').take(11) else it }, M + x, y, paint(8f, true, grey)) }; y += 14 }
        head()
        nights.forEach { n ->
            if (y > HGT - M - 20) { doc.finishPage(page); page = doc.startPage(PdfDocument.PageInfo.Builder(W, HGT, ++no).create()); c = page.canvas; y = M + 14; head() }
            val marks = n.factorList.mapNotNull { Factor.of(it)?.let { f -> res.getString(f.label) } }.joinToString(", ")
            listOf(
                date.format(n.day), "${n.score}", res.hm(n.recordedMs), "${res.hm(n.snoreMs)} (${Math.round(n.share * 100)}%)", "${Math.round(n.peakDb)} dB",
                if (n.pauses == 0) "0" else "${n.pauses} (${n.longestPauseMs / 1000}s)", android.text.TextUtils.ellipsize(marks, paint(8.5f), W - M - M - 392f, android.text.TextUtils.TruncateAt.END).toString(),
            ).forEachIndexed { i, t -> c.drawText(t, M + cols[i].second, y, paint(8.5f)) }
            y += 14
        }
        y += 10
        if (y > HGT - M - 80) { doc.finishPage(page); page = doc.startPage(PdfDocument.PageInfo.Builder(W, HGT, ++no).create()); c = page.canvas; y = M }
        para(res.getString(R.string.rep_about), paint(8.5f, color = grey))
        doc.finishPage(page)
        return doc
    }
}
