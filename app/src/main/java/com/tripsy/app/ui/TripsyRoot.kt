package com.tripsy.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tripsy.app.container
import com.tripsy.app.ui.map.MapScreen
import com.tripsy.app.ui.signin.SignInScreen
import com.tripsy.app.ui.trip.AddExpenseScreen
import com.tripsy.app.ui.trip.TripScreen
import com.tripsy.app.ui.trips.TripsScreen
import kotlinx.coroutines.flow.map

@Composable
fun TripsyRoot() {
    val container = LocalContext.current.container
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!container.firebaseReady) {
            FirebaseSetupScreen()
            return@Surface
        }
        val uidFlow = remember { container.auth.user.map { it?.uid } }
        val uid by uidFlow.collectAsStateWithLifecycle(initialValue = container.auth.currentUid)
        val signedInUid = uid
        if (signedInUid == null) SignInScreen() else AppNavHost(signedInUid)
    }
}

@Composable
private fun AppNavHost(uid: String) {
    val nav = rememberNavController()
    val container = LocalContext.current.container
    val captured by container.pendingCapturedExpense.collectAsStateWithLifecycle()
    // "Pick people" on a payment prompt → trip → pre-filled add-expense screen.
    LaunchedEffect(captured) {
        val p = captured ?: return@LaunchedEffect
        container.pendingCapturedExpense.value = null
        nav.navigate("trip/${p.tripId}") { popUpTo("trips") }
        nav.navigate("trip/${p.tripId}/expense?amount=${p.amountPaise}&desc=${Uri.encode(p.description)}")
    }
    val openMap by container.pendingOpenMap.collectAsStateWithLifecycle()
    // Tapping an SOS / location alert → that trip's map.
    LaunchedEffect(openMap) {
        val tripId = openMap ?: return@LaunchedEffect
        container.pendingOpenMap.value = null
        nav.navigate("trip/$tripId") { popUpTo("trips") }
        nav.navigate("trip/$tripId/map")
    }
    NavHost(navController = nav, startDestination = "trips") {
        composable("trips") {
            TripsScreen(uid = uid, onOpenTrip = { nav.navigate("trip/$it") })
        }
        composable("trip/{tripId}", arguments = listOf(navArgument("tripId") { type = NavType.StringType })) { entry ->
            val tripId = entry.arguments!!.getString("tripId")!!
            TripScreen(
                tripId = tripId,
                uid = uid,
                onBack = { nav.popBackStack() },
                onOpenMap = { nav.navigate("trip/$tripId/map") },
                onOpenWrapped = { nav.navigate("trip/$tripId/wrapped") },
                onAddExpense = { expenseId ->
                    nav.navigate("trip/$tripId/expense" + (expenseId?.let { "?expenseId=$it" } ?: ""))
                },
            )
        }
        composable("trip/{tripId}/wrapped", arguments = listOf(navArgument("tripId") { type = NavType.StringType })) { entry ->
            com.tripsy.app.ui.wrapped.WrappedScreen(tripId = entry.arguments!!.getString("tripId")!!, uid = uid, onBack = { nav.popBackStack() })
        }
        composable("trip/{tripId}/map", arguments = listOf(navArgument("tripId") { type = NavType.StringType })) { entry ->
            MapScreen(tripId = entry.arguments!!.getString("tripId")!!, uid = uid, onBack = { nav.popBackStack() })
        }
        composable(
            "trip/{tripId}/expense?expenseId={expenseId}&amount={amount}&desc={desc}",
            arguments = listOf(
                navArgument("tripId") { type = NavType.StringType },
                navArgument("expenseId") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("amount") { type = NavType.LongType; defaultValue = 0L },
                navArgument("desc") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            AddExpenseScreen(
                tripId = entry.arguments!!.getString("tripId")!!,
                expenseId = entry.arguments?.getString("expenseId"),
                prefillAmountPaise = entry.arguments?.getLong("amount") ?: 0L,
                prefillDescription = entry.arguments?.getString("desc"),
                uid = uid,
                onDone = { nav.popBackStack() },
            )
        }
    }
}

/** Shown when the APK was built without app/google-services.json. */
@Composable
private fun FirebaseSetupScreen() {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, androidx.compose.ui.Alignment.CenterVertically),
    ) {
        Text("Almost there 🛠️", style = MaterialTheme.typography.headlineSmall)
        Text(
            "This build has no Firebase config. Follow the steps in README.md to create a free Firebase " +
                "project, put google-services.json in the app/ folder, and rebuild.",
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}
