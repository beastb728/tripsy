package com.tripsy.app

import android.app.Application
import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.tripsy.app.capture.AutoCaptureSettings
import com.tripsy.app.data.AuthRepository
import com.tripsy.app.data.LastSplitStore
import com.tripsy.app.data.PlanRepository
import com.tripsy.app.data.SocialRepository
import com.tripsy.app.data.TripRepository
import com.tripsy.app.data.UserRepository
import com.tripsy.app.live.LiveShareSettings
import kotlinx.coroutines.flow.MutableStateFlow

class TripsyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Tiny manual DI: one place that owns the repositories. */
class AppContainer(context: Context) {
    /** False until app/google-services.json is added (see README). */
    val firebaseReady: Boolean = FirebaseApp.getApps(context).isNotEmpty()

    private val db by lazy { FirebaseFirestore.getInstance() }
    val users by lazy { UserRepository(db) }
    val auth by lazy { AuthRepository(FirebaseAuth.getInstance(), users) }
    val trips by lazy { TripRepository(db) }
    val plans by lazy { PlanRepository(db) }
    val social by lazy { SocialRepository(db) }

    val capture by lazy { AutoCaptureSettings(context.applicationContext) }
    val lastSplits by lazy { LastSplitStore(context.applicationContext) }
    val live by lazy { LiveShareSettings(context.applicationContext) }

    /** Set when the app is opened from an invite link; consumed once the user is signed in. */
    val pendingJoinCode = MutableStateFlow<String?>(null)

    /** Set when "Pick people" is tapped on a payment prompt; opens a pre-filled add-expense screen. */
    val pendingCapturedExpense = MutableStateFlow<CapturedExpense?>(null)

    /** Set when an SOS or location alert is tapped; opens that trip's map. */
    val pendingOpenMap = MutableStateFlow<String?>(null)
}

data class CapturedExpense(val tripId: String, val amountPaise: Long, val description: String)

val Context.container: AppContainer get() = (applicationContext as TripsyApp).container
