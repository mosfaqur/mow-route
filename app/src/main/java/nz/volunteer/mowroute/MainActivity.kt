package nz.volunteer.mowroute

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import nz.volunteer.mowroute.data.AppSettings
import nz.volunteer.mowroute.ui.nav.AppNav
import nz.volunteer.mowroute.ui.theme.MOWRouteTheme

/** Log tag for all app logs. Never log client data outside BuildConfig.DEBUG. */
internal const val LOG_TAG = "MOWRoute"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Log.i(LOG_TAG, "MainActivity created")
        setContent {
            val themeMode by AppSettings.observeThemeMode(this).collectAsStateWithLifecycle()
            MOWRouteTheme(themeMode = themeMode) {
                AppNav()
            }
        }
    }
}
