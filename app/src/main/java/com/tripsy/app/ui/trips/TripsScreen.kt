package com.tripsy.app.ui.trips

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.tripsy.app.container
import com.tripsy.app.model.Trip
import com.tripsy.app.model.UserProfile
import com.tripsy.app.ui.components.Avatar
import com.tripsy.app.ui.components.AvatarStack
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsScreen(uid: String, onOpenTrip: (String) -> Unit) {
    val context = LocalContext.current
    val c = context.container
    val vm: TripsViewModel = viewModel(factory = viewModelFactory { initializer { TripsViewModel(c, uid) } })
    val trips by vm.trips.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showCreate by rememberSaveable { mutableStateOf(false) }
    var showJoin by rememberSaveable { mutableStateOf(false) }
    var showProfile by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.openTrip.collect(onOpenTrip) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Your trips", fontWeight = FontWeight.Bold) },
                actions = {
                    profile?.let { p ->
                        IconButton(onClick = { showProfile = true }) { Avatar(p.asMember(), size = 32.dp) }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("New trip") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val list = trips
        when {
            list == null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (profile != null && profile?.upiId == null) {
                    item { UpiBanner(onClick = { showProfile = true }) }
                }
                item {
                    OutlinedButton(onClick = { showJoin = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Join a friend's trip")
                    }
                }
                if (list.isEmpty()) {
                    item { EmptyTrips() }
                }
                items(list, key = { it.id }) { trip -> TripCard(trip, onClick = { onOpenTrip(trip.id) }) }
            }
        }
    }

    if (showCreate) {
        CreateTripDialog(
            busy = vm.busy,
            onDismiss = { showCreate = false },
            onCreate = { showCreate = false; vm.create(it) },
        )
    }
    if (showJoin) {
        JoinTripDialog(
            onDismiss = { showJoin = false },
            onJoin = { showJoin = false; vm.join(it) },
            onScan = {
                showJoin = false
                GmsBarcodeScanning.getClient(context).startScan()
                    .addOnSuccessListener { code -> code.rawValue?.let(vm::join) }
                    .addOnFailureListener { scope.launch { snackbar.showSnackbar("Couldn't open the scanner") } }
            },
        )
    }
    if (showProfile) {
        profile?.let { p ->
            ProfileDialog(
                profile = p,
                onDismiss = { showProfile = false },
                onSaveUpi = { vm.saveUpiId(it); showProfile = false },
                onSignOut = { showProfile = false; scope.launch { c.auth.signOut(context) } },
            )
        }
    }
}

@Composable
private fun TripCard(trip: Trip, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(trip.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarStack(trip.orderedMembers)
                Spacer(Modifier.width(4.dp))
                Text(
                    "${trip.memberIds.size} ${if (trip.memberIds.size == 1) "person" else "people"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun UpiBanner(onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Add your UPI ID 💸", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "So friends can pay you back in one tap.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun EmptyTrips() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("🏕️", style = MaterialTheme.typography.displayMedium)
        Text("No trips yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "Start one and send the invite to your group,\nor join with a friend's code.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CreateTripDialog(busy: Boolean, onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New trip") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text("Trip name") },
                placeholder = { Text("Goa 2026 🌴") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onCreate(name) }, enabled = !busy) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun JoinTripDialog(onDismiss: () -> Unit, onJoin: (String) -> Unit, onScan: () -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join a trip") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase().take(60) },
                    label = { Text("Trip code or invite link") },
                    placeholder = { Text("ABC234") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
                OutlinedButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text("Scan QR code") }
            }
        },
        confirmButton = { TextButton(onClick = { onJoin(code) }, enabled = code.isNotBlank()) { Text("Join") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ProfileDialog(
    profile: UserProfile,
    onDismiss: () -> Unit,
    onSaveUpi: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    var upi by rememberSaveable { mutableStateOf(profile.upiId.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Avatar(profile.asMember(), size = 56.dp) },
        title = { Text(profile.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = upi,
                    onValueChange = { upi = it.trim().take(80) },
                    label = { Text("Your UPI ID") },
                    placeholder = { Text("yourname@okaxis") },
                    supportingText = { Text("Find it in GPay / PhonePe → Profile") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                HorizontalDivider()
                TextButton(onClick = onSignOut) { Text("Sign out", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { onSaveUpi(upi) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
