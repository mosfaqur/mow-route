package nz.volunteer.mowroute.parser.sheet

import java.io.File
import java.time.LocalDate
import nz.volunteer.mowroute.parser.ocr.OcrJson
import nz.volunteer.mowroute.parser.ocr.OcrPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The ground truth from the brief (section 2), checked against the real sheet photos (pages 66 and 67).
 * Requires the git-ignored dumps in src/test/resources/real; skipped on a fresh clone.
 *
 * Instructions are compared ignoring whitespace: OCR spacing around hyphens and ampersands is not reliable.
 */
class RealSheetGroundTruthTest {

    private data class Expected(
        val id: String,
        val displayName: String,
        val address: String,
        val instructions: String,
        val meals: List<String>,
        val labels: List<String>,
        val flags: Set<Flag>,
    )

    private val expected = listOf(
        Expected("8397", "Dorothy Davis", "13 Dundee Place, Blockhouse Bay",
            "Front door - DO NOT LEAVE IN LETTERBOX - leave at front door in box",
            listOf("MN 1 SM", "DS 1 SDS"), listOf("NO PORK / FISH"), emptySet()),
        Expected("8350", "Robert Graham", "179 White Swan Road, Mount Roskill",
            "Front door - knock - if no answer, please leave in chilly bin",
            listOf("MN 1 SM", "DS 1 SDS"), listOf("MINCED / MOIST"), emptySet()),
        Expected("9309", "Jai Nath", "48 Webster Avenue, Mount Roskill",
            "ADDRESS CHANGE FOR 03/12-11/12 ONLY",
            listOf("MN 1 SM", "DS 1 SDS"), listOf("NO BEEF"), setOf(Flag.TEMPORARY_ADDRESS)),
        Expected("4519", "Raymond Goode", "37 Marion Avenue, Mount Roskill",
            "To Front Door - client has poor hearing,sight,mobility - IMPORTANT - LEAVE MEAL ON THE TABLE AT THE DOOR (he wont answer the door) HE CANNOT BEND DOWN TO PICK UP, falls over if left on the ground",
            listOf("MN 1 STD", "DS 1 SDS"), emptyList(), setOf(Flag.HEARING_OR_SIGHT)),
        Expected("8666", "Frank Booth", "15 McAlister Place, Mount Roskill",
            "Meals for husband and wife - front door",
            listOf("MN 1 SM", "DS 1 SDS"), listOf("NO PORK"), emptySet()),
        Expected("8667", "Sandra Brinkman", "15 McAlister Place, Mount Roskill",
            "Meals for husband and wife - front door",
            listOf("MN 1 SM", "DS 1 SDS"), listOf("NO PORK"), emptySet()),
        Expected("5165", "John Dutton", "28 McAlister Place, Mount Roskill",
            "To Front Door- client has poor mobility",
            listOf("MN 1 SM", "DS 1 SD"), listOf("SOFT DIET / NO RICE PLEASE", "NO RICE PUDDING"), emptySet()),
        Expected("1018", "Clara D'Souza", "13 Wayne Place, Mount Roskill",
            "Off John Davis Rd- TO FRONT DOOR- client has poor sight, hearing, mobility",
            listOf("MN 1 STD", "DS 1 SDS"), emptyList(), setOf(Flag.HEARING_OR_SIGHT)),
        Expected("4514", "Udo Williams", "28 Mary Dreaver Street, New Windsor",
            "To Front Door- Knock Hard- Client 'Deaf', poor mobility, sight",
            listOf("MN 1 STD", "DS 1 SDS"), emptyList(), setOf(Flag.HEARING_OR_SIGHT)),
        Expected("9246", "Rossman Fraider", "2/192 New Windsor Road, New Windsor",
            "LARGE DOG AT PROPERTY. Mr Fraider lives in a Kainga Ora apartment building he asked for you to ring the buzzer at the front and give him time to answer the door.",
            listOf("MN 1 STD", "DS 1 SDS"), emptyList(), setOf(Flag.DOG)),
        Expected("3209", "Lois Reid", "6 Ted William Street, New Windsor",
            "CAUTION - PATH IS SLIPPERY, TAKE CARE- To Front Door- please knock & wait - (ted William St is off New Windsor Rd, by #207)",
            listOf("MN 1 SM", "DS 1 SDS"), listOf("NO FISH"), setOf(Flag.CAUTION)),
        Expected("8150", "Janet Lee", "44 Peter Buck Road, New Windsor",
            "MEALS FOR HUSBAND AND WIFE - Park top of driveway, very steep driveway and lots of stairs to the front door. Leave meal in the large chilly bin provided on top left of the drive",
            listOf("MN 1 STD", "DS 1 SDS"), emptyList(), setOf(Flag.CAUTION)),
        Expected("8151", "John Lee", "44 Peter Buck Road, New Windsor",
            "MEALS FOR HUSBAND AND WIFE. Park top of driveway, very steep driveway and lots of steps to the front door. Leave meal in the large chilly bin provided on top left of the drive",
            listOf("MN 1 STD", "DS 1 SDS"), emptyList(), setOf(Flag.CAUTION)),
    )

    /**
     * Known OCR misread: the printed surname is WILLIAMS, OCR reads WILLIEMS. The parser cannot
     * correct it, so the review screen must. The test documents the gap and fails if OCR gets it right,
     * so this entry gets removed.
     */
    private val knownOcrMisreads = mapOf("4514" to "Udo Williems")

