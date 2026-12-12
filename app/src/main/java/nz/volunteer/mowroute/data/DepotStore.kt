package nz.volunteer.mowroute.data

import android.content.Context

/**
 * The volunteer's start and end address (the depot). Kept only on this phone. It is a personal address,
 * so it is never logged.
 */
class DepotStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("depot", Context.MODE_PRIVATE)

    fun load(): String = prefs.getString(KEY, "").orEmpty()

    fun save(text: String) {
        prefs.edit().putString(KEY, text.trim()).apply()
    }

    private companion object {
        const val KEY = "address"
    }
}
