package nz.volunteer.mowroute.ui.summary

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import nz.volunteer.mowroute.parser.delivery.DeliveryOutcome
import nz.volunteer.mowroute.parser.delivery.SummaryRow
import nz.volunteer.mowroute.parser.route.Polyline as RoutePolyline

/**
 * Writes the run report as an A4 PDF in app-private storage. The map is drawn from the stored coordinates,
 * so nothing is sent to Google or any other service. The file holds client IDs and addresses, like the screen.
 */
object RunReportPdf {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 40f
    private const val MAP_H = 250f
    private const val MAP_MAX_H = 330f

    fun write(context: Context, ui: SummaryUiState, fileName: String, mapImage: Bitmap? = null): File {
        val dir = File(context.filesDir, "reports").apply { mkdirs() }
        val file = File(dir, fileName)
        val doc = PdfDocument()
        val pen = Pen(doc)
        pen.header(ui)
        pen.timing(ui)
        if (ui.mapStops.isNotEmpty()) pen.map(ui, mapImage)
        pen.table(ui.rows)
        pen.finish()
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    private fun outcomeColor(outcome: DeliveryOutcome?): Int = Color.parseColor(
        when (outcome) {
            DeliveryOutcome.DELIVERED -> "#1E7E34"
            DeliveryOutcome.NO_ANSWER -> "#D97706"
            DeliveryOutcome.FAILED -> "#B91C1C"
            DeliveryOutcome.SKIPPED -> "#6B7280"
            null -> "#1D4ED8"
        },
    )

    private fun text(size: Float, bold: Boolean = false, color: Int = Color.BLACK, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            this.color = color
            textAlign = align
        }

    /** Shortens [value] with an ellipsis so it fits in [maxWidth]. */
    private fun fit(value: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(value) <= maxWidth) return value
        var end = value.length
        while (end > 1 && paint.measureText(value, 0, end) + paint.measureText("…") > maxWidth) end--
        return value.substring(0, end) + "…"
    }

    private class Pen(private val doc: PdfDocument) {
        private var pageNo = 0
        private var page: PdfDocument.Page? = null
        private lateinit var canvas: Canvas
        private var y = MARGIN
        private val grey = Color.parseColor("#4B5563")
        private val titlePaint = text(20f, bold = true)
        private val headingPaint = text(12f, bold = true)
        private val bodyPaint = text(10.5f)
        private val smallPaint = text(9f)
        private val smallBold = text(9f, bold = true)
        private val mutedPaint = text(9f, color = grey)
        private val rightPaint = text(10.5f, bold = true, align = Paint.Align.RIGHT)

        init {
            newPage()
        }

        private fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create()
            val next = doc.startPage(info)
            page = next
            canvas = next.canvas
            y = MARGIN
        }

        private fun ensure(height: Float) {
            if (y + height > PAGE_H - MARGIN) newPage()
        }

        fun finish() {
            page?.let { doc.finishPage(it) }
            page = null
        }

        fun header(ui: SummaryUiState) {
            canvas.drawText("Run report", MARGIN, y + 18f, titlePaint)
            y += 30f
            val line = listOfNotNull(ui.routeTitle, ui.sheetDate).joinToString(" · ").ifBlank { "Route not read" }
            canvas.drawText(line, MARGIN, y + 10f, bodyPaint)
            y += 26f
            val tally = ui.tally.filterValues { it > 0 }.entries.joinToString("   ") { "${it.key}: ${it.value}" }
            if (tally.isNotEmpty()) {
                canvas.drawText(tally, MARGIN, y + 10f, bodyPaint)
                y += 20f
            }
            ui.maxMealOutMinutes?.let { mins ->
                val late = mins > ui.mealWarningMinutes
                canvas.drawText(
                    "Max meal out: $mins min" + if (late) " (over ${ui.mealWarningMinutes} min)" else "",
                    MARGIN, y + 10f, if (late) text(10.5f, bold = true, color = Color.parseColor("#B91C1C")) else bodyPaint,
                )
                y += 20f
            }
            y += 6f
        }

        fun timing(ui: SummaryUiState) {
            ensure(120f)
            canvas.drawText("Timing", MARGIN, y + 12f, headingPaint)
            y += 22f
            val rows = listOf(
                "Picked up at hub" to (ui.pickedUpTime ?: "-"),
                "Last drop-off" to (ui.lastDropTime ?: "-"),
                "Total, pickup to last drop" to (ui.totalMinutes?.let { "$it min" } ?: "-"),
                "Average per drop, from pickup" to (ui.averageFromPickupMinutes?.let { "$it min" } ?: "-"),
                "Longest gap between drops" to (ui.longestGapMinutes?.let { "$it min" } ?: "-"),
            )
            rows.forEach { (label, value) ->
                canvas.drawText(label, MARGIN, y + 10f, bodyPaint)
                canvas.drawText(value, PAGE_W - MARGIN, y + 10f, rightPaint)
                y += 16f
            }
            y += 14f
        }

        /** Draws the map picture captured from the screen, or a drawn route if no picture was captured. */
        fun map(ui: SummaryUiState, image: Bitmap?) {
            if (image != null) {
                val scale = min((PAGE_W - 2 * MARGIN) / image.width, MAP_MAX_H / image.height)
                val w = image.width * scale
                val h = image.height * scale
                ensure(h + 40f)
                canvas.drawText("Route map", MARGIN, y + 12f, headingPaint)
                y += 20f
                canvas.drawBitmap(image, null, RectF(MARGIN, y, MARGIN + w, y + h), null)
                y += h + 12f
            } else {
                ensure(MAP_H + 40f)
                canvas.drawText("Route map", MARGIN, y + 12f, headingPaint)
                y += 20f
                drawRoute(ui)
            }
            canvas.drawText(
                "Blue: to do · green: delivered · amber: no answer · red: could not deliver · grey: skipped",
                MARGIN, y + 8f, mutedPaint,
            )
            y += 22f
        }

