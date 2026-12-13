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
 * Writes the run report as a single-page A4 PDF in app-private storage. The map is drawn from the stored
 * coordinates when no snapshot is passed, so nothing is sent to Google or any other service. The file holds
 * client IDs, addresses, and volunteer contact details, like the screen/settings.
 */
object RunReportPdf {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 28f
    private const val LEFT_COL_W = 204f
    private const val COL_GAP = 16f
    private const val MAP_H = 156f

    fun write(
        context: Context,
        ui: SummaryUiState,
        subDir: String,
        fileName: String,
        mapImage: Bitmap? = null,
    ): File {
        val dir = File(File(context.filesDir, "reports"), subDir).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, fileName)
        val doc = PdfDocument()
        val pen = Pen(doc)
        pen.renderSinglePage(ui, mapImage)
        pen.finish()
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    internal fun outcomeColor(outcome: DeliveryOutcome?): Int = Color.parseColor(
        when (outcome) {
            DeliveryOutcome.DELIVERED -> "#1E7E34"
            DeliveryOutcome.NO_ANSWER -> "#D97706"
            DeliveryOutcome.FAILED -> "#B91C1C"
            DeliveryOutcome.SKIPPED -> "#6B7280"
            null -> "#1D4ED8"
        },
    )

    private fun text(
        size: Float,
        bold: Boolean = false,
        color: Int = Color.BLACK,
        align: Paint.Align = Paint.Align.LEFT,
    ) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
        private val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create()
        private var page: PdfDocument.Page? = doc.startPage(info)
        private val canvas: Canvas = page!!.canvas
        private val rightEdge = PAGE_W - MARGIN
        private val usableW = rightEdge - MARGIN

        private val ink = Color.parseColor("#0F172A")
        private val muted = Color.parseColor("#475569")
        private val lateRed = Color.parseColor("#B91C1C")
        private val lineColor = Color.parseColor("#CBD5E1")
        private val zebraColor = Color.parseColor("#F8FAFC")

        private val titlePaint = text(17f, bold = true, color = ink)
        private val headingPaint = text(10.5f, bold = true, color = ink)
        private val bodyPaint = text(9.2f, color = ink)
        private val bodyRight = text(9.2f, bold = true, color = ink, align = Paint.Align.RIGHT)
        private val mutedPaint = text(8.5f, color = muted)
        private val mutedRight = text(8.5f, color = muted, align = Paint.Align.RIGHT)
        private val boldRight = text(9.2f, bold = true, color = ink, align = Paint.Align.RIGHT)
        private val legendPaint = text(7.5f, color = muted)
        private val dividerPaint = Paint().apply {
            color = lineColor
            strokeWidth = 0.8f
        }

        fun renderSinglePage(ui: SummaryUiState, mapImage: Bitmap?) {
            var y = drawHeader(ui)
            y = drawSummaryAndMapBand(ui, mapImage, y)
            drawStopsTable(ui.rows, y)
        }

        fun finish() {
            page?.let { doc.finishPage(it) }
            page = null
        }

        private fun drawHeader(ui: SummaryUiState): Float {
            val y = MARGIN
            val hasVolunteer = ui.volunteerName.isNotBlank() ||
                ui.volunteerPhone.isNotBlank() ||
                ui.volunteerEmail.isNotBlank()
            val leftMaxW = 305f

            canvas.drawText("Run report", MARGIN, y + 15f, titlePaint)
            val routeLine = listOfNotNull(ui.routeTitle, ui.sheetDate)
                .joinToString(" · ")
                .ifBlank { "Route not read" }
            canvas.drawText(fit(routeLine, mutedPaint, leftMaxW), MARGIN, y + 30f, mutedPaint)

            val volMaxW = usableW - leftMaxW - 12f
            if (hasVolunteer) {
                val volTitle = if (ui.volunteerName.isNotBlank()) {
                    "Volunteer: ${ui.volunteerName.trim()}"
                } else {
                    "Volunteer contact"
                }
                canvas.drawText(fit(volTitle, boldRight, volMaxW), rightEdge, y + 14f, boldRight)
                val contact = listOf(ui.volunteerPhone.trim(), ui.volunteerEmail.trim())
                    .filter { it.isNotEmpty() }
                    .joinToString(" · ")
                if (contact.isNotEmpty()) {
                    canvas.drawText(fit(contact, mutedRight, volMaxW), rightEdge, y + 28f, mutedRight)
                }
            } else {
                canvas.drawText("Volunteer: not set in Settings", rightEdge, y + 14f, mutedRight)
            }

            val dividerY = y + 39f
            canvas.drawLine(MARGIN, dividerY, rightEdge, dividerY, dividerPaint)
            return dividerY + 10f
        }

