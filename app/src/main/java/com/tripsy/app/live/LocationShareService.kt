package com.tripsy.app.live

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
import android.os.BatteryManager
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.tripsy.app.MainActivity
import com.tripsy.app.R
import com.tripsy.app.container
import com.tripsy.app.domain.Geo
import com.tripsy.app.domain.LatLng
import com.tripsy.app.ui.components.firstName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Runs only while "Share my location" is on for a trip, always with a visible notification.
 * - Posts this phone's position roughly once a minute (or after moving ~50 m), plus battery level.
 * - Watches the rest of the group: an SOS or someone falling more than 2 km behind becomes a
 *   high-priority alert on this phone. That's how alerts arrive without a push server.
 */
class LocationShareService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watchJob: Job? = null
    private var tripId: String? = null
    private var uid: String? = null
    private val alertedSos = mutableMapOf<String, Long>()
    private val seenSignals = mutableSetOf<String>()
    private var signalJob: Job? = null
    private var strays = emptySet<String>()

    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            val t = tripId ?: return
            val u = uid ?: return
            container.trips.updateMyLocation(t, u, loc.latitude, loc.longitude, if (loc.hasAccuracy()) loc.accuracy else null, battery())
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSharing()
            return START_NOT_STICKY
        }
        val newTrip = intent?.getStringExtra(EXTRA_TRIP_ID) ?: container.live.sharingTripId.value
        val tripName = intent?.getStringExtra(EXTRA_TRIP_NAME) ?: "your trip"
        val me = container.auth.currentUid
        if (newTrip == null || me == null || !hasLocationPermission()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (tripId != null && tripId != newTrip) container.trips.stopSharing(tripId!!, me)
        tripId = newTrip
        uid = me
        container.live.set(newTrip)

        ensureChannels(this)
        try {
            ServiceCompat.startForeground(
                this, ONGOING_ID, ongoingNotification(tripName),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } catch (e: RuntimeException) {
            // Android won't restart location sharing from the background (e.g. after the system
            // killed us). Mark sharing off; the user turns it back on from the app.
            container.trips.stopSharing(newTrip, me)
            container.live.set(null)
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        startLocationUpdates()
        watchGroup(newTrip, me, tripName)
        return START_STICKY
    }

    @SuppressLint("MissingPermission") // Checked in hasLocationPermission() before we get here.
    private fun startLocationUpdates() {
        fused.removeLocationUpdates(callback)
        // High accuracy = GPS: highways and treks often have no Wi-Fi and weak cell signal.
        // Battery stays reasonable because updates are at most once a minute and only after moving 50 m.
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 60_000)
            .setMinUpdateIntervalMillis(30_000)
            .setMinUpdateDistanceMeters(50f)
            .build()
        fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
        // Show up on the map straight away rather than after the first interval.
        fused.lastLocation.addOnSuccessListener { it?.let { loc -> callback.onLocationResult(LocationResult.create(listOf(loc))) } }
    }

    /** Alerts for the rest of the group, raised locally on this phone. */
    private fun watchGroup(tripId: String, me: String, tripName: String) {
        watchJob?.cancel()
        signalJob?.cancel()
        // Convoy quick signals sent from now on ("⛽ Fuel stop", "✋ Wait for me"…).
        signalJob = scope.launch {
            combine(
                container.trips.observeTrip(tripId).filterNotNull(),
                container.plans.observeSignals(tripId, System.currentTimeMillis() - 60_000),
            ) { trip, signals -> trip to signals }
                .catch { }
                .collect { (trip, signals) ->
                    for (s in signals.sortedBy { it.createdAt }) {
                        if (!seenSignals.add(s.id) || s.from == me) continue
                        alert(
                            id = SIGNAL_BASE + (s.id.hashCode() and 0xffff),
                            title = "${firstName(trip.member(s.from).name)}: ${com.tripsy.app.domain.Signals.label(s.kind)}",
                            text = "$tripName · tap to open the map",
                            tripId = tripId,
                        )
                    }
                }
        }
        val trips = container.trips
        watchJob = scope.launch {
            combine(trips.observeTrip(tripId).filterNotNull(), trips.observeLocations(tripId)) { trip, locs -> trip to locs }
                .catch { }
                .collect { (trip, locs) ->
                    val now = System.currentTimeMillis()
                    val mine = locs.firstOrNull { it.uid == me }?.let { LatLng(it.lat, it.lng) }
                    for (l in locs) {
                        if (l.uid == me || !l.sos) continue
                        if ((alertedSos[l.uid] ?: 0L) >= l.sosAt) continue
                        alertedSos[l.uid] = l.sosAt
                        val away = mine?.let { " · " + Geo.formatDistance(Geo.distanceMeters(it, LatLng(l.lat, l.lng))) + " away" }.orEmpty()
                        alert(
                            id = SOS_BASE + (l.uid.hashCode() and 0xffff),
                            title = "🆘 ${firstName(trip.member(l.uid).name)} needs help",
                            text = "Tap to see where they are$away",
                            tripId = tripId,
                        )
                    }
                    // Convoy: anyone sharing in the last 10 minutes who's 2 km+ from the group.
                    val live = locs.filter { it.sharing && now - it.updatedAt < 10 * 60_000 }
                        .associate { it.uid to LatLng(it.lat, it.lng) }
                    val nowStray = Geo.strays(live)
                    for ((who, dist) in nowStray) {
                        if (who in strays) continue // already told
                        val name = if (who == me) "You're" else firstName(trip.member(who).name) + " is"
                        alert(
                            id = STRAY_BASE + (who.hashCode() and 0xffff),
                            title = "⚠️ $name ${Geo.formatDistance(dist)} from the group",
                            text = "$tripName · tap to open the map",
                            tripId = tripId,
                        )
                    }
                    strays = nowStray.keys
                }
        }
    }

    private fun stopSharing() {
        fused.removeLocationUpdates(callback)
        val t = tripId ?: container.live.sharingTripId.value
        val u = uid ?: container.auth.currentUid
        if (t != null && u != null) container.trips.stopSharing(t, u)
        container.live.set(null)
        tripId = null
        watchJob?.cancel()
        signalJob?.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        fused.removeLocationUpdates(callback)
        scope.cancel()
        super.onDestroy()
    }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun battery(): Int? =
        (getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }

    private fun openMapIntent(tripId: String) = PendingIntent.getActivity(
        this, tripId.hashCode(),
        Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_MAP).putExtra(EXTRA_TRIP_ID, tripId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun ongoingNotification(tripName: String): Notification {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, LocationShareService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_SHARING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Sharing your location with $tripName")
            .setContentText("Your group can see you on the map. You'll get SOS alerts.")
            .setOngoing(true)
            .setContentIntent(tripId?.let(::openMapIntent))
            .addAction(0, "Stop sharing", stop)
            .build()
    }

    @SuppressLint("MissingPermission") // Without notification permission the alert just doesn't show.
    private fun alert(id: Int, title: String, text: String, tripId: String) {
        val nm = NotificationManagerCompat.from(this)
        if (!nm.areNotificationsEnabled()) return
        nm.notify(
            id,
            NotificationCompat.Builder(this, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(openMapIntent(tripId))
                .setAutoCancel(true)
                .build(),
        )
    }

    companion object {
        const val ACTION_STOP = "com.tripsy.app.live.STOP"
        const val EXTRA_TRIP_ID = "trip_id"
        const val EXTRA_TRIP_NAME = "trip_name"
        /** True while the service is alive in this process (resets to false if Android kills the app). */
        @Volatile
        var running = false
            private set

        /**
         * Sharing was on but the service isn't running (app updated, or Android killed it):
         * restart it. Only call while the app is on screen.
         */
        fun resumeIfNeeded(context: Context, trip: com.tripsy.app.model.Trip) {
            if (!running && context.container.live.sharingTripId.value == trip.id) start(context, trip.id, trip.name)
        }

        private const val CHANNEL_SHARING = "location_sharing"
        private const val CHANNEL_ALERTS = "group_alerts"
        private const val ONGOING_ID = 4242
        private const val SOS_BASE = 500_000
        private const val STRAY_BASE = 600_000
        private const val SIGNAL_BASE = 700_000

        private fun ensureChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_SHARING, "Location sharing", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while your group can see you on the map"
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERTS, "SOS & group alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Someone pressed SOS or fell behind the group"
                },
            )
        }

        /** Must be called from the app while it's on screen (Android only allows starting location sharing then). */
        fun start(context: Context, tripId: String, tripName: String) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, LocationShareService::class.java)
                    .putExtra(EXTRA_TRIP_ID, tripId)
                    .putExtra(EXTRA_TRIP_NAME, tripName),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LocationShareService::class.java).setAction(ACTION_STOP))
        }
    }
}
