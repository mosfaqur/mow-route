package nz.volunteer.mowroute.parser.route

import nz.volunteer.mowroute.parser.sheet.Address
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteRulesTest {

    private val cbd = LatLng(-36.8485, 174.7633)
    private val sydney = LatLng(-33.8688, 151.2093)

    private val webster = Address(unit = null, number = "48", street = "Webster Avenue", suburb = "Mount Roskill")
    private val unit = Address(unit = "2", number = "192", street = "New Windsor Road", suburb = "New Windsor")

    @Test
    fun aucklandBoundsIncludeTheCityAndExcludeSydney() {
        assertTrue(Geo.inAuckland(cbd))
        assertFalse(Geo.inAuckland(sydney))
    }

    @Test
    fun distanceIsRoughlyRight() {
        // Auckland CBD to Sydney is about 2,150 km.
        val km = Geo.distanceMeters(cbd, sydney) / 1000
        assertTrue("was $km km", km in 2100.0..2200.0)
    }

    @Test
    fun polylineMatchesGooglesPublishedExample() {
        val points = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, points.size)
        assertEquals(38.5, points[0].lat, 1e-5)
        assertEquals(-120.2, points[0].lng, 1e-5)
        assertEquals(40.7, points[1].lat, 1e-5)
        assertEquals(-120.95, points[1].lng, 1e-5)
        assertEquals(43.252, points[2].lat, 1e-5)
        assertEquals(-126.453, points[2].lng, 1e-5)
    }

    @Test
    fun polylineRoundTrips() {
        val original = listOf(cbd, LatLng(-36.90, 174.80), LatLng(-36.95, 174.70))
        val decoded = Polyline.decode(Polyline.encode(original))
        original.zip(decoded).forEach { (a, b) ->
            assertEquals(a.lat, b.lat, 1e-5)
            assertEquals(a.lng, b.lng, 1e-5)
        }
    }

    @Test
    fun geocodeAcceptsMatchingNumberAndStreetInAuckland() {
        val candidate = GeocodeCandidate("48 Webster Avenue, Mount Roskill, Auckland 1041, New Zealand", LatLng(-36.91, 174.73))
        assertEquals(GeocodeStatus.OK, GeocodeRules.judge(webster, candidate).status)
    }

    @Test
    fun geocodeChecksWhenNumberDoesNotMatch() {
        // 148 is not 48: a substring match must not count.
        val candidate = GeocodeCandidate("148 Webster Avenue, Mount Roskill, Auckland", LatLng(-36.91, 174.73))
        assertEquals(GeocodeStatus.CHECK, GeocodeRules.judge(webster, candidate).status)
    }

    @Test
    fun geocodeChecksUnitAddressesAgainstTheStreetNumber() {
        val candidate = GeocodeCandidate("2/192 New Windsor Road, New Windsor, Auckland 0600", LatLng(-36.87, 174.68))
        assertEquals(GeocodeStatus.OK, GeocodeRules.judge(unit, candidate).status)
    }

    @Test
    fun geocodeChecksResultsOutsideAuckland() {
        val candidate = GeocodeCandidate("48 Webster Avenue, Sydney NSW", sydney)
        val judged = GeocodeRules.judge(webster, candidate)
        assertEquals(GeocodeStatus.CHECK, judged.status)
        assertTrue(judged.reason!!.contains("outside Auckland"))
    }

    @Test
    fun noCandidateIsNotFound() {
        assertEquals(GeocodeStatus.NOT_FOUND, GeocodeRules.judge(webster, null).status)
    }

    @Test
    fun localOrderIsAPermutationAndNoWorseThanNearestNeighbourAlone() {
        val points = listOf(
            LatLng(-36.90, 174.70), LatLng(-36.85, 174.76), LatLng(-36.92, 174.74),
            LatLng(-36.88, 174.72), LatLng(-36.86, 174.80), LatLng(-36.95, 174.68),
        )
        val origin = LatLng(-36.87, 174.75)
        val order = RouteOrdering.order(points, origin)
        assertEquals(points.indices.toSet(), order.toSet())
        assertEquals(points.size, order.size)

        val nearest = RouteOrdering.order(points, origin).let { it }
        val withoutOpt = mutableListOf<Int>()
        val remaining = points.indices.toMutableSet()
        var current = origin
        while (remaining.isNotEmpty()) {
            val next = remaining.minBy { Geo.distanceMeters(current, points[it]) }
            withoutOpt += next; remaining -= next; current = points[next]
        }
        val optimised = RouteOrdering.pathLength(nearest, points, origin)
        val greedy = RouteOrdering.pathLength(withoutOpt, points, origin)
        assertTrue("2-opt $optimised should not exceed greedy $greedy", optimised <= greedy + 1e-6)
    }

    @Test
    fun localOrderWithoutOriginKeepsTheFirstPointFirst() {
        val points = listOf(LatLng(-36.9, 174.7), LatLng(-36.85, 174.76), LatLng(-36.92, 174.74))
        assertEquals(0, RouteOrdering.order(points, origin = null).first())
    }

    @Test
    fun lastStopEndDropsTheReturnLegWhileLoopAndReturnHomeKeepIt() {
        val legs = listOf(RouteLeg(1000, 120), RouteLeg(2000, 300), RouteLeg(5000, 600))
        assertEquals(3000 to 420, RouteTotals.summarise(legs, EndOption.LAST_STOP, hasLoopLeg = true))
        assertEquals(8000 to 1020, RouteTotals.summarise(legs, EndOption.LOOP_TO_START, hasLoopLeg = true))
        assertEquals(8000 to 1020, RouteTotals.summarise(legs, EndOption.RETURN_HOME, hasLoopLeg = true))
    }

    @Test
    fun runPlanWithReturnHomeRoundTripsThroughJson() {
        val plan = RunPlan(
            mode = OrderMode.OPTIMISED,
            endOption = EndOption.RETURN_HOME,
            order = listOf("a", "b"),
            encodedPolyline = null,
            legs = listOf(RouteLeg(1000, 120), RouteLeg(2000, 300), RouteLeg(4000, 500)),
            source = PlanSource.ROUTES_API,
        )
        val encoded = nz.volunteer.mowroute.parser.sheet.SheetJson.encodePlan(plan)
        val decoded = nz.volunteer.mowroute.parser.sheet.SheetJson.decodePlan(encoded)
        assertEquals(EndOption.RETURN_HOME, decoded.endOption)
        assertEquals(7000 to 920, RouteTotals.summarise(decoded.legs, decoded.endOption, hasLoopLeg = true))
    }
}
