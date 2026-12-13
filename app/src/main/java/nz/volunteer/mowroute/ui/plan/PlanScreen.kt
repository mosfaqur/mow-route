package nz.volunteer.mowroute.ui.plan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed as lazyRowItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng as GmsLatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import nz.volunteer.mowroute.R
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
    onOpenSettings: () -> Unit,
    vm: PlanViewModel = viewModel(),
) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val draft = ui.draft
    var fullMap by remember { mutableStateOf(false) }
    var selectedStopKey by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        var firstResume = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (firstResume) {
                    firstResume = false
                } else {
                    vm.reloadAddresses()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    BackHandler(enabled = fullMap) {
        if (selectedStopKey != null) selectedStopKey = null else fullMap = false
    }

    if (fullMap && draft != null && ui.loaded) {
        val byKey = draft.stops.mapNotNull { s -> s.address?.key?.let { it to s } }.toMap()
        Box(Modifier.fillMaxSize()) {
            PlanMap(
                ui = ui,
                draft = draft,
                selectedKey = selectedStopKey,
                onSelectPin = { key -> selectedStopKey = if (selectedStopKey == key) null else key },
                onMapClick = { point ->
                    selectedStopKey?.let { key ->
                        vm.setManualPin(key, point)
                        selectedStopKey = null
                    }
                },
                onDragEnd = { key, point -> vm.setManualPin(key, point) },
                modifier = Modifier.fillMaxSize(),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = { selectedStopKey = null; fullMap = false }) { Text("Back to plan") }
                ui.plan?.let { plan ->
                    val (metres, seconds) = nz.volunteer.mowroute.parser.route.RouteTotals.summarise(
                        plan.legs, plan.endOption, hasLoopLeg = true,
                    )
                    Card {
                        Text(
                            "%.1f km, about %d min".format(metres / 1000.0, seconds / 60),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val selectedIndex = selectedStopKey?.let { ui.order.indexOf(it) }?.takeIf { it >= 0 }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            if (selectedIndex != null) {
                                val addr = byKey[selectedStopKey]?.address?.display ?: "stop"
                                "Tap map to place #${selectedIndex + 1} ($addr)"
                            } else {
                                "Tap a stop below, then tap the map to move its pin"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (selectedStopKey != null) {
                            TextButton(
                                onClick = { selectedStopKey = null },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            ) { Text("Cancel") }
                        }
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        lazyRowItemsIndexed(ui.order) { idx, key ->
                            val street = byKey[key]?.address?.let { "${it.number} ${it.street}" } ?: "Stop ${idx + 1}"
                            FilterChip(
                                selected = selectedStopKey == key,
                                onClick = { selectedStopKey = if (selectedStopKey == key) null else key },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                                label = { Text("${idx + 1}. $street", maxLines = 1) },
                            )
                        }
                    }
                }
            }
        }
        return
    }

    if (!ui.loaded || draft == null) {
        Column(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Plan route", style = MaterialTheme.typography.headlineSmall)
            Text(if (ui.loaded) "This sheet is no longer saved." else "Loading…", style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = onBack) { Text("Back") }
        }
        return
    }

    val planReady = ui.plan != null && ui.plan?.stale == false
    val unlocatedStops = ui.order.count { ui.locations[it] == null }
    val notFoundStops = ui.order.count { key ->
        val loc = ui.locations[key]
        loc != null && (loc.lat == null || loc.lng == null || loc.status == LocationEntity.NOT_FOUND)
    }
    val depotNeedsLocate = ui.depotText.isNotBlank() && ui.depotLocation == null
    val homeNeedsLocate = ui.endOption == EndOption.RETURN_HOME && ui.homeText.isNotBlank() && ui.homeLocation == null
    val depotMissingOrInvalid = ui.depotText.isBlank() || ui.depotLocation?.status == LocationEntity.NOT_FOUND
    val homeMissingOrInvalid = ui.endOption == EndOption.RETURN_HOME &&
        (ui.homeText.isBlank() || ui.homeLocation?.status == LocationEntity.NOT_FOUND)

    Scaffold(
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
                        onClick = onBack,
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Back" },
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = null)
                    }
                    Text(
                        "Plan route",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    TextButton(
                        onClick = { vm.saveUsualOrder() },
                        enabled = ui.order.isNotEmpty(),
                    ) { Text("Save usual") }
                }
            }
        },
        bottomBar = {
            // Calculate and Start delivery stay in reach at the bottom, whatever the list length.
            Surface(tonalElevation = 4.dp, shadowElevation = 8.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (planReady) {
                            OutlinedButton(
                                onClick = { vm.calculate() },
                                enabled = ui.busy == null,
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                            ) { Text("Recalculate", style = MaterialTheme.typography.titleSmall, maxLines = 2, textAlign = TextAlign.Center) }
                            Button(
                                onClick = { onStartDelivery(vm.runId) },
                                modifier = Modifier.weight(1.2f).heightIn(min = 52.dp),
                            ) { Text("Start delivery", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center) }
                        } else {
                            Button(
                                onClick = { vm.calculate() },
                                enabled = ui.busy == null,
                                modifier = Modifier.weight(1.2f).heightIn(min = 52.dp),
                            ) { Text("Calculate route", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center) }
                            OutlinedButton(
                                onClick = { onStartDelivery(vm.runId) },
                                enabled = false,
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                            ) { Text("Start delivery", style = MaterialTheme.typography.titleSmall, maxLines = 2, textAlign = TextAlign.Center) }
                        }
                    }
                    if (!planReady) {
                        Text(
                            "Calculate a fresh route to start delivery.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        )
                    }
                }
            }
        },
    ) { inner ->
        val byKey: Map<String, Stop> = draft.stops.mapNotNull { s -> s.address?.key?.let { it to s } }.toMap()
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ui.message?.let { message ->
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text(message, style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { vm.dismissMessage() }) { Text("OK") }
                        }
                    }
                }
            }
            ui.busy?.let { busy ->
                item { Text(busy, style = MaterialTheme.typography.bodySmall) }
            }

            if (unlocatedStops > 0 || depotNeedsLocate || homeNeedsLocate || notFoundStops > 0) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (unlocatedStops > 0 || depotNeedsLocate || homeNeedsLocate) {
                                val parts = buildList {
                                    if (unlocatedStops > 0) add("$unlocatedStops stop(s)")
                                    if (depotNeedsLocate) add("depot")
                                    if (homeNeedsLocate) add("home address")
                                }
                                val missingText = if (parts.size == 1 && !parts[0].endsWith(")")) {
                                    "${parts[0]} needs a map pin."
                                } else {
                                    parts.joinToString(", ") + " need a map pin."
                                }
                                Text(missingText, style = MaterialTheme.typography.bodyMedium)
                                Button(
                                    onClick = { vm.locate() },
                                    enabled = ui.busy == null,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Icon(painter = painterResource(R.drawable.ic_location_pin), contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Find pins", style = MaterialTheme.typography.titleSmall)
                                }
                            }
                            if (notFoundStops > 0) {
                                Text(
                                    "$notFoundStops stop(s) could not be found by address. Check the address in Review.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Box {
                    PlanMap(
                        ui = ui,
                        draft = draft,
                        onDragEnd = { key, point -> vm.setManualPin(key, point) },
                    )
                    FilledTonalButton(
                        onClick = { fullMap = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).heightIn(min = 32.dp)
                            .semantics { contentDescription = "Show map full screen" },
                    ) { Text("Full screen", style = MaterialTheme.typography.labelMedium) }
                }
            }

            item { OptionsCard(ui, vm) }

            if (depotMissingOrInvalid || homeMissingOrInvalid) {
                item {
                    AddressSetupCard(
                        depotBlank = ui.depotText.isBlank(),
                        depotNotFound = ui.depotLocation?.status == LocationEntity.NOT_FOUND,
                        homeBlank = ui.endOption == EndOption.RETURN_HOME && ui.homeText.isBlank(),
                        homeNotFound = ui.endOption == EndOption.RETURN_HOME && ui.homeLocation?.status == LocationEntity.NOT_FOUND,
                        onOpenSettings = onOpenSettings,
                    )
                }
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

            item { Text("Stops", style = MaterialTheme.typography.labelLarge, modifier = Modifier.semantics { heading() }) }
            itemsIndexed(ui.order) { index, key ->
                StopRow(
                    number = index + 1,
                    stop = byKey[key],
                    location = ui.locations[key],
                    canUp = index > 0,
                    canDown = index < ui.order.size - 1,
                    onUp = { vm.move(key, -1) },
                    onDown = { vm.move(key, 1) },
                    onConfirm = { vm.confirmPin(key) },
                )
            }
        }
    }
}

