package nz.volunteer.mowroute.data

import android.content.Context

/**
 * The volunteer's depot address and optional home return address. Kept only on this phone and never logged.
 */
class DepotStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("depot", Context.MODE_PRIVATE)

    fun load(): String = prefs.getString(KEY, "").orEmpty()

    fun save(text: String) {
        prefs.edit().putString(KEY, text.trim()).apply()
    }

    fun loadHome(): String = prefs.getString(KEY_HOME, "").orEmpty()

    fun saveHome(text: String) {
        prefs.edit().putString(KEY_HOME, text.trim()).apply()
    }

    private companion object {
        const val KEY = "address"
        const val KEY_HOME = "home_address"
    }
}
