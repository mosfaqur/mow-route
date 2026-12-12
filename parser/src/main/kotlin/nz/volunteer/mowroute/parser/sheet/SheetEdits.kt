package nz.volunteer.mowroute.parser.sheet

/**
 * Review actions on a [SheetDraft]. Pure functions: each returns a new draft.
 * Invalid input throws [IllegalArgumentException] with a message the user can act on.
 *
 * Stops are grouped by address key, as the parser does. Moving a client to another address regroups it,
 * and any stop that becomes empty is removed.
 */
object SheetEdits {

    fun rename(draft: SheetDraft, clientId: String, text: String): SheetDraft {
        val cleaned = text.trim()
        val name = NameParser.parse(cleaned)
            ?: throw IllegalArgumentException("Type the name as SURNAME Firstname, for example DAVIS Dorothy.")
        return updateClient(draft, clientId) { it.copy(name = name, rawName = cleaned) }
    }

    fun setAddress(draft: SheetDraft, clientId: String, text: String): SheetDraft {
        val cleaned = text.trim()
        val parsed = AddressParser.parse(cleaned)
            ?: throw IllegalArgumentException("Type the address with a street number and street name.")
        val updated = updateClient(draft, clientId) { it.copy(address = parsed.address, rawAddress = cleaned) }
        val groups = groupsOf(updated)
        val client = updated.clients.first { it.id == clientId }
        return withGroups(updated, placeByAddress(groups.map { g -> g.filterNot { it.id == clientId } }, client))
    }

    fun setInstructions(draft: SheetDraft, clientId: String, text: String): SheetDraft =
        updateClient(draft, clientId) { it.copy(instructions = text.trim()) }

    fun setLabels(draft: SheetDraft, clientId: String, lines: List<String>): SheetDraft =
        updateClient(draft, clientId) { it.copy(labels = lines.map { line -> line.trim() }.filter { line -> line.isNotEmpty() }) }

    fun setMeals(draft: SheetDraft, clientId: String, lines: List<String>): SheetDraft {
        val parsed = lines
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { raw ->
                MealCodes.parse(raw)
                    ?: throw IllegalArgumentException("Could not read meal \"$raw\". Use e.g. MN 1 STD or DS 1 SDS.")
            }
        return updateClient(draft, clientId) { it.copy(meals = parsed, mealErrors = emptyList()) }
    }

    fun setFlag(draft: SheetDraft, clientId: String, flag: Flag, on: Boolean): SheetDraft =
        updateClient(draft, clientId) { c -> c.copy(flags = if (on) c.flags + flag else c.flags - flag) }

    /** The user has looked at a field OCR was unsure about and confirmed it. */
    fun markChecked(draft: SheetDraft, clientId: String, column: SheetColumn): SheetDraft =
        updateClient(draft, clientId) { it.copy(needsReview = it.needsReview - column) }

    /**
     * Keeps a struck-through piece of text the user has decided is real. It is added to the instructions,
     * labelled with its column unless it came from Instructions, and removed from the suspects.
     */
    fun keepSuspect(draft: SheetDraft, clientId: String, index: Int): SheetDraft =
        updateClient(draft, clientId) { c ->
            val suspect = c.suspectedHandwriting.getOrNull(index)
                ?: throw IllegalArgumentException("That text is no longer listed.")
            val added = if (suspect.column == SheetColumn.INSTRUCTIONS) {
                suspect.text
            } else {
                "[${suspect.column.name}: ${suspect.text}]"
            }
            c.copy(
                instructions = listOf(c.instructions, added).filter { it.isNotBlank() }.joinToString(" "),
                suspectedHandwriting = c.suspectedHandwriting.filterIndexed { i, _ -> i != index },
            )
        }

    /** The user has decided the struck-through text is junk. It is removed from the review list. */
    fun dismissSuspect(draft: SheetDraft, clientId: String, index: Int): SheetDraft =
        updateClient(draft, clientId) { c ->
            if (index !in c.suspectedHandwriting.indices) throw IllegalArgumentException("That text is no longer listed.")
            c.copy(suspectedHandwriting = c.suspectedHandwriting.filterIndexed { i, _ -> i != index })
        }

    fun deleteClient(draft: SheetDraft, clientId: String): SheetDraft {
        requireClient(draft, clientId)
        return withGroups(draft, groupsOf(draft).map { g -> g.filterNot { it.id == clientId } })
    }

