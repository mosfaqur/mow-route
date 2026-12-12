package nz.volunteer.mowroute.data

import android.content.Context

/**
 * Settings the volunteer can change. Kept only on this phone. The depot address is held separately by
 * [DepotStore] because the Plan screen already edits it.
 */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Number the Welfare line button dials. Default from the project plan; confirm with the coordinator. */
    var welfareNumber: String
        get() = prefs.getString(KEY_WELFARE, DEFAULT_WELFARE).orEmpty()
        set(value) = prefs.edit().putString(KEY_WELFARE, value.trim()).apply()

    /** Minutes after the meal timer starts before the late warning shows. */
    var mealWarningMinutes: Long
        get() = prefs.getLong(KEY_MEAL, DEFAULT_MEAL_MINUTES).coerceIn(MEAL_RANGE)
        set(value) = prefs.edit().putLong(KEY_MEAL, value.coerceIn(MEAL_RANGE)).apply()

    /** Sheets (open or finished) untouched for this many days are deleted. */
    var retentionDays: Long
        get() = prefs.getLong(KEY_RETENTION, DEFAULT_RETENTION_DAYS).coerceIn(RETENTION_RANGE)
        set(value) = prefs.edit().putLong(KEY_RETENTION, value.coerceIn(RETENTION_RANGE)).apply()

    /** Google requests allowed per day on this phone. A guard against runaway loops, not a budget. */
    var dailyGoogleLimit: Int
        get() = prefs.getInt(KEY_LIMIT, DEFAULT_LIMIT).coerceIn(LIMIT_RANGE)
        set(value) = prefs.edit().putInt(KEY_LIMIT, value.coerceIn(LIMIT_RANGE)).apply()

    companion object {
        const val DEFAULT_WELFARE = "0800720000"
        const val DEFAULT_MEAL_MINUTES = 60L
        const val DEFAULT_RETENTION_DAYS = 30L
        const val DEFAULT_LIMIT = 300
        val MEAL_RANGE = 15L..240L
        val RETENTION_RANGE = 1L..365L
        val LIMIT_RANGE = 20..2000
        private const val KEY_WELFARE = "welfare"
        private const val KEY_MEAL = "meal_minutes"
        private const val KEY_RETENTION = "retention_days"
        private const val KEY_LIMIT = "daily_limit"
    }
}
