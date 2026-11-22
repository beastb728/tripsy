package com.tripsy.app.ui.trips

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tripsy.app.AppContainer
import com.tripsy.app.domain.Upi
import com.tripsy.app.model.Trip
import com.tripsy.app.model.UserProfile
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TripsViewModel(private val c: AppContainer, private val uid: String) : ViewModel() {

    /** null while the first load is in progress. */
    val trips: StateFlow<List<Trip>?> = c.trips.observeMyTrips(uid)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val profile: StateFlow<UserProfile?> = c.users.observe(uid)
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var busy by mutableStateOf(false)
        private set

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val openTrip = MutableSharedFlow<String>(extraBufferCapacity = 1)

    init {
        // Opened from an invite link → join as soon as we're signed in.
        viewModelScope.launch {
            c.pendingJoinCode.collect { code ->
                if (code != null) {
                    c.pendingJoinCode.value = null
                    join(code)
                }
            }
        }
    }

    private suspend fun me() = profile.filterNotNull().first().asMember()

    fun create(name: String) = run("Couldn't create trip") {
        val id = c.trips.createTrip(name.ifBlank { "New trip" }, me())
        openTrip.emit(id)
    }

    fun join(code: String) = run("Couldn't join") {
        val id = c.trips.joinByCode(code, me())
        messages.emit("You're in! 🎉")
        openTrip.emit(id)
    }

    fun saveUpiId(raw: String) = run("Couldn't save UPI ID") {
        val upi = raw.trim().takeIf { it.isNotEmpty() }
        if (upi != null && !Upi.isValidVpa(upi)) {
            messages.emit("That doesn't look like a UPI ID (e.g. name@okaxis)")
            return@run
        }
        c.users.setUpiId(uid, upi, trips.value.orEmpty().map { it.id })
        messages.emit(if (upi == null) "UPI ID removed" else "UPI ID saved ✅")
    }

    private fun run(failure: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                messages.emit(e.message ?: failure)
            } finally {
                busy = false
            }
        }
    }
}