    /** Known OCR misread: the closing quote in 'Deaf', is not read. Same rule as above. */
    private val knownInstructionMisreads = mapOf(
        "4514" to "To Front Door- Knock Hard- Client 'Deaf, poor mobility, sight",
    )

    private fun loadRealPages(): List<OcrPage> {
        val dir = File("src/test/resources/real")
        val files = dir.listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.name }
        assumeTrue("no real fixtures on this machine", files.size == 2)
        return files.map { OcrJson.decode(it.readText()).pages.single() }
    }

    private fun MealLine.code(): String = "${category.name} $quantity ${type.name}"

    private fun String.squash(): String = filterNot { it.isWhitespace() }

    private fun parse(pages: List<OcrPage>): ParsedSheet = OnDeviceSheetParser().parse(pages)

    @Test
    fun headerMatchesTheSheet() {
        val sheet = parse(loadRealPages())
        assertEquals("H4 - KEA - Avondale", sheet.header.routeTitle)
        assertEquals("Middlemore", sheet.header.kitchen)
        assertEquals(LocalDate.of(2026, 12, 7), sheet.header.sheetDate)
        assertEquals(listOf(66, 67), sheet.pages.map { it.pageNumber })
        assertTrue(sheet.pages.all { it.totalPages == 74 })
    }

    @Test
    fun thirteenClientsAndElevenStops() {
        val sheet = parse(loadRealPages())
        assertEquals(expected.map { it.id }, sheet.clients.map { it.id })
        assertEquals(11, sheet.stops.size)
        val pairs = sheet.stops.filter { it.clients.size == 2 }.map { stop -> stop.clients.map { it.id } }
        assertEquals(listOf(listOf("8666", "8667"), listOf("8150", "8151")), pairs)
    }

    @Test
    fun eachClientMatchesTheGroundTruth() {
        val sheet = parse(loadRealPages())
        val byId = sheet.clients.associateBy { it.id }

        for (e in expected) {
            val client = byId.getValue(e.id)
            val name = client.name?.display
            if (knownOcrMisreads.containsKey(e.id)) {
                assertEquals("known OCR misread changed; update knownOcrMisreads", knownOcrMisreads[e.id], name)
            } else {
                assertEquals("${e.id} name", e.displayName, name)
            }
            assertEquals("${e.id} address", e.address, client.address?.display)
            val wantedInstructions = knownInstructionMisreads[e.id] ?: e.instructions
            assertEquals("${e.id} instructions", wantedInstructions.squash(), client.instructions.squash())
            assertEquals("${e.id} meals", e.meals, client.meals.map { it.code() })
            assertEquals("${e.id} labels", e.labels, client.labels)
            assertEquals("${e.id} flags", e.flags, client.flags)
        }
    }

    @Test
    fun hintsAndTemporaryAddressAreRead() {
        val byId = parse(loadRealPages()).clients.associateBy { it.id }
        assertTrue(byId.getValue("1018").hints.contains("Off John Davis Rd"))
        assertTrue(byId.getValue("3209").hints.contains("by #207"))

        val temp = byId.getValue("9309").temporaryAddress
        assertNotNull(temp)
        assertEquals(LocalDate.of(2026, 12, 3), temp!!.start)
        assertEquals(LocalDate.of(2026, 12, 11), temp.end)
        assertTrue(temp.coversSheetDate)
    }

    @Test
    fun handwritingIsRejectedAndNeverInAnAcceptedField() {
        val sheet = parse(loadRealPages())

        val suspects = sheet.clients.flatMap { c -> c.suspectedHandwriting.map { c.id to it } }
        val suspectTexts = suspects.map { it.second.text }.toSet()
        for (junk in listOf("pact", "dwehstu", "route", "y")) {
            assertTrue("'$junk' should be rejected as handwriting", junk in suspectTexts)
        }

        for (client in sheet.clients) {
            val accepted = listOfNotNull(client.rawName, client.rawAddress, client.instructions, client.labels.joinToString(" "))
            for (junk in suspects.filter { it.first == client.id }.map { it.second.text }) {
                if (junk.length < 3) continue
                assertFalse(
                    "client ${client.id}: handwriting '$junk' leaked into an accepted field",
                    accepted.any { it.contains(junk) },
                )
            }
        }
    }

    @Test
    fun footerTotalsMatchTheSheet() {
        val sheet = parse(loadRealPages())
        val checks = sheet.reconciliation.checks.associateBy { it.label }

        val expectedTotals = mapOf(
            "MN" to 13, "DS" to 13, "STD" to 6, "SM" to 7, "SDS" to 12, "SD" to 1,
            "FMN" to 0, "FDS" to 0, "FSD" to 0, "Clients" to 13,
        )
        for ((label, total) in expectedTotals) {
            val check = checks.getValue(label)
            assertEquals("$label printed", total, check.footer)
            assertEquals("$label computed", total, check.computed)
            assertEquals("$label status", CheckStatus.OK, check.status)
        }
        // FSM's number is missing from the OCR, so the check is "not read", not a mismatch.
        assertEquals(CheckStatus.NOT_READ, checks.getValue("FSM").status)
        assertTrue(sheet.reconciliation.matches)
    }

    @Test
    fun parserWarnsOnlyForTheExpectedGaps() {
        val sheet = parse(loadRealPages())
        assertFalse(
            "unexpected gap warning: ${sheet.warnings}",
            sheet.warnings.any { it.contains("not scanned") || it.contains("does not match") },
        )
    }
}