        private fun drawRoute(ui: SummaryUiState) {
            val rect = RectF(MARGIN, y, PAGE_W - MARGIN, y + MAP_H)
            canvas.drawRect(rect, Paint().apply { color = Color.parseColor("#F3F4F6") })
            val route = ui.routeLine?.let { RoutePolyline.decode(it) }.orEmpty()
            val depot = ui.depot
            val all = buildList {
                depot?.let { add(it.first to it.second) }
                ui.mapStops.forEach { add(it.lat to it.lng) }
                route.forEach { add(it.lat to it.lng) }
            }
            val project = projector(all, rect)
            if (route.size > 1) {
                val path = Path()
                route.forEachIndexed { i, p ->
                    val pt = project(p.lat, p.lng)
                    if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                }
                canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#111827")
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                })
            }
            depot?.let { (lat, lng) ->
                val c = project(lat, lng)
                canvas.drawRect(c.x - 8f, c.y - 8f, c.x + 8f, c.y + 8f, Paint().apply { color = Color.parseColor("#1E7E34") })
                canvas.drawText("D", c.x, c.y + 3.5f, text(9f, bold = true, color = Color.WHITE, align = Paint.Align.CENTER))
            }
            val markerText = text(9f, bold = true, color = Color.WHITE, align = Paint.Align.CENTER)
            ui.mapStops.forEach { stop ->
                val c = project(stop.lat, stop.lng)
                canvas.drawCircle(c.x, c.y, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = outcomeColor(stop.outcome) })
                canvas.drawText(stop.number.toString(), c.x, c.y + 3.5f, markerText)
            }
            y += MAP_H + 12f
        }

        /** Fits points into [rect] keeping east-west distances in proportion to north-south ones. */
        private fun projector(points: List<Pair<Double, Double>>, rect: RectF): (Double, Double) -> PointF {
            if (points.isEmpty()) return { _, _ -> PointF(rect.centerX(), rect.centerY()) }
            val kx = cos(Math.toRadians(points.map { it.first }.average()))
            val xs = points.map { it.second * kx }
            val ys = points.map { it.first }
            val minX = xs.min()
            val minY = ys.min()
            val spanX = max(xs.max() - minX, 1e-6)
            val spanY = max(ys.max() - minY, 1e-6)
            val pad = 24f
            val innerW = rect.width() - 2 * pad
            val innerH = rect.height() - 2 * pad
            val scale = min(innerW / spanX, innerH / spanY)
            val offX = (innerW - spanX * scale) / 2
            val offY = (innerH - spanY * scale) / 2
            return { lat, lng ->
                PointF(
                    (rect.left + pad + offX + (lng * kx - minX) * scale).toFloat(),
                    (rect.top + pad + offY + (ys.max() - lat) * scale).toFloat(),
                )
            }
        }

        fun table(rows: List<SummaryRow>) {
            ensure(40f)
            canvas.drawText("Stops", MARGIN, y + 12f, headingPaint)
            y += 22f
            val cols = Columns()
            drawRow(cols, "#", "Address", "Outcome", "Drop", "From pickup", "Since last", "Meal out", smallBold)
            y += 18f
            rows.forEach { row ->
                ensure(18f)
                val meal = row.mealOutMinutes?.let { "$it min" + if (row.mealLate) " (late)" else "" } ?: "-"
                drawRow(
                    cols,
                    row.number.toString(),
                    row.address,
                    row.outcome?.label ?: "To do",
                    row.recordedAtTime ?: "-",
                    row.fromPickupMinutes?.let { "$it min" } ?: "-",
                    row.sincePreviousMinutes?.let { "+$it" } ?: "-",
                    meal,
                    smallPaint,
                    late = row.mealLate,
                )
                y += 18f
            }
        }

        private class Columns {
            val number = MARGIN
            val address = MARGIN + 22f
            val outcome = 262f
            val drop = 352f
            val fromPickup = 396f
            val since = 456f
            val meal = 500f
            val addressWidth = 262f - 62f - 8f
        }

        private fun drawRow(
            c: Columns,
            number: String,
            address: String,
            outcome: String,
            drop: String,
            fromPickup: String,
            since: String,
            meal: String,
            paint: Paint,
            late: Boolean = false,
        ) {
            val lateColor = Color.parseColor("#B91C1C")
            canvas.drawText(number, c.number, y + 11f, paint)
            canvas.drawText(fit(address, paint, c.addressWidth), c.address, y + 11f, paint)
            canvas.drawText(fit(outcome, paint, 84f), c.outcome, y + 11f, paint)
            canvas.drawText(drop, c.drop, y + 11f, paint)
            canvas.drawText(fromPickup, c.fromPickup, y + 11f, paint)
            canvas.drawText(since, c.since, y + 11f, paint)
            val mealPaint = if (late) Paint(paint).apply { color = lateColor } else paint
            canvas.drawText(fit(meal, mealPaint, PAGE_W - MARGIN - c.meal), c.meal, y + 11f, mealPaint)
        }
    }
}
