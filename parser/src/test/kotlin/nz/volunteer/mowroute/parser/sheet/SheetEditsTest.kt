package nz.volunteer.mowroute.parser.sheet

import java.io.File
import java.time.LocalDate
import nz.volunteer.mowroute.parser.ocr.OcrJson
import nz.volunteer.mowroute.parser.ocr.OcrPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class SheetEditsTest {

    private fun synthetic(): SheetDraft {
        val url = javaClass.classLoader.getResource("synthetic/ocr-synthetic-page.json")!!
        val page: OcrPage = OcrJson.decode(url.readText()).pages.single()
        return SheetDraft.from(OnDeviceSheetParser().parse(listOf(page)))
    }

    private fun real(): SheetDraft {
        val dir = File("src/test/resources/real")
        val files = dir.listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.name }
        assumeTrue("no real fixtures on this machine", files.size == 2)
        val pages = files.map { OcrJson.decode(it.readText()).pages.single() }
        return SheetDraft.from(OnDeviceSheetParser().parse(pages))
    }

    private fun SheetDraft.stopIdsOf(clientId: String): List<String> =
        stops.first { s -> s.clients.any { it.id == clientId } }.clients.map { it.id }

    @Test
    fun draftKeepsStopsAndMetaFromTheParser() {
        val draft = synthetic()
        assertEquals(listOf(listOf("1111", "3333"), listOf("2222")), draft.stops.map { s -> s.clients.map { it.id } })
        assertEquals(LocalDate.of(2026, 12, 7), draft.header.sheetDate)
        assertEquals(3, draft.reconciliation.checks.single { it.label == "Clients" }.computed)
    }

    @Test
    fun renameAcceptsSurnameFirstnameAndRejectsOtherText() {
        val draft = SheetEdits.rename(synthetic(), "2222", "WHITE Samuel")
        val client = draft.clients.single { it.id == "2222" }
        assertEquals("Samuel White", client.name?.display)
        assertEquals("WHITE Samuel", client.rawName)

        assertThrows(IllegalArgumentException::class.java) {
            SheetEdits.rename(synthetic(), "2222", "sam 99")
        }
    }

    @Test
    fun changingAddressToAnExistingStopMergesIntoIt() {
        val draft = SheetEdits.setAddress(synthetic(), "2222", "1 Example Street Testville")
        assertEquals(1, draft.stops.size)
        assertEquals(listOf("1111", "3333", "2222"), draft.stops.single().clients.map { it.id })
    }

    @Test
    fun changingAddressToANewPlaceStartsANewStop() {
        val draft = SheetEdits.setAddress(synthetic(), "1111", "7 Brand New Road Testville")
        assertEquals(3, draft.stops.size)
        assertEquals(listOf("3333"), draft.stops.first { s -> s.clients.any { it.id == "3333" } }.clients.map { it.id })
        assertEquals("7 Brand New Road, Testville", draft.stops.first { s -> s.clients.any { it.id == "1111" } }.address?.display)
    }

    @Test
    fun deletingTheLastClientRemovesTheStop() {
        val draft = SheetEdits.deleteClient(synthetic(), "2222")
        assertEquals(1, draft.stops.size)
        assertEquals(2, draft.clients.size)
        assertFalse(draft.clients.any { it.id == "2222" })
    }

    @Test
    fun splitMovesAClientToItsOwnStopAndMoveBackMerges() {
        val split = SheetEdits.moveClient(synthetic(), "3333", toStopIndex = null)
        assertEquals(3, split.stops.size)
        assertEquals(listOf("3333"), split.stopIdsOf("3333"))

        val back = SheetEdits.moveClient(split, "3333", toStopIndex = split.stops.indexOfFirst { s -> s.clients.any { it.id == "1111" } })
        assertEquals(listOf("1111", "3333"), back.stopIdsOf("1111"))
        assertEquals(2, back.stops.size)
    }

    @Test
    fun mergeStopsCombinesClientsAndKeepsTotalsUnchanged() {
        val before = synthetic().reconciliation
        val merged = SheetEdits.mergeStops(synthetic(), fromStopIndex = 1, intoStopIndex = 0)
        assertEquals(1, merged.stops.size)
        assertEquals(3, merged.clients.size)
        assertEquals(before.checks, merged.reconciliation.checks)
    }

    @Test
    fun keepAndDismissSuspectsRemoveThemFromTheReviewList() {
        val withJunk = SheetEdits.dismissSuspect(synthetic(), "2222", index = 0)
        assertTrue(withJunk.clients.single { it.id == "2222" }.suspectedHandwriting.none { it.text == "5" })

        val kept = SheetEdits.keepSuspect(synthetic(), "2222", index = 0)
        val client = kept.clients.single { it.id == "2222" }
        assertTrue(client.suspectedHandwriting.none { it.text == "5" })
        assertTrue(client.instructions.contains("[ADDRESS: 5]"))
    }

    @Test
    fun clientsNeedingReviewCanBeMarkedChecked() {
        val draft = synthetic()
        val column = draft.clients.first { it.id == "2222" }.needsReview.firstOrNull() ?: SheetColumn.NAME
        val checked = SheetEdits.markChecked(draft, "2222", column)
        assertFalse(checked.clients.single { it.id == "2222" }.needsReview.contains(column))
    }

    @Test
    fun flagsAndInstructionsAndLabelsCanBeEdited() {
        var draft = SheetEdits.setFlag(synthetic(), "1111", Flag.DOG, on = true)
        assertTrue(draft.clients.single { it.id == "1111" }.flags.contains(Flag.DOG))
        draft = SheetEdits.setFlag(draft, "1111", Flag.DOG, on = false)
        assertFalse(draft.clients.single { it.id == "1111" }.flags.contains(Flag.DOG))

        draft = SheetEdits.setInstructions(draft, "1111", "  Leave at back door  ")
        assertEquals("Leave at back door", draft.clients.single { it.id == "1111" }.instructions)

        draft = SheetEdits.setLabels(draft, "1111", listOf(" NO PORK ", "", "SOFT DIET"))
        assertEquals(listOf("NO PORK", "SOFT DIET"), draft.clients.single { it.id == "1111" }.labels)
    }

    @Test
    fun mealsCanBeEditedAndInvalidCodesRejected() {
        val edited = SheetEdits.setMeals(synthetic(), "1111", listOf("mn 2 std", "DS 1 SDS"))
        val client = edited.clients.single { it.id == "1111" }
        assertEquals(
            listOf(
                MealLine(MealCategory.MN, 2, MealType.STD),
                MealLine(MealCategory.DS, 1, MealType.SDS),
            ),
            client.meals,
        )
        assertTrue(client.mealErrors.isEmpty())

        assertThrows(IllegalArgumentException::class.java) {
            SheetEdits.setMeals(synthetic(), "1111", listOf("INVALID"))
        }
    }

    @Test
    fun addClientRequiresNewIdNameAndAddress() {
        val draft = SheetEdits.addClient(synthetic(), "4444", "BLACK Ann", "5 New Road Testville")
        assertEquals(4, draft.clients.size)
        assertEquals("Ann Black", draft.clients.single { it.id == "4444" }.name?.display)

        assertThrows(IllegalArgumentException::class.java) { SheetEdits.addClient(synthetic(), "1111", "BLACK Ann", "5 New Road") }
        assertThrows(IllegalArgumentException::class.java) { SheetEdits.addClient(synthetic(), "44", "BLACK Ann", "5 New Road") }
        assertThrows(IllegalArgumentException::class.java) { SheetEdits.addClient(synthetic(), "4444", "Ann", "5 New Road") }
    }

    @Test
    fun deletingAClientUpdatesTheTotalsCheck() {
        val draft = SheetEdits.deleteClient(synthetic(), "2222")
        val clientsCheck = draft.reconciliation.checks.single { it.label == "Clients" }
        assertEquals(2, clientsCheck.computed)
        assertEquals(3, clientsCheck.footer)
        assertEquals(CheckStatus.MISMATCH, clientsCheck.status)
    }

    @Test
    fun draftSurvivesJsonRoundTripAndEditsStillWork() {
        val draft = SheetEdits.setFlag(synthetic(), "3333", Flag.CAUTION, on = true)
        val meta = SheetJson.decodeMeta(SheetJson.encodeMeta(draft.meta))
        val stops = draft.stops.map { SheetJson.decodeStop(SheetJson.encodeStop(it)) }
        val restored = SheetDraft(meta, stops)

        assertEquals(draft.stops, restored.stops)
        assertEquals(draft.meta, restored.meta)
        assertEquals(draft.reconciliation.checks, restored.reconciliation.checks)
        assertNull(restored.clients.single { it.id == "2222" }.temporaryAddress)
    }

    @Test
    fun realSheetRoundTripsAndMergeKeepsPairs() {
        val draft = real()
        val stops = draft.stops.map { SheetJson.decodeStop(SheetJson.encodeStop(it)) }
        assertEquals(draft.stops, stops)

        val pairIndex = draft.stops.indexOfFirst { s -> s.clients.any { it.id == "8666" } }
        val singleIndex = draft.stops.indexOfFirst { s -> s.clients.any { it.id == "8397" } }
        val merged = SheetEdits.mergeStops(draft, fromStopIndex = singleIndex, intoStopIndex = pairIndex)
        assertEquals(10, merged.stops.size)
        assertEquals(listOf("8666", "8667", "8397"), merged.stopIdsOf("8397"))
        assertEquals(draft.reconciliation.checks, merged.reconciliation.checks)
    }
}
