package nz.volunteer.mowroute.ui.summary

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nz.volunteer.mowroute.data.SheetRepository
import nz.volunteer.mowroute.parser.delivery.DeliveryOutcome
import nz.volunteer.mowroute.parser.delivery.DeliveryRules
import nz.volunteer.mowroute.parser.delivery.RunSummaryText
import nz.volunteer.mowroute.parser.delivery.SummaryRow

data class SummaryUiState(
    val loaded: Boolean = false,
    val rows: List<SummaryRow> = emptyList(),
    val tally: Map<String, Int> = emptyMap(),
    val routeTitle: String? = null,
    val sheetDate: String? = null,
    val copied: Boolean = false,
)

private val dateFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)

class SummaryViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    private val runId: Long = checkNotNull(savedStateHandle["runId"]) { "runId is required" }
    private val repository = SheetRepository.get(application)

    private val _state = MutableStateFlow(SummaryUiState())
    val state: StateFlow<SummaryUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val stops = repository.orderedStops(runId)
            val outcomes = repository.observeOutcomes(runId).first()
            val draft = repository.loadDraft(runId)
            val rows = stops.mapIndexed { index, route ->
                SummaryRow(
                    number = index + 1,
                    address = route.stop.address?.display ?: route.stop.rawAddress,
                    outcome = outcomes[route.key],
                    clientIds = route.stop.clients.map { it.id },
                )
            }
            _state.value = SummaryUiState(
                loaded = true,
                rows = rows,
                tally = DeliveryRules.tally(stops.map { it.key }, outcomes),
                routeTitle = draft?.header?.routeTitle,
                sheetDate = draft?.header?.sheetDate?.format(dateFormat),
            )
        }
    }

    fun summaryText(): String {
        val s = _state.value
        return RunSummaryText.build(s.routeTitle, s.sheetDate, s.rows)
    }

    fun markCopied() {
        _state.update { it.copy(copied = true) }
    }

    /** Deletes this sheet and everything it holds, then leaves. */
    fun deleteSheet(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.discard(runId)
            onDone()
        }
    }
}

@Composable
fun SummaryScreen(
    onHome: () -> Unit,
    onPlan: () -> Unit,
    onDeliver: () -> Unit,
    vm: SummaryViewModel = viewModel(),
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Run summary", style = MaterialTheme.typography.headlineMedium) }
        if (!ui.loaded) {
            item { Text("Loading…", style = MaterialTheme.typography.bodyLarge) }
            return@LazyColumn
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(ui.routeTitle ?: "Route not read", style = MaterialTheme.typography.titleLarge)
                    ui.sheetDate?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    ui.tally.forEach { (label, count) ->
                        Text("$label: $count", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        items(ui.rows) { row ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${row.number}. ${row.address}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    buildString {
                        if (row.clientIds.isNotEmpty()) append(row.clientIds.joinToString(", ")).append(" · ")
                        append(row.outcome?.label ?: "To do")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (row.outcome == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard.setPrimaryClip(ClipData.newPlainText("Run summary", vm.summaryText()))
                        vm.markCopied()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text("Copy summary") }
                if (ui.copied) Text("Copied to the clipboard.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onPlan, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Plan route")
                }
                OutlinedButton(onClick = onDeliver, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Start delivery")
                }
                Button(onClick = onHome, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text("Back to home", style = MaterialTheme.typography.titleMedium)
                }
                TextButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Delete this sheet", color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this sheet?") },
            text = { Text("The sheet, its clients and its delivery record will be removed from this phone.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteSheet(onHome) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
