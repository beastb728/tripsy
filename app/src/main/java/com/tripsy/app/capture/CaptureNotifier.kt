package com.tripsy.app.capture

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.tripsy.app.MainActivity
import com.tripsy.app.R
import com.tripsy.app.domain.CapturedPayment
import com.tripsy.app.domain.Money
import java.util.concurrent.atomic.AtomicInteger

object CaptureNotifier {
    private const val CHANNEL_PROMPTS = "payment_prompts"
    private const val CHANNEL_DONE = "payment_added"
    private val ids = AtomicInteger((System.currentTimeMillis() % 100_000).toInt())

    const val ACTION_EVERYONE = "com.tripsy.app.capture.EVERYONE"
    const val ACTION_LATER = "com.tripsy.app.capture.LATER"
    const val EXTRA_TRIP_ID = "trip_id"
    const val EXTRA_TRIP_NAME = "trip_name"
    const val EXTRA_AMOUNT = "amount_paise"
    const val EXTRA_DESCRIPTION = "description"
    const val EXTRA_NOTIFICATION_ID = "notification_id"

    private fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PROMPTS, "Add payments to trip", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Asks whether a UPI payment you just made belongs to your trip"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_DONE, "Payment added", NotificationManager.IMPORTANCE_LOW),
        )
    }

    /** "₹300 to Sharma Dhaba · Add to Goa Trip?" with Everyone / Pick people / Skip. */
    @SuppressLint("MissingPermission") // Checked via areNotificationsEnabled(); worst case the prompt just doesn't show.
    fun showPrompt(context: Context, trip: ActiveTrip, payment: CapturedPayment) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        ensureChannels(context)

        val id = ids.incrementAndGet()
        val description = payment.payee ?: "Payment via ${payment.source}"
        fun extras(i: Intent) = i
            .putExtra(EXTRA_TRIP_ID, trip.id)
            .putExtra(EXTRA_TRIP_NAME, trip.name)
            .putExtra(EXTRA_AMOUNT, payment.amountPaise)
            .putExtra(EXTRA_DESCRIPTION, description)
            .putExtra(EXTRA_NOTIFICATION_ID, id)

        fun broadcast(action: String, code: Int) = PendingIntent.getBroadcast(
            context, id * 10 + code,
            extras(Intent(context, CaptureActionReceiver::class.java).setAction(action)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pickPeople = PendingIntent.getActivity(
            context, id * 10 + 3,
            extras(Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_ADD_CAPTURED))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val title = "${Money.format(payment.amountPaise)} to $description"
        val notification = NotificationCompat.Builder(context, CHANNEL_PROMPTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText("Add to ${trip.name}? Swipe away to skip.")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pickPeople)
            .setAutoCancel(true)
            .addAction(0, "Everyone", broadcast(ACTION_EVERYONE, 1))
            .addAction(0, "Pick people", pickPeople)
            .addAction(0, "Later", broadcast(ACTION_LATER, 2))
            .build()
        nm.notify(id, notification)
    }

    @SuppressLint("MissingPermission")
    fun showInfo(context: Context, title: String, text: String) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        ensureChannels(context)
        nm.notify(
            ids.incrementAndGet(),
            NotificationCompat.Builder(context, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setTimeoutAfter(8_000)
                .setAutoCancel(true)
                .build(),
        )
    }

    @SuppressLint("MissingPermission")
    fun showAdded(context: Context, tripName: String, amountPaise: Long, people: Int, later: Boolean = false) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        ensureChannels(context)
        nm.notify(
            ids.incrementAndGet(),
            NotificationCompat.Builder(context, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(
                    if (later) "Saved ${Money.format(amountPaise)} to $tripName ⏳" else "Added ${Money.format(amountPaise)} to $tripName ✅",
                )
                .setContentText(
                    if (later) "Pick who it was for in the trip's \"Needs splitting\" list"
                    else "Split between $people ${if (people == 1) "person" else "people"}",
                )
                .setTimeoutAfter(5_000)
                .setAutoCancel(true)
                .build(),
        )
    }
}
