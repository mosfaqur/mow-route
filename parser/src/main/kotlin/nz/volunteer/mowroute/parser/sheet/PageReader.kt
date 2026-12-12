package nz.volunteer.mowroute.parser.sheet

import nz.volunteer.mowroute.parser.ocr.OcrBox
import nz.volunteer.mowroute.parser.ocr.OcrPage
import kotlin.math.abs

/** One OCR word (an element) with its line's tilt. Column and row assignment uses centres. */
internal data class Word(
    val text: String,
    val box: OcrBox,
    val confidence: Float?,
    val lineAngle: Float,
) {
    val top: Float get() = box.top.toFloat()
    val bottom: Float get() = box.bottom.toFloat()
    val left: Float get() = box.left.toFloat()
    val right: Float get() = box.right.toFloat()
    val cx: Float get() = box.centerX
    val cy: Float get() = box.centerY
    val height: Float get() = box.height.toFloat()
}

/** Words for one client row, grouped by column. The ID word is kept separately. */
internal class RawRow(
    val idWord: Word,
    val sourceIndex: Int,
    val words: Map<SheetColumn, List<Word>>,
)

/** Totals read from the footer. Missing entries are null, meaning the OCR did not read that box. */
internal class FooterRead(val codes: Map<String, Int?>, val clients: Int?)

internal class PageRead(
    val sourceIndex: Int,
    val pageNumber: Int?,
    val totalPages: Int?,
    val routeTitle: String?,
    val kitchen: String?,
    val sheetDateText: String?,
    val medianHeight: Float,
    val rows: List<RawRow>,
    val footer: FooterRead?,
    val warnings: List<String>,
)

/**
 * Lays one OCR page out as a table: finds the header, works out column edges,
 * anchors rows on client IDs, and reads the footer.
 */
internal class PageReader(private val page: OcrPage, private val sourceIndex: Int) {

    private val warnings = mutableListOf<String>()

    fun read(): PageRead {
        val words = flatten(page)
        val height = page.height.toFloat().coerceAtLeast(1f)
        val width = page.width.toFloat().coerceAtLeast(1f)
        val median = median(words.map { it.height }).coerceAtLeast(1f)
        val tolerance = 0.5f * median

        val headers = findHeaders(words, height)
        val headerBottom = headers.values.filterNotNull().maxOfOrNull { it.bottom } ?: (0.12f * height)
        val edges = columnEdges(headers, width)

        fun columnOf(w: Word): SheetColumn {
            var column = SheetColumn.ID
            for ((c, edge) in edges) if (w.cx >= edge) column = c
            return column
        }

        val table = words.filter { it.top >= headerBottom - 4f }

        val ids = mutableListOf<Word>()
        val seen = mutableSetOf<String>()
        table.filter { columnOf(it) == SheetColumn.ID && ID_PATTERN.matches(it.text) }
            .sortedBy { it.top }
            .forEach { w ->
                if (seen.add(w.text)) {
                    ids += w
                } else {
                    warnings += "ID ${w.text} appears twice on one image; kept the first."
                }
            }
        if (ids.isEmpty()) warnings += "No client IDs found on this image."

        val lastIdBottom = ids.lastOrNull()?.bottom ?: headerBottom
        val footerTop = table
            .filter { it.top > lastIdBottom && FOOTER_PATTERN.matches(it.text) }
            .minOfOrNull { it.top } ?: height

        // Whole visual lines are assigned to rows, so a line that sits a little above its ID stays together.
        // A line belongs to the last ID whose top is at most one line-height below the line's centre.
        val rowSlack = 0.9f * median
        val rowWords = List(ids.size) { mutableMapOf<SheetColumn, MutableList<Word>>() }
        for (column in SheetColumn.values()) {
            // Lines within half a line of the footer belong to the footer ("Page 66 of 74" spans two tops).
            val columnWords = table.filter { columnOf(it) == column && it.cy < footerTop - tolerance }
            for (line in groupLines(columnWords, tolerance)) {
                val cy = line.map { it.cy }.average().toFloat()
                val row = ids.indices.lastOrNull { ids[it].top - rowSlack <= cy } ?: continue
                for (word in line) {
                    if (word === ids[row]) continue
                    rowWords[row].getOrPut(column) { mutableListOf() } += word
                }
            }
        }
        val rows = ids.mapIndexed { i, id -> RawRow(id, sourceIndex, rowWords[i]) }

        val footer = parseFooter(words.filter { it.top >= footerTop - 2f }, median)

        val top = words.filter { it.top < headerBottom }
        val headerSegments = segments(top, median)
        val routeTitle = headerSegments.firstNotNullOfOrNull { ROUTE_PATTERN.find(it)?.value?.trim() }
        val kitchen = headerSegments.firstNotNullOfOrNull { KITCHEN_PATTERN.find(it)?.groupValues?.get(1)?.trim() }
        val dateText = headerSegments.firstNotNullOfOrNull { DATE_PATTERN.find(it)?.value }

        val pageMatch = segments(words, median).firstNotNullOfOrNull { PAGE_PATTERN.find(it) }
        val pageNumber = pageMatch?.groupValues?.get(1)?.toIntOrNull()
        val totalPages = pageMatch?.groupValues?.get(2)?.toIntOrNull()

        return PageRead(
            sourceIndex = sourceIndex,
            pageNumber = pageNumber,
            totalPages = totalPages,
            routeTitle = routeTitle,
            kitchen = kitchen,
            sheetDateText = dateText,
            medianHeight = median,
            rows = rows,
            footer = footer,
            warnings = warnings,
        )
    }

