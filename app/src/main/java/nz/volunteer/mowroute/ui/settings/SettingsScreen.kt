package nz.volunteer.mowroute.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import nz.volunteer.mowroute.BuildConfig
import nz.volunteer.mowroute.data.AppSettings
import nz.volunteer.mowroute.data.DepotStore
import nz.volunteer.mowroute.data.SheetRepository

/** Settings the volunteer can change. Everything stays on this phone. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    val depot = remember { DepotStore(context) }
    val repository = remember { SheetRepository.get(context) }
    val scope = rememberCoroutineScope()

    var depotText by remember { mutableStateOf(depot.load()) }
    var welfare by remember { mutableStateOf(settings.welfareNumber) }
    var meal by remember { mutableStateOf(settings.mealWarningMinutes.toString()) }
    var retention by remember { mutableStateOf(settings.retentionDays.toString()) }
    var limit by remember { mutableStateOf(settings.dailyGoogleLimit.toString()) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        Text("Depot", style = MaterialTheme.typography.titleMedium)
        Text(
            "Where the route starts and ends. Google receives this address for routing. Nothing else is sent.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = depotText,
            onValueChange = { depotText = it },
            label = { Text("Depot address") },
            modifier = Modifier.fillMaxWidth(),
        )

        Text("Delivery", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = welfare,
            onValueChange = { welfare = it },
            label = { Text("Welfare line number") },
            supportingText = { Text("Opened in the dialler when you tap Welfare line. Confirm with your coordinator.") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = meal,
            onValueChange = { meal = it.filter(Char::isDigit).take(3) },
            label = { Text("Meal warning (minutes)") },
            supportingText = { Text("Shows a warning once a meal has been out this long (15 to 240).") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        Text("Storage and cost", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = retention,
            onValueChange = { retention = it.filter(Char::isDigit).take(3) },
            label = { Text("Keep sheets for (days)") },
            supportingText = { Text("Sheets not changed for this long are deleted, including unfinished ones (1 to 365).") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = limit,
            onValueChange = { limit = it.filter(Char::isDigit).take(4) },
            label = { Text("Google requests per day") },
            supportingText = { Text("A guard against runaway loops. Set a budget alert in Google Cloud too (20 to 2000).") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = {
                val mealValue = meal.toLongOrNull()
                val retentionValue = retention.toLongOrNull()
                val limitValue = limit.toIntOrNull()
                val phone = welfare.trim()
                message = when {
                    phone.length < 6 || !phone.all { it.isDigit() || it == '+' || it == ' ' } ->
                        "Welfare line number needs at least 6 digits."
                    mealValue == null || mealValue !in AppSettings.MEAL_RANGE ->
                        "Meal warning must be between 15 and 240 minutes."
                    retentionValue == null || retentionValue !in AppSettings.RETENTION_RANGE ->
                        "Keep sheets for must be between 1 and 365 days."
                    limitValue == null || limitValue !in AppSettings.LIMIT_RANGE ->
                        "Google requests per day must be between 20 and 2000."
                    else -> {
                        depot.save(depotText)
                        settings.welfareNumber = phone
                        settings.mealWarningMinutes = mealValue
                        settings.retentionDays = retentionValue
                        settings.dailyGoogleLimit = limitValue
                        "Saved."
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) { Text("Save settings", style = MaterialTheme.typography.titleMedium) }

        message?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }

        Text("Stored sheets", style = MaterialTheme.typography.titleMedium)
        Text(
            "Deletes every sheet, open or finished, with its clients and delivery record. This cannot be undone.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
            onClick = { confirmDelete = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Delete all stored sheets") }

        Text("About", style = MaterialTheme.typography.titleMedium)
        Text(
            "MOW Route ${BuildConfig.VERSION_NAME}. Unofficial personal volunteer tool. Not a Red Cross app. " +
                "Client data stays on this phone.",
            style = MaterialTheme.typography.bodySmall,
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onBack) { Text("Back") }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all stored sheets?") },
            text = { Text("Every open and finished sheet on this phone will be removed. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        val removed = repository.deleteAllRuns()
                        message = "Deleted $removed sheet(s)."
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
