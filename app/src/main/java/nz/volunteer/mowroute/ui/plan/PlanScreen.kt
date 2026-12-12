package nz.volunteer.mowroute.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng as GmsLatLng
import com.google.maps.android.compose.DragState
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import nz.volunteer.mowroute.data.LocationEntity
import nz.volunteer.mowroute.parser.route.EndOption
import nz.volunteer.mowroute.parser.route.LatLng
import nz.volunteer.mowroute.parser.route.OrderMode
import nz.volunteer.mowroute.parser.route.Polyline as RoutePolyline
import nz.volunteer.mowroute.parser.route.PlanSource
import nz.volunteer.mowroute.parser.sheet.SheetDraft
import nz.volunteer.mowroute.parser.sheet.Stop

@Composable
fun PlanScreen(
    onBack: () -> Unit,
    onStartDelivery: (Long) -> Unit,
    vm: PlanViewModel = viewModel(),
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val draft = ui.draft

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Plan route", style = MaterialTheme.typography.headlineMedium) }

        if (!ui.loaded || draft == null) {
            item { Text(if (ui.loaded) "This sheet is no longer saved." else "Loading…", style = MaterialTheme.typography.bodyLarge) }
            item { OutlinedButton(onClick = onBack) { Text("Back") } }
            return@LazyColumn
        }

        ui.message?.let { message ->
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(message, style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = { vm.dismissMessage() }) { Text("OK") }
                    }
                }
            }
        }
        ui.busy?.let { busy ->
            item { Text(busy, style = MaterialTheme.typography.bodyMedium) }
        }

        item { DepotCard(ui, vm) }

        item {
            PlanMap(
                ui = ui,
                draft = draft,
                onDragEnd = { key, point -> vm.setManualPin(key, point) },
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Order", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OrderMode.values().forEach { mode ->
                        FilterChip(
                            selected = ui.mode == mode,
                            onClick = { vm.setMode(mode) },
                            label = { Text(modeLabel(mode)) },
                        )
                    }
                }
                Text("Route ends", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = ui.endOption == EndOption.LOOP_TO_START,
                        onClick = { vm.setEnd(EndOption.LOOP_TO_START) },
                        label = { Text("Back to depot") },
                    )
                    FilterChip(
                        selected = ui.endOption == EndOption.LAST_STOP,
                        onClick = { vm.setEnd(EndOption.LAST_STOP) },
                        label = { Text("At last stop") },
                    )
                }
            }
        }

        item {
            Button(
                onClick = { vm.calculate() },
                enabled = ui.busy == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text("Calculate route", style = MaterialTheme.typography.titleMedium) }
        }

        ui.plan?.let { plan ->
            item {
                val (metres, seconds) = nz.volunteer.mowroute.parser.route.RouteTotals.summarise(
                    plan.legs, plan.endOption, hasLoopLeg = true,
                )
                Text(
                    buildString {
                        append("%.1f km, about %d min".format(metres / 1000.0, seconds / 60))
                        if (plan.source == PlanSource.LOCAL_APPROXIMATE) append(" (approximate, straight-line)")
                        if (plan.stale) append(". Order or pins changed: calculate again.")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        val byKey: Map<String, Stop> = draft.stops.mapNotNull { s -> s.address?.key?.let { it to s } }.toMap()
        itemsIndexed(ui.order) { index, key ->
            val stop = byKey[key]
            StopRow(
                number = index + 1,
                stop = stop,
                location = ui.locations[key],
                canUp = index > 0,
                canDown = index < ui.order.size - 1,
                onUp = { vm.move(key, -1) },
                onDown = { vm.move(key, 1) },
                onConfirm = { vm.confirmPin(key) },
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { vm.saveUsualOrder() },
                    enabled = ui.order.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Save this order as my usual") }
                val planReady = ui.plan != null && ui.plan?.stale == false
                Button(
                    onClick = { onStartDelivery(vm.runId) },
                    enabled = planReady,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text("Start delivery", style = MaterialTheme.typography.titleMedium) }
                if (!planReady) {
                    Text(
                        "Calculate the route first. Start delivery unlocks after a fresh route.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                TextButton(onClick = onBack) { Text("Back") }
            }
        }
    }
}

private fun modeLabel(mode: OrderMode): String = when (mode) {
    OrderMode.OPTIMISED -> "Optimised"
    OrderMode.MY_USUAL -> "My usual"
    OrderMode.SHEET -> "Sheet order"
    OrderMode.CUSTOM -> "Custom"
}

@Composable
private fun DepotCard(ui: PlanUiState, vm: PlanViewModel) {
    var text by remember(ui.depotText) { mutableStateOf(ui.depotText) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Start and end: depot", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Depot address") },
                modifier = Modifier.fillMaxWidth(),
            )
            val location = ui.depotLocation
            val status = when {
                ui.depotText.isBlank() -> "Enter the depot address."
                location == null -> "Not located yet. Use Find pins."
                location.status == LocationEntity.NOT_FOUND -> "Not found. Check the address."
                location.status == LocationEntity.CHECK -> "Check: ${location.formatted ?: "outside Auckland"}"
                else -> location.formatted ?: "Located."
            }
            Text(status, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.setDepot(text) }, enabled = text.isNotBlank()) { Text("Save depot") }
                Button(onClick = { vm.locate() }, enabled = ui.busy == null) { Text("Find pins") }
            }
        }
    }
}