        private fun drawSummaryAndMapBand(ui: SummaryUiState, mapImage: Bitmap?, topY: Float): Float {
            val hasMap = ui.mapStops.isNotEmpty()
            val colW = if (hasMap) LEFT_COL_W else usableW
            val colRight = MARGIN + colW

            var leftY = topY
            canvas.drawText("Summary", MARGIN, leftY + 9f, headingPaint)
            leftY += 16f

            ui.tally.filterValues { it > 0 }.forEach { (label, count) ->
                canvas.drawText(label, MARGIN, leftY + 8f, bodyPaint)
                canvas.drawText(count.toString(), colRight, leftY + 8f, bodyRight)
                leftY += 13f
            }
            ui.maxMealOutMinutes?.let { mins ->
                val late = mins > ui.mealWarningMinutes
                val labelPaint = if (late) text(9.2f, bold = true, color = lateRed) else bodyPaint
                val valPaint = if (late) text(9.2f, bold = true, color = lateRed, align = Paint.Align.RIGHT) else bodyRight
                val valueText = if (late) "$mins min (late)" else "$mins min"
                canvas.drawText("Max meal out", MARGIN, leftY + 8f, labelPaint)
                canvas.drawText(valueText, colRight, leftY + 8f, valPaint)
                leftY += 13f
            }

            leftY += 8f
            canvas.drawText("Timing", MARGIN, leftY + 9f, headingPaint)
            leftY += 16f

            val timingRows = listOf(
                "Picked up at hub" to (ui.pickedUpTime ?: "-"),
                "Last drop-off" to (ui.lastDropTime ?: "-"),
                "Total, pickup to last" to (ui.totalMinutes?.let { "$it min" } ?: "-"),
                "Avg from pickup" to (ui.averageFromPickupMinutes?.let { "$it min" } ?: "-"),
                "Longest gap" to (ui.longestGapMinutes?.let { "$it min" } ?: "-"),
            )
            timingRows.forEach { (label, value) ->
                canvas.drawText(label, MARGIN, leftY + 8f, bodyPaint)
                canvas.drawText(value, colRight, leftY + 8f, bodyRight)
                leftY += 13f
            }

            var rightY = topY
            if (hasMap) {
                val mapX = MARGIN + LEFT_COL_W + COL_GAP
                val mapW = rightEdge - mapX
                canvas.drawText("Route map", mapX, rightY + 9f, headingPaint)
                rightY += 14f
                val mapRect = RectF(mapX, rightY, rightEdge, rightY + MAP_H)
                if (mapImage != null) {
                    canvas.drawRect(mapRect, Paint().apply { color = Color.parseColor("#F1F5F9") })
                    val scale = min(mapRect.width() / mapImage.width, mapRect.height() / mapImage.height)
                    val drawW = mapImage.width * scale
                    val drawH = mapImage.height * scale
                    val left = mapRect.left + (mapRect.width() - drawW) / 2f
                    val top = mapRect.top + (mapRect.height() - drawH) / 2f
                    canvas.drawBitmap(mapImage, null, RectF(left, top, left + drawW, top + drawH), null)
                } else {
                    drawRoute(ui, mapRect)
                }
                rightY += MAP_H + 10f
                canvas.drawText(
                    fit("Blue: to do · green: delivered · amber: no answer · red: failed · grey: skipped", legendPaint, mapW),
                    mapX,
                    rightY,
                    legendPaint,
                )
                rightY += 8f
            }

            val bottomY = max(leftY, rightY) + 6f
            canvas.drawLine(MARGIN, bottomY, rightEdge, bottomY, dividerPaint)
            return bottomY + 12f
        }

