package nz.volunteer.mowroute.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import nz.volunteer.mowroute.parser.sheet.CheckStatus
import nz.volunteer.mowroute.parser.sheet.Client
import nz.volunteer.mowroute.parser.sheet.Flag
import nz.volunteer.mowroute.parser.sheet.SheetColumn
import nz.volunteer.mowroute.parser.sheet.SheetDraft
import nz.volunteer.mowroute.parser.sheet.SheetEdits
import nz.volunteer.mowroute.parser.sheet.Stop

private val dateFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)
private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

@Composable
fun ReviewScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit,
    onPlan: (Long) -> Unit,
    vm: ReviewViewModel = viewModel(),
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val draft = ui.draft

    var editingId by remember { mutableStateOf<String?>(null) }
    var addingClient by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Review sheet", style = MaterialTheme.typography.headlineMedium)
        }

        when {
            !ui.loaded -> item { Text("Loading…", style = MaterialTheme.typography.bodyLarge) }
            draft == null -> item {
                Text("This sheet is no longer saved.", style = MaterialTheme.typography.bodyLarge)
            }
            else -> {
                ui.message?.let { message ->
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
                                TextButton(onClick = { vm.dismissMessage() }) { Text("OK") }
                            }
                        }
                    }
                }
                item { HeaderCard(draft) }
                if (draft.meta.warnings.isNotEmpty()) {
                    item { WarningsCard(draft.meta.warnings) }
                }
                item { TotalsCard(draft) }

                itemsIndexed(draft.stops) { index, stop ->
                    StopCard(
                        index = index,
                        stop = stop,
                        otherStops = draft.stops.withIndex().filter { it.index != index }.map { it.value.label() to it.index },
                        onMerge = { into -> vm.edit { SheetEdits.mergeStops(it, index, into) } },
                        onEdit = { editingId = it },
                        onKeep = { id, i -> vm.edit { SheetEdits.keepSuspect(it, id, i) } },
                        onDismiss = { id, i -> vm.edit { SheetEdits.dismissSuspect(it, id, i) } },
                    )
                }

                item {
                    OutlinedButton(
                        onClick = { addingClient = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) { Text("Add client", style = MaterialTheme.typography.titleMedium) }
                }
                item {
                    OutlinedButton(
                        onClick = { onPlan(vm.runId) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) { Text("Plan route", style = MaterialTheme.typography.titleMedium) }
                }
                item {
                    Button(
                        onClick = { vm.finish(onFinished) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) { Text("Finish review", style = MaterialTheme.typography.titleMedium) }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = onBack) { Text("Back") }
                        TextButton(onClick = { confirmDiscard = true }) {
                            Text("Discard run", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    val editing = draft?.clients?.firstOrNull { it.id == editingId }
    if (draft != null && editing != null) {
        EditClientDialog(
            client = editing,
            draft = draft,
            message = ui.message,
            vm = vm,
            onClose = { editingId = null },
            onDelete = { pendingDelete = editing.id; editingId = null },
        )
    }

    if (draft != null && addingClient) {
        AddClientDialog(message = ui.message, vm = vm, onClose = { addingClient = false })
    }

    pendingDelete?.let { id ->
        ConfirmDialog(
            title = "Delete client $id?",
            text = "This removes the client from this run. You can add them back with Add client.",
            confirmLabel = "Delete",
            onConfirm = { vm.edit { SheetEdits.deleteClient(it, id) }; pendingDelete = null },
            onDismiss = { pendingDelete = null },
        )
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = "Discard this run?",
            text = "All edits to this sheet are deleted from this phone. The printed sheet is not affected.",
            confirmLabel = "Discard",
            onConfirm = { vm.discard(onBack) },
            onDismiss = { confirmDiscard = false },
        )
    }
}

private fun Stop.label(): String = address?.display ?: rawAddress

@Composable
private fun HeaderCard(draft: SheetDraft) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(draft.header.routeTitle ?: "Route not read", style = MaterialTheme.typography.titleLarge)
            draft.header.kitchen?.let { Text("Kitchen: $it", style = MaterialTheme.typography.bodyMedium) }
            Text(
                draft.header.sheetDate?.let { dateFormat.format(it) } ?: "Date not read",
                style = MaterialTheme.typography.bodyMedium,
            )
            val pages = draft.meta.pages
            val total = pages.firstNotNullOfOrNull { it.totalPages }
            val numbers = pages.joinToString { (it.pageNumber ?: "?").toString() }
            Text(
                "Pages $numbers" + (total?.let { " of $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun WarningsCard(warnings: List<String>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Check these", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun TotalsCard(draft: SheetDraft) {
    val checks = draft.reconciliation.checks
    val allOk = checks.none { it.status == CheckStatus.MISMATCH }
    // Matching totals stay folded so the stops are visible; a mismatch opens the detail straight away.
    var expanded by remember { mutableStateOf(!allOk) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (allOk) "Totals match the sheet" else "Totals differ from the sheet",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (allOk) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Hide" else "Details")
                }
            }
            if (expanded) checks.forEach { check ->
                val printed = check.footer?.toString() ?: "not read"
                val status = when (check.status) {
                    CheckStatus.OK -> "OK"
                    CheckStatus.MISMATCH -> "differs"
                    CheckStatus.NOT_READ -> "not read"
                }
                Text(
                    "${check.label}: sheet $printed, counted ${check.computed} ($status)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (check.status == CheckStatus.MISMATCH) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun StopCard(
    index: Int,
    stop: Stop,
    otherStops: List<Pair<String, Int>>,
    onMerge: (Int) -> Unit,
    onEdit: (String) -> Unit,
    onKeep: (String, Int) -> Unit,
    onDismiss: (String, Int) -> Unit,
) {
    var mergeOpen by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Stop ${index + 1}: " + (stop.address?.display ?: "address not read"),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (stop.address == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                    if (stop.address == null) {
                        Text("Sheet says: ${stop.rawAddress}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (otherStops.isNotEmpty()) {
                    Column {
                        TextButton(onClick = { mergeOpen = true }) { Text("Merge…") }
                        DropdownMenu(expanded = mergeOpen, onDismissRequest = { mergeOpen = false }) {
                            otherStops.forEach { (label, position) ->
                                DropdownMenuItem(
                                    text = { Text("Merge into: $label") },
                                    onClick = { mergeOpen = false; onMerge(position) },
                                )
                            }
                        }
                    }
                }
            }

            stop.clients.forEach { client ->
                ClientBlock(
                    client = client,
                    onEdit = { onEdit(client.id) },
                    onKeep = { i -> onKeep(client.id, i) },
                    onDismiss = { i -> onDismiss(client.id, i) },
                )
            }
        }
    }
}

@Composable
private fun ClientBlock(
    client: Client,
    onEdit: () -> Unit,
    onKeep: (Int) -> Unit,
    onDismiss: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "${client.id}  ${client.name?.display ?: client.rawName}",
            style = MaterialTheme.typography.titleSmall,
        )
        if (client.flags.isNotEmpty() || client.temporaryAddress != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                client.flags.sortedBy { it.ordinal }.forEach { flag ->
                    AssistChip(onClick = {}, label = { Text(flagLabel(flag, client)) })
                }
            }
        }
        val meals = client.meals.joinToString { "${it.category} ${it.quantity} ${it.type}" }
        if (meals.isNotEmpty()) Text("Meals: $meals", style = MaterialTheme.typography.bodySmall)
        if (client.labels.isNotEmpty()) {
            Text("Label: ${client.labels.joinToString(" / ")}", style = MaterialTheme.typography.bodySmall)
        }
        if (client.instructions.isNotBlank()) {
            Text(client.instructions, style = MaterialTheme.typography.bodyMedium)
        }
        if (client.needsReview.isNotEmpty()) {
            Text(
                "Check (OCR unsure): " + client.needsReview.joinToString { columnName(it) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        client.suspectedHandwriting.forEachIndexed { i, suspect ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Not stored (${columnName(suspect.column)}): ${suspect.text}",
                    style = MaterialTheme.typography.bodyMedium,
                    textDecoration = TextDecoration.LineThrough,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(suspect.reason, style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton(onClick = { onKeep(i) }) { Text("Keep") }
                    TextButton(onClick = { onDismiss(i) }) { Text("Dismiss") }
                }
            }
        }
        TextButton(onClick = onEdit) { Text("Edit client ${client.id}") }
    }
}

private fun flagLabel(flag: Flag, client: Client): String = when (flag) {
    Flag.DOG -> "Dog"
    Flag.CAUTION -> "Caution"
    Flag.HEARING_OR_SIGHT -> "Hearing / sight"
    Flag.TEMPORARY_ADDRESS -> client.temporaryAddress?.let {
        "Temporary address ${shortDate.format(it.start)} to ${shortDate.format(it.end)}"
    } ?: "Temporary address"
}

private fun columnName(column: SheetColumn): String = when (column) {
    SheetColumn.ID -> "ID"
    SheetColumn.ADDRESS -> "address"
    SheetColumn.NAME -> "name"
    SheetColumn.INSTRUCTIONS -> "instructions"
    SheetColumn.MEAL -> "meal"
    SheetColumn.LABEL -> "label"
}

@Composable
private fun EditClientDialog(
    client: Client,
    draft: SheetDraft,
    message: String?,
    vm: ReviewViewModel,
    onClose: () -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember(client.id) { mutableStateOf(client.rawName) }
    var address by remember(client.id) { mutableStateOf(client.rawAddress) }
    var instructions by remember(client.id) { mutableStateOf(client.instructions) }
    var labels by remember(client.id) { mutableStateOf(client.labels.joinToString("\n")) }
    val flags = remember(client.id) { mutableStateMapOf<Flag, Boolean>().apply { Flag.values().forEach { put(it, it in client.flags) } } }

    val currentStop = draft.stops.indexOfFirst { stop -> stop.clients.any { it.id == client.id } }
    val currentStopSize = draft.stops.getOrNull(currentStop)?.clients?.size ?: 0
    val otherStops = draft.stops.withIndex().filter { it.index != currentStop }

    fun save(): Boolean {
        val id = client.id
        val labelLines = labels.lines().map { it.trim() }.filter { it.isNotEmpty() }
        return vm.edit { d ->
            var x = d
            if (name.trim() != client.rawName) x = SheetEdits.rename(x, id, name)
            if (address.trim() != client.rawAddress) x = SheetEdits.setAddress(x, id, address)
            if (instructions.trim() != client.instructions) x = SheetEdits.setInstructions(x, id, instructions)
            if (labelLines != client.labels) x = SheetEdits.setLabels(x, id, labelLines)
            Flag.values().forEach { flag ->
                val wanted = flags[flag] ?: false
                if (wanted != (flag in client.flags)) x = SheetEdits.setFlag(x, id, flag, wanted)
            }
            x
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Edit client ${client.id}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (SURNAME Firstname)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Instructions") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = labels,
                    onValueChange = { labels = it },
                    label = { Text("Labels (one per line)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Flags", style = MaterialTheme.typography.titleSmall)
                Flag.values().forEach { flag ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = flags[flag] ?: false,
                            onCheckedChange = { flags[flag] = it },
                        )
                        Text(flagLabel(flag, client))
                    }
                }

                if (client.needsReview.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            vm.edit { d ->
                                client.needsReview.fold(d) { acc, column -> SheetEdits.markChecked(acc, client.id, column) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("I checked the OCR-unsure fields") }
                }

                if (otherStops.isNotEmpty()) {
                    Text("Move to another stop", style = MaterialTheme.typography.titleSmall)
                    otherStops.forEach { indexed ->
                        OutlinedButton(
                            onClick = {
                                if (vm.edit { SheetEdits.moveClient(it, client.id, indexed.index) }) onClose()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(indexed.value.label(), style = MaterialTheme.typography.bodyMedium) }
                    }
                }
                if (currentStopSize > 1) {
                    OutlinedButton(
                        onClick = {
                            if (vm.edit { SheetEdits.moveClient(it, client.id, null) }) onClose()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Split into its own stop") }
                }
                TextButton(onClick = onDelete) {
                    Text("Delete client", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = { if (save()) onClose() }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text("Cancel") }
        },
    )
}

@Composable
private fun AddClientDialog(message: String?, vm: ReviewViewModel, onClose: () -> Unit) {
    var id by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Add client") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                Text("Use this for a client the sheet scan missed. Meals are not set here.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = id, onValueChange = { id = it }, label = { Text("ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name (SURNAME Firstname)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                if (vm.edit { SheetEdits.addClient(it, id, name, address) }) onClose()
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
