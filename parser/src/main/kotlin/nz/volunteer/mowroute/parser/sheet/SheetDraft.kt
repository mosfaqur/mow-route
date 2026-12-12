package nz.volunteer.mowroute.parser.sheet

import kotlinx.serialization.Serializable

/** Header facts that do not change during review. Stored once per run. */
@Serializable
data class SheetMeta(
    val header: RouteHeader,
    val pages: List<PageRef>,
    /** Printed footer values by label (see [SheetTotals.LABELS]). Absent or null means not read. */
    val printedTotals: Map<String, Int?>,
    val warnings: List<String>,
)

/**
 * The sheet as the user is reviewing it. Parsed once, then changed only through [SheetEdits].
 * Totals are recomputed from the current clients, so they always reflect the edited sheet.
 */
data class SheetDraft(
    val meta: SheetMeta,
    val stops: List<Stop>,
) {
    val header: RouteHeader get() = meta.header
    val clients: List<Client> get() = stops.flatMap { it.clients }
    val reconciliation: Reconciliation get() = SheetTotals.reconcile(clients, meta.printedTotals)

    companion object {
        fun from(parsed: ParsedSheet): SheetDraft = SheetDraft(
            meta = SheetMeta(
                header = parsed.header,
                pages = parsed.pages,
                printedTotals = parsed.reconciliation.checks.associate { it.label to it.footer },
                warnings = parsed.warnings,
            ),
            stops = parsed.stops,
        )
    }
}