    private fun findHeaders(words: List<Word>, height: Float): Map<SheetColumn, Word?> {
        val candidates = words.filter { it.top < 0.3f * height }
        fun pick(predicate: (String) -> Boolean): Word? =
            candidates.filter { predicate(it.text) }.minByOrNull { it.top }
        return mapOf(
            SheetColumn.ID to pick { it == "ID" },
            SheetColumn.ADDRESS to pick { it == "Address" },
            SheetColumn.NAME to pick { it == "Name" },
            SheetColumn.INSTRUCTIONS to (pick { it == "Delivery" } ?: pick { it == "nstructions" || it == "Instructions" }),
            SheetColumn.MEAL to pick { it == "Meal" },
            SheetColumn.LABEL to pick { it == "Label" },
        )
    }

    /** Left edge of each column after ID, with a small margin. Missing headers fall back to the learned fractions. */
    private fun columnEdges(headers: Map<SheetColumn, Word?>, width: Float): List<Pair<SheetColumn, Float>> {
        val fallback = listOf(
            SheetColumn.ADDRESS to 0.094f,
            SheetColumn.NAME to 0.300f,
            SheetColumn.INSTRUCTIONS to 0.441f,
            SheetColumn.MEAL to 0.666f,
            SheetColumn.LABEL to 0.774f,
        )
        return fallback.map { (column, fraction) ->
            val header = headers[column]
            if (header != null) {
                column to header.left - HEADER_MARGIN
            } else {
                warnings += "Header for ${column.name} not found; used learned column positions."
                column to fraction * width - HEADER_MARGIN
            }
        }
    }

    private fun parseFooter(words: List<Word>, median: Float): FooterRead? {
        if (words.isEmpty()) return null
        // The footer has two blocks side by side, and rows share a band (FSM and FSD do).
        // So each number belongs to the nearest label to its left on the same band.
        val labels = FOOTER_CODES.mapNotNull { code -> words.firstOrNull { it.text == code }?.let { code to it } } +
            listOfNotNull(words.firstOrNull { it.text == "Clients:" || it.text == "Clients" }?.let { "Clients" to it })

        val numbers = words.filter { INT_PATTERN.matches(it.text) }
        val claims = numbers.flatMap { number ->
            labels
                .filter { (_, label) -> abs(label.cy - number.cy) <= 0.6f * median && label.cx < number.cx }
                .map { (name, label) -> Triple(name, number, number.cx - label.cx) }
        }.sortedBy { it.third }

        val assigned = mutableMapOf<String, Int>()
        val taken = mutableSetOf<Word>()
        for ((name, number, _) in claims) {
            if (name in assigned || number in taken) continue
            assigned[name] = number.text.toInt()
            taken += number
        }

        val codes = linkedMapOf<String, Int?>()
        for (code in FOOTER_CODES) codes[code] = assigned[code]
        return FooterRead(codes, assigned["Clients"])
    }

    companion object {
        private const val HEADER_MARGIN = 12f
        private val ID_PATTERN = Regex("\\d{3,5}")
        private val INT_PATTERN = Regex("\\d{1,3}")
        private val FOOTER_PATTERN = Regex("DRIVERS--?|Mains|Desserts|Dessert|Frozen|Clients:?|Page")
        private val FOOTER_CODES = listOf("MN", "FMN", "DS", "FDS", "STD", "SM", "FSM", "SDS", "SD", "FSD")
        private val ROUTE_PATTERN = Regex("H\\d+\\s*-\\s*[A-Za-z]+\\s*-\\s*[A-Za-z]+(?:\\s[A-Za-z]+)?")
        private val KITCHEN_PATTERN = Regex("AKL\\s*-\\s*([A-Za-z][A-Za-z ]*)")
        private val DATE_PATTERN = Regex("\\d{2}\\s+[A-Za-z]+\\s+\\d{2},\\s*[A-Za-z]+")
        private val PAGE_PATTERN = Regex("Page\\s+(\\d+)\\s+of\\s+(\\d+)")

        internal fun flatten(page: OcrPage): List<Word> =
            page.blocks.flatMap { block ->
                block.lines.flatMap { line ->
                    val angle = line.angle ?: 0f
                    if (line.elements.isEmpty()) {
                        line.text.split(' ').filter { it.isNotBlank() }
                            .map { Word(it, line.box, line.confidence, angle) }
                    } else {
                        line.elements.map { e -> Word(e.text, e.box, e.confidence, angle) }
                    }
                }
            }

        internal fun median(values: List<Float>): Float {
            if (values.isEmpty()) return 1f
            val sorted = values.sorted()
            return sorted[sorted.size / 2]
        }

        /** Groups words into visual lines by vertical centre; each line is sorted left to right. */
        internal fun groupLines(words: List<Word>, tolerance: Float): List<List<Word>> {
            val lines = mutableListOf<MutableList<Word>>()
            for (w in words.sortedBy { it.cy }) {
                val current = lines.lastOrNull()
                if (current != null && abs(w.cy - current.first().cy) <= tolerance) {
                    current += w
                } else {
                    lines += mutableListOf(w)
                }
            }
            return lines.map { line -> line.sortedBy { it.cx } }
        }

        /** Text segments for header matching: a line split wherever the horizontal gap is wide. */
        internal fun segments(words: List<Word>, median: Float): List<String> =
            groupLines(words, 0.5f * median).flatMap { line ->
                val out = mutableListOf<MutableList<Word>>()
                for (w in line) {
                    val current = out.lastOrNull()
                    if (current != null && w.left - current.last().right <= 1.5f * median) {
                        current += w
                    } else {
                        out += mutableListOf(w)
                    }
                }
                out.map { seg -> seg.joinToString(" ") { it.text } }
            }
    }
}
