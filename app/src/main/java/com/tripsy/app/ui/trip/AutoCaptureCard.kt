package com.tripsy.app.ui.trip

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tripsy.app.container
import com.tripsy.app.model.Trip

/**
 * "⚡ Auto-add UPI payments" switch. When on, paying with GPay/PhonePe/Paytm (or a bank debit SMS)
 * pops up "₹300 to Sharma Dhaba · Add to <trip>?". Only one trip can have it on at a time.
 */
@Composable
fun AutoCaptureCard(trip: Trip) {
    val context = LocalContext.current
    val settings = context.container.capture
    val active by settings.activeTrip.collectAsStateWithLifecycle()
    var hasAccess by remember { mutableStateOf(settings.hasNotificationAccess()) }
    var explain by remember { mutableStateOf(false) }

    // Re-check when coming back from Android's notification-access settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hasAccess = settings.hasNotificationAccess() }
    LaunchedEffect(trip.name) { settings.refreshName(trip.id, trip.name) }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val onHere = active?.id == trip.id
    fun turnOn() {
        settings.enable(trip.id, trip.name)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (!settings.hasNotificationAccess()) explain = true
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (onHere) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("⚡ Auto-add UPI payments", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        onHere && !hasAccess -> "Needs notification access. Tap to allow."
                        onHere -> "On. Pay with any UPI app and Tripsy asks to add it here."
                        active != null -> "On for ${active?.name}. Switch on to use it here instead."
                        else -> "Paid with GPay or PhonePe? Add it here in one tap."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (onHere && !hasAccess) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = if (onHere && !hasAccess) Modifier.padding(top = 2.dp) else Modifier,
                )
                if (onHere && !hasAccess) {
                    TextButton(onClick = { explain = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                        Text("Allow access")
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = onHere, onCheckedChange = { if (it) turnOn() else settings.disable() })
        }
    }

    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text("Let Tripsy see payment alerts?") },
            text = {
                Text(
                    "Next screen: find Tripsy and switch on notification access.\n\n" +
                        "• Tripsy only looks at alerts from UPI apps and bank SMS, and only while auto-add is on.\n" +
                        "• It reads just the amount and who you paid.\n" +
                        "• Nothing is saved or shared until you tap Add.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    explain = false
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }) { Text("Open settings") }
            },
            dismissButton = { TextButton(onClick = { explain = false }) { Text("Not now") } },
        )
    }
}
