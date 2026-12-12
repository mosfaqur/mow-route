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
    fun summaryTextListsEveryStopWithItsOutcome() {
        val text = RunSummaryText.build(
            routeTitle = "H4 - KEA - Avondale",
            sheetDate = "Monday 7 December 2026",
            rows = listOf(
                SummaryRow(1, "2/192 New Windsor Road", DeliveryOutcome.DELIVERED, listOf("9246")),
                SummaryRow(2, "44 Peter Buck Road", null, listOf("8150", "8151")),
            ),
        )
        assertTrue(text.contains("Meals run: H4 - KEA - Avondale"))
        assertTrue(text.contains("Stops: 1 of 2 recorded"))
        assertTrue(text.contains("1. 2/192 New Windsor Road (9246): Delivered"))
        assertTrue(text.contains("2. 44 Peter Buck Road (8150, 8151): To do"))
    }
}
