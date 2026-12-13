package nz.volunteer.mowroute.ui.summary

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng as GmsLatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapEffect
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlin.math.roundToInt
import nz.volunteer.mowroute.R
import nz.volunteer.mowroute.data.DepotStore
import nz.volunteer.mowroute.data.LocationEntity
import nz.volunteer.mowroute.data.AppSettings
import nz.volunteer.mowroute.data.SheetRepository
import nz.volunteer.mowroute.parser.delivery.DeliveryOutcome
import nz.volunteer.mowroute.parser.delivery.DeliveryRules
import nz.volunteer.mowroute.parser.delivery.RunReportEmail
import nz.volunteer.mowroute.parser.delivery.RunSummaryText
import nz.volunteer.mowroute.parser.delivery.SummaryRow
import nz.volunteer.mowroute.parser.delivery.needsFollowUp
import nz.volunteer.mowroute.parser.route.EndOption
import nz.volunteer.mowroute.ui.plan.depotKey
import nz.volunteer.mowroute.ui.plan.homeKey
import nz.volunteer.mowroute.ui.plan.numberedMarkerDescriptor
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
    val pickedUpTime: String? = null,
    val lastDropTime: String? = null,
    val totalMinutes: Int? = null,
    val averageFromPickupMinutes: Int? = null,
    val longestGapMinutes: Int? = null,
    val mapStops: List<MapStop> = emptyList(),
    val depot: Pair<Double, Double>? = null,
    val home: Pair<Double, Double>? = null,
    val routeLine: String? = null,
    val volunteerName: String = "",
    val volunteerEmail: String = "",
    val volunteerPhone: String = "",
    val reportRecipientName: String = "",
    val reportRecipientRole: String = "",
    val reportRecipientEmail: String = "",
    val welfareNumber: String = AppSettings.DEFAULT_WELFARE,
    val coordinatorNumber: String = "",
    val reportFileName: String = "run.pdf",
)

data class EmailDraftPayload(val to: String, val subject: String, val body: String)

