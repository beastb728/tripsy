package com.tripsy.app.ui.trip

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tripsy.app.AppContainer
import com.tripsy.app.domain.Duplicates
import com.tripsy.app.domain.ExpenseDiff
import com.tripsy.app.domain.Money
import com.tripsy.app.model.Expense
import com.tripsy.app.ui.components.firstName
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

    /** The expense being edited, as it was before this edit (for the history log). */
    private var existing: Expense? = null

    /** Other expenses in the trip, for the duplicate check. */
    private val expenses: StateFlow<List<Expense>> = c.trips.observeExpenses(tripId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Who you split with last time in this trip (remembered on this phone). */
    var lastSplit by mutableStateOf<Set<String>?>(null)
        private set

    /** Editing a payment that was saved with "Split later". */
    var needsSplit by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            val t = trip.filterNotNull().first()
            existing = expenseId?.let { runCatching { c.trips.getExpense(tripId, it) }.getOrNull() }
            val existing = existing
            lastSplit = c.lastSplits.get(tripId)?.filter { it in t.memberIds }?.toSet()?.takeIf { it.isNotEmpty() }
            if (existing != null) {
                amountText = Money.toDecimalString(existing.amountPaise).removeSuffix(".00")
                description = existing.description
                paidBy = existing.paidBy
                needsSplit = existing.needsSplit
                // A "split later" payment starts from the usual group rather than the placeholder.
                splitAmong = if (existing.needsSplit) (lastSplit ?: t.presentIds.toSet()) else existing.splitAmong.toSet()
            } else {
                // Default: the same group as last time, else everyone who isn't away.
                splitAmong = lastSplit ?: t.presentIds.toSet()
                if (prefillAmountPaise > 0) amountText = Money.toDecimalString(prefillAmountPaise).removeSuffix(".00")
                prefillDescription?.let { description = it }
            }
            ready = true
        }
    }

    fun selectPresent() {
        splitAmong = trip.value?.presentIds?.toSet().orEmpty()
    }

    fun selectLast() {
        lastSplit?.let { splitAmong = it }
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

    fun clearSplit() {
        splitAmong = emptySet()
    }

    /** An existing expense that looks like the one being added; the screen asks before saving. */
    var duplicateOf by mutableStateOf<Expense?>(null)
        private set

    /** Returns true when saved. With [force], skips the duplicate check ("Add anyway"). */
    fun save(force: Boolean = false): Boolean {
        val amount = amountPaise
        val t = trip.value
        when {
            t?.locked == true -> { error = "This trip is locked, so expenses can't change."; return false }
            amount == null || amount <= 0 -> { error = "Enter an amount"; return false }
            splitAmong.isEmpty() -> { error = "Pick who to split with"; return false }
        }
        if (expenseId == null && !force) {
            Duplicates.likelyDuplicateOf(amount!!, System.currentTimeMillis(), expenses.value)?.let {
                duplicateOf = it
                return false
            }
        }
        duplicateOf = null
        // Keep split order stable (join order) so it reads nicely everywhere.
        val ordered = t?.memberIds?.filter { it in splitAmong } ?: splitAmong.toList()
        c.trips.saveExpense(tripId, expenseId, description, amount!!, paidBy, ordered, uid)
        existing?.let { old ->
            // Real first names, since everyone in the trip reads the history.
            ExpenseDiff.describe(old, amount, paidBy, ordered, description) { id -> firstName(t?.member(id)?.name ?: "Friend") }
                ?.let { c.trips.logActivity(tripId, uid, it) }
        }
        c.lastSplits.set(tripId, ordered)
        return true
    }

    fun dismissDuplicate() {
        duplicateOf = null
    }

    fun delete(): Boolean {
        if (trip.value?.locked == true) { error = "This trip is locked, so expenses can't change."; return false }
        existing?.let { c.trips.deleteExpense(tripId, it, uid) }
        return true
    }
}
