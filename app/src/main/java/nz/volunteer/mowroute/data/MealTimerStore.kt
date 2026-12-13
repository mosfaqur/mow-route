package nz.volunteer.mowroute.data

import android.content.Context

/**
 * Persists when the meal timer was started for a delivery run, so both the Delivery screen and the
 * background notification action can record meal-out duration at each drop-off even across restarts.
 */
class MealTimerStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("delivery_meal_timers", Context.MODE_PRIVATE)

    fun startedAt(runId: Long): Long? {
        val key = key(runId)
        return if (prefs.contains(key)) prefs.getLong(key, 0L).takeIf { it > 0L } else null
    }

    fun start(runId: Long, nowMillis: Long = System.currentTimeMillis()): Long {
        prefs.edit().putLong(key(runId), nowMillis).apply()
        return nowMillis
    }

    fun clear(runId: Long) {
        prefs.edit().remove(key(runId)).apply()
    }

    private fun key(runId: Long): String = "run_$runId"
}
