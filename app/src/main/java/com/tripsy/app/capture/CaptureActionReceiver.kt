package com.tripsy.app.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.tripsy.app.container
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Handles the "Split with everyone" and "Not a trip expense" buttons on a payment prompt. */
class CaptureActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        NotificationManagerCompat.from(context).cancel(intent.getIntExtra(CaptureNotifier.EXTRA_NOTIFICATION_ID, 0))
        if (intent.action != CaptureNotifier.ACTION_EVERYONE) return

        val tripId = intent.getStringExtra(CaptureNotifier.EXTRA_TRIP_ID) ?: return
        val tripName = intent.getStringExtra(CaptureNotifier.EXTRA_TRIP_NAME) ?: "your trip"
        val amount = intent.getLongExtra(CaptureNotifier.EXTRA_AMOUNT, 0)
        val description = intent.getStringExtra(CaptureNotifier.EXTRA_DESCRIPTION).orEmpty()
        if (amount <= 0) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val c = context.applicationContext.container
                val uid = c.auth.currentUid ?: return@launch
                val trip = c.trips.getTrip(tripId) ?: return@launch
                c.trips.saveExpense(tripId, null, description, amount, uid, trip.memberIds, uid)
                CaptureNotifier.showAdded(context, tripName, amount, trip.memberIds.size)
            } catch (e: Exception) {
                Log.w("Tripsy", "Couldn't add captured payment", e)
            } finally {
                pending.finish()
            }
        }
    }
}
