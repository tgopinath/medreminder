package com.gopinath.medreminder.data.repo

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.gopinath.medreminder.domain.DoctorReportModel
import com.gopinath.medreminder.domain.ReportTable
import java.io.OutputStream

/** Draws a [DoctorReportModel] onto A4 pages with Android's PdfDocument. Text only, no images. */
object DoctorReportPdf {
    private const val PAGE_W = 595 // A4 in PostScript points
    private const val PAGE_H = 842
    private const val MARGIN = 40f
    private const val FOOTER_H = 28f

    fun write(model: DoctorReportModel, out: OutputStream) {
        val doc = PdfDocument()
        try {
            Writer(doc, model.footer).apply {
                title(model.title)
                model.subtitle.forEach { line(it, muted) }
                space(10f)
                model.sections.forEach { s ->
                    heading(s.heading)
                    s.lines.forEach { paragraph(it) }
                    s.table?.let { space(4f); table(it) }
                    space(12f)
                }
                finish()
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    private class Writer(private val doc: PdfDocument, private val footer: String) {
        private val brand = Color.rgb(0x23, 0x7C, 0x70)
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = Color.rgb(0x17, 0x2B, 0x28) }
        val bold = Paint(body).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val muted = Paint(body).apply { color = Color.rgb(0x5E, 0x6E, 0x69); textSize = 9f }
        private val titlePaint = Paint(bold).apply { textSize = 20f; color = brand }
        private val headPaint = Paint(bold).apply { textSize = 13f; color = brand }
        private val rule = Paint().apply { color = Color.rgb(0xC9, 0xD3, 0xD0); strokeWidth = 0.6f }
        private val shade = Paint().apply { color = Color.rgb(0xED, 0xF4, 0xF2) }

        private var pageNo = 0
        private var page: PdfDocument.Page? = null
        private lateinit var canvas: Canvas
        private var y = 0f
        private val width = PAGE_W - 2 * MARGIN

        init { newPage() }

        private fun newPage() {
            page?.let { endPage(it) }
            pageNo++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
            page = p
            canvas = p.canvas
            y = MARGIN
        }

        private fun endPage(p: PdfDocument.Page) {
            val c = p.canvas
            c.drawLine(MARGIN, PAGE_H - FOOTER_H - 6, PAGE_W - MARGIN, PAGE_H - FOOTER_H - 6, rule)
            c.drawText(footer, MARGIN, PAGE_H - FOOTER_H + 8, muted)
            val n = "Page $pageNo"
            c.drawText(n, PAGE_W - MARGIN - muted.measureText(n), PAGE_H - FOOTER_H + 8, muted)
            doc.finishPage(p)
        }

        fun finish() { page?.let { endPage(it) }; page = null }

        private fun ensure(h: Float) { if (y + h > PAGE_H - MARGIN - FOOTER_H) newPage() }

        fun space(h: Float) { y += h }

        fun title(t: String) { ensure(30f); y += 20f; canvas.drawText(t, MARGIN, y, titlePaint); y += 8f }

        fun heading(t: String) {
            ensure(40f)
            y += 14f
            canvas.drawText(t, MARGIN, y, headPaint)
            y += 5f
            canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, rule)
            y += 4f
        }

        fun line(t: String, paint: Paint = body) { ensure(14f); y += 13f; canvas.drawText(t, MARGIN, y, paint) }

        fun paragraph(t: String) = wrap(t, width, body).forEach { line(it) }

        fun table(t: ReportTable) {
            val total = t.weights.sum()
            val widths = t.weights.map { it / total * width }
            val pad = 4f
            fun rowHeight(cells: List<String>, paint: Paint) =
                cells.mapIndexed { i, c -> wrap(c, widths[i] - 2 * pad, paint).size }.maxOrNull()!!.coerceAtLeast(1) * 12f + 6f
            fun drawRow(cells: List<String>, paint: Paint, fill: Paint?) {
                val h = rowHeight(cells, paint)
                if (fill != null) canvas.drawRect(MARGIN, y, PAGE_W - MARGIN, y + h, fill)
                var x = MARGIN
                cells.forEachIndexed { i, c ->
                    wrap(c, widths[i] - 2 * pad, paint).forEachIndexed { li, l -> canvas.drawText(l, x + pad, y + 13f + li * 12f, paint) }
                    x += widths[i]
                }
                y += h
                canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, rule)
            }
            ensure(rowHeight(t.columns, bold) + 20f)
            drawRow(t.columns, bold, shade)
            t.rows.forEach { r ->
                val h = rowHeight(r, body)
                if (y + h > PAGE_H - MARGIN - FOOTER_H) { newPage(); drawRow(t.columns, bold, shade) }
                drawRow(r, body, null)
            }
        }

        /** Greedy word wrap; very long words are cut to fit. */
        private fun wrap(text: String, max: Float, paint: Paint): List<String> {
            if (text.isEmpty()) return listOf("")
            val out = mutableListOf<String>()
            var cur = ""
            for (word in text.split(' ')) {
                val candidate = if (cur.isEmpty()) word else "$cur $word"
                if (paint.measureText(candidate) <= max) { cur = candidate; continue }
                if (cur.isNotEmpty()) out += cur
                var w = word
                while (paint.measureText(w) > max && w.length > 1) {
                    val n = paint.breakText(w, true, max, null).coerceAtLeast(1)
                    out += w.substring(0, n)
                    w = w.substring(n)
                }
                cur = w
            }
            if (cur.isNotEmpty()) out += cur
            return out
        }
    }
}
