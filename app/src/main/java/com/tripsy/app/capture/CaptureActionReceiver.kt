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

/**
 * Handles the "Everyone" and "Later" buttons on a payment prompt.
 * Everyone: split between everyone who isn't marked away.
 * Later: save it now so it isn't forgotten, but keep it out of balances until someone splits it.
 */
class CaptureActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        NotificationManagerCompat.from(context).cancel(intent.getIntExtra(CaptureNotifier.EXTRA_NOTIFICATION_ID, 0))
        val later = intent.action == CaptureNotifier.ACTION_LATER
        if (intent.action != CaptureNotifier.ACTION_EVERYONE && !later) return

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
                if (trip.locked) {
                    CaptureNotifier.showInfo(context, "$tripName is locked 🔒", "Expenses are final, so this payment wasn't added.")
                    return@launch
                }
                val people = trip.presentIds
                c.trips.saveExpense(tripId, null, description, amount, uid, people, uid, needsSplit = later)
                CaptureNotifier.showAdded(context, tripName, amount, people.size, later)
            } catch (e: Exception) {
                Log.w("Tripsy", "Couldn't add captured payment", e)
            } finally {
                pending.finish()
            }
        }
    }
}
