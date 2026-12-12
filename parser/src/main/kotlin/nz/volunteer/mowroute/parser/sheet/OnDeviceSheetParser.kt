package nz.volunteer.mowroute.parser.sheet

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import nz.volunteer.mowroute.parser.ocr.OcrPage

/**
 * Deterministic on-device parser. Pages are ordered by their "Page N of M" text, not by capture order.
 * A client ID seen on two pages is kept once (duplicate scan).
 */
class OnDeviceSheetParser : SheetParser {

    override fun parse(pages: List<OcrPage>): ParsedSheet {
        val warnings = mutableListOf<String>()
        val reads = pages.mapIndexed { index, page -> PageReader(page, index).read() }
        val sorted = reads.sortedWith(compareBy({ it.pageNumber ?: Int.MAX_VALUE }, { it.sourceIndex }))

        val unnumbered = sorted.filter { it.pageNumber == null }.map { it.sourceIndex + 1 }
        if (unnumbered.isNotEmpty()) {
            warnings += "Could not read 'Page N of M' on image(s) ${unnumbered.joinToString()}."
        }
        val numbered = sorted.mapNotNull { it.pageNumber }.distinct().sorted()
        for ((previous, next) in numbered.zipWithNext()) {
            if (next - previous > 1) {
                warnings += "Pages ${previous + 1} to ${next - 1} were not scanned."
            }
        }

        val sheetDateText = sorted.firstNotNullOfOrNull { it.sheetDateText }
        val sheetDate = sheetDateText?.let { parseDate(it) }
        if (sheetDateText != null) {
            if (sheetDate == null) {
                warnings += "Sheet date could not be read."
            } else {
                val weekday = sheetDateText.substringAfterLast(',').trim()
                if (!sheetDate.dayOfWeek.name.equals(weekday, ignoreCase = true)) {
                    warnings += "Sheet weekday '$weekday' does not match its date."
                }
            }
        }

        val byId = LinkedHashMap<String, Client>()
        for (read in sorted) {
            for (row in read.rows) {
                val client = RowBuilder.build(row, read.medianHeight, sheetDate, warnings)
                val previous = byId[client.id]
                if (previous == null) {
                    byId[client.id] = client
                } else if (previous.rawAddress == client.rawAddress && previous.instructions == client.instructions) {
                    warnings += "Client ${client.id} is on more than one image (duplicate scan, kept once)."
                } else {
                    warnings += "Client ${client.id} appears twice with different text; kept the first."
                }
            }
        }
        val clients = byId.values.mapIndexed { index, client -> client.copy(sheetOrder = index) }

        val stops = clients
            .groupBy { it.address?.key ?: "raw:${it.rawAddress}" }
            .map { (_, group) ->
                Stop(
                    address = group.first().address,
                    rawAddress = group.first().rawAddress,
                    clients = group,
                    sheetOrder = group.first().sheetOrder,
                )
            }
            .sortedBy { it.sheetOrder }

        val footer = sorted.asReversed().firstNotNullOfOrNull { it.footer }
        if (footer == null) warnings += "No totals footer found; counts were not checked."

        val header = RouteHeader(
            routeTitle = sorted.firstNotNullOfOrNull { it.routeTitle },
            kitchen = sorted.firstNotNullOfOrNull { it.kitchen },
            sheetDate = sheetDate,
        )

        return ParsedSheet(
            header = header,
            pages = sorted.map { PageRef(it.sourceIndex, it.pageNumber, it.totalPages) },
            clients = clients,
            stops = stops,
            reconciliation = SheetTotals.reconcile(clients, printedTotals(footer)),
            warnings = warnings,
        )
    }

    private fun parseDate(text: String): LocalDate? =
        runCatching {
            LocalDate.parse(text.trim(), DateTimeFormatter.ofPattern("dd MMMM yy, EEEE", Locale.ENGLISH))
        }.getOrNull()

    private fun printedTotals(footer: FooterRead?): Map<String, Int?> =
        if (footer == null) emptyMap() else footer.codes + ("Clients" to footer.clients)
}
