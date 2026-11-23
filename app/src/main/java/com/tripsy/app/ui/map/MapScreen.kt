package com.tripsy.app.ui.map

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tripsy.app.AppContainer
import com.tripsy.app.container
import com.tripsy.app.domain.Geo
import com.tripsy.app.domain.LatLng
import com.tripsy.app.live.LocationShareService
import com.tripsy.app.model.MemberLocation
import com.tripsy.app.model.Trip
import com.tripsy.app.ui.components.Avatar
import com.tripsy.app.ui.components.firstName
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import kotlin.math.abs

data class MapUiState(
    val trip: Trip? = null,
    val locations: List<MemberLocation> = emptyList(),
    val signals: List<com.tripsy.app.model.Signal> = emptyList(),
)

class MapViewModel(private val c: AppContainer, val tripId: String, val uid: String) : ViewModel() {
    val state: StateFlow<MapUiState> = combine(
        c.trips.observeTrip(tripId),
        c.trips.observeLocations(tripId).onStart { emit(emptyList()) }.catch { emit(emptyList()) },
        // Signals from the last 30 minutes are still news.
        c.plans.observeSignals(tripId, System.currentTimeMillis() - 30 * 60_000).onStart { emit(emptyList()) }.catch { emit(emptyList()) },
    ) { trip, locs, signals -> MapUiState(trip, locs, signals) }
        .catch { emit(MapUiState()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MapUiState())

    val sharingTripId = c.live.sharingTripId

    fun setSos(on: Boolean) = c.trips.setSos(tripId, uid, on)
    fun sendSignal(kind: String) = c.plans.sendSignal(tripId, uid, kind)
    fun setMeetPoint(p: LatLng) = c.trips.setMeetPoint(tripId, p.lat, p.lng, uid)
    fun clearMeetPoint() = c.trips.clearMeetPoint(tripId, uid)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(tripId: String, uid: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.container
    val vm: MapViewModel = viewModel(key = "map_$tripId", factory = viewModelFactory { initializer { MapViewModel(c, tripId, uid) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val sharingTrip by vm.sharingTripId.collectAsStateWithLifecycle()
    val sharingHere = sharingTrip == tripId
    var confirmSos by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()

    val trip = state.trip
    val mine = state.locations.firstOrNull { it.uid == uid }
    val myPoint = mine?.let { LatLng(it.lat, it.lng) }
    val sosPeople = state.locations.filter { it.sos && it.uid != uid }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true || granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            trip?.let { LocationShareService.start(context, it.id, it.name) }
        }
    }
    fun startSharing() {
        val t = trip ?: return
        if (hasLocation(context)) {
            LocationShareService.start(context, t.id, t.name)
            if (Build.VERSION.SDK_INT >= 33) permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        } else {
            val wanted = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
            permissions.launch(wanted.toTypedArray())
        }
    }

    // MapView is a classic Android view; keep one instance for the screen's lifetime.
    val mapView = remember {
        Configuration.getInstance().load(context, context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(15.0)
        }
    }
    var centred by remember { mutableStateOf(false) }
    // If sharing was on but the service died (app update, Android cleanup), pick it back up.
    androidx.compose.runtime.LaunchedEffect(trip?.id) { trip?.let { LocationShareService.resumeIfNeeded(context, it) } }
    DisposableEffect(Unit) {
        mapView.onResume()
        onDispose { mapView.onPause(); mapView.onDetach() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(trip?.name?.let { "$it · Map" } ?: "Map", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        if (trip == null) return@Scaffold
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (sosPeople.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFB91C1C), contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                ) {
                    Text(
                        "🆘 " + sosPeople.joinToString { firstName(trip.member(it.uid).name) } + " pressed SOS. Their pin is red.",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            // clipToBounds: the map view otherwise draws tiles under the panel below it.
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                AndroidView(
                    factory = { mapView },
                    modifier = Modifier.fillMaxSize(),
                    update = { map ->
                        map.overlays.clear()
                        trip.meetPoint?.let { mp ->
                            map.overlays += Marker(map).apply {
                                position = GeoPoint(mp.lat, mp.lng)
                                title = "📍 Regroup here"
                                snippet = "Dropped by ${firstName(trip.member(mp.setBy).name)}"
                                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                            }
                        }
                        for (l in state.locations) {
                            val member = trip.member(l.uid)
                            val fresh = l.sharing && now - l.updatedAt < Geo.STALE_MS
                            map.overlays += Marker(map).apply {
                                position = GeoPoint(l.lat, l.lng)
                                title = if (l.uid == uid) "You" else member.name
                                snippet = buildString {
                                    append(if (fresh) "Live · " else "Last seen ")
                                    append(Geo.lastSeen(l.updatedAt, now))
                                    l.battery?.let { append(" · 🔋 $it%") }
                                }
                                icon = BitmapDrawable(context.resources, pinBitmap(member.name, l.uid, fresh, l.sos))
                                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                            }
                        }
                        if (!centred) {
                            val target = myPoint ?: Geo.centre(state.locations.map { LatLng(it.lat, it.lng) })
                                ?: trip.meetPoint?.let { LatLng(it.lat, it.lng) }
                            if (target != null) {
                                map.controller.setCenter(GeoPoint(target.lat, target.lng))
                                centred = true
                            }
                        }
                        map.invalidate()
                    },
                )
                if (myPoint != null) {
                    SmallFloatingActionButton(
                        onClick = { mapView.controller.animateTo(GeoPoint(myPoint.lat, myPoint.lng)) },
                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                    ) { Icon(Icons.Default.LocationOn, "Centre on me") }
                }
                Text(
                    "© OpenStreetMap contributors",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
                )
            }
            BottomPanel(
                trip = trip,
                uid = uid,
                locations = state.locations,
                myPoint = myPoint,
                sharingHere = sharingHere,
                mySos = mine?.sos == true,
                now = now,
                onShare = ::startSharing,
                onStopShare = { LocationShareService.stop(context) },
                onRegroup = {
                    val p = myPoint ?: mapView.mapCenter.let { LatLng(it.latitude, it.longitude) }
                    vm.setMeetPoint(p)
                },
                onClearRegroup = vm::clearMeetPoint,
                onSos = { confirmSos = true },
                onImOk = { vm.setSos(false) },
                signals = state.signals,
                onSignal = { kind ->
                    vm.sendSignal(kind)
                    android.widget.Toast.makeText(
                        context,
                        "Sent \"${com.tripsy.app.domain.Signals.label(kind)}\"" + if (!sharingHere) ". Friends sharing their location get it." else "",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                },
            )
        }
    }

    if (confirmSos) {
        AlertDialog(
            onDismissRequest = { confirmSos = false },
            title = { Text("Send SOS? 🆘") },
            text = {
                Text(
                    "Everyone in ${trip?.name} who's sharing their location gets an alert with where you are." +
                        if (!sharingHere) "\n\nYour location will start sharing too, so they can find you." else "",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmSos = false
                    if (!sharingHere) startSharing()
                    vm.setSos(true)
                }) { Text("Send SOS", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmSos = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun BottomPanel(
    trip: Trip,
    uid: String,
    locations: List<MemberLocation>,
    myPoint: LatLng?,
    sharingHere: Boolean,
    mySos: Boolean,
    now: Long,
    onShare: () -> Unit,
    onStopShare: () -> Unit,
    onRegroup: () -> Unit,
    onClearRegroup: () -> Unit,
    onSos: () -> Unit,
    onImOk: () -> Unit,
    signals: List<com.tripsy.app.model.Signal>,
    onSignal: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (sharingHere) "🟢 Sharing your location" else "You're not sharing your location",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (sharingHere) TextButton(onClick = onStopShare) { Text("Stop") }
            else Button(onClick = onShare) { Text("Share my location") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onRegroup, modifier = Modifier.weight(1f)) {
                Text(if (trip.meetPoint == null) "📍 Regroup here" else "📍 Move pin here", maxLines = 1)
            }
            if (mySos) {
                Button(onClick = onImOk, modifier = Modifier.weight(1f)) { Text("✅ I'm OK now") }
            } else {
                Button(
                    onClick = onSos,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C), contentColor = Color.White),
                    modifier = Modifier.weight(1f),
                ) { Text("🆘 SOS") }
            }
        }
        // Convoy quick signals: one tap, everyone who's sharing gets an alert.
        Row(
            Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            com.tripsy.app.domain.Signals.KINDS.forEach { (kind, label) ->
                androidx.compose.material3.AssistChip(onClick = { onSignal(kind) }, label = { Text(label) })
            }
        }
        signals.take(3).forEach { s ->
            Text(
                "${com.tripsy.app.domain.Signals.label(s.kind)} · ${if (s.from == uid) "you" else firstName(trip.member(s.from).name)} · ${Geo.lastSeen(s.createdAt, now)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trip.meetPoint?.let { mp ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val d = myPoint?.let { Geo.formatDistance(Geo.distanceMeters(it, LatLng(mp.lat, mp.lng))) }
                Text(
                    "📍 Regroup pin by ${if (mp.setBy == uid) "you" else firstName(trip.member(mp.setBy).name)}" +
                        (d?.let { " · $it from you" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClearRegroup) { Text("Remove") }
            }
        }
        val byUid = locations.associateBy { it.uid }
        LazyColumn(Modifier.heightIn(max = 180.dp)) {
            items(trip.orderedMembers.filter { it.uid != uid }, key = { it.uid }) { m ->
                val l = byUid[m.uid]
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(m, size = 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(firstName(m.name) + if (l?.sos == true) "  🆘" else "", fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                l == null -> "Not sharing"
                                l.sharing && now - l.updatedAt < Geo.STALE_MS -> "Live · ${Geo.lastSeen(l.updatedAt, now)}"
                                else -> "Last seen ${Geo.lastSeen(l.updatedAt, now)}"
                            } + (l?.battery?.let { " · 🔋 $it%" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (l?.battery != null && l.battery <= 15) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (l != null && myPoint != null) {
                        Text(Geo.formatDistance(Geo.distanceMeters(myPoint, LatLng(l.lat, l.lng))), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (trip.memberIds.size == 1) {
            Text(
                "Invite friends to the trip to see them here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun hasLocation(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

private val pinColors = intArrayOf(
    0xFF0F766E.toInt(), 0xFFEA580C.toInt(), 0xFF7C3AED.toInt(), 0xFF2563EB.toInt(),
    0xFFDB2777.toInt(), 0xFF65A30D.toInt(), 0xFFCA8A04.toInt(), 0xFF0891B2.toInt(),
)

/** Round pin with initials: person's colour when live, grey when stale, red ring for SOS. */
private fun pinBitmap(name: String, uid: String, fresh: Boolean, sos: Boolean): Bitmap {
    val size = 96
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = if (sos) 0xFFB91C1C.toInt() else 0xFFFFFFFF.toInt()
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
    paint.color = if (fresh) pinColors[abs(uid.hashCode()) % pinColors.size] else 0xFF9CA3AF.toInt()
    canvas.drawCircle(size / 2f, size / 2f, size / 2f - 8, paint)
    val initials = name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifEmpty { "?" }
    paint.color = 0xFFFFFFFF.toInt()
    paint.textSize = 34f
    paint.typeface = Typeface.DEFAULT_BOLD
    paint.textAlign = Paint.Align.CENTER
    canvas.drawText(initials, size / 2f, size / 2f - (paint.descent() + paint.ascent()) / 2, paint)
    return bmp
}
