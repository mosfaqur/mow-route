package nz.volunteer.mowroute.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import nz.volunteer.mowroute.BuildConfig
import nz.volunteer.mowroute.R
import nz.volunteer.mowroute.data.AppSettings
import nz.volunteer.mowroute.data.DepotStore
import nz.volunteer.mowroute.data.SheetRepository
import nz.volunteer.mowroute.data.ThemeMode
import nz.volunteer.mowroute.parser.delivery.DeliveryRules

/** Settings the volunteer can change. Everything stays on this phone. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onLoadTestImages: () -> Unit = {},
) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    val depot = remember { DepotStore(context) }
    val repository = remember { SheetRepository.get(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var savedDepot by remember { mutableStateOf(depot.load()) }
    var savedHome by remember { mutableStateOf(depot.loadHome()) }
    var savedWelfare by remember { mutableStateOf(settings.welfareNumber) }
    var savedCoordinator by remember { mutableStateOf(settings.coordinatorNumber) }
    var savedCutoff by remember { mutableStateOf(settings.cutoffTime) }
    var savedMeal by remember { mutableStateOf(settings.mealWarningMinutes.toString()) }
    var savedRetention by remember { mutableStateOf(settings.retentionDays.toString()) }
    var savedLimit by remember { mutableStateOf(settings.dailyGoogleLimit.toString()) }
    var savedVolName by remember { mutableStateOf(settings.volunteerName) }
    var savedVolEmail by remember { mutableStateOf(settings.volunteerEmail) }
    var savedVolPhone by remember { mutableStateOf(settings.volunteerPhone) }
    var savedRecName by remember { mutableStateOf(settings.reportRecipientName) }
    var savedRecRole by remember { mutableStateOf(settings.reportRecipientRole) }
    var savedRecEmail by remember { mutableStateOf(settings.reportRecipientEmail) }

    var depotText by remember { mutableStateOf(savedDepot) }
    var homeText by remember { mutableStateOf(savedHome) }
    var welfare by remember { mutableStateOf(savedWelfare) }
    var coordinator by remember { mutableStateOf(savedCoordinator) }
    var cutoff by remember { mutableStateOf(savedCutoff) }
    var meal by remember { mutableStateOf(savedMeal) }
    var retention by remember { mutableStateOf(savedRetention) }
    var limit by remember { mutableStateOf(savedLimit) }
    var volName by remember { mutableStateOf(savedVolName) }
    var volEmail by remember { mutableStateOf(savedVolEmail) }
    var volPhone by remember { mutableStateOf(savedVolPhone) }
    var recName by remember { mutableStateOf(savedRecName) }
    var recRole by remember { mutableStateOf(savedRecRole) }
    var recEmail by remember { mutableStateOf(savedRecEmail) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingDiscardAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val dirty = depotText != savedDepot ||
        homeText != savedHome ||
        welfare != savedWelfare ||
        coordinator != savedCoordinator ||
        cutoff != savedCutoff ||
        meal != savedMeal ||
        retention != savedRetention ||
        limit != savedLimit ||
        volName != savedVolName ||
        volEmail != savedVolEmail ||
        volPhone != savedVolPhone ||
        recName != savedRecName ||
        recRole != savedRecRole ||
        recEmail != savedRecEmail

    fun leave(action: () -> Unit) {
        if (dirty) pendingDiscardAction = action else action()
    }

    fun attemptBack() {
        leave(onBack)
    }

    fun isValidOptionalEmail(value: String): Boolean =
        value.isEmpty() || (value.contains('@') && !value.contains(' '))

    fun isValidPhoneChars(value: String): Boolean =
        value.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }

    fun save(): Boolean {
        val mealValue = meal.toLongOrNull()
        val retentionValue = retention.toLongOrNull()
        val limitValue = limit.toIntOrNull()
        val phone = welfare.trim()
        val coordPhone = coordinator.trim()
        val cutoffTrim = cutoff.trim()
        val email = volEmail.trim()
        val recipientEmail = recEmail.trim()
        val contactPhone = volPhone.trim()
        val err = when {
            phone.length < 6 || !isValidPhoneChars(phone) ->
                "Welfare line number needs at least 6 digits."
            coordPhone.isNotEmpty() && (coordPhone.length < 6 || !isValidPhoneChars(coordPhone)) ->
                "Coordinator number needs at least 6 digits or leave it blank."
            DeliveryRules.parseCutoffTime(cutoffTrim) == null ->
                "Cutoff time must be HH:MM (24-hour, e.g. 13:30)."
            mealValue == null || mealValue !in AppSettings.MEAL_RANGE ->
                "Meal warning must be between 15 and 240 minutes."
            retentionValue == null || retentionValue !in AppSettings.RETENTION_RANGE ->
                "Keep sheets for must be between 1 and 365 days."
            limitValue == null || limitValue !in AppSettings.LIMIT_RANGE ->
                "Google requests per day must be between 20 and 2000."
            !isValidOptionalEmail(email) ->
                "Enter a valid contact email or leave it blank."
            !isValidOptionalEmail(recipientEmail) ->
                "Enter a valid report recipient email or leave it blank."
            contactPhone.isNotEmpty() && !isValidPhoneChars(contactPhone) ->
                "Contact number can only use digits, spaces, + or -."
            else -> null
        }
        if (err != null) {
            errorMessage = err
            return false
        }
        depot.save(depotText)
        depot.saveHome(homeText)
        settings.welfareNumber = phone
        settings.coordinatorNumber = coordPhone
        settings.cutoffTime = cutoffTrim
        settings.mealWarningMinutes = mealValue!!
        settings.retentionDays = retentionValue!!
        settings.dailyGoogleLimit = limitValue!!
        settings.volunteerName = volName
        settings.volunteerEmail = email
        settings.volunteerPhone = contactPhone
        settings.reportRecipientName = recName
        settings.reportRecipientRole = recRole
        settings.reportRecipientEmail = recipientEmail
        savedDepot = depot.load()
        savedHome = depot.loadHome()
        savedWelfare = settings.welfareNumber
        savedCoordinator = settings.coordinatorNumber
        savedCutoff = settings.cutoffTime
        savedMeal = settings.mealWarningMinutes.toString()
        savedRetention = settings.retentionDays.toString()
        savedLimit = settings.dailyGoogleLimit.toString()
        savedVolName = settings.volunteerName
        savedVolEmail = settings.volunteerEmail
        savedVolPhone = settings.volunteerPhone
        savedRecName = settings.reportRecipientName
        savedRecRole = settings.reportRecipientRole
        savedRecEmail = settings.reportRecipientEmail
        depotText = savedDepot
        homeText = savedHome
        welfare = savedWelfare
        coordinator = savedCoordinator
        cutoff = savedCutoff
        meal = savedMeal
        retention = savedRetention
        limit = savedLimit
        volName = savedVolName
        volEmail = savedVolEmail
        volPhone = savedVolPhone
        recName = savedRecName
        recRole = savedRecRole
        recEmail = savedRecEmail
        errorMessage = null
        scope.launch { snackbar.showSnackbar("Settings saved.") }
        return true
    }

    BackHandler(enabled = dirty) { pendingDiscardAction = onBack }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Surface(tonalElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { attemptBack() },
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Back" },
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = null)
                    }
                    Text(
                        "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { heading() },
                    )
                }
            }
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp, shadowElevation = 8.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    errorMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = { save() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Text(
                            if (dirty) "Save changes" else "Save settings",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val themeMode by AppSettings.observeThemeMode(context).collectAsStateWithLifecycle()
            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = ThemeMode.values()
                modes.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = themeMode == mode,
                        onClick = { settings.themeMode = mode },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(mode.label, maxLines = 1)
                    }
                }
            }

            Text("Volunteer contact", style = MaterialTheme.typography.titleMedium)
            Text(
                "Shown on your exported PDF and shared reports. Kept on this phone until you share a report.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = volName,
                onValueChange = { volName = it },
                label = { Text("Volunteer name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = volEmail,
                onValueChange = { volEmail = it },
                label = { Text("Contact email") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = volPhone,
                onValueChange = { volPhone = it },
                label = { Text("Contact number") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Report email recipient", style = MaterialTheme.typography.titleMedium)
            Text(
                "Used when drafting a run report email in Gmail from the Summary screen.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = recName,
                onValueChange = { recName = it },
                label = { Text("Recipient name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = recRole,
                onValueChange = { recRole = it },
                label = { Text("Recipient title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = recEmail,
                onValueChange = { recEmail = it },
                label = { Text("Recipient email") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Depot and home address", style = MaterialTheme.typography.titleMedium)
            Text(
                "Routes start at the depot and can end back at the depot, at the last stop, or at your home. " +
                    "Google receives only the address for routing.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = depotText,
                onValueChange = { depotText = it },
                label = { Text("Depot address") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = homeText,
                onValueChange = { homeText = it },
                label = { Text("Home address") },
                supportingText = { Text("Optional return address when ending a route at volunteer home.") },
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Delivery", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = welfare,
                onValueChange = { welfare = it },
                label = { Text("Welfare line number") },
                supportingText = { Text("For unsighted/unwell clients, delays, or address issues. Opened by the Welfare button.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = coordinator,
                onValueChange = { coordinator = it },
                label = { Text("Coordinator mobile") },
                supportingText = { Text("Optional quick call if undelivered meals remain at the depot.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            val cutoffValid = DeliveryRules.parseCutoffTime(cutoff) != null
            OutlinedTextField(
                value = cutoff,
                onValueChange = { cutoff = it.take(5) },
                label = { Text("Delivery cutoff time (24h)") },
                isError = cutoff.isNotEmpty() && !cutoffValid,
                supportingText = { Text("Warns on Delivery once this time is reached while stops remain (default 13:30).") },
                modifier = Modifier.fillMaxWidth(),
            )
            val mealValid = meal.toLongOrNull()?.let { it in AppSettings.MEAL_RANGE } == true
            OutlinedTextField(
                value = meal,
                onValueChange = { meal = it.filter(Char::isDigit).take(3) },
                label = { Text("Meal warning (minutes)") },
                isError = meal.isNotEmpty() && !mealValid,
                supportingText = { Text("Shows a warning once a meal has been out this long (15 to 240).") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Storage and cost", style = MaterialTheme.typography.titleMedium)
            val retentionValid = retention.toLongOrNull()?.let { it in AppSettings.RETENTION_RANGE } == true
            OutlinedTextField(
                value = retention,
                onValueChange = { retention = it.filter(Char::isDigit).take(3) },
                label = { Text("Keep sheets for (days)") },
                isError = retention.isNotEmpty() && !retentionValid,
                supportingText = { Text("Sheets not changed for this long are deleted, including unfinished ones (1 to 365).") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            val limitValid = limit.toIntOrNull()?.let { it in AppSettings.LIMIT_RANGE } == true
            OutlinedTextField(
                value = limit,
                onValueChange = { limit = it.filter(Char::isDigit).take(4) },
                label = { Text("Google requests per day") },
                isError = limit.isNotEmpty() && !limitValid,
                supportingText = { Text("A guard against runaway loops. Set a budget alert in Google Cloud too (20 to 2000).") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Stored sheets", style = MaterialTheme.typography.titleMedium)
            Text(
                "Deletes every sheet, open or finished, with its clients and delivery record. This cannot be undone.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("Delete all stored sheets", color = MaterialTheme.colorScheme.error) }

            if (BuildConfig.DEBUG) {
                Text("Debug tools", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Loads test sheet images from app storage for testing OCR without the camera.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(
                    onClick = { leave(onLoadTestImages) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Load test images" },
                ) {
                    Text("Load test images (debug)", style = MaterialTheme.typography.labelLarge)
                }
            }

            Text("About", style = MaterialTheme.typography.titleMedium)
            Text(
                "MOW Route ${BuildConfig.VERSION_NAME} · New Zealand Red Cross – Meals on Wheels volunteer delivery app. " +
                    "Client data stays on this phone.",
                style = MaterialTheme.typography.bodySmall,
            )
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
                        snackbar.showSnackbar("Deleted $removed sheet(s).")
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    pendingDiscardAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingDiscardAction = null },
            title = { Text("Unsaved changes") },
            text = { Text("Save your settings changes before leaving?") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDiscardAction = null
                    if (save()) action()
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingDiscardAction = null; action() }) { Text("Discard") }
                    TextButton(onClick = { pendingDiscardAction = null }) { Text("Stay") }
                }
            },
        )
    }
}
