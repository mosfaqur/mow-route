package nz.volunteer.mowroute.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nz.volunteer.mowroute.data.AppSettings
import nz.volunteer.mowroute.data.RecentRun
import nz.volunteer.mowroute.data.SheetRepository

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SheetRepository.get(application)

    /** Sheets on this phone, open and finished, newest first. Survives app restarts. */
    val sheets: StateFlow<List<RecentRun>> = repository
        .observeRecentRuns()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // Client data is kept for a limited time (Settings, default 30 days). Unfinished sheets count too.
        viewModelScope.launch {
            val days = AppSettings(application).retentionDays
            repository.purgeRunsBefore(System.currentTimeMillis() - days * DAY_MILLIS)
        }
    }

    fun deleteRun(runId: Long) {
        viewModelScope.launch { repository.discard(runId) }
    }

    fun deleteAll(onDone: (Int) -> Unit) {
        viewModelScope.launch { onDone(repository.deleteAllRuns()) }
    }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}
