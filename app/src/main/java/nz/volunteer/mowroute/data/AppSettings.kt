package nz.volunteer.mowroute.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import nz.volunteer.mowroute.BuildConfig
import nz.volunteer.mowroute.parser.delivery.DeliveryRules

/** Display theme preference stored only on this phone. */
enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "Auto"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
    ;

    companion object {
        fun fromKey(key: String?): ThemeMode = values().firstOrNull { it.key == key } ?: SYSTEM
    }
}

/**
 * Settings the volunteer can change. Kept only on this phone. Addresses are held separately by
 * [DepotStore], and optional local contact defaults come from git-ignored `local-contacts.properties`.
 */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Number the Welfare line button dials. Default from the project plan; confirm with the coordinator. */
    var welfareNumber: String
        get() = prefs.getString(KEY_WELFARE, DEFAULT_WELFARE).orEmpty()
        set(value) = prefs.edit().putString(KEY_WELFARE, value.trim()).apply()

    /** Coordinator mobile number used when undelivered meals remain at the depot. */
    var coordinatorNumber: String
        get() = prefs.getString(KEY_COORDINATOR, BuildConfig.DEFAULT_COORDINATOR_NUMBER).orEmpty()
        set(value) = prefs.edit().putString(KEY_COORDINATOR, value.trim()).apply()

    /** 24-hour cutoff time (HH:mm) by which meals should be delivered. */
    var cutoffTime: String
        get() = prefs.getString(KEY_CUTOFF_TIME, DeliveryRules.DEFAULT_CUTOFF_TIME).orEmpty()
            .takeIf { DeliveryRules.parseCutoffTime(it) != null } ?: DeliveryRules.DEFAULT_CUTOFF_TIME
        set(value) {
            if (DeliveryRules.parseCutoffTime(value) != null) {
                prefs.edit().putString(KEY_CUTOFF_TIME, value.trim()).apply()
            }
        }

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

    /** Volunteer name shown on exported run reports. Kept only on this phone. */
    var volunteerName: String
        get() = prefs.getString(KEY_VOLUNTEER_NAME, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_VOLUNTEER_NAME, value.trim()).apply()

    /** Volunteer contact email shown on exported run reports. Kept only on this phone. */
    var volunteerEmail: String
        get() = prefs.getString(KEY_VOLUNTEER_EMAIL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_VOLUNTEER_EMAIL, value.trim()).apply()

    /** Volunteer contact phone number shown on exported run reports. Kept only on this phone. */
    var volunteerPhone: String
        get() = prefs.getString(KEY_VOLUNTEER_PHONE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_VOLUNTEER_PHONE, value.trim()).apply()

    /** Default recipient name for one-tap email drafts. */
    var reportRecipientName: String
        get() = prefs.getString(KEY_RECIPIENT_NAME, BuildConfig.DEFAULT_RECIPIENT_NAME).orEmpty()
        set(value) = prefs.edit().putString(KEY_RECIPIENT_NAME, value.trim()).apply()

    /** Default recipient role/title shown in email drafts. */
    var reportRecipientRole: String
        get() = prefs.getString(KEY_RECIPIENT_ROLE, BuildConfig.DEFAULT_RECIPIENT_ROLE).orEmpty()
        set(value) = prefs.edit().putString(KEY_RECIPIENT_ROLE, value.trim()).apply()

    /** Preferred app display theme (Auto follows device dark/light mode). */
    var themeMode: ThemeMode
        get() = ThemeMode.fromKey(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.key))
        set(value) {
            prefs.edit().putString(KEY_THEME, value.key).apply()
            mutableThemeFlow(appContext).value = value
        }

    private val appContext = context.applicationContext

    /** Default recipient email address for one-tap PDF report drafts. */
    var reportRecipientEmail: String
        get() = prefs.getString(KEY_RECIPIENT_EMAIL, BuildConfig.DEFAULT_RECIPIENT_EMAIL).orEmpty()
        set(value) = prefs.edit().putString(KEY_RECIPIENT_EMAIL, value.trim()).apply()

    companion object {
        const val DEFAULT_WELFARE = "0800720000"
        const val DEFAULT_MEAL_MINUTES = 60L
        const val DEFAULT_RETENTION_DAYS = 15L
        const val DEFAULT_LIMIT = 300
        val MEAL_RANGE = 15L..240L
        val RETENTION_RANGE = 1L..365L
        val LIMIT_RANGE = 20..2000
        private const val KEY_WELFARE = "welfare"
        private const val KEY_COORDINATOR = "coordinator"
        private const val KEY_CUTOFF_TIME = "cutoff_time"
        private const val KEY_MEAL = "meal_minutes"
        private const val KEY_RETENTION = "retention_days"
        private const val KEY_LIMIT = "daily_limit"
        private const val KEY_VOLUNTEER_NAME = "volunteer_name"
        private const val KEY_VOLUNTEER_EMAIL = "volunteer_email"
        private const val KEY_VOLUNTEER_PHONE = "volunteer_phone"
        private const val KEY_RECIPIENT_NAME = "recipient_name"
        private const val KEY_RECIPIENT_ROLE = "recipient_role"
        private const val KEY_RECIPIENT_EMAIL = "recipient_email"
        private const val KEY_THEME = "theme_mode"

        @Volatile
        private var themeFlow: MutableStateFlow<ThemeMode>? = null

        private fun mutableThemeFlow(context: Context): MutableStateFlow<ThemeMode> {
            themeFlow?.let { return it }
            return synchronized(this) {
                themeFlow ?: MutableStateFlow(AppSettings(context).themeMode).also { themeFlow = it }
            }
        }

        fun observeThemeMode(context: Context): StateFlow<ThemeMode> =
            mutableThemeFlow(context).asStateFlow()
    }
}
