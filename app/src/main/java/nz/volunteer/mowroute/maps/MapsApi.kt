package nz.volunteer.mowroute.maps

import android.util.Log
import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import nz.volunteer.mowroute.BuildConfig
import nz.volunteer.mowroute.LOG_TAG
import nz.volunteer.mowroute.parser.route.Geo
import nz.volunteer.mowroute.parser.route.GeocodeCandidate
import nz.volunteer.mowroute.parser.route.LatLng
import nz.volunteer.mowroute.parser.route.Polyline
import nz.volunteer.mowroute.parser.route.RouteLeg

/** A failed call. The message is safe to show: it never includes the key, the addresses, or the response body. */
class MapsApiException(val httpStatus: Int, val reason: String) :
    Exception(
        if (reason == DAILY_LIMIT) {
            "Today's limit of Google requests on this phone is reached. Try again tomorrow."
        } else {
            "Google Maps request failed ($httpStatus, $reason)."
        },
    ) {
    companion object {
        const val DAILY_LIMIT = "DAILY_LIMIT"
    }
}

/**
 * Counts Google requests per day on this phone and refuses more than [limit]. A guard against a runaway
 * loop running up a bill; the Cloud console budget alert is the real backstop.
 */
class DailyRequestBudget(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("maps_budget", Context.MODE_PRIVATE)
    private val settings = nz.volunteer.mowroute.data.AppSettings(context)

    /** Returns true and counts the request, or false when today's budget is used up. */
    @Synchronized
    fun tryTake(today: String = LocalDate.now().toString()): Boolean {
        val day = prefs.getString(KEY_DAY, null)
        var count = if (day == today) prefs.getInt(KEY_COUNT, 0) else 0
        if (count >= settings.dailyGoogleLimit) return false
        count++
        prefs.edit().putString(KEY_DAY, today).putInt(KEY_COUNT, count).apply()
        return true
    }

    companion object {
        private const val KEY_DAY = "day"
        private const val KEY_COUNT = "count"
    }
}

data class RouteResult(
    /** Index into the intermediates list, in visiting order (only when the request asked for optimisation). */
    val optimizedOrder: List<Int>?,
    val legs: List<RouteLeg>,
    val encodedPolyline: String?,
)

/**
 * The two Google REST calls the app makes: Places text search (to find a pin for an address) and Routes
 * computeRoutes (to plan a route). Only address strings and coordinates are sent.
 *
 * Android-restricted keys need the package name and certificate fingerprint on REST calls, so both are sent.
 */
