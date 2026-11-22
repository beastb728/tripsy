package com.tripsy.app.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.tripsy.app.container
import com.tripsy.app.domain.PaymentParser

/**
 * Sees notifications only after the user grants "Notification access" in Android settings.
 * Does nothing unless a trip has auto-add switched on, ignores every app except UPI apps and
 * SMS apps, and keeps nothing: it only turns a recognised payment into an "Add to trip?" prompt.
 */
class PaymentListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        if (sbn.packageName !in PaymentParser.PAYMENT_APPS && sbn.packageName !in PaymentParser.SMS_APPS) return
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val c = applicationContext.container
        val trip = c.capture.activeTrip.value ?: return

        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()

        val payment = PaymentParser.parse(sbn.packageName, title, text) ?: return
        // notification.when stays the same when an app re-posts an old notification.
        val sourceKey = "${sbn.packageName}:${notification.`when`}:${payment.amountPaise}"
        if (c.capture.isDuplicate(payment.amountPaise, sourceKey.replace("|", "_"))) return
        CaptureNotifier.showPrompt(this, trip, payment)
    }
}
