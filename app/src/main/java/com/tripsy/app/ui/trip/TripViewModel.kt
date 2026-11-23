package com.tripsy.app.ui.trip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tripsy.app.AppContainer
import com.tripsy.app.domain.Categories
import com.tripsy.app.domain.Category
import com.tripsy.app.domain.Duplicates
import com.tripsy.app.domain.Ledger
import com.tripsy.app.domain.PayNext
import com.tripsy.app.domain.ShareCheck
import com.tripsy.app.domain.Transfer
import com.tripsy.app.model.Activity
import com.tripsy.app.model.Expense
import com.tripsy.app.model.Settlement
import com.tripsy.app.model.Trip
import com.tripsy.app.ui.components.firstName
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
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

    /** History line: edits, deletions, joining/leaving a split, locking. */
    data class Log(val activity: Activity) : FeedItem {
        override val id get() = "a_" + activity.id
        override val time get() = activity.createdAt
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
    /** My shares that are waiting for "Yes" or "Not me". */
    val sharesToCheck: List<Expense> = emptyList(),
    /** Expenses that look like the same payment logged twice. */
    val possibleDuplicates: Set<String> = emptySet(),
    /** Whoever is furthest behind: if they pay next, the group stays even. */
    val payNext: PayNext.Suggestion? = null,
    val categories: List<Pair<Category, Long>> = emptyList(),
    /** Each person's own consumption (their shares), for the budget and stats. */
    val spentBy: Map<String, Long> = emptyMap(),
    val expenses: List<Expense> = emptyList(),
    val settlements: List<Settlement> = emptyList(),
    /** First names of anyone (other than me) with SOS on. */
    val sosNames: List<String> = emptyList(),
)

class TripViewModel(private val c: AppContainer, val tripId: String, val uid: String) : ViewModel() {

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    val state: StateFlow<TripUiState> = combine(
        c.trips.observeTrip(tripId),
        c.trips.observeExpenses(tripId),
        c.trips.observeSettlements(tripId),
        // History is a nice-to-have: if it can't load, the rest of the trip still works.
        c.trips.observeActivity(tripId).onStart { emit(emptyList()) }.catch { emit(emptyList()) },
        c.trips.observeLocations(tripId).onStart { emit(emptyList()) }.catch { emit(emptyList()) },
    ) { trip, expenses, settlements, activity, locations ->
        if (trip == null) return@combine TripUiState(loading = false, error = "Trip not found")
        val balances = Ledger.balances(trip.memberIds, expenses, settlements)
        val now = System.currentTimeMillis()
        TripUiState(
            loading = false,
            trip = trip,
            feed = (
                expenses.map { FeedItem.Spend(it) } +
                    settlements.map { FeedItem.Payback(it) } +
                    activity.map { FeedItem.Log(it) }
                ).sortedByDescending { it.time },
            balances = balances,
            transfers = Ledger.settleUp(balances),
            pendingPairs = settlements.filter { !it.confirmed }.map { "${it.from}|${it.to}" }.toSet(),
            totalPaise = expenses.sumOf { it.amountPaise },
            myBalance = balances[uid] ?: 0,
            mySpend = Ledger.spentBy(uid, expenses),
            sharesToCheck = ShareCheck.pending(uid, expenses, now),
            possibleDuplicates = Duplicates.flagged(expenses),
            payNext = PayNext.suggest(balances, trip.presentIds),
            categories = Categories.breakdown(expenses),
            spentBy = trip.memberIds.associateWith { Ledger.spentBy(it, expenses) },
            expenses = expenses,
            settlements = settlements,
            sosNames = locations.filter { it.sos && it.uid != uid }.map { firstName(trip.member(it.uid).name) },
        )
    }
        .catch { emit(TripUiState(loading = false, error = "You don't have access to this trip")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripUiState())

    /** Reactions (expenseId → uid → emoji) and comments (expenseId → list). */
    val social: StateFlow<Pair<Map<String, Map<String, String>>, Map<String, List<com.tripsy.app.model.Comment>>>> = combine(
        c.social.observeReactions(tripId).onStart { emit(emptyMap()) }.catch { emit(emptyMap()) },
        c.social.observeComments(tripId).onStart { emit(emptyMap()) }.catch { emit(emptyMap()) },
    ) { r, cm -> r to cm }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap<String, Map<String, String>>() to emptyMap())

    /** Tapping my current reaction again removes it. */
    fun react(e: Expense, emoji: String) {
        val mine = social.value.first[e.id]?.get(uid)
        c.social.react(tripId, e.id, uid, if (mine == emoji) null else emoji)
    }

    fun comment(e: Expense, text: String) {
        if (text.isNotBlank()) c.social.comment(tripId, e.id, uid, text)
    }

    fun deleteComment(id: String) = c.social.deleteComment(tripId, id)

    private val locked get() = state.value.trip?.locked == true

    private fun guarded(block: () -> Unit) {
        if (locked) {
            messages.tryEmit("The trip is locked, so expenses can't change.")
            return
        }
        try {
            block()
        } catch (e: IllegalArgumentException) {
            messages.tryEmit(e.message ?: "Couldn't do that")
        }
    }

    fun deleteExpense(e: Expense) = guarded { c.trips.deleteExpense(tripId, e, uid) }

    fun confirmShare(e: Expense) = c.trips.confirmShare(tripId, e.id, uid)

    fun confirmAll() = state.value.sharesToCheck.forEach { confirmShare(it) }

    fun joinSplit(e: Expense) = guarded { c.trips.joinSplit(tripId, e, uid) }

    fun leaveSplit(e: Expense) = guarded { c.trips.leaveSplit(tripId, e, uid) }

    fun setAway(away: Boolean) = c.trips.setAway(tripId, uid, away)

    fun setLocked(lock: Boolean) = c.trips.setLocked(tripId, lock, uid)

    fun setBudget(budgetPaise: Long?) = c.trips.setBudget(tripId, budgetPaise, uid)

    /** I paid someone (e.g. via UPI): pending until they confirm they got it. */
    fun markPaid(t: Transfer) = c.trips.recordSettlement(tripId, t.from, t.to, t.amountPaise, confirmed = false)

    /** Someone paid me (UPI or cash): counts immediately since I'm the one who got the money. */
    fun markReceived(t: Transfer) = c.trips.recordSettlement(tripId, t.from, t.to, t.amountPaise, confirmed = true)

    fun confirm(s: Settlement) = c.trips.confirmSettlement(tripId, s.id)

    fun cancel(s: Settlement) = c.trips.deleteSettlement(tripId, s.id)
}
