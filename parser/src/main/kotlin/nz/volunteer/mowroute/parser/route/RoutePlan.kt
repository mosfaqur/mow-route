package nz.volunteer.mowroute.parser.route

import kotlinx.serialization.Serializable

enum class OrderMode { OPTIMISED, MY_USUAL, SHEET, CUSTOM }

/** How the route ends. LOOP_TO_START returns to the depot; LAST_STOP stops at the final delivery; RETURN_HOME ends at the volunteer's home. */
enum class EndOption { LOOP_TO_START, LAST_STOP, RETURN_HOME }

/** One leg of the route. Legs are between consecutive points: start, each stop, and the end when looping. */
@Serializable
data class RouteLeg(val distanceMeters: Int, val durationSeconds: Int)

/**
 * A saved plan. Stored with the run so it survives a restart.
 * [order] holds the stop keys in visiting order. [stale] means a pin moved after planning.
 */
@Serializable
data class RunPlan(
    val mode: OrderMode,
    val endOption: EndOption,
    val order: List<String>,
    val encodedPolyline: String?,
    val legs: List<RouteLeg>,
    val source: PlanSource,
    val stale: Boolean = false,
)

@Serializable
enum class PlanSource {
    /** Routes API result. */
    ROUTES_API,

    /** Straight-line ordering on this phone. Approximate, no route line. */
    LOCAL_APPROXIMATE,
}

object RouteTotals {
    /**
     * Sums the legs for the chosen end. For LAST_STOP the final leg back to the start is dropped,
     * which matches a loop plan minus its return. The start-to-first leg is always kept.
     */
    fun summarise(legs: List<RouteLeg>, endOption: EndOption, hasLoopLeg: Boolean): Pair<Int, Int> {
        val counted = if (endOption == EndOption.LAST_STOP && hasLoopLeg && legs.isNotEmpty()) legs.dropLast(1) else legs
        return counted.sumOf { it.distanceMeters } to counted.sumOf { it.durationSeconds }
    }
}
