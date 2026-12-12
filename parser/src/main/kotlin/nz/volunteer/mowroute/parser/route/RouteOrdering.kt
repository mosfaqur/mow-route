package nz.volunteer.mowroute.parser.route

/**
 * Local ordering used when the Routes API is not used (over its waypoint limit, offline, or an error).
 * It is straight-line distance, so the result is approximate and the UI labels it that way.
 */
object RouteOrdering {

    /**
     * Returns the indices of [points] in visiting order. With an [origin] the path starts there and is open
     * (no return). Without one, the path starts at point 0.
     */
    fun order(points: List<LatLng>, origin: LatLng?): List<Int> {
        if (points.isEmpty()) return emptyList()
        val start = origin ?: points.first()
        val remaining = points.indices.toMutableSet()
        val path = mutableListOf<Int>()
        if (origin == null) {
            path += 0
            remaining -= 0
        }
        var current = start
        while (remaining.isNotEmpty()) {
            val next = remaining.minBy { Geo.distanceMeters(current, points[it]) }
            path += next
            remaining -= next
            current = points[next]
        }
        return twoOpt(path, points, origin)
    }

    /** Improves an open path by reversing segments while that shortens it. The origin, if any, stays fixed. */
    fun twoOpt(path: List<Int>, points: List<LatLng>, origin: LatLng?): List<Int> {
        val best = path.toMutableList()
        // Without an origin the first point is fixed, so reversals start after it.
        val firstMovable = if (origin == null) 1 else 0
        var improved = true
        var rounds = 0
        while (improved && rounds < 50) {
            improved = false
            rounds++
            for (i in firstMovable until best.size - 1) {
                for (j in i + 1 until best.size) {
                    val before = pathLength(best, points, origin)
                    val candidate = best.toMutableList().also { list ->
                        val reversed = list.subList(i, j + 1).reversed()
                        for (k in reversed.indices) list[i + k] = reversed[k]
                    }
                    if (pathLength(candidate, points, origin) + 1e-6 < before) {
                        for (k in best.indices) best[k] = candidate[k]
                        improved = true
                    }
                }
            }
        }
        return best
    }

    /** Length of the open path, including the leg from [origin] to the first point when there is one. */
    fun pathLength(path: List<Int>, points: List<LatLng>, origin: LatLng?): Double {
        var total = 0.0
        var previous = origin
        for (index in path) {
            val p = points[index]
            if (previous != null) total += Geo.distanceMeters(previous, p)
            previous = p
        }
        return total
    }
}
