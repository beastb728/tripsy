package com.tripsy.app.ui.trip

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tripsy.app.AppContainer
import com.tripsy.app.domain.Money
import com.tripsy.app.model.Trip
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AddExpenseViewModel(
    private val c: AppContainer,
    private val tripId: String,
    val expenseId: String?,
    private val uid: String,
    /** From an auto-captured UPI payment. */
    private val prefillAmountPaise: Long = 0,
    private val prefillDescription: String? = null,
) : ViewModel() {

    val trip: StateFlow<Trip?> = c.trips.observeTrip(tripId)
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var amountText by mutableStateOf("")
        private set
    var description by mutableStateOf("")
    var paidBy by mutableStateOf(uid)
    var splitAmong by mutableStateOf<Set<String>>(emptySet())
        private set
    var ready by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    val amountPaise: Long? get() = Money.parseToPaise(amountText)

    init {
        viewModelScope.launch {
            val t = trip.filterNotNull().first()
            val existing = expenseId?.let { runCatching { c.trips.getExpense(tripId, it) }.getOrNull() }
            if (existing != null) {
                amountText = Money.toDecimalString(existing.amountPaise).removeSuffix(".00")
                description = existing.description
                paidBy = existing.paidBy
                splitAmong = existing.splitAmong.toSet()
            } else {
                // Default: split with everyone. Tap faces to remove people who weren't there.
                splitAmong = t.memberIds.toSet()
                if (prefillAmountPaise > 0) amountText = Money.toDecimalString(prefillAmountPaise).removeSuffix(".00")
                prefillDescription?.let { description = it }
            }
            ready = true
        }
    }

    /** Number pad input: digits, one decimal point, max 2 decimals, max ₹99,99,999. */
    fun press(key: Char) {
        val cur = amountText
        amountText = when (key) {
            '<' -> cur.dropLast(1)
            '.' -> when {
                '.' in cur -> cur
                cur.isEmpty() -> "0."
                else -> "$cur."
            }
            in '0'..'9' -> when {
                '.' in cur && cur.substringAfter('.').length >= 2 -> cur
                '.' !in cur && cur.length >= 7 -> cur
                cur == "0" -> key.toString()
                else -> cur + key
            }
            else -> cur
        }
    }

    fun toggle(memberUid: String) {
        splitAmong = if (memberUid in splitAmong) splitAmong - memberUid else splitAmong + memberUid
    }

    fun selectAll(all: Boolean) {
        splitAmong = if (all) trip.value?.memberIds?.toSet().orEmpty() else emptySet()
    }

    /** Returns true when saved. */
    fun save(): Boolean {
        val amount = amountPaise
        when {
            amount == null || amount <= 0 -> { error = "Enter an amount"; return false }
            splitAmong.isEmpty() -> { error = "Pick who to split with"; return false }
        }
        // Keep split order stable (join order) so it reads nicely everywhere.
        val ordered = trip.value?.memberIds?.filter { it in splitAmong } ?: splitAmong.toList()
        c.trips.saveExpense(tripId, expenseId, description, amount!!, paidBy, ordered, uid)
        return true
    }

    fun delete() {
        expenseId?.let { c.trips.deleteExpense(tripId, it) }
    }
}
