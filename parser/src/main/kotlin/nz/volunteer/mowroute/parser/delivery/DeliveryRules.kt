package nz.volunteer.mowroute.parser.delivery

/** What happened at a stop. A stop with no outcome is still to do. */
enum class DeliveryOutcome(val label: String) {
    DELIVERED("Delivered"),
    NO_ANSWER("No answer"),
    FAILED("Could not deliver"),
    SKIPPED("Skipped"),
}

object DeliveryRules {
    /** Above this speed the delivery buttons are locked, so a driver cannot record stops while moving. */
    const val SPEED_LOCK_KMH = 10.0

    /** A meal out longer than this is flagged. Set from the food-safety rule used in this app; confirm with the coordinator. */
    const val MEAL_WARNING_MINUTES = 60L

    fun isSpeedLocked(speedMetresPerSecond: Float?): Boolean =
        speedMetresPerSecond != null && speedMetresPerSecond * 3.6 > SPEED_LOCK_KMH

    /** The next stop in [order] with no outcome yet, or null when every stop is done. */
    fun nextPending(order: List<String>, outcomes: Map<String, DeliveryOutcome>): String? =
        order.firstOrNull { it !in outcomes }

    fun isMealLate(
        startedAtMillis: Long,
        nowMillis: Long,
        warningMinutes: Long = MEAL_WARNING_MINUTES,
    ): Boolean = nowMillis - startedAtMillis > warningMinutes * 60_000L

    /** Whole minutes from [startMillis] to [atMillis], or null if the start is unknown or after the end. */
    fun elapsedMinutes(startMillis: Long?, atMillis: Long): Int? {
        val start = startMillis ?: return null
        if (atMillis < start) return null
        return ((atMillis - start) / 60_000L).toInt()
    }

    /** Elapsed whole minutes since [startedAtMillis], or null if no timer is running or timestamps are inverted. */
    fun mealOutMinutes(startedAtMillis: Long?, recordedAtMillis: Long): Int? =
        elapsedMinutes(startedAtMillis, recordedAtMillis)

    /**
     * Turns a printed address into words for text-to-speech. "2/192 New Windsor Road" becomes
     * "unit 2, 192 New Windsor Road", so the unit is not read as a fraction.
     */
    fun speakableAddress(display: String): String {
        val unit = Regex("""^(\d+)/(\d+)\s+(.*)$""").find(display.trim())
        return if (unit != null) {
            "unit ${unit.groupValues[1]}, ${unit.groupValues[2]} ${unit.groupValues[3]}"
        } else {
            display.trim()
        }
    }

    /** Counts per outcome, plus the number still to do. */
    fun tally(order: List<String>, outcomes: Map<String, DeliveryOutcome>): Map<String, Int> {
        val result = linkedMapOf<String, Int>()
        DeliveryOutcome.values().forEach { result[it.label] = 0 }
        result["To do"] = 0
        order.forEach { key ->
            val outcome = outcomes[key]
            val label = outcome?.label ?: "To do"
            result[label] = (result[label] ?: 0) + 1
        }
        return result
    }

    /** Safe PDF report filename from the delivery date (e.g. `2026-12-07`) and route name. */
    fun reportFileName(sheetDateIso: String?, routeTitle: String?, fallbackId: Long): String {
        val date = sheetDateIso?.sanitizeFilePart()
        val route = routeTitle?.sanitizeFilePart()?.take(60)?.trimEnd('-')
        val stem = listOfNotNull(date, route).joinToString("-").ifEmpty { "run-$fallbackId" }
        return "$stem.pdf"
    }

    private fun String.sanitizeFilePart(): String? =
        trim()
            .replace(Regex("[^A-Za-z0-9]+"), "-")
            .trim('-')
            .takeIf { it.isNotEmpty() }
}

/**
 * One stop in a run summary. [clientIds] are printed IDs; they are not names, so the summary stays short.
 * [fromPickupMinutes] is the time from hub pickup to this drop-off; [sincePreviousMinutes] is the gap since the
 * previous drop (or since pickup for the first one).
 */
data class SummaryRow(
    val number: Int,
    val address: String,
    val outcome: DeliveryOutcome?,
    val clientIds: List<String>,
    val recordedAtTime: String? = null,
    val mealOutMinutes: Int? = null,
    val mealLate: Boolean = false,
    val fromPickupMinutes: Int? = null,
    val sincePreviousMinutes: Int? = null,
)

object RunSummaryText {
    /** Plain text for copying or sharing with a coordinator. */
    fun build(
        routeTitle: String?,
        sheetDate: String?,
        rows: List<SummaryRow>,
        pickedUpTime: String? = null,
        totalFromPickupMinutes: Int? = null,
        volunteerName: String? = null,
        volunteerEmail: String? = null,
        volunteerPhone: String? = null,
    ): String = buildString {
        routeTitle?.let { appendLine("Meals run: $it") }
        sheetDate?.let { appendLine("Date: $it") }
        val volunteerLine = listOfNotNull(
            volunteerName?.trim()?.takeIf { it.isNotEmpty() },
            volunteerPhone?.trim()?.takeIf { it.isNotEmpty() },
            volunteerEmail?.trim()?.takeIf { it.isNotEmpty() },
        ).joinToString(" · ")
        if (volunteerLine.isNotEmpty()) appendLine("Volunteer: $volunteerLine")
        pickedUpTime?.let { appendLine("Picked up: $it") }
        totalFromPickupMinutes?.let { appendLine("Total from pickup: $it min") }
        val done = rows.count { it.outcome != null }
        appendLine("Stops: $done of ${rows.size} recorded")
        val maxOut = rows.mapNotNull { it.mealOutMinutes }.maxOrNull()
        if (maxOut != null) {
            appendLine("Max meal out: $maxOut min")
        }
        rows.groupBy { it.outcome?.label ?: "To do" }.forEach { (label, group) ->
            appendLine("$label: ${group.size}")
        }
        appendLine()
        rows.forEach { row ->
            val ids = if (row.clientIds.isEmpty()) "" else " (${row.clientIds.joinToString(", ")})"
            val timing = buildList {
                row.recordedAtTime?.let { add(it) }
                row.fromPickupMinutes?.let { add("$it min from pickup") }
                row.sincePreviousMinutes?.let { add("+$it since last") }
                row.mealOutMinutes?.let { mins ->
                    add(if (row.mealLate) "meal out $mins min (late)" else "meal out $mins min")
                }
            }.joinToString(", ")
            val suffix = if (timing.isEmpty()) "" else " [$timing]"
            appendLine("${row.number}. ${row.address}$ids: ${row.outcome?.label ?: "To do"}$suffix")
        }
    }.trimEnd()
}
