package nz.volunteer.mowroute.ui.delivery

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nz.volunteer.mowroute.data.LocationEntity
import nz.volunteer.mowroute.data.RouteStop
import nz.volunteer.mowroute.data.SheetRepository
import nz.volunteer.mowroute.delivery.DeliverySession
import nz.volunteer.mowroute.delivery.DeliveryService
import nz.volunteer.mowroute.parser.delivery.DeliveryOutcome
import nz.volunteer.mowroute.parser.delivery.DeliveryRules

data class DeliveryUiState(
    val loaded: Boolean = false,
    val stops: List<RouteStop> = emptyList(),
    val outcomes: Map<String, DeliveryOutcome> = emptyMap(),
    val locations: Map<String, LocationEntity> = emptyMap(),
    /** Null until the first GPS fix. */
    val speedMs: Float? = null,
    val mealStartedAt: Long? = null,
    val message: String? = null,
) {
    val next: RouteStop? get() = stops.firstOrNull { it.key !in outcomes }

    /** True when the outcome buttons must be locked: no GPS fix yet, or moving faster than the limit. */
    val locked: Boolean get() = speedMs == null || DeliveryRules.isSpeedLocked(speedMs)
}

/**
 * Drives one delivery run. Outcomes are saved as they are recorded, so a run survives a restart. The
 * outcome buttons are refused while the speed lock is on, and the same check runs in the service.
 */
class DeliveryViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    val runId: Long = checkNotNull(savedStateHandle["runId"]) { "runId is required" }

    private val repository = SheetRepository.get(application)
    private val mealTimerPrefs = application.getSharedPreferences("delivery_meal_timers", Context.MODE_PRIVATE)
    private val mealTimerKey = "run_$runId"

    private val _state = MutableStateFlow(DeliveryUiState(mealStartedAt = loadMealStartedAt()))
    val state: StateFlow<DeliveryUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val stops = repository.orderedStops(runId)
            _state.update { it.copy(loaded = true, stops = stops, locations = repository.locations(stops.map { s -> s.key })) }
        }
        viewModelScope.launch {
            repository.observeOutcomes(runId).collect { outcomes ->
                _state.update { it.copy(outcomes = outcomes) }
            }
        }
        viewModelScope.launch {
            DeliverySession.speedMs.collect { speed -> _state.update { it.copy(speedMs = speed) } }
        }
    }

    fun record(outcome: DeliveryOutcome) {
        val current = _state.value
        val next = current.next ?: return
        if (current.locked) {
            _state.update { it.copy(message = "Stop before recording. Buttons unlock when you are below 10 km/h.") }
            return
        }
        viewModelScope.launch {
            repository.recordOutcome(runId, next.key, outcome, System.currentTimeMillis())
            _state.update { it.copy(message = null) }
        }
    }

    fun undo() {
        viewModelScope.launch {
            val cleared = repository.undoLastOutcome(runId)
            _state.update {
                it.copy(message = if (cleared == null) "Nothing to undo." else null)
            }
        }
    }

    fun startMeal() {
        val started = System.currentTimeMillis()
        mealTimerPrefs.edit().putLong(mealTimerKey, started).apply()
        _state.update { it.copy(mealStartedAt = started) }
    }

    fun clearMealTimer() {
        mealTimerPrefs.edit().remove(mealTimerKey).apply()
        _state.update { it.copy(mealStartedAt = null) }
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }

    /** Ends tracking and marks the run done. The summary is then available from the run. */
    fun finish(onDone: () -> Unit) {
        DeliveryService.stop(getApplication())
        mealTimerPrefs.edit().remove(mealTimerKey).apply()
        viewModelScope.launch {
            repository.markDone(runId, System.currentTimeMillis())
            onDone()
        }
    }

    private fun loadMealStartedAt(): Long? =
        if (mealTimerPrefs.contains(mealTimerKey)) mealTimerPrefs.getLong(mealTimerKey, 0L).takeIf { it > 0L } else null
}
