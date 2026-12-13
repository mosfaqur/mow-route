package nz.volunteer.mowroute.ui.summary

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nz.volunteer.mowroute.R
import nz.volunteer.mowroute.data.AppSettings
import nz.volunteer.mowroute.data.SheetRepository
import nz.volunteer.mowroute.parser.delivery.DeliveryOutcome
import nz.volunteer.mowroute.parser.delivery.DeliveryRules
import nz.volunteer.mowroute.parser.delivery.RunSummaryText
import nz.volunteer.mowroute.parser.delivery.SummaryRow
import nz.volunteer.mowroute.ui.theme.MowTheme

data class SummaryUiState(
    val loaded: Boolean = false,
    val rows: List<SummaryRow> = emptyList(),
    val tally: Map<String, Int> = emptyMap(),
    val routeTitle: String? = null,
    val sheetDate: String? = null,
    val maxMealOutMinutes: Int? = null,
    val mealWarningMinutes: Long = AppSettings.DEFAULT_MEAL_MINUTES,
    val copied: Boolean = false,
)

private val dateFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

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
            val records = repository.observeDeliveryRecords(runId).first()
            val draft = repository.loadDraft(runId)
            val warningMinutes = AppSettings(application).mealWarningMinutes
            val zone = ZoneId.systemDefault()
            val rows = stops.mapIndexed { index, route ->
                val rec = records[route.key]
                val timeText = rec?.let { timeFormat.format(Instant.ofEpochMilli(it.recordedAt).atZone(zone)) }
                val mealMinutes = rec?.mealOutMinutes
                SummaryRow(
                    number = index + 1,
                    address = route.stop.address?.display ?: route.stop.rawAddress,
                    outcome = rec?.outcome,
                    clientIds = route.stop.clients.map { it.id },
                    recordedAtTime = timeText,
                    mealOutMinutes = mealMinutes,
                    mealLate = mealMinutes != null && mealMinutes > warningMinutes,
                )
            }
            _state.value = SummaryUiState(
                loaded = true,
                rows = rows,
                tally = DeliveryRules.tally(stops.map { it.key }, records.mapValues { it.value.outcome }),
                routeTitle = draft?.header?.routeTitle,
                sheetDate = draft?.header?.sheetDate?.format(dateFormat),
                maxMealOutMinutes = rows.mapNotNull { it.mealOutMinutes }.maxOrNull(),
                mealWarningMinutes = warningMinutes,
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
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf(false) }

    val hasTodo = (ui.tally["To do"] ?: 0) > 0

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Surface(tonalElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onHome,
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Back to home" },
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = null)
                    }
                    Text(
                        "Run summary",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    IconButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Delete this sheet" },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        bottomBar = {
            if (ui.loaded) {
                Surface(tonalElevation = 4.dp, shadowElevation = 8.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Run summary", vm.summaryText()))
                                    vm.markCopied()
                                    scope.launch { snackbar.showSnackbar("Copied summary to clipboard.") }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                            ) { Text(if (ui.copied) "Copied" else "Copy summary", style = MaterialTheme.typography.titleSmall) }
                            Button(
                                onClick = onHome,
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                            ) { Text("Back to home", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                        }
                        if (hasTodo) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onPlan,
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                ) { Text("Plan route") }
                                OutlinedButton(
                                    onClick = onDeliver,
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                ) { Text("Resume delivery") }
                            }
                        }
                    }
                }
            }
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!ui.loaded) {
                item { Text("Loading…", style = MaterialTheme.typography.bodyLarge) }
                return@LazyColumn
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            ui.routeTitle ?: "Route not read",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        ui.sheetDate?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.size(2.dp))
                        ui.tally.filterValues { it > 0 }.forEach { (label, count) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                                Text(count.toString(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        ui.maxMealOutMinutes?.let { maxMins ->
                            val late = maxMins > ui.mealWarningMinutes
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Max meal out", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    if (late) "$maxMins min (over ${ui.mealWarningMinutes}m)" else "$maxMins min",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
            items(ui.rows) { row ->
                SummaryStopRow(row)
            }
            if (!hasTodo) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(onClick = onPlan) { Text("Re-open in Plan") }
                        TextButton(onClick = onDeliver) { Text("Re-open in Delivery") }
                    }
                }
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

@Composable
private fun SummaryStopRow(row: SummaryRow) {
    val mowColors = MowTheme.colors
    val (bg, fg) = when (row.outcome) {
        DeliveryOutcome.DELIVERED -> mowColors.successBg to mowColors.successFg
        DeliveryOutcome.NO_ANSWER -> mowColors.warningBg to mowColors.warningFg
        DeliveryOutcome.FAILED, null -> mowColors.dangerBg to mowColors.dangerFg
        DeliveryOutcome.SKIPPED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${row.number}. ${row.address}", style = MaterialTheme.typography.bodyLarge)
            val meta = buildList {
                if (row.clientIds.isNotEmpty()) add("Clients: ${row.clientIds.joinToString(", ")}")
                row.recordedAtTime?.let { add(it) }
                row.mealOutMinutes?.let { mins ->
                    add(if (row.mealLate) "meal out $mins min (late)" else "meal out $mins min")
                }
            }.joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (row.mealLate) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
            Text(
                row.outcome?.label ?: "To do",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}
