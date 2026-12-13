package nz.volunteer.mowroute.delivery

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import nz.volunteer.mowroute.LOG_TAG
import nz.volunteer.mowroute.MainActivity
import nz.volunteer.mowroute.R
import nz.volunteer.mowroute.data.MealTimerStore
import nz.volunteer.mowroute.data.SheetRepository
import nz.volunteer.mowroute.parser.delivery.DeliveryOutcome
import nz.volunteer.mowroute.parser.delivery.DeliveryRules

/**
 * Keeps a delivery run going while the app is in the background: GPS speed for the speed lock, and an ongoing
 * notification with the next stop and a "Delivered" action. The notification is private on the lock screen.
 * Only a stop's address is shown, never a client name.
 */
class DeliveryService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var runId: Long = 0L
    private var locationManager: LocationManager? = null
    private var watchJob: Job? = null
    private var listening = false
    private var cachedRoute: List<String>? = null
    private var cachedAddresses: Map<String, String> = emptyMap()

    private val listener = LocationListener { location: Location ->
        DeliverySession.update(if (location.hasSpeed()) location.speed else 0f)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTracking(intent.getLongExtra(EXTRA_RUN_ID, 0L))
            ACTION_DELIVERED -> recordNextAsDelivered()
            ACTION_STOP -> stopTracking()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startTracking(id: Long) {
        if (id == 0L || !hasLocationPermission()) {
            stopSelf()
            return
        }
        runId = id
        ensureChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification("Delivery in progress", null),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
        locationManager = getSystemService(LocationManager::class.java)
        try {
            locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, listener)
            listening = true
        } catch (e: SecurityException) {
            Log.w(LOG_TAG, "No location permission for the speed lock")
        } catch (e: IllegalArgumentException) {
            Log.w(LOG_TAG, "No GPS provider on this device")
        }
        watchJob?.cancel()
        watchJob = scope.launch {
            val repository = SheetRepository.get(applicationContext)
            repository.observeOutcomes(runId).collect { outcomes ->
                val route = routeKeys()
                val next = DeliveryRules.nextPending(route, outcomes)
                val label = next?.let { cachedAddresses[it] }
                postNotification(
                    text = label?.let { "Next: ${DeliveryRules.speakableAddress(it)}" } ?: "All stops recorded",
                    showDelivered = next != null,
                )
            }
        }
    }

    private suspend fun routeKeys(): List<String> {
        cachedRoute?.let { return it }
        val route = SheetRepository.get(applicationContext).orderedStops(runId)
        cachedAddresses = route.associate { it.key to (it.stop.address?.display ?: it.stop.rawAddress) }
        return route.map { it.key }.also { cachedRoute = it }
    }

    /** Records the next stop as delivered, unless the phone is moving. The lock cannot be bypassed here. */
    private fun recordNextAsDelivered() {
        scope.launch {
            if (DeliveryRules.isSpeedLocked(DeliverySession.speedMs.value) || DeliverySession.speedMs.value == null) {
                postNotification(text = "Stop before recording a delivery", showDelivered = true)
                return@launch
            }
            val repository = SheetRepository.get(applicationContext)
            val outcomes = repository.observeOutcomes(runId).first()
            val next = DeliveryRules.nextPending(routeKeys(), outcomes) ?: return@launch
            val now = System.currentTimeMillis()
            val mealOut = DeliveryRules.mealOutMinutes(MealTimerStore(applicationContext).startedAt(runId), now)
            repository.recordOutcome(runId, next, DeliveryOutcome.DELIVERED, now, mealOut)
        }
    }

    private fun stopTracking() {
        if (listening) {
            locationManager?.removeUpdates(listener)
            listening = false
        }
        DeliverySession.reset()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun postNotification(text: String, showDelivered: Boolean) {
        val notification = buildNotification(text, showDelivered)
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // Notifications are off for this app. Tracking still works.
        }
    }

    private fun buildNotification(text: String, showDelivered: Boolean?): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_red_cross)
            .setContentTitle("Red Cross · MOW Route")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_red_cross)
                    .setContentTitle("Red Cross · MOW Route")
                    .setContentText("Delivery in progress")
                    .build(),
            )
        if (showDelivered == true) {
            builder.addAction(0, "Delivered", servicePending(ACTION_DELIVERED, 1))
        }
        builder.addAction(0, "Stop", servicePending(ACTION_STOP, 2))
        return builder.build()
    }

    private fun servicePending(action: String, code: Int): PendingIntent =
        PendingIntent.getService(
            this,
            code,
            Intent(this, DeliveryService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Delivery in progress", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows the next stop while a delivery run is in progress."
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                },
            )
        }
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun onDestroy() {
        if (listening) {
            locationManager?.removeUpdates(listener)
            listening = false
        }
        DeliverySession.reset()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "delivery"
        private const val NOTIFICATION_ID = 6001
        private const val ACTION_START = "nz.volunteer.mowroute.delivery.START"
        private const val ACTION_DELIVERED = "nz.volunteer.mowroute.delivery.DELIVERED"
        private const val ACTION_STOP = "nz.volunteer.mowroute.delivery.STOP"
        private const val EXTRA_RUN_ID = "runId"

        /** Starts tracking for [runId]. The caller must already hold the location permission. */
        fun start(context: Context, runId: Long) {
            val intent = Intent(context, DeliveryService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RUN_ID, runId)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, DeliveryService::class.java).setAction(ACTION_STOP))
        }
    }
}
