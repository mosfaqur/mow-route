package nz.volunteer.mowroute.ui.plan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import nz.volunteer.mowroute.data.DepotStore
import nz.volunteer.mowroute.data.LocationEntity
import nz.volunteer.mowroute.data.SheetRepository
import nz.volunteer.mowroute.maps.MapsApi
import nz.volunteer.mowroute.maps.MapsApiException
import nz.volunteer.mowroute.parser.route.EndOption
import nz.volunteer.mowroute.parser.route.GeocodeRules
import nz.volunteer.mowroute.parser.route.GeocodeStatus
import nz.volunteer.mowroute.parser.route.Geo
import nz.volunteer.mowroute.parser.route.LatLng
import nz.volunteer.mowroute.parser.route.OrderMode
import nz.volunteer.mowroute.parser.route.PlanSource
import nz.volunteer.mowroute.parser.route.RouteLeg
import nz.volunteer.mowroute.parser.route.RouteOrdering
import nz.volunteer.mowroute.parser.route.RouteTotals
import nz.volunteer.mowroute.parser.route.RunPlan
import nz.volunteer.mowroute.parser.sheet.SheetDraft

/** Routes API accepts at most 25 intermediate waypoints per request. */
private const val MAX_WAYPOINTS = 25
private const val APPROX_ROAD_FACTOR = 1.3
private const val APPROX_SPEED_MS = 25_000.0 / 3600.0

data class PlanUiState(
    val loaded: Boolean = false,
    val draft: SheetDraft? = null,
    val locations: Map<String, LocationEntity> = emptyMap(),
    val plan: RunPlan? = null,
    val mode: OrderMode = OrderMode.OPTIMISED,
    val endOption: EndOption = EndOption.LOOP_TO_START,
    /** Stop keys in the order shown. */
    val order: List<String> = emptyList(),
    val depotText: String = "",
    val homeText: String = "",
    val busy: String? = null,
    val message: String? = null,
) {
    val depotLocation: LocationEntity? get() = locations[depotKey(depotText)]
    val homeLocation: LocationEntity? get() = locations[homeKey(homeText)]
}

/** Cache key for the depot. Its own namespace, so it can never collide with a stop's address key. */
fun depotKey(text: String): String = "depot:" + text.trim().lowercase()

/** Cache key for the volunteer's home address, isolated from stops and the depot. */
fun homeKey(text: String): String = "home:" + text.trim().lowercase()

/**
 * Plans the route for one run. Pins are found with Places, at most four at a time. Each route action makes at
 * most one Routes call. If that fails, or there are too many stops for one call, a straight-line order is used
 * and labelled approximate. Pins the user drags are kept as MANUAL.
 */
class PlanViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    val runId: Long = checkNotNull(savedStateHandle["runId"]) { "runId is required" }

    private val repository = SheetRepository.get(application)
    private val depotStore = DepotStore(application)
    private val api by lazy { MapsApi(application) }
    private val saveLock = Mutex()

    private val _state = MutableStateFlow(PlanUiState())
    val state: StateFlow<PlanUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val draft = repository.loadDraft(runId)
            val plan = repository.loadPlan(runId)
            val depot = depotStore.load()
            val home = depotStore.loadHome()
            val keys = draft?.let { stopKeys(it) }.orEmpty()
            val locations = repository.locations(keys + depotKey(depot) + homeKey(home))
            _state.value = PlanUiState(
                loaded = true,
                draft = draft,
                locations = locations,
                plan = plan,
                mode = plan?.mode ?: OrderMode.OPTIMISED,
                endOption = plan?.endOption ?: EndOption.LOOP_TO_START,
                order = reconcileOrder(plan?.order.orEmpty(), keys),
                depotText = depot,
                homeText = home,
            )
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    // Depot & home (edited in Settings; refreshed when returning to Plan)

    fun reloadAddresses() {
        val current = _state.value
        val depot = depotStore.load()
        val home = depotStore.loadHome()
        val depotChanged = depot != current.depotText
        val homeChanged = home != current.homeText
        if (!depotChanged && !homeChanged) return
        _state.update { it.copy(depotText = depot, homeText = home, message = null) }
        refreshLocations()
        if (depotChanged || (current.endOption == EndOption.RETURN_HOME && homeChanged)) {
            markStale()
        }
    }

    /** Looks up pins for stops, depot, and (when used) home that have no cached location yet. One Places call per address. */
    fun locate() {
        val current = _state.value
        val draft = current.draft ?: return
        viewModelScope.launch {
            val stopTargets = draft.stops.mapNotNull { stop ->
                val address = stop.address ?: return@mapNotNull null
                if (current.locations.containsKey(address.key)) return@mapNotNull null
                address.key to address.geocodeQuery
            }
            val depotText = current.depotText
            val depotTarget = if (depotText.isNotBlank() && current.depotLocation == null) {
                depotKey(depotText) to depotText.withAuckland()
            } else {
                null
            }
            val homeText = current.homeText
            val homeTarget = if (current.endOption == EndOption.RETURN_HOME && homeText.isNotBlank() && current.homeLocation == null) {
                homeKey(homeText) to homeText.withAuckland()
            } else {
                null
            }
            val targets = stopTargets + listOfNotNull(depotTarget, homeTarget)
            if (targets.isEmpty()) {
                _state.update { it.copy(message = "All pins are already placed.") }
                return@launch
            }

            val done = AtomicInteger(0)
            val permits = Semaphore(4)
            val failures = mutableListOf<String>()
            _state.update { it.copy(busy = "Finding pins… 0 of ${targets.size}") }
            coroutineScope {
                targets.map { (key, query) ->
                    async {
                        permits.withPermit {
                            try {
                                val candidate = api.searchPlace(query)
                                val location = candidate?.location
                                val status = if (key.startsWith("depot:") || key.startsWith("home:")) {
                                    when {
                                        candidate == null -> GeocodeStatus.NOT_FOUND
                                        Geo.inAuckland(candidate.location) -> GeocodeStatus.OK
                                        else -> GeocodeStatus.CHECK
                                    }
                                } else {
                                    val address = draft.stops.firstNotNullOf { it.address?.takeIf { a -> a.key == key } }
                                    GeocodeRules.judge(address, candidate).status
                                }
                                repository.putLocation(
                                    LocationEntity(
                                        addressKey = key,
                                        lat = location?.lat,
                                        lng = location?.lng,
                                        formatted = candidate?.formattedAddress,
                                        status = when (status) {
                                            GeocodeStatus.OK -> LocationEntity.OK
                                            GeocodeStatus.CHECK -> LocationEntity.CHECK
                                            GeocodeStatus.NOT_FOUND -> LocationEntity.NOT_FOUND
                                        },
                                        lastRank = current.locations[key]?.lastRank,
                                        updatedAt = System.currentTimeMillis(),
                                    ),
                                )
                            } catch (e: MapsApiException) {
                                failures += e.message.orEmpty()
                            }
                            val n = done.incrementAndGet()
                            _state.update { it.copy(busy = "Finding pins… $n of ${targets.size}") }
                        }
                    }
                }.awaitAll()
            }
            refreshLocations()
            _state.update {
                it.copy(
                    busy = null,
                    message = if (failures.isEmpty()) {
                        "Pins found. Check any marked 'check on map'."
                    } else {
                        failures.first() + " ${failures.size} pin(s) not found; try again later."
                    },
                )
            }
        }
    }

    // Order and mode

    fun setMode(mode: OrderMode) {
        val current = _state.value
        val draft = current.draft
        val previewOrder = when {
            draft == null -> current.order
            mode == OrderMode.SHEET -> stopKeys(draft)
            mode == OrderMode.MY_USUAL -> orderFor(OrderMode.MY_USUAL, current.order, current.locations)
            else -> current.order
        }
        val orderChanged = previewOrder != current.order
        val modeChanged = current.plan != null && current.plan.mode != mode
        _state.update { it.copy(mode = mode, order = previewOrder) }
        if (orderChanged || modeChanged) markStale()
    }

    fun setEnd(option: EndOption) {
        _state.update { it.copy(endOption = option) }
        markStale()
    }

    /** Moves a stop one place up or down in the custom order. Route is recalculated only when asked. */
    fun move(key: String, delta: Int) {
        val current = _state.value
        val index = current.order.indexOf(key)
        val target = index + delta
        if (index < 0 || target !in current.order.indices) return
        val reordered = current.order.toMutableList().apply { add(target, removeAt(index)) }
        _state.update { it.copy(order = reordered, mode = OrderMode.CUSTOM) }
        markStale()
    }

    /** Records the current order as "My usual", for next time. */
    fun saveUsualOrder() {
        viewModelScope.launch {
            val order = _state.value.order
            saveLock.withLock { repository.saveUsualRanks(order, System.currentTimeMillis()) }
            refreshLocations()
            _state.update { it.copy(message = "Saved as your usual order.") }
        }
    }

    // Pins

    /** A pin the user placed or confirmed. Kept for future runs. */
    fun setManualPin(key: String, point: LatLng) {
        viewModelScope.launch {
            val existing = _state.value.locations[key]
            repository.putLocation(
                LocationEntity(
                    addressKey = key,
                    lat = point.lat,
                    lng = point.lng,
                    formatted = existing?.formatted,
                    status = LocationEntity.MANUAL,
                    lastRank = existing?.lastRank,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            refreshLocations()
            markStale()
        }
    }

    fun confirmPin(key: String) {
        val existing = _state.value.locations[key] ?: return
        setManualPin(key, LatLng(existing.lat ?: return, existing.lng ?: return))
    }

    // Route

    /** Makes one route for the current mode and order. Falls back to a straight-line order when Google cannot. */
    fun calculate() {
        val current = _state.value
        val draft = current.draft ?: return
        val depotLoc = current.depotLocation
        val depot = depotLoc?.let { if (it.status != LocationEntity.NOT_FOUND) LatLng(it.lat!!, it.lng!!) else null }
        if (depot == null) {
            val msg = if (current.depotText.isBlank()) {
                "Set your depot address in Settings first."
            } else {
                "Tap Find pins to locate the depot first."
            }
            _state.update { it.copy(message = msg) }
            return
        }
        val destination = when (current.endOption) {
            EndOption.RETURN_HOME -> {
                val homeLoc = current.homeLocation
                val homePt = homeLoc?.let {
                    if (it.status != LocationEntity.NOT_FOUND && it.lat != null && it.lng != null) {
                        LatLng(it.lat, it.lng)
                    } else {
                        null
                    }
                }
                if (homePt == null) {
                    val msg = if (current.homeText.isBlank()) {
                        "Set your home address in Settings first."
                    } else {
                        "Tap Find pins to locate your home address first."
                    }
                    _state.update { it.copy(message = msg) }
                    return
                }
                homePt
            }
            EndOption.LOOP_TO_START, EndOption.LAST_STOP -> depot
        }
        val unreadable = draft.stops.count { it.address == null }
        if (unreadable > 0) {
            _state.update { it.copy(message = "$unreadable stop(s) have no readable address. Fix them in Review first.") }
            return
        }
        val byKey = draft.stops.associateBy { it.address!!.key }
        val notPlaced = current.order.filter { current.locations[it]?.lat == null || current.locations[it]?.status == LocationEntity.NOT_FOUND }
        if (notPlaced.isNotEmpty()) {
            val name = byKey[notPlaced.first()]?.address?.display ?: "a stop"
            _state.update { it.copy(message = "No pin for $name. Drag a pin on the map to place it.") }
            return
        }
        val points = current.order.map { key -> current.locations.getValue(key).let { LatLng(it.lat!!, it.lng!!) } }

        viewModelScope.launch {
            _state.update { it.copy(busy = "Calculating route…") }
            val keysInMode = orderFor(current.mode, current.order, current.locations)
            val pointsInMode = keysInMode.map { key -> current.locations.getValue(key).let { LatLng(it.lat!!, it.lng!!) } }
            val plan = try {
                if (points.size > MAX_WAYPOINTS) error("too many stops")
                val optimise = current.mode == OrderMode.OPTIMISED
                val result = api.computeRoute(depot, destination, pointsInMode, optimise)
                val finalOrder = result.optimizedOrder?.map { keysInMode[it] } ?: keysInMode
                RunPlan(
                    mode = current.mode,
                    endOption = current.endOption,
                    order = finalOrder,
                    encodedPolyline = result.encodedPolyline,
                    legs = result.legs,
                    source = PlanSource.ROUTES_API,
                )
            } catch (e: Exception) {
                // Local fallback: straight-line order, with approximate legs.
                val localIdx = if (current.mode == OrderMode.OPTIMISED) RouteOrdering.order(pointsInMode, depot) else pointsInMode.indices.toList()
                val localKeys = localIdx.map { keysInMode[it] }
                val localPoints = localIdx.map { pointsInMode[it] }
                RunPlan(
                    mode = current.mode,
                    endOption = current.endOption,
                    order = localKeys,
                    encodedPolyline = null,
                    legs = approximateLegs(depot, destination, localPoints),
                    source = PlanSource.LOCAL_APPROXIMATE,
                )
            }

            saveLock.withLock { repository.savePlan(runId, plan, System.currentTimeMillis()) }
            val (metres, seconds) = RouteTotals.summarise(plan.legs, plan.endOption, hasLoopLeg = true)
            val approx = if (plan.source == PlanSource.LOCAL_APPROXIMATE) " (approximate, straight-line)" else ""
            _state.update {
                it.copy(
                    busy = null,
                    plan = plan,
                    order = plan.order,
                    mode = plan.mode,
                    message = "Route: %.1f km, about %d min%s.".format(metres / 1000.0, seconds / 60, approx),
                )
            }
            refreshLocations()
        }
    }

    // Helpers

    private fun markStale() {
        val current = _state.value
        val plan = current.plan ?: return
        val stale = plan.copy(stale = true, endOption = current.endOption)
        _state.update { it.copy(plan = stale) }
        viewModelScope.launch {
            saveLock.withLock { repository.savePlan(runId, stale, System.currentTimeMillis()) }
        }
    }

    private fun refreshLocations() {
        viewModelScope.launch {
            val draft = _state.value.draft ?: return@launch
            val state = _state.value
            val keys = stopKeys(draft) + depotKey(state.depotText) + homeKey(state.homeText)
            _state.update { it.copy(locations = repository.locations(keys)) }
        }
    }

    private fun orderFor(mode: OrderMode, order: List<String>, locations: Map<String, LocationEntity>): List<String> =
        when (mode) {
            OrderMode.OPTIMISED, OrderMode.SHEET, OrderMode.CUSTOM -> order
            OrderMode.MY_USUAL -> order.sortedWith(
                compareBy<String> { locations[it]?.lastRank ?: Int.MAX_VALUE },
            )
        }

    private fun approximateLegs(origin: LatLng, destination: LatLng, points: List<LatLng>): List<RouteLeg> {
        val chain = listOf(origin) + points + listOf(destination)
        return chain.zipWithNext { a, b ->
            val metres = Geo.distanceMeters(a, b) * APPROX_ROAD_FACTOR
            RouteLeg(metres.toInt(), (metres / APPROX_SPEED_MS).toInt())
        }
    }

    private fun reconcileOrder(saved: List<String>, keys: List<String>): List<String> =
        saved.filter { it in keys } + keys.filter { it !in saved }

    private fun stopKeys(draft: SheetDraft): List<String> =
        draft.stops.mapNotNull { it.address?.key }

    private fun String.withAuckland(): String =
        if (contains("auckland", ignoreCase = true)) this else "$this, Auckland, New Zealand"
}