/** Order and route-end selectors laid out side-by-side so buttons match in shape and height. */
@Composable
private fun OptionsCard(ui: PlanUiState, vm: PlanViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OptionDropdown(
                title = "Order",
                selectedLabel = modeLabel(ui.mode),
                selectedOption = ui.mode,
                options = OrderMode.values().toList(),
                optionLabel = ::modeLabel,
                contentDesc = "Order mode: ${modeLabel(ui.mode)}",
                onSelect = vm::setMode,
                modifier = Modifier.weight(1f),
            )
            OptionDropdown(
                title = "Ends",
                selectedLabel = endShortLabel(ui.endOption),
                selectedOption = ui.endOption,
                options = listOf(EndOption.LOOP_TO_START, EndOption.LAST_STOP, EndOption.RETURN_HOME),
                optionLabel = ::endMenuLabel,
                contentDesc = "Route ends: ${endMenuLabel(ui.endOption)}",
                onSelect = vm::setEnd,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun <T> OptionDropdown(
    title: String,
    selectedLabel: String,
    selectedOption: T,
    options: List<T>,
    optionLabel: (T) -> String,
    contentDesc: String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { expanded = true },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = contentDesc },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = selectedLabel,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_down),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    val active = option == selectedOption
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = optionLabel(option),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        },
                    )
                }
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

