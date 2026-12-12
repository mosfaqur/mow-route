package nz.volunteer.mowroute.ui.review

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nz.volunteer.mowroute.data.SheetRepository
import nz.volunteer.mowroute.parser.sheet.SheetDraft

data class ReviewUiState(
    val loaded: Boolean = false,
    val draft: SheetDraft? = null,
    /** Why the last edit was refused. Shown to the user; the sheet is unchanged. */
    val message: String? = null,
)

/**
 * Holds the sheet being reviewed. Each edit is applied to the current draft and then saved, so the
 * review survives a process kill. Saves run one at a time and always write the latest draft.
 */
class ReviewViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    val runId: Long = checkNotNull(savedStateHandle["runId"]) { "runId is required" }

    private val repository = SheetRepository.get(application)
    private val saveLock = Mutex()

    private val _state = MutableStateFlow(ReviewUiState())
    val state: StateFlow<ReviewUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val draft = repository.loadDraft(runId)
            _state.value = ReviewUiState(loaded = true, draft = draft)
        }
    }

    /**
     * Applies one edit atomically. Returns false, and keeps the sheet unchanged, when the edit is refused.
     * Any [IllegalArgumentException] from SheetEdits becomes the message to show.
     */
    fun edit(change: (SheetDraft) -> SheetDraft): Boolean {
        val current = _state.value.draft ?: return false
        val next = try {
            change(current)
        } catch (e: IllegalArgumentException) {
            _state.value = _state.value.copy(message = e.message ?: "That change was not accepted.")
            return false
        }
        _state.value = _state.value.copy(draft = next, message = null)
        save()
        return true
    }

    fun dismissMessage() {
        _state.value = _state.value.copy(message = null)
    }

    fun finish(onDone: () -> Unit) {
        viewModelScope.launch {
            saveLock.withLock { repository.markReviewed(runId, System.currentTimeMillis()) }
            onDone()
        }
    }

    fun discard(onDone: () -> Unit) {
        viewModelScope.launch {
            saveLock.withLock { repository.discard(runId) }
            onDone()
        }
    }

    private fun save() {
        viewModelScope.launch {
            saveLock.withLock {
                val draft = _state.value.draft ?: return@withLock
                repository.saveDraft(runId, draft, System.currentTimeMillis())
            }
        }
    }
}
