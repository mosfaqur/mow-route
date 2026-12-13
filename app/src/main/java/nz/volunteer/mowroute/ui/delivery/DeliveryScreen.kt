package nz.volunteer.mowroute.ui.delivery

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.delay
import nz.volunteer.mowroute.R
import nz.volunteer.mowroute.data.AppSettings
import nz.volunteer.mowroute.data.LocationEntity
import nz.volunteer.mowroute.data.RouteStop
import nz.volunteer.mowroute.delivery.DeliveryService
import nz.volunteer.mowroute.parser.delivery.DeliveryOutcome
import nz.volunteer.mowroute.parser.delivery.DeliveryRules
import nz.volunteer.mowroute.parser.delivery.FollowUpTag
import nz.volunteer.mowroute.parser.sheet.Client
import nz.volunteer.mowroute.parser.sheet.Flag
import nz.volunteer.mowroute.ui.theme.MowTheme

@Composable
fun DeliveryScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit,
    vm: DeliveryViewModel = viewModel(),
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val settings = remember { AppSettings(context) }

    var hasLocation by remember { mutableStateOf(hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        hasLocation = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
    }

    // Starts tracking once location is allowed. Notifications are asked for too, so the next-stop line can show.
    LaunchedEffect(hasLocation) {
        if (hasLocation) {
            DeliveryService.start(context, vm.runId)
        } else {
            val wanted = buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissions.launch(wanted.toTypedArray())
        }
    }

    // Keep the screen on while driving between stops.
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Text to speech for reading addresses aloud.
    val speaker = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) speaker[0]?.language = Locale.forLanguageTag("en-NZ")
        }
        speaker[0] = engine
        onDispose {
            engine.shutdown()
            speaker[0] = null
        }
    }

    // Refreshes the meal timer and delivery cutoff clock every 30 seconds.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }

    var confirmFinish by remember { mutableStateOf(false) }
    var confirmResetMeal by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf(false) }
    var noteDraftDialog by remember { mutableStateOf("") }
    val done = ui.stops.count { it.key in ui.outcomes }
    val next = ui.next
    val cutoffPair = remember(settings) { DeliveryRules.parseCutoffTime(settings.cutoffTime) ?: (13 to 30) }
    val localTime = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalTime() }
    val minsToCutoff = DeliveryRules.minutesToCutoff(localTime.hour, localTime.minute, cutoffPair.first, cutoffPair.second)
    val cutoffLabel = DeliveryRules.formatCutoff12h(cutoffPair.first, cutoffPair.second)

    Scaffold(
        topBar = {
            DeliveryTopBar(
                done = done,
                total = ui.stops.size,
                hasLocation = hasLocation,
                speedMs = ui.speedMs,
                locked = ui.locked,
                mealStartedAt = ui.mealStartedAt,
                now = now,
                mealWarningMinutes = settings.mealWarningMinutes,
                canUndo = done > 0,
                onBack = onBack,
                onUndo = { vm.undo() },
                onFinish = { if (next != null) confirmFinish = true else vm.finish(onFinished) },
                onRequestLocation = { permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)) },
                onMealTimerClick = {
                    if (ui.mealStartedAt == null) vm.startMeal() else confirmResetMeal = true
                },
            )
        },
        bottomBar = {
            if (ui.loaded && next != null) {
                OutcomeBottomBar(
                    enabled = !ui.locked,
                    onOutcome = { vm.record(it) },
                )
            }
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ui.message?.let { message ->
                item { Banner(text = message, action = "OK", onAction = { vm.dismissMessage() }) }
            }

            if (!ui.loaded) {
                item { Text("Loading…", style = MaterialTheme.typography.bodyLarge) }
                return@LazyColumn
            }

            if (next == null) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("All stops recorded", style = MaterialTheme.typography.titleLarge)
                            Text("Finish the run to see the summary.", style = MaterialTheme.typography.bodyMedium)
                            Button(
                                onClick = { vm.finish(onFinished) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            ) {
                                Text("Finish run", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            } else {
                if (minsToCutoff <= DeliveryRules.CUTOFF_WARNING_WINDOW_MINUTES) {
                    item {
                        val mowColors = MowTheme.colors
                        val past = minsToCutoff <= 0
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = if (past) mowColors.dangerBg else mowColors.warningBg,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    if (past) {
                                        "Past $cutoffLabel cutoff — stop and call ${settings.welfareNumber}."
                                    } else {
                                        "$minsToCutoff min until $cutoffLabel cutoff."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (past) mowColors.dangerFg else mowColors.warningFg,
                                    modifier = Modifier.weight(1f),
                                )
                                if (past) {
                                    TextButton(onClick = { dialWelfare(context, settings.welfareNumber) }) {
                                        Text("Call")
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    CurrentStopCard(
                        stopNumber = done + 1,
                        totalStops = ui.stops.size,
                        stop = next,
                        location = ui.locations[next.key],
                        onNavigate = { navigateTo(context, next, ui.locations[next.key]) },
                        onRead = {
                            val text = DeliveryRules.speakableAddress(next.stop.address?.display ?: next.stop.rawAddress)
                            speaker[0]?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "stop-address")
                        },
                        onCall = { dialWelfare(context, settings.welfareNumber) },
                    )
                }

                item {
                    FollowUpCard(
                        selectedTags = ui.draftFollowUpTags,
                        note = ui.draftNote,
                        onToggleTag = vm::toggleFollowUpTag,
                        onEditNote = {
                            noteDraftDialog = ui.draftNote
                            editingNote = true
                        },
                    )
                }

                val upcoming = ui.stops.filter { it.key !in ui.outcomes && it.key != next.key }.take(3)
                if (upcoming.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "Up next",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            upcoming.forEachIndexed { idx, stop ->
                                Text(
                                    "${done + 2 + idx}. ${stop.stop.address?.display ?: stop.stop.rawAddress}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmFinish) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Finish with stops left?") },
            text = { Text("${ui.stops.size - done} stop(s) have no outcome. They will show as To do in the summary.") },
            confirmButton = {
                TextButton(onClick = { confirmFinish = false; vm.finish(onFinished) }) { Text("Finish") }
            },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Keep going") } },
        )
    }

    if (confirmResetMeal) {
        AlertDialog(
            onDismissRequest = { confirmResetMeal = false },
            title = { Text("Meal timer") },
            text = { Text("Reset or restart the meal timer?") },
            confirmButton = {
                TextButton(onClick = { confirmResetMeal = false; vm.startMeal() }) { Text("Restart now") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmResetMeal = false; vm.clearMealTimer() }) { Text("Clear") }
                    TextButton(onClick = { confirmResetMeal = false }) { Text("Keep") }
                }
            },
        )
    }

    if (editingNote) {
        AlertDialog(
            onDismissRequest = { editingNote = false },
            title = { Text("Stop follow-up note") },
            text = {
                OutlinedTextField(
                    value = noteDraftDialog,
                    onValueChange = { noteDraftDialog = it },
                    label = { Text("Note for welfare / coordinator") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.setDraftNote(noteDraftDialog)
                        editingNote = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingNote = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun DeliveryTopBar(
    done: Int,
    total: Int,
    hasLocation: Boolean,
    speedMs: Float?,
    locked: Boolean,
    mealStartedAt: Long?,
    now: Long,
    mealWarningMinutes: Long,
    canUndo: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onFinish: () -> Unit,
    onRequestLocation: () -> Unit,
    onMealTimerClick: () -> Unit,
) {
    val mowColors = MowTheme.colors
    Surface(tonalElevation = 2.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Back to route plan" },
                ) {
                    Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = null)
                }
                Text(
                    "Delivery",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        "$done/$total",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (canUndo) {
                    TextButton(onClick = onUndo) { Text("Undo") }
                }
                TextButton(onClick = onFinish) { Text("Finish") }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val (gpsBg, gpsFg, gpsLabel) = when {
                    !hasLocation -> Triple(
                        mowColors.dangerBg,
                        mowColors.dangerFg,
                        "Location off · Tap to allow",
                    )
                    speedMs == null -> Triple(
                        mowColors.warningBg,
                        mowColors.warningFg,
                        "Waiting for GPS · Locked",
                    )
                    locked -> Triple(
                        mowColors.dangerBg,
                        mowColors.dangerFg,
                        "${(speedMs * 3.6).toInt()} km/h · Locked",
                    )
                    else -> Triple(
                        mowColors.successBg,
                        mowColors.successFg,
                        "GPS ready (${(speedMs * 3.6).toInt()} km/h)",
                    )
                }

                Surface(
                    color = gpsBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 36.dp)
                        .then(if (!hasLocation) Modifier.clickable(onClick = onRequestLocation) else Modifier)
                        .semantics(mergeDescendants = true) { contentDescription = "GPS status: $gpsLabel" },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            gpsLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = gpsFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                val mealLate = mealStartedAt != null && DeliveryRules.isMealLate(mealStartedAt, now, mealWarningMinutes)
                val mealMinutes = mealStartedAt?.let { ((now - it) / 60_000L).toInt().coerceAtLeast(0) }
                val mealBg = when {
                    mealLate -> MaterialTheme.colorScheme.errorContainer
                    mealStartedAt != null -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
                val mealFg = when {
                    mealLate -> MaterialTheme.colorScheme.onErrorContainer
                    mealStartedAt != null -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    color = mealBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clickable(onClick = onMealTimerClick)
                        .semantics { contentDescription = if (mealMinutes == null) "Start meal timer" else "Meal timer $mealMinutes minutes" },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_timer),
                            contentDescription = null,
                            tint = mealFg,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            when {
                                mealMinutes == null -> "Meal timer"
                                mealLate -> "${mealMinutes}m · Late"
                                else -> "${mealMinutes}m"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = mealFg,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrentStopCard(
    stopNumber: Int,
    totalStops: Int,
    stop: RouteStop,
    location: LocationEntity?,
    onNavigate: () -> Unit,
    onRead: () -> Unit,
    onCall: () -> Unit,
) {
    val clients = stop.stop.clients
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "STOP $stopNumber OF $totalStops",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stop.stop.address?.display ?: stop.stop.rawAddress,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.SemiBold,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = onNavigate,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1.22f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Navigate to next stop" },
                ) {
                    Icon(painterResource(R.drawable.ic_navigation), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Navigate", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onRead,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Read address aloud" },
                ) {
                    Icon(painterResource(R.drawable.ic_volume_up), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Speak", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onCall,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1.05f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Call welfare line" },
                ) {
                    Icon(painterResource(R.drawable.ic_phone), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Welfare", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (location == null) {
                Text(
                    "No pin for this stop. Navigation will search by address.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            clients.forEachIndexed { index, client ->
                HorizontalDivider()
                ClientStopSection(client)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClientStopSection(client: Client) {
    val mowColors = MowTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "${client.id}  ${client.name?.display ?: client.rawName}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        if (client.meals.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                client.meals.forEach { meal ->
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            "${meal.category} ${meal.quantity} ${meal.type}",
                            fontSize = 24.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        if (client.flags.isNotEmpty() || client.labels.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                client.flags.sortedBy { it.ordinal }.forEach { flag ->
                    val (bg, fg) = when (flag) {
                        Flag.CAUTION -> mowColors.dangerBg to mowColors.dangerFg
                        Flag.DOG -> mowColors.warningBg to mowColors.warningFg
                        Flag.HEARING_OR_SIGHT, Flag.TEMPORARY_ADDRESS ->
                            mowColors.infoBg to mowColors.infoFg
                    }
                    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            flagText(flag),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                client.labels.forEach { label ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        if (client.instructions.isNotBlank()) {
            Text(
                client.instructions,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FollowUpCard(
    selectedTags: Set<FollowUpTag>,
    note: String,
    onToggleTag: (FollowUpTag) -> Unit,
    onEditNote: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Follow-up flags (optional)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = onEditNote,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 32.dp),
                ) {
                    Text(if (note.isBlank()) "+ Add note" else "Edit note")
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val chipColors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                FollowUpTag.values().forEach { tag ->
                    FilterChip(
                        selected = tag in selectedTags,
                        onClick = { onToggleTag(tag) },
                        colors = chipColors,
                        label = { Text(tag.label, style = MaterialTheme.typography.labelMedium) },
                    )
                }
            }
            if (note.isNotBlank()) {
                Text(
                    "Note: $note",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OutcomeBottomBar(
    enabled: Boolean,
    onOutcome: (DeliveryOutcome) -> Unit,
) {
    Surface(tonalElevation = 4.dp, shadowElevation = 8.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val compactPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { onOutcome(DeliveryOutcome.DELIVERED) },
                    enabled = enabled,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF15803D),
                        contentColor = Color.White,
                    ),
                    contentPadding = compactPadding,
                    modifier = Modifier.weight(1.1f).heightIn(min = 54.dp),
                ) {
                    Text("Delivered", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { onOutcome(DeliveryOutcome.LEFT_IN_COOLER) },
                    enabled = enabled,
                    contentPadding = compactPadding,
                    modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                ) {
                    Text(
                        "Left in cooler\n(not sighted)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val secondaryPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                OutlinedButton(
                    onClick = { onOutcome(DeliveryOutcome.NO_ANSWER) },
                    enabled = enabled,
                    contentPadding = secondaryPadding,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                ) {
                    Text("No answer", style = MaterialTheme.typography.labelLarge, maxLines = 2, textAlign = TextAlign.Center)
                }
                OutlinedButton(
                    onClick = { onOutcome(DeliveryOutcome.FAILED) },
                    enabled = enabled,
                    contentPadding = secondaryPadding,
                    modifier = Modifier.weight(1.1f).heightIn(min = 46.dp),
                ) {
                    Text("Can't deliver", style = MaterialTheme.typography.labelLarge, maxLines = 2, textAlign = TextAlign.Center)
                }
                OutlinedButton(
                    onClick = { onOutcome(DeliveryOutcome.SKIPPED) },
                    enabled = enabled,
                    contentPadding = secondaryPadding,
                    modifier = Modifier.weight(0.75f).heightIn(min = 46.dp),
                ) {
                    Text("Skip", style = MaterialTheme.typography.labelLarge, maxLines = 2, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

private fun flagText(flag: Flag): String = when (flag) {
    Flag.DOG -> "Dog"
    Flag.CAUTION -> "Caution"
    Flag.HEARING_OR_SIGHT -> "Hearing / sight"
    Flag.TEMPORARY_ADDRESS -> "Temporary address"
}

@Composable
private fun Banner(text: String, error: Boolean = false, action: String? = null, onAction: () -> Unit = {}) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            action?.let { TextButton(onClick = onAction) { Text(it) } }
        }
    }
}

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/** Opens Google Maps navigation to the stop. Falls back to the browser, then to a toast. */
private fun navigateTo(context: Context, stop: RouteStop, location: LocationEntity?) {
    val target = if (location?.lat != null && location.lng != null) {
        "${location.lat},${location.lng}"
    } else {
        Uri.encode(stop.stop.address?.geocodeQuery ?: stop.stop.rawAddress)
    }
    val app = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$target&mode=d"))
        .setPackage("com.google.android.apps.maps")
    try {
        context.startActivity(app)
        return
    } catch (_: ActivityNotFoundException) {
        // Maps app not available: try the browser.
    }
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$target&travelmode=driving"))
    try {
        context.startActivity(web)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No maps app found.", Toast.LENGTH_LONG).show()
    }
}

private fun dialWelfare(context: Context, number: String) {
    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
}
