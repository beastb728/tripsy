package com.tripsy.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tripsy.app.domain.JoinCode
import com.tripsy.app.ui.TripsyRoot
import com.tripsy.app.ui.theme.TripsyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleInvite(intent)
        setContent {
            TripsyTheme {
                TripsyRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleInvite(intent)
    }

    private fun handleInvite(intent: Intent?) {
        val link = intent?.dataString ?: return
        JoinCode.normalize(link)?.let { container.pendingJoinCode.value = it }
    }
}