/** A stop with a pin, for the report map. */
data class MapStop(
    val number: Int,
    val lat: Double,
    val lng: Double,
    val outcome: DeliveryOutcome?,
    val label: String,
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
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val stops = repository.orderedStops(runId)
            val records = repository.observeDeliveryRecords(runId).first()
            val draft = repository.loadDraft(runId)
            val run = repository.runInfo(runId)
            val plan = repository.loadPlan(runId)
            val app = getApplication<Application>()
            val appSettings = AppSettings(app)
            val warningMinutes = appSettings.mealWarningMinutes
            val depotStore = DepotStore(app)
            val depotText = depotStore.load()
            val depotKeyOrNull = depotText.takeIf { it.isNotBlank() }?.let { depotKey(it) }
            val homeKeyOrNull = if (plan?.endOption == EndOption.RETURN_HOME) {
                depotStore.loadHome().takeIf { it.isNotBlank() }?.let { homeKey(it) }
            } else {
                null
            }
            val locations = repository.locations(stops.map { it.key } + listOfNotNull(depotKeyOrNull, homeKeyOrNull))
            val zone = ZoneId.systemDefault()
            val pickedUp = run?.pickedUpAt

            // Gap since the previous drop, or since pickup for the first one, in drop order.
            val gapByKey = HashMap<String, Int?>()
            var previous: Long? = pickedUp
            // Only drops after pickup count; earlier test or pre-pickup records do not start the chain.
            records.entries
                .filter { pickedUp == null || it.value.recordedAt >= pickedUp }
                .sortedBy { it.value.recordedAt }
                .forEach { (key, rec) ->
                    gapByKey[key] = DeliveryRules.elapsedMinutes(previous, rec.recordedAt)
                    previous = rec.recordedAt
                }

            val rows = stops.mapIndexed { index, route ->
                val rec = records[route.key]
                SummaryRow(
                    number = index + 1,
                    address = route.stop.address?.display ?: route.stop.rawAddress,
                    outcome = rec?.outcome,
                    clientIds = route.stop.clients.map { it.id },
                    recordedAtTime = rec?.let { timeFormat.format(Instant.ofEpochMilli(it.recordedAt).atZone(zone)) },
                    mealOutMinutes = rec?.mealOutMinutes,
                    mealLate = rec?.mealOutMinutes?.let { it > warningMinutes } ?: false,
                    fromPickupMinutes = rec?.let { DeliveryRules.elapsedMinutes(pickedUp, it.recordedAt) },
                    sincePreviousMinutes = gapByKey[route.key],
                    followUpNote = rec?.followUpNote,
                )
            }
            val lastDrop = records.values.maxOfOrNull { it.recordedAt }
            val fromPickup = rows.mapNotNull { it.fromPickupMinutes }
            val depotLoc = depotKeyOrNull?.let { locations[it] }?.takeIf { hasPin(it) }
            val homeLoc = homeKeyOrNull?.let { locations[it] }?.takeIf { hasPin(it) }
            _state.value = SummaryUiState(
                loaded = true,
                rows = rows,
                tally = DeliveryRules.tally(stops.map { it.key }, records.mapValues { it.value.outcome }),
                routeTitle = draft?.header?.routeTitle,
                sheetDate = draft?.header?.sheetDate?.format(dateFormat),
                maxMealOutMinutes = rows.mapNotNull { it.mealOutMinutes }.maxOrNull(),
                mealWarningMinutes = warningMinutes,
                pickedUpTime = pickedUp?.let { timeFormat.format(Instant.ofEpochMilli(it).atZone(zone)) },
                lastDropTime = lastDrop?.let { timeFormat.format(Instant.ofEpochMilli(it).atZone(zone)) },
                totalMinutes = if (pickedUp != null && lastDrop != null) DeliveryRules.elapsedMinutes(pickedUp, lastDrop) else null,
                averageFromPickupMinutes = fromPickup.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                longestGapMinutes = rows.mapNotNull { it.sincePreviousMinutes }.maxOrNull(),
                mapStops = stops.mapIndexedNotNull { index, route ->
                    val loc = locations[route.key]?.takeIf { hasPin(it) } ?: return@mapIndexedNotNull null
                    MapStop(
                        number = index + 1,
                        lat = loc.lat!!,
                        lng = loc.lng!!,
                        outcome = records[route.key]?.outcome,
                        label = route.stop.address?.display ?: route.stop.rawAddress,
                    )
                },
                depot = depotLoc?.let { it.lat!! to it.lng!! },
                home = homeLoc?.let { it.lat!! to it.lng!! },
                routeLine = plan?.encodedPolyline,
                volunteerName = appSettings.volunteerName,
                volunteerEmail = appSettings.volunteerEmail,
                volunteerPhone = appSettings.volunteerPhone,
                reportRecipientName = appSettings.reportRecipientName,
                reportRecipientRole = appSettings.reportRecipientRole,
                reportRecipientEmail = appSettings.reportRecipientEmail,
                welfareNumber = appSettings.welfareNumber,
                coordinatorNumber = appSettings.coordinatorNumber,
                reportFileName = DeliveryRules.reportFileName(
                    sheetDateIso = draft?.header?.sheetDate?.toString(),
                    routeTitle = draft?.header?.routeTitle,
                    fallbackId = runId,
                ),
            )
        }
    }

    private fun hasPin(loc: LocationEntity): Boolean =
        loc.lat != null && loc.lng != null && loc.status != LocationEntity.NOT_FOUND

    private fun stateWithLatestContact(): SummaryUiState {
        val appSettings = AppSettings(getApplication())
        return _state.value.copy(
            volunteerName = appSettings.volunteerName,
            volunteerEmail = appSettings.volunteerEmail,
            volunteerPhone = appSettings.volunteerPhone,
            reportRecipientName = appSettings.reportRecipientName,
            reportRecipientRole = appSettings.reportRecipientRole,
            reportRecipientEmail = appSettings.reportRecipientEmail,
            welfareNumber = appSettings.welfareNumber,
            coordinatorNumber = appSettings.coordinatorNumber,
        )
    }

    fun emailDraft(): EmailDraftPayload {
        val s = stateWithLatestContact()
        return EmailDraftPayload(
            to = s.reportRecipientEmail.trim(),
            subject = RunReportEmail.subject(s.routeTitle, s.sheetDate),
            body = RunReportEmail.body(
                recipientName = s.reportRecipientName,
                recipientRole = s.reportRecipientRole,
                routeTitle = s.routeTitle,
                sheetDate = s.sheetDate,
                tally = s.tally,
                maxMealOutMinutes = s.maxMealOutMinutes,
                pickedUpTime = s.pickedUpTime,
                lastDropTime = s.lastDropTime,
                totalMinutes = s.totalMinutes,
                volunteerName = s.volunteerName,
                volunteerPhone = s.volunteerPhone,
                volunteerEmail = s.volunteerEmail,
                rows = s.rows,
            ),
        )
    }

    fun summaryText(): String {
        val s = stateWithLatestContact()
        return RunSummaryText.build(
            routeTitle = s.routeTitle,
            sheetDate = s.sheetDate,
            rows = s.rows,
            pickedUpTime = s.pickedUpTime,
            totalFromPickupMinutes = s.totalMinutes,
            volunteerName = s.volunteerName,
            volunteerEmail = s.volunteerEmail,
            volunteerPhone = s.volunteerPhone,
        )
    }

    fun markCopied() {
        _state.update { it.copy(copied = true) }
    }

    /** Writes the run report as a PDF in app-private storage (replacing any prior export for this run) and returns the file. */
    suspend fun writePdf(mapImage: Bitmap?): File = withContext(Dispatchers.IO) {
        val rootDir = File(getApplication<Application>().filesDir, "reports")
        rootDir.listFiles { f -> f.isFile && (f.name == "run-$runId.pdf" || f.name.startsWith("run-$runId-")) }
            ?.forEach { it.delete() }
        val fresh = stateWithLatestContact()
        _state.value = fresh
        RunReportPdf.write(getApplication(), fresh, runId.toString(), fresh.reportFileName, mapImage)
    }

    /** Deletes this sheet, its clients, its delivery record and any PDF reports of it, then leaves. */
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
    var makingPdf by remember { mutableStateOf(false) }
    val mapHandle = remember { MapHandle() }
    val listState = rememberLazyListState()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        var firstResume = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (firstResume) {
                    firstResume = false
                } else {
                    vm.refresh()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasTodo = (ui.tally["To do"] ?: 0) > 0
    val followUpRows = ui.rows.filter { it.needsFollowUp() }
    val hasUndelivered = (ui.tally[DeliveryOutcome.NO_ANSWER.label] ?: 0) +
        (ui.tally[DeliveryOutcome.FAILED.label] ?: 0) +
        (ui.tally[DeliveryOutcome.SKIPPED.label] ?: 0) > 0
    val showFollowUpCard = followUpRows.isNotEmpty() || hasUndelivered
    val mapListIndex = 1 + (if (ui.pickedUpTime != null) 1 else 0) + (if (showFollowUpCard) 1 else 0)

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
                fun exportPdf(onReady: (File, Uri) -> Unit) {
                    makingPdf = true
                    scope.launch {
                        try {
                            val mapImage = if (ui.mapStops.isNotEmpty()) {
                                captureMap(mapHandle, listState, mapListIndex)
                            } else {
                                null
                            }
                            val file = vm.writePdf(mapImage)
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            onReady(file, uri)
                        } catch (e: Exception) {
                            snackbar.showSnackbar("Could not make the PDF report.")
                        } finally {
                            makingPdf = false
                        }
                    }
                }

                val recipientFirst = ui.reportRecipientName.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                val emailButtonLabel = when {
                    makingPdf -> "Making…"
                    recipientFirst.isNotEmpty() -> "Email PDF to $recipientFirst"
                    else -> "Email PDF"
                }

                fun draftEmail() {
                    exportPdf { file, uri ->
                        val draft = vm.emailDraft()
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            if (draft.to.isNotEmpty()) putExtra(Intent.EXTRA_EMAIL, arrayOf(draft.to))
                            putExtra(Intent.EXTRA_SUBJECT, draft.subject)
                            putExtra(Intent.EXTRA_TEXT, draft.body)
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = ClipData.newRawUri(file.name, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val gmail = Intent(send).setPackage("com.google.android.gm")
                        val composeTarget = context.packageManager
                            .queryIntentActivities(gmail, 0)
                            .firstOrNull { it.activityInfo.name.contains("Compose", ignoreCase = true) }
                        if (composeTarget != null) {
                            gmail.component = ComponentName(
                                composeTarget.activityInfo.packageName,
                                composeTarget.activityInfo.name,
                            )
                        }
                        try {
                            context.startActivity(gmail)
                        } catch (_: ActivityNotFoundException) {
                            try {
                                context.startActivity(Intent.createChooser(send, "Draft report email"))
                            } catch (_: ActivityNotFoundException) {
                                scope.launch { snackbar.showSnackbar("No email app found on this phone.") }
                            }
                        }
                    }
                }

                Surface(tonalElevation = 4.dp, shadowElevation = 8.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val compactPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Run report", vm.summaryText()))
                                    vm.markCopied()
                                    scope.launch { snackbar.showSnackbar("Copied report to clipboard.") }
                                },
                                contentPadding = compactPadding,
                                modifier = Modifier.weight(0.85f).heightIn(min = 46.dp),
                            ) { Text(if (ui.copied) "Copied" else "Copy", style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                            OutlinedButton(
                                onClick = {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, RunReportEmail.subject(ui.routeTitle, ui.sheetDate))
                                        putExtra(Intent.EXTRA_TEXT, vm.summaryText())
                                    }
                                    context.startActivity(Intent.createChooser(send, "Share run report"))
                                },
                                contentPadding = compactPadding,
                                modifier = Modifier.weight(1.05f).heightIn(min = 46.dp),
                            ) { Text("Share text", style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                            OutlinedButton(
                                enabled = !makingPdf,
                                onClick = {
                                    exportPdf { file, uri ->
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/pdf"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            clipData = ClipData.newRawUri(file.name, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(send, "Share PDF report"))
                                    }
                                },
                                contentPadding = compactPadding,
                                modifier = Modifier.weight(1.05f).heightIn(min = 46.dp),
                            ) {
                                Text(
                                    if (makingPdf) "Making…" else "Share PDF",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (hasTodo) {
                            Button(
                                enabled = !makingPdf,
                                onClick = ::draftEmail,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Icon(painter = painterResource(R.drawable.ic_mail), contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(emailButtonLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onPlan,
                                    contentPadding = compactPadding,
                                    modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                ) { Text("Plan route", style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                                OutlinedButton(
                                    onClick = onDeliver,
                                    contentPadding = compactPadding,
                                    modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                ) { Text("Resume", style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                                OutlinedButton(
                                    onClick = onHome,
                                    contentPadding = compactPadding,
                                    modifier = Modifier.weight(0.9f).heightIn(min = 42.dp),
                                ) { Text("Home", style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onHome,
                                    contentPadding = compactPadding,
                                    modifier = Modifier.weight(0.85f).heightIn(min = 48.dp),
                                ) { Text("Home", style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                                Button(
                                    enabled = !makingPdf,
                                    onClick = ::draftEmail,
                                    modifier = Modifier.weight(1.55f).heightIn(min = 48.dp),
                                ) {
                                    Icon(painter = painterResource(R.drawable.ic_mail), contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(8.dp))
                                    Text(emailButtonLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { inner ->
        LazyColumn(
            state = listState,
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
                        val volText = listOf(ui.volunteerName.trim(), ui.volunteerPhone.trim(), ui.volunteerEmail.trim())
                            .filter { it.isNotEmpty() }
                            .joinToString(" · ")
                        Text(
                            if (volText.isNotEmpty()) "Volunteer: $volText" else "Volunteer: not set (add in Settings)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
            ui.pickedUpTime?.let { pickedUp ->
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Timing", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            TimingLine("Picked up at hub", pickedUp)
                            TimingLine("Last drop-off", ui.lastDropTime ?: "-")
                            TimingLine("Total, pickup to last drop", ui.totalMinutes?.let { "$it min" } ?: "-")
                            TimingLine("Average per drop, from pickup", ui.averageFromPickupMinutes?.let { "$it min" } ?: "-")
                            TimingLine("Longest gap between drops", ui.longestGapMinutes?.let { "$it min" } ?: "-")
                        }
                    }
                }
            }
            if (showFollowUpCard) {
                item {
                    val mowColors = MowTheme.colors
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Follow-up & leftover meals",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = mowColors.dangerFg,
                            )
                            followUpRows.forEach { row ->
                                val detail = listOfNotNull(
                                    row.outcome?.label,
                                    row.followUpNote?.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                Text(
                                    "${row.number}. ${row.address}: $detail",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (hasUndelivered && followUpRows.none { it.outcome == DeliveryOutcome.SKIPPED }) {
                                Text(
                                    "If undelivered meals remain at the depot, note the team and call the Coordinator.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${ui.welfareNumber}")))
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f),
                                ) { Text("Call Welfare", maxLines = 1) }
                                if (ui.coordinatorNumber.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${ui.coordinatorNumber}")))
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.weight(1f),
                                    ) { Text("Coordinator", maxLines = 1) }
                                }
                            }
                        }
                    }
                }
            }
            if (ui.mapStops.isNotEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Route map", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            RunMap(ui.mapStops, ui.depot, ui.home, ui.routeLine, mapHandle)
                            Text(
                                "Blue: to do · green: delivered · teal: left in cooler · amber: no answer · red: could not deliver · grey: skipped",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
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
        DeliveryOutcome.LEFT_IN_COOLER -> mowColors.infoBg to mowColors.infoFg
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
                row.fromPickupMinutes?.let { add("$it min from pickup") }
                row.sincePreviousMinutes?.let { add("+$it since last") }
                row.mealOutMinutes?.let { mins ->
                    add(if (row.mealLate) "meal out $mins min (late)" else "meal out $mins min")
                }
                row.followUpNote?.takeIf { it.isNotBlank() }?.let { add(it) }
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

@Composable
private fun TimingLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** Map of the run: numbered stops coloured by outcome, depot/home endpoints, and the planned route line. */
@OptIn(MapsComposeExperimentalApi::class)
@Composable
private fun RunMap(
    stops: List<MapStop>,
    depot: Pair<Double, Double>?,
    home: Pair<Double, Double>?,
    routeLine: String?,
    handle: MapHandle,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val mapsReady = remember(context) {
        runCatching { MapsInitializer.initialize(context.applicationContext) }.isSuccess
    }
    val points = listOfNotNull(
        depot?.let { GmsLatLng(it.first, it.second) },
        home?.let { GmsLatLng(it.first, it.second) },
    ) + stops.map { GmsLatLng(it.lat, it.lng) }
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(points.firstOrNull() ?: GmsLatLng(-36.8485, 174.7633), 12f)
    }
    var mapLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(points, mapLoaded) {
        if (!mapLoaded || points.isEmpty()) return@LaunchedEffect
        if (points.size == 1) {
            camera.move(CameraUpdateFactory.newLatLngZoom(points[0], 14f))
        } else {
            val bounds = LatLngBounds.Builder().apply { points.forEach { include(it) } }.build()
            try {
                camera.move(CameraUpdateFactory.newLatLngBounds(bounds, 72))
            } catch (_: IllegalStateException) {
                // Map not laid out yet; the initial position stays.
            }
        }
    }
    val route = routeLine?.let { nz.volunteer.mowroute.parser.route.Polyline.decode(it) }.orEmpty()

    GoogleMap(
        modifier = Modifier.fillMaxWidth().height(280.dp).semantics { contentDescription = "Run route map" },
        cameraPositionState = camera,
        onMapLoaded = {
            mapLoaded = true
            handle.loaded = true
        },
        properties = MapProperties(mapType = MapType.NORMAL),
        uiSettings = MapUiSettings(zoomControlsEnabled = true, myLocationButtonEnabled = false),
    ) {
        MapEffect(Unit) { map -> handle.map = map }
        DisposableEffect(handle) {
            onDispose {
                handle.map = null
                handle.loaded = false
            }
        }
        depot?.let { (lat, lng) ->
            Marker(
                state = rememberUpdatedMarkerState(position = GmsLatLng(lat, lng)),
                title = if (home != null) "Depot (start)" else "Depot (start and end)",
                icon = remember(mapsReady, mapLoaded) {
                    if (mapsReady || mapLoaded) {
                        runCatching {
                            numberedMarkerDescriptor("D", AndroidColor.parseColor("#1E7E34"), false, density.density)
                        }.getOrNull() ?: BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)
                    } else {
                        BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)
                    }
                },
            )
        }
        home?.let { (lat, lng) ->
            Marker(
                state = rememberUpdatedMarkerState(position = GmsLatLng(lat, lng)),
                title = "Volunteer home (end)",
                icon = remember(mapsReady, mapLoaded) {
                    if (mapsReady || mapLoaded) {
                        runCatching {
                            numberedMarkerDescriptor("H", AndroidColor.parseColor("#0F766E"), false, density.density)
                        }.getOrNull() ?: BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_CYAN)
                    } else {
                        BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_CYAN)
                    }
                },
            )
        }
        stops.forEach { stop ->
            Marker(
                state = rememberUpdatedMarkerState(position = GmsLatLng(stop.lat, stop.lng)),
                title = "${stop.number}. ${stop.label}",
                snippet = stop.outcome?.label ?: "To do",
                icon = remember(mapsReady, mapLoaded, stop.number, stop.outcome) {
                    if (mapsReady || mapLoaded) {
                        runCatching {
                            numberedMarkerDescriptor(
                                stop.number.toString(),
                                RunReportPdf.outcomeColor(stop.outcome),
                                false,
                                density.density,
                            )
                        }.getOrNull() ?: BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)
                    } else {
                        BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)
                    }
                },
            )
        }
        if (route.isNotEmpty()) {
            Polyline(points = route.map { GmsLatLng(it.lat, it.lng) })
        }
    }
}

/** Holds the Summary map so its picture can be taken for the PDF. */
private class MapHandle {
    var map: GoogleMap? = null
    var loaded: Boolean = false
}

/**
 * Scrolls the map into view, then takes a picture of it. Returns null if the map cannot be shown in time;
 * the PDF then falls back to the drawn route.
 */
private suspend fun captureMap(handle: MapHandle, listState: LazyListState, mapIndex: Int): Bitmap? {
    listState.animateScrollToItem(mapIndex)
    var waited = 0
    while ((handle.map == null || !handle.loaded) && waited < 4000) {
        delay(100)
        waited += 100
    }
    val map = handle.map ?: return null
    if (!handle.loaded) return null
    delay(300)
    return suspendCancellableCoroutine { cont -> map.snapshot { bitmap -> cont.resume(bitmap) } }
}