class MapsApi(
    context: Context,
    private val apiKey: String = BuildConfig.MAPS_API_KEY,
    private val client: HttpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; explicitNulls = false })
        }
        expectSuccess = false
    },
) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val budget = DailyRequestBudget(context)

    /** Best match for an address, or null when Google finds nothing. Biased to Auckland. */
    suspend fun searchPlace(query: String): GeocodeCandidate? {
        val body = PlacesSearchRequest(
            textQuery = query,
            regionCode = "NZ",
            maxResultCount = 1,
            locationBias = LocationBias(
                Rectangle(
                    low = LatLngJson(Geo.AUCKLAND_MIN_LAT, Geo.AUCKLAND_MIN_LNG),
                    high = LatLngJson(Geo.AUCKLAND_MAX_LAT, Geo.AUCKLAND_MAX_LNG),
                ),
            ),
        )
        val response = send(
            url = "https://places.googleapis.com/v1/places:searchText",
            fieldMask = "places.id,places.formattedAddress,places.location",
            body = json.encodeToString(PlacesSearchRequest.serializer(), body),
        )
        val parsed = response.body<PlacesSearchResponse>()
        val place = parsed.places.firstOrNull() ?: return null
        val loc = place.location ?: return null
        return GeocodeCandidate(place.formattedAddress.orEmpty(), LatLng(loc.latitude, loc.longitude))
    }

    /**
     * One computeRoutes call. [optimize] lets Google reorder the intermediates. The route always starts and
     * ends at [origin] when [loop] is true, which is how the app plans a return to the depot.
     */
    suspend fun computeRoute(
        origin: LatLng,
        destination: LatLng,
        intermediates: List<LatLng>,
        optimize: Boolean,
    ): RouteResult {
        val body = RoutesRequest(
            origin = Waypoint(LocationJson(LatLngJson(origin.lat, origin.lng))),
            destination = Waypoint(LocationJson(LatLngJson(destination.lat, destination.lng))),
            intermediates = intermediates.map { Waypoint(LocationJson(LatLngJson(it.lat, it.lng))) },
            travelMode = "DRIVE",
            routingPreference = "TRAFFIC_UNAWARE",
            optimizeWaypointOrder = optimize,
            languageCode = "en-NZ",
            units = "METRIC",
        )
        val response = send(
            url = "https://routes.googleapis.com/directions/v2:computeRoutes",
            fieldMask = "routes.optimizedIntermediateWaypointIndex,routes.legs.distanceMeters," +
                "routes.legs.duration,routes.polyline.encodedPolyline",
            body = json.encodeToString(RoutesRequest.serializer(), body),
        )
        val route = response.body<RoutesResponse>().routes.firstOrNull()
            ?: throw MapsApiException(200, "NO_ROUTE")
        val legs = route.legs.map { leg ->
            RouteLeg(
                distanceMeters = leg.distanceMeters ?: 0,
                durationSeconds = leg.duration?.removeSuffix("s")?.toDoubleOrNull()?.toInt() ?: 0,
            )
        }
        return RouteResult(
            optimizedOrder = route.optimizedIntermediateWaypointIndex.takeIf { optimize && it.isNotEmpty() },
            legs = legs,
            encodedPolyline = route.polyline?.encodedPolyline,
        )
    }

    /**
     * Sends one request. Retries up to twice, with backoff, only for rate limits and server errors.
     * Other errors are reported with Google's status word, never the body.
     */
    private suspend fun send(url: String, fieldMask: String, body: String): HttpResponse {
        var attempt = 0
        while (true) {
            if (!budget.tryTake()) throw MapsApiException(0, MapsApiException.DAILY_LIMIT)
            val response = client.post(url) {
                headers {
                    append("X-Goog-Api-Key", apiKey)
                    append("X-Goog-FieldMask", fieldMask)
                    if (BuildConfig.APPLICATION_ID.isNotEmpty()) append("X-Android-Package", BuildConfig.APPLICATION_ID)
                    if (BuildConfig.ANDROID_CERT_SHA1.isNotEmpty()) append("X-Android-Cert", BuildConfig.ANDROID_CERT_SHA1)
                }
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            if (response.status.isSuccess()) return response
            val retryable = response.status == HttpStatusCode.TooManyRequests ||
                response.status.value >= 500
            if (retryable && attempt < 2) {
                attempt++
                delay(1000L * attempt)
                continue
            }
            val reason = runCatching { response.body<ErrorEnvelope>().error?.status }.getOrNull() ?: "HTTP"
            Log.w(LOG_TAG, "Maps request failed: ${response.status.value} $reason")
            throw MapsApiException(response.status.value, reason)
        }
    }
}

private fun HttpStatusCode.isSuccess(): Boolean = value in 200..299

@Serializable
private data class LatLngJson(val latitude: Double, val longitude: Double)

@Serializable
private data class Rectangle(val low: LatLngJson, val high: LatLngJson)

@Serializable
private data class LocationBias(val rectangle: Rectangle)

@Serializable
private data class PlacesSearchRequest(
    val textQuery: String,
    val regionCode: String,
    val maxResultCount: Int,
    val locationBias: LocationBias,
)

@Serializable
private data class PlacesSearchResponse(val places: List<Place> = emptyList())

@Serializable
private data class Place(
    val formattedAddress: String? = null,
    val location: LatLngJson? = null,
)

@Serializable
private data class LocationJson(val latLng: LatLngJson)

@Serializable
private data class Waypoint(val location: LocationJson)

@Serializable
private data class RoutesRequest(
    val origin: Waypoint,
    val destination: Waypoint,
    val intermediates: List<Waypoint>,
    val travelMode: String,
    val routingPreference: String,
    val optimizeWaypointOrder: Boolean,
    val languageCode: String,
    val units: String,
)

@Serializable
private data class RoutesResponse(val routes: List<Route> = emptyList())

@Serializable
private data class Route(
    val optimizedIntermediateWaypointIndex: List<Int> = emptyList(),
    val legs: List<Leg> = emptyList(),
    val polyline: PolylineJson? = null,
)

@Serializable
private data class Leg(val distanceMeters: Int? = null, val duration: String? = null)

@Serializable
private data class PolylineJson(val encodedPolyline: String? = null)

@Serializable
private data class ErrorEnvelope(val error: ErrorBody? = null)

@Serializable
private data class ErrorBody(val status: String? = null)
