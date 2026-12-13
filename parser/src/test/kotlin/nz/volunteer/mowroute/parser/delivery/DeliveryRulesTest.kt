package nz.volunteer.mowroute.parser.delivery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryRulesTest {

    @Test
    fun speedLockStartsAboveTenKilometresPerHour() {
        assertFalse(DeliveryRules.isSpeedLocked(null))
        assertFalse(DeliveryRules.isSpeedLocked(0f))
        assertFalse(DeliveryRules.isSpeedLocked(2.7f))   // 9.7 km/h, walking pace
        assertTrue(DeliveryRules.isSpeedLocked(2.9f))    // 10.4 km/h
        assertTrue(DeliveryRules.isSpeedLocked(13.9f))   // 50 km/h
    }

    @Test
    fun nextPendingSkipsRecordedStopsInOrder() {
        val order = listOf("a", "b", "c")
        assertEquals("a", DeliveryRules.nextPending(order, emptyMap()))
        assertEquals("c", DeliveryRules.nextPending(order, mapOf("a" to DeliveryOutcome.DELIVERED, "b" to DeliveryOutcome.SKIPPED)))
        assertNull(DeliveryRules.nextPending(order, mapOf("a" to DeliveryOutcome.NO_ANSWER, "b" to DeliveryOutcome.FAILED, "c" to DeliveryOutcome.DELIVERED)))
    }

    @Test
    fun noAnswerCountsAsRecordedSoTheRunMovesOn() {
        val order = listOf("a", "b")
        assertEquals("b", DeliveryRules.nextPending(order, mapOf("a" to DeliveryOutcome.NO_ANSWER)))
    }

    @Test
    fun mealIsLateAfterSixtyMinutes() {
        val start = 1_000_000L
        assertFalse(DeliveryRules.isMealLate(start, start + 59 * 60_000L))
        assertFalse(DeliveryRules.isMealLate(start, start + 60 * 60_000L))
        assertTrue(DeliveryRules.isMealLate(start, start + 61 * 60_000L))
    }

    @Test
    fun unitAddressIsSpokenAsUnitAndNumber() {
        assertEquals("unit 2, 192 New Windsor Road, New Windsor", DeliveryRules.speakableAddress("2/192 New Windsor Road, New Windsor"))
        assertEquals("13 Dundee Place, Blockhouse Bay", DeliveryRules.speakableAddress("13 Dundee Place, Blockhouse Bay"))
    }

    @Test
    fun tallyCountsEveryOutcomeAndTodo() {
        val order = listOf("a", "b", "c", "d")
        val tally = DeliveryRules.tally(order, mapOf("a" to DeliveryOutcome.DELIVERED, "b" to DeliveryOutcome.DELIVERED, "c" to DeliveryOutcome.NO_ANSWER))
        assertEquals(2, tally["Delivered"])
        assertEquals(1, tally["No answer"])
        assertEquals(0, tally["Skipped"])
        assertEquals(1, tally["To do"])
    }

    @Test
    fun elapsedMinutesHandlesNullInvertedAndWholeMinutes() {
        val start = 1_000_000L
        assertNull(DeliveryRules.elapsedMinutes(null, start + 60_000L))
        assertNull(DeliveryRules.elapsedMinutes(start, start - 1L))
        assertEquals(0, DeliveryRules.elapsedMinutes(start, start + 59_000L))
        assertEquals(18, DeliveryRules.elapsedMinutes(start, start + 18 * 60_000L))
        assertEquals(18, DeliveryRules.mealOutMinutes(start, start + 18 * 60_000L))
    }

    @Test
    fun summaryTextListsEveryStopWithTimingAndOutcome() {
        val text = RunSummaryText.build(
            routeTitle = "H4 - KEA - Avondale",
            sheetDate = "Monday 7 December 2026",
            pickedUpTime = "11:24",
            totalFromPickupMinutes = 65,
            volunteerName = "Alex Volunteer",
            volunteerEmail = "alex.volunteer",
            volunteerPhone = "021 555 0199",
            rows = listOf(
                SummaryRow(
                    number = 1,
                    address = "2/192 New Windsor Road",
                    outcome = DeliveryOutcome.DELIVERED,
                    clientIds = listOf("9246"),
                    recordedAtTime = "11:42",
                    mealOutMinutes = 18,
                    mealLate = false,
                    fromPickupMinutes = 18,
                    sincePreviousMinutes = 18,
                ),
                SummaryRow(
                    number = 2,
                    address = "6 Ted William Street",
                    outcome = DeliveryOutcome.NO_ANSWER,
                    clientIds = listOf("3209"),
                    recordedAtTime = "12:29",
                    mealOutMinutes = 65,
                    mealLate = true,
                    fromPickupMinutes = 65,
                    sincePreviousMinutes = 47,
                ),
                SummaryRow(
                    number = 3,
                    address = "44 Peter Buck Road",
                    outcome = null,
                    clientIds = listOf("8150", "8151"),
                ),
            ),
        )
        assertTrue(text.contains("New Zealand Red Cross – Meals on Wheels"))
        assertTrue(text.contains("Meals run: H4 - KEA - Avondale"))
        assertTrue(text.contains("Volunteer: Alex Volunteer · 021 555 0199 · alex.volunteer"))
        assertTrue(text.contains("Picked up: 11:24"))
        assertTrue(text.contains("Total from pickup: 65 min"))
        assertTrue(text.contains("Stops: 2 of 3 recorded"))
        assertTrue(text.contains("Max meal out: 65 min"))
        assertTrue(text.contains("1. 2/192 New Windsor Road (9246): Delivered [11:42, 18 min from pickup, +18 since last, meal out 18 min]"))
        assertTrue(text.contains("2. 6 Ted William Street (3209): No answer [12:29, 65 min from pickup, +47 since last, meal out 65 min (late)]"))
        assertTrue(text.contains("3. 44 Peter Buck Road (8150, 8151): To do"))
    }

    @Test
    fun reportFileNameUsesDeliveryDateAndRouteName() {
        assertEquals(
            "2026-12-07-H4-KEA-Avondale.pdf",
            DeliveryRules.reportFileName("2026-12-07", "H4 - KEA - Avondale", 7L),
        )
        assertEquals(
            "H4-KEA-Avondale.pdf",
            DeliveryRules.reportFileName(null, "H4 / KEA: Avondale!", 7L),
        )
        assertEquals(
            "run-7.pdf",
            DeliveryRules.reportFileName(null, "   ", 7L),
        )
    }

    @Test
    fun cutoffTimeCalculationAndFollowUpFormatting() {
        assertEquals(13 to 30, DeliveryRules.parseCutoffTime("13:30"))
        assertNull(DeliveryRules.parseCutoffTime("25:00"))
        assertEquals(15, DeliveryRules.minutesToCutoff(13, 15))
        assertEquals(0, DeliveryRules.minutesToCutoff(13, 30))
        assertEquals(-12, DeliveryRules.minutesToCutoff(13, 42))
        assertEquals("1:30 PM", DeliveryRules.formatCutoff12h(13, 30))
        assertEquals(
            "Not sighted · Client unwell · Left in grey chilly bin",
            DeliveryRules.formatFollowUpNote(
                setOf(
                    nz.volunteer.mowroute.parser.delivery.FollowUpTag.UNWELL,
                    nz.volunteer.mowroute.parser.delivery.FollowUpTag.NOT_SIGHTED,
                ),
                "  Left in grey chilly bin ",
            ),
        )
    }

    @Test
    fun reportEmailFormatsSubjectAndBody() {
        assertEquals(
            "New Zealand Red Cross – Meals on Wheels run report – H4 - KEA - Avondale (Monday 7 December 2026)",
            nz.volunteer.mowroute.parser.delivery.RunReportEmail.subject("H4 - KEA - Avondale", "Monday 7 December 2026"),
        )
        assertEquals(
            "New Zealand Red Cross – Meals on Wheels run report",
            nz.volunteer.mowroute.parser.delivery.RunReportEmail.subject(null, "  "),
        )
        val body = nz.volunteer.mowroute.parser.delivery.RunReportEmail.body(
            recipientName = "Sam Coordinator",
            recipientRole = "Run Coordinator",
            routeTitle = "H4 - KEA - Avondale",
            sheetDate = "Monday 7 December 2026",
            tally = linkedMapOf("Delivered" to 2, "Left in cooler (not sighted)" to 1, "No answer" to 1, "Skipped" to 0),
            maxMealOutMinutes = 18,
            pickedUpTime = "11:24",
            lastDropTime = "12:05",
            totalMinutes = 41,
            volunteerName = "Alex Volunteer",
            volunteerPhone = "021 555 0100",
            volunteerEmail = null,
            rows = listOf(
                SummaryRow(
                    number = 2,
                    address = "1 Example Street",
                    outcome = DeliveryOutcome.LEFT_IN_COOLER,
                    clientIds = listOf("1111"),
                    followUpNote = "Not sighted",
                ),
            ),
        )
        assertTrue(body.startsWith("Hi Sam,"))
        assertTrue(body.contains("- Delivered: 2"))
        assertTrue(body.contains("- Left in cooler (not sighted): 1"))
        assertTrue(!body.contains("Skipped"))
        assertTrue(body.contains("Max meal out: 18 min"))
        assertTrue(body.contains("Follow-up / unsighted:"))
        assertTrue(body.contains("Stop 2 (1 Example Street [1111])"))
        assertTrue(body.contains("Alex Volunteer"))
        assertTrue(body.contains("Prepared for Sam Coordinator (Run Coordinator)"))
    }
}
