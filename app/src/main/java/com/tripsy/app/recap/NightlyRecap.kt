package com.tripsy.app.recap

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tripsy.app.MainActivity
import com.tripsy.app.R
import com.tripsy.app.container
import com.tripsy.app.domain.DailyRecap
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** "🌙 Today in Goa: ₹6,200 spent · top payer Amit · 9 chai ☕". On this phone only, opt-in. */
object NightlyRecap {
    private const val WORK = "nightly_recap"
    private const val CHANNEL = "nightly_recap"

    fun isOn(context: Context) = context.getSharedPreferences("recap", Context.MODE_PRIVATE).getBoolean("on", false)

    fun setOn(context: Context, on: Boolean) {
        context.getSharedPreferences("recap", Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        val wm = WorkManager.getInstance(context)
        if (!on) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<RecapWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(millisUntilNine(System.currentTimeMillis()), TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** Shows today's recap right away (the "Preview now" button). */
    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueue(androidx.work.OneTimeWorkRequestBuilder<RecapWorker>().build())
    }

    /** Time until the next 9 PM on this phone's clock. */
    fun millisUntilNine(now: Long): Long {
        val next = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 21); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now) add(Calendar.DAY_OF_MONTH, 1)
        }
        return next.timeInMillis - now
    }

    @SuppressLint("MissingPermission") // areNotificationsEnabled() checked first.
    internal fun notify(context: Context, id: Int, title: String, text: String) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Nightly recap", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A short summary of the day's spending at 9 PM"
            },
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        nm.notify(
            id,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

class RecapWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        if (!c.firebaseReady) return Result.success()
        val uid = c.auth.currentUid ?: return Result.success()
        return try {
            val now = System.currentTimeMillis()
            for (trip in c.trips.getMyTrips(uid)) {
                if (trip.locked) continue
                val today = DailyRecap.todays(c.trips.getExpenses(trip.id), now)
                val text = DailyRecap.summary(trip, today) ?: continue
                NightlyRecap.notify(applicationContext, 800_000 + (trip.id.hashCode() and 0xffff), "🌙 Today in ${trip.name}", text)
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
