package nz.volunteer.mowroute.parser.sheet

import java.io.File
import java.time.LocalDate
import nz.volunteer.mowroute.parser.ocr.OcrBlock
import nz.volunteer.mowroute.parser.ocr.OcrBox
import nz.volunteer.mowroute.parser.ocr.OcrElement
import nz.volunteer.mowroute.parser.ocr.OcrJson
import nz.volunteer.mowroute.parser.ocr.OcrLine
import nz.volunteer.mowroute.parser.ocr.OcrPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Behaviour checks: the synthetic fixture (always runs), real pages with changes (when the real dumps exist). */
class SheetParserEdgeCasesTest {

    private fun synthetic(): OcrPage {
        val url = javaClass.classLoader.getResource("synthetic/ocr-synthetic-page.json")!!
        return OcrJson.decode(url.readText()).pages.single()
    }

    private fun realPages(): List<OcrPage> {
        val dir = File("src/test/resources/real")
        val files = dir.listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.name }
        assumeTrue("no real fixtures on this machine", files.size == 2)
        return files.map { OcrJson.decode(it.readText()).pages.single() }
    }

    /** Adds a single word at a position, as a stray pen mark would appear to OCR. */
    private fun OcrPage.withWord(text: String, left: Int, top: Int, confidence: Float, angle: Float = 0f, height: Int = 20): OcrPage {
        val box = OcrBox(left, top, left + 11 * text.length, top + height)
        val line = OcrLine(text, box, confidence, angle, listOf(OcrElement(text, box, confidence)))
        return copy(blocks = blocks + OcrBlock(text, box, listOf(line)))
    }

    @Test
    fun syntheticSheetParsesThreeClientsAndTwoStops() {
        val sheet = OnDeviceSheetParser().parse(listOf(synthetic()))

        assertEquals(listOf("1111", "2222", "3333"), sheet.clients.map { it.id })
        assertEquals(2, sheet.stops.size)
        assertEquals(listOf(listOf("1111", "3333"), listOf("2222")), sheet.stops.map { s -> s.clients.map { it.id } })
        assertEquals("1 Example Street, Testville", sheet.clients[0].address?.display)
        assertEquals("BROWN Lee", sheet.clients[2].rawName)
        assertEquals("Lee Brown", sheet.clients[2].name?.let { "${it.firstName} ${it.surname}" })
    }

    @Test
    fun syntheticPenMarksAreRejectedAndTotalsMatch() {
        val sheet = OnDeviceSheetParser().parse(listOf(synthetic()))
        val second = sheet.clients.single { it.id == "2222" }

        val rejected = second.suspectedHandwriting.map { it.text }
        assertTrue("stray '5' should be rejected: $rejected", "5" in rejected)
        assertTrue("tilted 'rusty' should be rejected: $rejected", "rusty" in rejected)
        assertEquals("9 Sample Road, Testville", second.address?.display)
        assertEquals("CAUTION - STEP", second.instructions)
        assertEquals(setOf(Flag.CAUTION), second.flags)

        assertTrue(sheet.reconciliation.matches)
        val checks = sheet.reconciliation.checks.associateBy { it.label }
        assertEquals(CheckStatus.OK, checks.getValue("MN").status)
        assertEquals(CheckStatus.OK, checks.getValue("SM").status)
        assertEquals(CheckStatus.OK, checks.getValue("Clients").status)
    }

    @Test
    fun pagesScannedInReverseOrderGiveTheSameSheet() {
        val pages = realPages()
        val forward = OnDeviceSheetParser().parse(pages)
        val reversed = OnDeviceSheetParser().parse(pages.reversed())

        assertEquals(forward.clients.map { it.id }, reversed.clients.map { it.id })
        assertEquals(listOf(66, 67), reversed.pages.map { it.pageNumber })
        assertTrue(reversed.reconciliation.matches)
    }

    @Test
    fun duplicatePageIsKeptOnceAndReported() {
        val pages = realPages()
        val sheet = OnDeviceSheetParser().parse(listOf(pages[0], pages[1], pages[0]))

        assertEquals(13, sheet.clients.size)
        assertEquals(11, sheet.stops.size)
        assertTrue(sheet.warnings.any { it.contains("duplicate scan") })
        assertTrue(sheet.reconciliation.matches)
    }

    @Test
    fun missingPageIsReported() {
        // Relabel page 66 as page 65, so pages 65 and 67 are scanned and 66 is missing.
        val pages = realPages()
        val relabelled = pages[0].copy(
            blocks = pages[0].blocks.map { block ->
                block.copy(lines = block.lines.map { line ->
                    line.copy(
                        text = line.text.replace("66", "65"),
                        elements = line.elements.map { e -> if (e.text == "66") e.copy(text = "65") else e },
                    )
                })
            },
        )
        val sheet = OnDeviceSheetParser().parse(listOf(relabelled, pages[1]))
        assertEquals(listOf(65, 67), sheet.pages.map { it.pageNumber })
        assertTrue(sheet.warnings.any { it.contains("Pages 66 to 66 were not scanned") })
    }

    @Test
    fun junkInNameAndInstructionColumnsIsRejected() {
        val pages = realPages()
        val page67 = pages[1]
            // lowercase scrap in the Name column, beside WILLIEMS Udo (row 4514)
            .withWord("xk", left = 690, top = 170, confidence = 0.9f)
            // faint tilted scribble in the Instructions column of row 8150
            .withWord("zzq", left = 1000, top = 560, confidence = 0.3f, angle = 6f, height = 60)
        val sheet = OnDeviceSheetParser().parse(listOf(pages[0], page67))
        val byId = sheet.clients.associateBy { it.id }

        assertEquals("Udo Williems", byId.getValue("4514").name?.display)
        assertTrue(byId.getValue("4514").suspectedHandwriting.any { it.text == "xk" })
        assertFalse(byId.getValue("8150").instructions.contains("zzq"))
        assertTrue(byId.getValue("8150").suspectedHandwriting.any { it.text == "zzq" })
    }

    @Test
    fun meaningfulRejectedTextStaysVisibleForReview() {
        val sheet = OnDeviceSheetParser().parse(realPages())
        val allSuspects = sheet.clients.flatMap { it.suspectedHandwriting }
        assertTrue(allSuspects.isNotEmpty())
        assertTrue(allSuspects.all { it.reason.isNotBlank() })
    }

    // Rules, checked directly

    @Test
    fun mealCodesTolerateOcrConfusionsAndMissingSpaces() {
        assertEquals(MealLine(MealCategory.MN, 1, MealType.SM), MealCodes.parse("MN 1 SM"))
        assertEquals(MealLine(MealCategory.MN, 1, MealType.SM), MealCodes.parse("MN1SM"))
        assertEquals(MealLine(MealCategory.DS, 1, MealType.SDS), MealCodes.parse("DS I SDS"))
        assertEquals(MealLine(MealCategory.DS, 1, MealType.SDS), MealCodes.parse("D5 1 SD5"))
        assertEquals(MealLine(MealCategory.MN, 0, MealType.STD), MealCodes.parse("MN O STD"))
        assertEquals(MealLine(MealCategory.FMN, 2, MealType.FSM), MealCodes.parse("FMN2FSM"))
        assertNull(MealCodes.parse("MN 1 XYZ"))
    }

    @Test
    fun labelsRecoverTheSlashLostByOcr() {
        assertEquals("NO PORK / FISH", LabelText.normalise("NO PORKIFISH"))
        assertEquals("NO PORK / FISH", LabelText.normalise("NO PORK / FISH"))
        assertEquals("MINCED / MOIST", LabelText.normalise("MINCED/MOIST"))
    }

    @Test
    fun addressUnitWrapAndMcNamesAreNormalised() {
        val unit = AddressParser.parse("2 / 192 New Windsor Road New Windsor")!!.address
        assertEquals("2", unit.unit)
        assertEquals("192", unit.number)
        assertEquals("2/192 New Windsor Road, New Windsor", unit.display)

        val mc = AddressParser.parse("15 MCAlister Place Mount Roskill)")!!
        assertEquals("15 McAlister Place, Mount Roskill", mc.address.display)
        assertEquals(listOf(")"), mc.strippedMarks)
    }

    @Test
    fun surnamesAreTitleCasedForDisplay() {
        assertEquals("Clara D'Souza", NameParser.parse("D'SOUZA Clara")!!.let { "${it.firstName} ${it.surname}" })
        assertNull(NameParser.parse("route"))
    }

    @Test
    fun addressChangeRangeCrossingNewYearIsPlacedCorrectly() {
        val text = "ADDRESS CHANGE FOR 28/12-03/01 ONLY"

        val afterNewYear = InstructionAnalysis.analyse(text, LocalDate.of(2027, 1, 1)).temporary!!
        assertEquals(LocalDate.of(2026, 12, 28), afterNewYear.start)
        assertEquals(LocalDate.of(2027, 1, 3), afterNewYear.end)
        assertTrue(afterNewYear.coversSheetDate)

        val beforeNewYear = InstructionAnalysis.analyse(text, LocalDate.of(2026, 12, 30)).temporary!!
        assertTrue(beforeNewYear.coversSheetDate)

        val outside = InstructionAnalysis.analyse(text, LocalDate.of(2026, 12, 20)).temporary!!
        assertFalse(outside.coversSheetDate)
    }

    @Test
    fun instructionFlagsFollowTheBrief() {
        val dog = InstructionAnalysis.analyse("LARGE DOG AT PROPERTY", null).flags
        assertEquals(setOf(Flag.DOG), dog)
        val caution = InstructionAnalysis.analyse("CAUTION - PATH IS SLIPPERY", null).flags
        assertEquals(setOf(Flag.CAUTION), caution)
        val hearing = InstructionAnalysis.analyse("client has poor hearing,sight", null).flags
        assertEquals(setOf(Flag.HEARING_OR_SIGHT), hearing)
        assertTrue(InstructionAnalysis.analyse("Knock hard", null).flags.contains(Flag.HEARING_OR_SIGHT))
    }
}
