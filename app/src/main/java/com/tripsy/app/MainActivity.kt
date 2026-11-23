package com.tripsy.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.app.NotificationManagerCompat
import com.tripsy.app.capture.CaptureNotifier
import com.tripsy.app.domain.JoinCode
import com.tripsy.app.live.LocationShareService
import com.tripsy.app.ui.TripsyRoot
import com.tripsy.app.ui.theme.TripsyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            TripsyTheme {
                TripsyRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.action == ACTION_OPEN_MAP) {
            intent.getStringExtra(LocationShareService.EXTRA_TRIP_ID)?.let { container.pendingOpenMap.value = it }
            return
        }
        if (intent.action == ACTION_ADD_CAPTURED) {
            NotificationManagerCompat.from(this).cancel(intent.getIntExtra(CaptureNotifier.EXTRA_NOTIFICATION_ID, 0))
            val tripId = intent.getStringExtra(CaptureNotifier.EXTRA_TRIP_ID) ?: return
            container.pendingCapturedExpense.value = CapturedExpense(
                tripId = tripId,
                amountPaise = intent.getLongExtra(CaptureNotifier.EXTRA_AMOUNT, 0),
                description = intent.getStringExtra(CaptureNotifier.EXTRA_DESCRIPTION).orEmpty(),
            )
            return
        }
        val link = intent.dataString ?: return
        JoinCode.normalize(link)?.let { container.pendingJoinCode.value = it }
    }

    companion object {
        const val ACTION_ADD_CAPTURED = "com.tripsy.app.ADD_CAPTURED"
        const val ACTION_OPEN_MAP = "com.tripsy.app.OPEN_MAP"
    }
}
