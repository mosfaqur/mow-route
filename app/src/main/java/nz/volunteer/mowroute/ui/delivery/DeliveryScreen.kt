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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.Locale
import kotlinx.coroutines.delay
import nz.volunteer.mowroute.data.LocationEntity
import nz.volunteer.mowroute.data.RouteStop
import nz.volunteer.mowroute.delivery.DeliveryService
import nz.volunteer.mowroute.parser.delivery.DeliveryOutcome
import nz.volunteer.mowroute.parser.delivery.DeliveryRules
import nz.volunteer.mowroute.parser.sheet.Client
import nz.volunteer.mowroute.parser.sheet.Flag

/**
 * Welfare line for the Call button. This number was given in the project brief; confirm it with the
 * coordinator before relying on it. Nothing is dialled automatically: the button opens the dialler.
 */
private const val WELFARE_NUMBER = "0800720000"

@Composable
fun DeliveryScreen(
    onFinished: () -> Unit,
    vm: DeliveryViewModel = viewModel(),
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current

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
            if (status == TextToSpeech.SUCCESS) speaker[0]?.language = Locale("en", "NZ")
        }
        speaker[0] = engine
        onDispose {
            engine.shutdown()
            speaker[0] = null
        }
    }

    // Refreshes the meal timer once a minute while it runs.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ui.mealStartedAt) {
        while (ui.mealStartedAt != null) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }

    var confirmFinish by remember { mutableStateOf(false) }
    val done = ui.stops.count { it.key in ui.outcomes }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Delivery", style = MaterialTheme.typography.headlineMedium)
            Text(
                "$done of ${ui.stops.size} stops recorded",
                style = MaterialTheme.typography.bodyLarge,
            )
        }

        if (!hasLocation) {
            item {
                Banner(
                    text = "Location is needed for the speed lock. Deliveries cannot be recorded until it is allowed.",
                    action = "Allow location",
                    onAction = { permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)) },
                )
            }
        }
        if (hasLocation && ui.locked) {
            item {
                Banner(
                    text = if (ui.speedMs == null) {
                        "Waiting for GPS. Buttons unlock once the phone has a fix and is below 10 km/h."
                    } else {
                        "Moving over 10 km/h. Stop to record the delivery."
                    },
                    error = true,
                )
            }
        }
        ui.message?.let { message ->
            item { Banner(text = message, action = "OK", onAction = { vm.dismissMessage() }) }
        }

        if (!ui.loaded) {
            item { Text("Loading…", style = MaterialTheme.typography.bodyLarge) }
            return@LazyColumn
        }

        val next = ui.next
        if (next == null) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("All stops recorded", style = MaterialTheme.typography.titleLarge)
                        Text("Finish the run to see the summary.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else {
            item {
                CurrentStopCard(
                    stop = next,
                    location = ui.locations[next.key],
                    mealStartedAt = ui.mealStartedAt,
                    now = now,
                    onNavigate = { navigateTo(context, next, ui.locations[next.key]) },
                    onRead = {
                        val text = DeliveryRules.speakableAddress(next.stop.address?.display ?: next.stop.rawAddress)
                        speaker[0]?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "stop-address")
                    },
                    onCall = { dialWelfare(context) },
                    onStartMeal = { vm.startMeal() },
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutcomeButton("Delivered", !ui.locked, filled = true) { vm.record(DeliveryOutcome.DELIVERED) }
                    OutcomeButton("No answer", !ui.locked) { vm.record(DeliveryOutcome.NO_ANSWER) }
                    OutcomeButton("Could not deliver", !ui.locked) { vm.record(DeliveryOutcome.FAILED) }
                    OutcomeButton("Skip this stop", !ui.locked) { vm.record(DeliveryOutcome.SKIPPED) }
                }
            }
            val upcoming = ui.stops.filter { it.key !in ui.outcomes && it.key != next.key }.take(3)
            if (upcoming.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Then", style = MaterialTheme.typography.titleSmall)
                        upcoming.forEach { stop ->
                            Text(stop.stop.address?.display ?: stop.stop.rawAddress, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.undo() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Undo last outcome")
                }
                Button(
                    onClick = { if (ui.next != null) confirmFinish = true else vm.finish(onFinished) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text("Finish run", style = MaterialTheme.typography.titleMedium) }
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
}

@Composable
private fun CurrentStopCard(
    stop: RouteStop,
    location: LocationEntity?,
    mealStartedAt: Long?,
    now: Long,
    onNavigate: () -> Unit,
    onRead: () -> Unit,
    onCall: () -> Unit,
    onStartMeal: () -> Unit,
) {
    val clients = stop.stop.clients
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Next stop", style = MaterialTheme.typography.labelLarge)
            Text(
                stop.stop.address?.display ?: stop.stop.rawAddress,
                style = MaterialTheme.typography.headlineSmall,
            )
            clients.forEach { client ->
                Text("${client.id}  ${client.name?.display ?: client.rawName}", style = MaterialTheme.typography.titleMedium)
                flagChips(client)
                client.labels.takeIf { it.isNotEmpty() }?.let {
                    Text("Label: ${it.joinToString(" / ")}", style = MaterialTheme.typography.bodyMedium)
                }
                if (client.instructions.isNotBlank()) {
                    Text(client.instructions, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Button(
                onClick = onNavigate,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics { contentDescription = "Navigate to next stop" },
            ) { Text("Navigate", style = MaterialTheme.typography.titleMedium) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRead, modifier = Modifier.heightIn(min = 48.dp)) { Text("Read address") }
                OutlinedButton(onClick = onCall, modifier = Modifier.heightIn(min = 48.dp)) { Text("Welfare line") }
            }
            if (mealStartedAt == null) {
                OutlinedButton(onClick = onStartMeal, modifier = Modifier.fillMaxWidth()) { Text("Start meal timer") }
            } else {
                val minutes = ((now - mealStartedAt) / 60_000L).toInt()
                val late = DeliveryRules.isMealLate(mealStartedAt, now)
                Text(
                    if (late) "Meal out $minutes min: over ${DeliveryRules.MEAL_WARNING_MINUTES} min, check the meal"
                    else "Meal out $minutes min",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (location == null) {
                Text("No pin for this stop. Navigation will search by address.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun flagChips(client: Client) {
    if (client.flags.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        client.flags.sortedBy { it.ordinal }.forEach { flag ->
            AssistChip(onClick = {}, label = { Text(flagText(flag)) })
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
private fun OutcomeButton(label: String, enabled: Boolean, filled: Boolean = false, onClick: () -> Unit) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    if (filled) {
        Button(onClick = onClick, enabled = enabled, modifier = modifier) { Text(label, style = MaterialTheme.typography.titleMedium) }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier) { Text(label, style = MaterialTheme.typography.titleMedium) }
    }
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

private fun dialWelfare(context: Context) {
    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$WELFARE_NUMBER")))
}