private fun endShortLabel(option: EndOption): String = when (option) {
    EndOption.LOOP_TO_START -> "Depot"
    EndOption.LAST_STOP -> "Last stop"
    EndOption.RETURN_HOME -> "Home"
}

private fun endMenuLabel(option: EndOption): String = when (option) {
    EndOption.LOOP_TO_START -> "Back to depot"
    EndOption.LAST_STOP -> "At last stop"
    EndOption.RETURN_HOME -> "Return home"
}

@Composable
private fun AddressSetupCard(
    depotBlank: Boolean,
    depotNotFound: Boolean,
    homeBlank: Boolean,
    homeNotFound: Boolean,
    onOpenSettings: () -> Unit,
) {
    val messages = buildList {
        if (depotBlank) add("Set your depot address in Settings to plan a route.")
        else if (depotNotFound) add("Depot pin not found. Check the depot address in Settings.")
        if (homeBlank) add("Set your home address in Settings to return home.")
        else if (homeNotFound) add("Home pin not found. Check your home address in Settings.")
    }
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                messages.joinToString(" "),
                style = MaterialTheme.typography.bodySmall,
                color = if (depotNotFound || homeNotFound) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = onOpenSettings) { Text("Settings") }
        }
    }
}

@Composable
private fun PlanMap(
    ui: PlanUiState,
    draft: SheetDraft,
    selectedKey: String? = null,
    onSelectPin: ((String) -> Unit)? = null,
    onMapClick: ((LatLng) -> Unit)? = null,
    onDragEnd: (String, LatLng) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth().height(200.dp),
) {
    val density = LocalDensity.current
    val depot = ui.depotLocation?.takeIf { it.lat != null && it.lng != null && it.status != LocationEntity.NOT_FOUND }
    val home = if (ui.endOption == EndOption.RETURN_HOME) {
        ui.homeLocation?.takeIf { it.lat != null && it.lng != null && it.status != LocationEntity.NOT_FOUND }
    } else {
        null
    }
    val stopPins = ui.order.mapIndexedNotNull { index, key ->
        val loc = ui.locations[key] ?: return@mapIndexedNotNull null
        if (loc.lat == null || loc.lng == null) return@mapIndexedNotNull null
        val stop = draft.stops.firstOrNull { it.address?.key == key }
        Triple(key, index + 1, Pin(loc, stop?.address?.display ?: key))
    }
    val points = listOfNotNull(
        depot?.let { LatLng(it.lat!!, it.lng!!) },
        home?.let { LatLng(it.lat!!, it.lng!!) },
    ) + stopPins.map { it.third.point }
    val center = if (points.isEmpty()) LatLng(-36.8485, 174.7633) else LatLng(
        points.map { it.lat }.average(), points.map { it.lng }.average(),
    )
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(GmsLatLng(center.lat, center.lng), 12f)
    }
    var mapLoaded by remember { mutableStateOf(false) }
    var fittedPoints by remember { mutableStateOf<List<LatLng>>(emptyList()) }
    LaunchedEffect(points, mapLoaded) {
        if (!mapLoaded || points.isEmpty() || fittedPoints == points) return@LaunchedEffect
        fittedPoints = points
        if (points.size == 1) {
            camera.move(CameraUpdateFactory.newLatLngZoom(GmsLatLng(points[0].lat, points[0].lng), 14f))
        } else {
            val bounds = LatLngBounds.Builder().apply {
                points.forEach { include(GmsLatLng(it.lat, it.lng)) }
            }.build()
            try {
                camera.move(CameraUpdateFactory.newLatLngBounds(bounds, 72))
            } catch (_: IllegalStateException) {
                camera.move(CameraUpdateFactory.newLatLngZoom(GmsLatLng(center.lat, center.lng), 12f))
            }
        }
    }
    val routeLine = ui.plan?.encodedPolyline?.let { RoutePolyline.decode(it) }.orEmpty()

    GoogleMap(
        modifier = modifier.semantics { contentDescription = "Route map" },
        cameraPositionState = camera,
        onMapLoaded = { mapLoaded = true },
        onMapClick = { gms -> onMapClick?.invoke(LatLng(gms.latitude, gms.longitude)) },
        properties = MapProperties(mapType = MapType.NORMAL),
        uiSettings = MapUiSettings(zoomControlsEnabled = true, myLocationButtonEnabled = false),
    ) {
        depot?.let { loc ->
            val depotIcon = remember(mapLoaded) {
                if (mapLoaded) numberedMarkerDescriptor("D", AndroidColor.parseColor("#1E7E34"), false, density.density) else null
            }
            Marker(
                state = rememberUpdatedMarkerState(position = GmsLatLng(loc.lat!!, loc.lng!!)),
                title = if (ui.endOption == EndOption.LOOP_TO_START) "Depot (start and end)" else "Depot (start)",
                icon = depotIcon ?: BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN),
            )
        }
        home?.let { loc ->
            val homeIcon = remember(mapLoaded) {
                if (mapLoaded) numberedMarkerDescriptor("H", AndroidColor.parseColor("#0F766E"), false, density.density) else null
            }
            Marker(
                state = rememberUpdatedMarkerState(position = GmsLatLng(loc.lat!!, loc.lng!!)),
                title = "Volunteer home (end)",
                icon = homeIcon ?: BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_CYAN),
            )
        }
        stopPins.forEach { (key, number, pin) ->
            val markerState = rememberUpdatedMarkerState(position = GmsLatLng(pin.loc.lat!!, pin.loc.lng!!))
            val dragged = remember(key) { mutableStateOf(false) }
            LaunchedEffect(markerState.isDragging) {
                if (markerState.isDragging) {
                    dragged.value = true
                } else if (dragged.value) {
                    dragged.value = false
                    onDragEnd(key, LatLng(markerState.position.latitude, markerState.position.longitude))
                }
            }
            val selected = selectedKey == key
            val color = when {
                selected -> AndroidColor.parseColor("#B91C1C")
                pin.loc.status == LocationEntity.CHECK -> AndroidColor.parseColor("#D97706")
                pin.loc.status == LocationEntity.MANUAL -> AndroidColor.parseColor("#6D28D9")
                else -> AndroidColor.parseColor("#1D4ED8")
            }
            val icon = remember(mapLoaded, number, color, selected) {
                if (mapLoaded) numberedMarkerDescriptor(number.toString(), color, selected, density.density) else null
            }
            Marker(
                state = markerState,
                title = "$number. ${pin.label}",
                snippet = if (pin.loc.status == LocationEntity.CHECK) "Check: drag or tap Full screen to move" else "Drag or tap Full screen to move",
                draggable = true,
                onClick = {
                    onSelectPin?.invoke(key)
                    false
                },
                icon = icon ?: BitmapDescriptorFactory.defaultMarker(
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

internal fun numberedMarkerDescriptor(
    label: String,
    fillColor: Int,
    selected: Boolean,
    density: Float,
): BitmapDescriptor {
    val sizeDp = if (selected) 36f else 30f
    val px = (sizeDp * density).toInt().coerceAtLeast(36)
    val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val radius = px / 2f
    val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        style = Paint.Style.FILL
    }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = (if (label.length >= 2) 12f else 14f) * density
    }
    canvas.drawCircle(radius, radius, radius, border)
    canvas.drawCircle(radius, radius, radius - 2.5f * density, fill)
    val textY = radius - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(label, radius, textY, textPaint)
    return BitmapDescriptorFactory.fromBitmap(bitmap)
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
    val note = when {
        location == null -> "No pin yet."
        location.status == LocationEntity.NOT_FOUND -> "No pin found. Tap Full screen to place it."
        location.status == LocationEntity.CHECK -> "Check on map: ${location.formatted ?: ""}"
        location.status == LocationEntity.MANUAL -> "Pin set by you."
        else -> null
    }
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "$number. " + (stop?.address?.display ?: "address not read"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                note?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (location?.status == LocationEntity.NOT_FOUND || location?.status == LocationEntity.CHECK) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                if (location?.status == LocationEntity.CHECK) {
                    TextButton(onClick = onConfirm, contentPadding = PaddingValues(0.dp)) { Text("Pin is right") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onUp,
                    enabled = canUp,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Move stop $number up" },
                ) {
                    Icon(painter = painterResource(R.drawable.ic_arrow_up), contentDescription = null)
                }
                IconButton(
                    onClick = onDown,
                    enabled = canDown,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Move stop $number down" },
                ) {
                    Icon(painter = painterResource(R.drawable.ic_arrow_down), contentDescription = null)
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
