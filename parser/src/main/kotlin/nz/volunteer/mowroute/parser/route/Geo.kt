package nz.volunteer.mowroute.parser.route

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLng(val lat: Double, val lng: Double)

object Geo {
    private const val EARTH_RADIUS_M = 6_371_000.0

    /** Rough bounding box of Auckland city and its suburbs. Results outside it are never accepted automatically. */
    const val AUCKLAND_MIN_LAT = -37.25
    const val AUCKLAND_MAX_LAT = -36.70
    const val AUCKLAND_MIN_LNG = 174.45
    const val AUCKLAND_MAX_LNG = 175.10

    fun inAuckland(p: LatLng): Boolean =
        p.lat in AUCKLAND_MIN_LAT..AUCKLAND_MAX_LAT && p.lng in AUCKLAND_MIN_LNG..AUCKLAND_MAX_LNG

    /** Great-circle distance in metres. Used for local ordering and as a fallback when the Routes API is not used. */
    fun distanceMeters(a: LatLng, b: LatLng): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = lat2 - lat1
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(h))
    }
}