@Composable
private fun PlanMap(
    ui: PlanUiState,
    draft: SheetDraft,
    onDragEnd: (String, LatLng) -> Unit,
) {
    val depot = ui.depotLocation?.takeIf { it.lat != null && it.lng != null && it.status != LocationEntity.NOT_FOUND }
    val stopPins = ui.order.mapIndexedNotNull { index, key ->
        val loc = ui.locations[key] ?: return@mapIndexedNotNull null
        if (loc.lat == null || loc.lng == null) return@mapIndexedNotNull null
        val stop = draft.stops.firstOrNull { it.address?.key == key }
        Triple(key, index + 1, Pin(loc, stop?.address?.display ?: key))
    }
    val points = listOfNotNull(depot?.let { LatLng(it.lat!!, it.lng!!) }) + stopPins.map { it.third.point }
    val center = if (points.isEmpty()) LatLng(-36.8485, 174.7633) else LatLng(
        points.map { it.lat }.average(), points.map { it.lng }.average(),
    )
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(GmsLatLng(center.lat, center.lng), 12f)
    }
    LaunchedEffect(center.lat, center.lng) {
        camera.position = CameraPosition.fromLatLngZoom(GmsLatLng(center.lat, center.lng), 12f)
    }
    val routeLine = ui.plan?.encodedPolyline?.let { RoutePolyline.decode(it) }.orEmpty()

    GoogleMap(
        modifier = Modifier.fillMaxWidth().height(320.dp).semantics { contentDescription = "Route map" },
        cameraPositionState = camera,
        properties = MapProperties(mapType = MapType.NORMAL),
        uiSettings = com.google.maps.android.compose.MapUiSettings(zoomControlsEnabled = true, myLocationButtonEnabled = false),
    ) {
        depot?.let { loc ->
            Marker(
                state = rememberMarkerState(key = "depot", position = GmsLatLng(loc.lat!!, loc.lng!!)),
                title = "Depot (start and end)",
                icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN),
            )
        }
        stopPins.forEach { (key, number, pin) ->
            val markerState = rememberMarkerState(
                key = key,
                position = GmsLatLng(pin.loc.lat!!, pin.loc.lng!!),
            )
            // Only a real drag counts: the map also reports END when a marker is first created.
            val dragged = remember(key) { mutableStateOf(false) }
            LaunchedEffect(markerState.dragState) {
                when (markerState.dragState) {
                    DragState.START, DragState.DRAG -> dragged.value = true
                    DragState.END -> if (dragged.value) {
                        dragged.value = false
                        onDragEnd(key, LatLng(markerState.position.latitude, markerState.position.longitude))
                    }
                    else -> Unit
                }
            }
            Marker(
                state = markerState,
                title = "$number. ${pin.label}",
                snippet = if (pin.loc.status == LocationEntity.CHECK) "Check: drag to correct" else "Drag to correct",
                draggable = true,
                icon = BitmapDescriptorFactory.defaultMarker(
                    when (pin.loc.status) {
                        LocationEntity.CHECK -> BitmapDescriptorFactory.HUE_ORANGE
                        LocationEntity.MANUAL -> BitmapDescriptorFactory.HUE_VIOLET
                        else -> BitmapDescriptorFactory.HUE_AZURE
                    },
                ),
            )
        }
        if (routeLine.isNotEmpty()) {
            Polyline(points = routeLine.map { GmsLatLng(it.lat, it.lng) })
        }
    }
}

private data class Pin(val loc: LocationEntity, val label: String) {
    val point: LatLng get() = LatLng(loc.lat!!, loc.lng!!)
}

@Composable
private fun StopRow(
    number: Int,
    stop: Stop?,
    location: LocationEntity?,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onConfirm: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "$number. " + (stop?.address?.display ?: "address not read"),
                style = MaterialTheme.typography.bodyLarge,
            )
            val note = when {
                location == null -> "No pin yet. Use Find pins."
                location.status == LocationEntity.NOT_FOUND -> "No pin found. Drag the pin on the map."
                location.status == LocationEntity.CHECK -> "Check on map: ${location.formatted ?: ""}"
                location.status == LocationEntity.MANUAL -> "Pin set by you."
                else -> null
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onUp, enabled = canUp, modifier = Modifier.semantics { contentDescription = "Move stop $number up" }) { Text("Up") }
                OutlinedButton(onClick = onDown, enabled = canDown, modifier = Modifier.semantics { contentDescription = "Move stop $number down" }) { Text("Down") }
                if (location?.status == LocationEntity.CHECK) {
                    TextButton(onClick = onConfirm) { Text("Pin is right") }
                }
            }
        }
    }
}

private fun <T> androidx.compose.foundation.lazy.LazyListScope.itemsIndexed(
    list: List<T>,
    itemContent: @Composable (index: Int, item: T) -> Unit,
) {
    items(list.size) { index -> itemContent(index, list[index]) }
}
