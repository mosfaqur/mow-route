package nz.volunteer.mowroute.ui.delivery

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nz.volunteer.mowroute.data.LocationEntity
import nz.volunteer.mowroute.data.MealTimerStore
import nz.volunteer.mowroute.data.RouteStop
import nz.volunteer.mowroute.data.SheetRepository
import nz.volunteer.mowroute.delivery.DeliveryService
import nz.volunteer.mowroute.delivery.DeliverySession
import nz.volunteer.mowroute.parser.delivery.DeliveryOutcome
import nz.volunteer.mowroute.parser.delivery.DeliveryRules
import nz.volunteer.mowroute.parser.delivery.FollowUpTag

data class DeliveryUiState(
    val loaded: Boolean = false,
    val stops: List<RouteStop> = emptyList(),
    val outcomes: Map<String, DeliveryOutcome> = emptyMap(),
    val locations: Map<String, LocationEntity> = emptyMap(),
    /** Null until the first GPS fix. */
    val speedMs: Float? = null,
    val mealStartedAt: Long? = null,
    val draftFollowUpTags: Set<FollowUpTag> = emptySet(),
    val draftNote: String = "",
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
    private val mealTimers = MealTimerStore(application)

    private val _state = MutableStateFlow(DeliveryUiState(mealStartedAt = mealTimers.startedAt(runId)))
    val state: StateFlow<DeliveryUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            // Pickup starts the meal clock, so meal-out time is measured from the hub.
            val now = System.currentTimeMillis()
            if (repository.markPickedUp(runId, now)) {
                val started = mealTimers.start(runId, now)
                _state.update { it.copy(mealStartedAt = started) }
            }
        }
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

    fun toggleFollowUpTag(tag: FollowUpTag) {
        _state.update { current ->
            val updated = if (tag in current.draftFollowUpTags) {
                current.draftFollowUpTags - tag
            } else {
                current.draftFollowUpTags + tag
            }
            current.copy(draftFollowUpTags = updated)
        }
    }

    fun setDraftNote(note: String) {
        _state.update { it.copy(draftNote = note) }
    }

    fun record(outcome: DeliveryOutcome) {
        val current = _state.value
        val next = current.next ?: return
        if (current.locked) {
            _state.update { it.copy(message = "Stop before recording. Buttons unlock when you are below 10 km/h.") }
            return
        }
        val now = System.currentTimeMillis()
        val mealOut = DeliveryRules.mealOutMinutes(current.mealStartedAt, now)
        val note = DeliveryRules.formatFollowUpNote(current.draftFollowUpTags, current.draftNote)
        viewModelScope.launch {
            repository.recordOutcome(runId, next.key, outcome, now, mealOut, note)
            _state.update { it.copy(message = null, draftFollowUpTags = emptySet(), draftNote = "") }
        }
    }

    fun undo() {
        viewModelScope.launch {
            val cleared = repository.undoLastOutcome(runId)
            _state.update {
                it.copy(
                    draftFollowUpTags = emptySet(),
                    draftNote = "",
                    message = if (cleared == null) "Nothing to undo." else null,
                )
            }
        }
    }

    fun startMeal() {
        val started = mealTimers.start(runId)
        _state.update { it.copy(mealStartedAt = started) }
    }

    fun clearMealTimer() {
        mealTimers.clear(runId)
        _state.update { it.copy(mealStartedAt = null) }
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }

    /** Ends tracking and marks the run done. The summary is then available from the run. */
    fun finish(onDone: () -> Unit) {
        DeliveryService.stop(getApplication())
        mealTimers.clear(runId)
        viewModelScope.launch {
            repository.markDone(runId, System.currentTimeMillis())
            onDone()
        }
    }
}