    /** Moves a client to an existing stop, or to a new stop of its own when [toStopIndex] is null (a split). */
    fun moveClient(draft: SheetDraft, clientId: String, toStopIndex: Int?): SheetDraft {
        requireClient(draft, clientId)
        val client = draft.clients.first { it.id == clientId }
        val groups = groupsOf(draft)
        val targetKey = toStopIndex?.let { index ->
            stopKey(groups.getOrNull(index) ?: throw IllegalArgumentException("That stop no longer exists."))
        }
        val remaining = groups.map { g -> g.filterNot { it.id == clientId } }
        val placed = if (targetKey == null) {
            remaining + listOf(listOf(client))
        } else {
            val index = remaining.indexOfFirst { it.isNotEmpty() && stopKey(it) == targetKey }
            if (index < 0) throw IllegalArgumentException("That stop no longer exists.")
            remaining.mapIndexed { i, g -> if (i == index) g + client else g }
        }
        return withGroups(draft, placed)
    }

    /** Merges every client of stop [fromStopIndex] into stop [intoStopIndex]. */
    fun mergeStops(draft: SheetDraft, fromStopIndex: Int, intoStopIndex: Int): SheetDraft {
        require(fromStopIndex != intoStopIndex) { "Pick a different stop to merge into." }
        val groups = groupsOf(draft)
        val from = groups.getOrNull(fromStopIndex) ?: throw IllegalArgumentException("That stop no longer exists.")
        require(groups.getOrNull(intoStopIndex) != null) { "That stop no longer exists." }
        val merged = groups.mapIndexedNotNull { i, g ->
            when (i) {
                fromStopIndex -> null
                intoStopIndex -> g + from
                else -> g
            }
        }
        return withGroups(draft, merged)
    }

    /**
     * Adds a client the sheet did not give us, for example one the parser missed. The printed ID must be new.
     * Meals are not set here: totals will show the difference until the client's meals are entered.
     */
    fun addClient(draft: SheetDraft, id: String, rawName: String, rawAddress: String): SheetDraft {
        val cleanId = id.trim()
        require(Regex("""\d{3,5}""").matches(cleanId)) { "Client ID should be 3 to 5 digits." }
        require(draft.clients.none { it.id == cleanId }) { "Client $cleanId is already on this sheet." }
        val name = NameParser.parse(rawName.trim())
            ?: throw IllegalArgumentException("Type the name as SURNAME Firstname, for example DAVIS Dorothy.")
        val address = AddressParser.parse(rawAddress.trim())
            ?: throw IllegalArgumentException("Type the address with a street number and street name.")
        val client = Client(
            id = cleanId,
            name = name,
            rawName = rawName.trim(),
            address = address.address,
            rawAddress = rawAddress.trim(),
            instructions = "",
            meals = emptyList(),
            labels = emptyList(),
            flags = emptySet(),
            hints = emptyList(),
            temporaryAddress = null,
            suspectedHandwriting = emptyList(),
            needsReview = emptySet(),
            mealErrors = emptyList(),
            sourcePageIndex = -1,
            sheetOrder = (draft.clients.maxOfOrNull { it.sheetOrder } ?: -1) + 1,
        )
        return withGroups(draft, placeByAddress(groupsOf(draft), client))
    }

    // Helpers

    private fun updateClient(draft: SheetDraft, clientId: String, change: (Client) -> Client): SheetDraft {
        requireClient(draft, clientId)
        val groups = groupsOf(draft).map { g -> g.map { if (it.id == clientId) change(it) else it } }
        return withGroups(draft, groups)
    }

    private fun requireClient(draft: SheetDraft, clientId: String) {
        require(draft.clients.any { it.id == clientId }) { "Client $clientId is not on this sheet." }
    }

    private fun groupsOf(draft: SheetDraft): List<List<Client>> = draft.stops.map { it.clients }

    /** Adds the client to the stop with its address, or starts a new stop. */
    private fun placeByAddress(groups: List<List<Client>>, client: Client): List<List<Client>> {
        val key = stopKey(listOf(client))
        val index = groups.indexOfFirst { it.isNotEmpty() && stopKey(it) == key }
        return if (index < 0) groups + listOf(listOf(client)) else groups.mapIndexed { i, g -> if (i == index) g + client else g }
    }

    private fun stopKey(clients: List<Client>): String {
        val first = clients.first()
        return first.address?.key ?: "raw:${first.rawAddress.lowercase()}"
    }

    /** Rebuilds the stops from client groups. Empty groups are dropped. */
    private fun withGroups(draft: SheetDraft, groups: List<List<Client>>): SheetDraft {
        val stops = groups.filter { it.isNotEmpty() }.map { group ->
            Stop(
                address = group.first().address,
                rawAddress = group.first().rawAddress,
                clients = group,
                sheetOrder = group.minOf { it.sheetOrder },
            )
        }
        return draft.copy(stops = stops)
    }
}