        private fun drawRoute(ui: SummaryUiState, rect: RectF) {
            canvas.drawRect(rect, Paint().apply { color = Color.parseColor("#F1F5F9") })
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
                    strokeWidth = 1.8f
                })
            }
            depot?.let { (lat, lng) ->
                val c = project(lat, lng)
                canvas.drawRect(c.x - 7f, c.y - 7f, c.x + 7f, c.y + 7f, Paint().apply { color = Color.parseColor("#1E7E34") })
                canvas.drawText("D", c.x, c.y + 3f, text(8f, bold = true, color = Color.WHITE, align = Paint.Align.CENTER))
            }
            val markerText = text(8f, bold = true, color = Color.WHITE, align = Paint.Align.CENTER)
            ui.mapStops.forEach { stop ->
                val c = project(stop.lat, stop.lng)
                canvas.drawCircle(c.x, c.y, 7.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = outcomeColor(stop.outcome) })
                canvas.drawText(stop.number.toString(), c.x, c.y + 3f, markerText)
            }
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
            val pad = 16f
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

        private fun drawStopsTable(rows: List<SummaryRow>, startY: Float) {
            var y = startY
            canvas.drawText("Stops", MARGIN, y + 9f, headingPaint)
            y += 16f

            val cols = Columns()
            val headerPaint = text(8.5f, bold = true, color = ink)
            drawRow(cols, y, "#", "Address", "Outcome", "Drop", "From pickup", "Since last", "Meal out", headerPaint)
            y += 15f
            canvas.drawLine(MARGIN, y, rightEdge, y, dividerPaint)
            y += 3f

            if (rows.isEmpty()) return
            val availableH = (PAGE_H - MARGIN - y).coerceAtLeast(40f)
            val rowH = min(16f, availableH / rows.size)
            val textSize = (rowH * 0.54f).coerceIn(6.4f, 8.6f)
            val rowPaint = text(textSize, color = ink)
            val zebraPaint = Paint().apply { color = zebraColor }

            rows.forEachIndexed { idx, row ->
                if (idx % 2 == 1) {
                    canvas.drawRect(MARGIN, y, rightEdge, y + rowH, zebraPaint)
                }
                val meal = row.mealOutMinutes?.let { "$it min" + if (row.mealLate) " (late)" else "" } ?: "-"
                drawRow(
                    c = cols,
                    rowY = y + (rowH - textSize) * 0.25f,
                    number = row.number.toString(),
                    address = row.address,
                    outcome = row.outcome?.label ?: "To do",
                    drop = row.recordedAtTime ?: "-",
                    fromPickup = row.fromPickupMinutes?.let { "$it min" } ?: "-",
                    since = row.sincePreviousMinutes?.let { "+$it" } ?: "-",
                    meal = meal,
                    paint = rowPaint,
                    late = row.mealLate,
                )
                y += rowH
            }
        }

        private class Columns {
            val number = MARGIN + 2f
            val address = MARGIN + 20f
            val outcome = 252f
            val drop = 332f
            val fromPickup = 370f
            val since = 428f
            val meal = 482f
            val addressWidth = outcome - address - 6f
        }

        private fun drawRow(
            c: Columns,
            rowY: Float,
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
            val baseline = rowY + paint.textSize + 1f
            canvas.drawText(number, c.number, baseline, paint)
            canvas.drawText(fit(address, paint, c.addressWidth), c.address, baseline, paint)
            canvas.drawText(fit(outcome, paint, c.drop - c.outcome - 4f), c.outcome, baseline, paint)
            canvas.drawText(drop, c.drop, baseline, paint)
            canvas.drawText(fit(fromPickup, paint, c.since - c.fromPickup - 4f), c.fromPickup, baseline, paint)
            canvas.drawText(fit(since, paint, c.meal - c.since - 4f), c.since, baseline, paint)
            val mealPaint = if (late) Paint(paint).apply { color = lateRed } else paint
            canvas.drawText(fit(meal, mealPaint, rightEdge - c.meal), c.meal, baseline, mealPaint)
        }
    }
}
