package nz.volunteer.mowroute.parser.sheet

/** Footer totals. One definition, used by the parser and by the review screen after each edit. */
object SheetTotals {
    /** Footer labels in printed order, then the client count. */
    val LABELS: List<String> = listOf("MN", "FMN", "DS", "FDS", "STD", "SM", "FSM", "SDS", "SD", "FSD", "Clients")

    /**
     * Counts the clients' meals and compares each total with the printed footer value.
     * A missing printed value (absent from the map or null) is NOT_READ, never a mismatch.
     */
    fun reconcile(clients: List<Client>, printed: Map<String, Int?>): Reconciliation {
        val meals = clients.flatMap { it.meals }
        val checks = LABELS.map { label ->
            val computed = when (label) {
                "Clients" -> clients.size
                in MealCategory.values().map { it.name } ->
                    meals.filter { it.category.name == label }.sumOf { it.quantity }
                else -> meals.filter { it.type.name == label }.sumOf { it.quantity }
            }
            val footer = printed[label]
            val status = when {
                footer == null -> CheckStatus.NOT_READ
                footer == computed -> CheckStatus.OK
                else -> CheckStatus.MISMATCH
            }
            TotalCheck(label, footer, computed, status)
        }
        return Reconciliation(checks)
    }
}
