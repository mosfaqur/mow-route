package nz.volunteer.mowroute.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nz.volunteer.mowroute.data.SheetRepository

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    init {
        // Client data is kept for a limited time after a run is finished (see RETENTION_DAYS).
        viewModelScope.launch {
            val cutoff = System.currentTimeMillis() - RETENTION_DAYS * DAY_MILLIS
            SheetRepository.get(application).purgeFinishedRunsBefore(cutoff)
        }
    }
    /** The run still under review, if any. Survives app restarts. */
    val openRunId: StateFlow<Long?> = SheetRepository.get(application)
        .observeOpenRunId()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    companion object {
        /** Finished runs, with their client data, are deleted this many days after they were finished. */
        const val RETENTION_DAYS = 30L
        private const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}
