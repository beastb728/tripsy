package com.tripsy.app.ui.trip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tripsy.app.AppContainer
import com.tripsy.app.domain.Ledger
import com.tripsy.app.domain.Transfer
import com.tripsy.app.model.Expense
import com.tripsy.app.model.Settlement
import com.tripsy.app.model.Trip
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

sealed interface FeedItem {
    val id: String
    val time: Long

    data class Spend(val expense: Expense) : FeedItem {
        override val id get() = "e_" + expense.id
        override val time get() = expense.createdAt
    }

    data class Payback(val settlement: Settlement) : FeedItem {
        override val id get() = "s_" + settlement.id
        override val time get() = settlement.createdAt
    }
}

data class TripUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val trip: Trip? = null,
    val feed: List<FeedItem> = emptyList(),
    val balances: Map<String, Long> = emptyMap(),
    val transfers: List<Transfer> = emptyList(),
    /** "from|to" pairs where a payment was marked but not yet confirmed by the receiver. */
    val pendingPairs: Set<String> = emptySet(),
    val totalPaise: Long = 0,
    val myBalance: Long = 0,
    val mySpend: Long = 0,
)

class TripViewModel(private val c: AppContainer, val tripId: String, val uid: String) : ViewModel() {

    val state: StateFlow<TripUiState> = combine(
        c.trips.observeTrip(tripId),
        c.trips.observeExpenses(tripId),
        c.trips.observeSettlements(tripId),
    ) { trip, expenses, settlements ->
        if (trip == null) return@combine TripUiState(loading = false, error = "Trip not found")
        val balances = Ledger.balances(trip.memberIds, expenses, settlements)
        TripUiState(
            loading = false,
            trip = trip,
            feed = (expenses.map { FeedItem.Spend(it) } + settlements.map { FeedItem.Payback(it) })
                .sortedByDescending { it.time },
            balances = balances,
            transfers = Ledger.settleUp(balances),
            pendingPairs = settlements.filter { !it.confirmed }.map { "${it.from}|${it.to}" }.toSet(),
            totalPaise = expenses.sumOf { it.amountPaise },
            myBalance = balances[uid] ?: 0,
            mySpend = Ledger.spentBy(uid, expenses),
        )
    }
        .catch { emit(TripUiState(loading = false, error = "You don't have access to this trip")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripUiState())

    fun deleteExpense(id: String) = c.trips.deleteExpense(tripId, id)

    fun setAway(away: Boolean) = c.trips.setAway(tripId, uid, away)

    /** I paid someone (e.g. via UPI): pending until they confirm they got it. */
    fun markPaid(t: Transfer) = c.trips.recordSettlement(tripId, t.from, t.to, t.amountPaise, confirmed = false)

    /** Someone paid me (UPI or cash): counts immediately since I'm the one who got the money. */
    fun markReceived(t: Transfer) = c.trips.recordSettlement(tripId, t.from, t.to, t.amountPaise, confirmed = true)

    fun confirm(s: Settlement) = c.trips.confirmSettlement(tripId, s.id)

    fun cancel(s: Settlement) = c.trips.deleteSettlement(tripId, s.id)
}
