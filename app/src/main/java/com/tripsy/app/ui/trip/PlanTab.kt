package com.tripsy.app.ui.trip

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tripsy.app.AppContainer
import com.tripsy.app.domain.Itinerary
import com.tripsy.app.domain.Money
import com.tripsy.app.domain.Packing
import com.tripsy.app.domain.Polls
import com.tripsy.app.model.Booking
import com.tripsy.app.model.PackItem
import com.tripsy.app.model.PlanItem
import com.tripsy.app.model.Poll
import com.tripsy.app.model.Trip
import com.tripsy.app.ui.components.firstName
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

data class PlanUiState(
    val polls: List<Poll> = emptyList(),
    val itinerary: List<PlanItem> = emptyList(),
    val packing: List<PackItem> = emptyList(),
    val bookings: List<Booking> = emptyList(),
)

class PlanViewModel(private val c: AppContainer, private val tripId: String, private val uid: String) : ViewModel() {
    private fun <T> safe(f: kotlinx.coroutines.flow.Flow<List<T>>) = f.onStart { emit(emptyList()) }.catch { emit(emptyList()) }

    val state: StateFlow<PlanUiState> = combine(
        safe(c.plans.observePolls(tripId)),
        safe(c.plans.observeItinerary(tripId)),
        safe(c.plans.observePacking(tripId)),
        safe(c.plans.observeBookings(tripId)),
    ) { polls, itinerary, packing, bookings -> PlanUiState(polls, itinerary, packing, bookings) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanUiState())

    fun createPoll(question: String, options: List<String>) = c.plans.createPoll(tripId, question, Polls.cleanOptions(options), uid)
    fun vote(p: Poll, option: Int) = c.plans.vote(tripId, p.id, uid, if (p.votes[uid] == option) null else option)
    fun closePoll(p: Poll) = c.plans.closePoll(tripId, p.id, !p.closed)
    fun deletePoll(p: Poll) = c.plans.deletePoll(tripId, p.id)

    fun addStop(day: String, time: String, title: String, estimate: Long?) = c.plans.addPlanItem(tripId, day, time, title, estimate, uid)
    fun deleteStop(i: PlanItem) = c.plans.deletePlanItem(tripId, i.id)

    fun addPackItem(text: String) = c.plans.addPackItem(tripId, text)
    fun toggleBringing(i: PackItem) = c.plans.setBringer(tripId, i.id, if (i.bringer == uid) null else uid)
    fun togglePacked(i: PackItem) = c.plans.setPacked(tripId, i.id, !i.done)
    fun deletePackItem(i: PackItem) = c.plans.deletePackItem(tripId, i.id)

    fun addBooking(title: String, ref: String, notes: String) = c.plans.addBooking(tripId, title, ref, notes, uid)
    fun deleteBooking(b: Booking) = c.plans.deleteBooking(tripId, b.id)
}

enum class PlanDialog { POLL, STOP, BOOKING }

private val pad = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)

fun LazyListScope.planItems(
    state: PlanUiState,
    trip: Trip,
    uid: String,
    vm: PlanViewModel,
    onOpen: (PlanDialog) -> Unit,
) {
    // ---- Polls ----
    item(key = "polls_title") { SectionHeader("🗳️ Polls", "New poll") { onOpen(PlanDialog.POLL) } }
    if (state.polls.isEmpty()) {
        item(key = "polls_none") { Hint("Can't decide where to eat? Start a poll and let the group vote.") }
    }
    items(state.polls, key = { "poll_" + it.id }) { p -> Box(pad) { PollCard(p, trip, uid, vm) } }

    // ---- Itinerary ----
    item(key = "iti_title") { SectionHeader("🗓️ Itinerary", "Add stop") { onOpen(PlanDialog.STOP) } }
    val days = Itinerary.byDay(state.itinerary)
    if (days.isEmpty()) {
        item(key = "iti_none") { Hint("Add the plan day by day: places, times and rough costs.") }
    } else {
        val total = Itinerary.totalEstimate(state.itinerary)
        if (total > 0) {
            item(key = "iti_total") {
                Hint("Estimated: ${Money.format(total)} total · ${Money.format(total / trip.memberIds.size.coerceAtLeast(1))} per person")
            }
        }
    }
    for ((day, stops) in days) {
        item(key = "day_$day") {
            Text(day, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = pad.padding(top = 4.dp))
        }
        items(stops, key = { "stop_" + it.id }) { s -> StopRow(s, onDelete = { vm.deleteStop(s) }) }
    }

    // ---- Packing ----
    item(key = "pack_title") {
        val p = Packing.progress(state.packing)
        SectionHeader("🎒 Packing list" + if (p.total > 0) " · ${p.done}/${p.total} packed" else "", null) {}
    }
    item(key = "pack_add") { AddPackRow(onAdd = vm::addPackItem) }
    items(Packing.sorted(state.packing), key = { "pack_" + it.id }) { i -> PackRow(i, trip, uid, vm) }

    // ---- Bookings ----
    item(key = "book_title") { SectionHeader("🎫 Booking vault", "Add") { onOpen(PlanDialog.BOOKING) } }
    if (state.bookings.isEmpty()) {
        item(key = "book_none") { Hint("Keep PNRs, hotel confirmations and ticket numbers in one place. Tap one to copy it.") }
    }
    items(state.bookings, key = { "book_" + it.id }) { b -> BookingRow(b, trip, onDelete = { vm.deleteBooking(b) }) }
}

@Composable
private fun SectionHeader(title: String, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text("+ $action") }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = pad)
}

@Composable
private fun PollCard(p: Poll, trip: Trip, uid: String, vm: PlanViewModel) {
    val tally = Polls.tally(p)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.question, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (p.closed) Text("Closed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            p.options.forEachIndexed { i, option ->
                val mine = p.votes[uid] == i
                val count = tally.counts.getOrElse(i) { 0 }
                val fraction = if (tally.total == 0) 0f else count.toFloat() / tally.total
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = !p.closed) { vm.vote(p, i) },
                ) {
                    Box(
                        Modifier.matchParentSizeFraction(fraction)
                            .background(if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer),
                    )
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (if (mine) "✓ " else "") + option + if (i in tally.leaders && p.closed) " 🏆" else "",
                            fontWeight = if (mine) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text("$count", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            val voters = p.votes.keys.filter { it in trip.memberIds }
            Text(
                "${voters.size} of ${trip.memberIds.size} voted" +
                    if (!p.closed) " · tap an option to vote, tap again to unvote" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (p.createdBy == uid) {
                Row {
                    TextButton(onClick = { vm.closePoll(p) }) { Text(if (p.closed) "Reopen" else "Close poll") }
                    TextButton(onClick = { vm.deletePoll(p) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

/** Width-fraction fill behind a poll option (a simple bar chart). */
private fun Modifier.matchParentSizeFraction(fraction: Float): Modifier =
    this.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(44.dp)

@Composable
private fun StopRow(s: PlanItem, onDelete: () -> Unit) {
    Row(pad, verticalAlignment = Alignment.CenterVertically) {
        Text(s.time.ifBlank { "·" }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(72.dp), maxLines = 1)
        Text(s.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        s.estimatePaise?.let { Text(Money.format(it), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold) }
        IconButton(onClick = onDelete) { Icon(Icons.Default.Close, "Remove ${s.title}") }
    }
}

@Composable
private fun AddPackRow(onAdd: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    fun submit() {
        if (text.isNotBlank()) onAdd(text)
        text = ""
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(60) },
        placeholder = { Text("Add an item: speaker, sunscreen, charger…") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        trailingIcon = { if (text.isNotBlank()) TextButton(onClick = ::submit) { Text("Add") } },
        modifier = pad.fillMaxWidth(),
    )
}

@Composable
private fun PackRow(i: PackItem, trip: Trip, uid: String, vm: PlanViewModel) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = i.done, onCheckedChange = { vm.togglePacked(i) })
        Column(Modifier.weight(1f)) {
            Text(i.text, color = if (i.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            Text(
                when (i.bringer) {
                    null -> "Nobody yet"
                    uid -> "You're bringing it"
                    else -> "${firstName(trip.member(i.bringer).name)} is bringing it"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (i.bringer == null && !i.done) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (i.bringer == null || i.bringer == uid) {
            TextButton(onClick = { vm.toggleBringing(i) }) { Text(if (i.bringer == uid) "Not me" else "I'll bring it") }
        }
        IconButton(onClick = { vm.deletePackItem(i) }) { Icon(Icons.Default.Close, "Remove ${i.text}") }
    }
}

@Composable
private fun BookingRow(b: Booking, trip: Trip, onDelete: () -> Unit) {
    val context = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(),
        modifier = pad.fillMaxWidth().clickable(enabled = b.reference.isNotBlank()) { copy(context, b.reference) },
    ) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(b.title, fontWeight = FontWeight.SemiBold)
                if (b.reference.isNotBlank()) Text(b.reference, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (b.notes.isNotBlank()) Text(b.notes, style = MaterialTheme.typography.bodySmall)
                Text(
                    "Added by ${firstName(trip.member(b.createdBy).name)}" + if (b.reference.isNotBlank()) " · tap to copy" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Close, "Remove ${b.title}") }
        }
    }
}

private fun copy(context: Context, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Booking reference", text))
    Toast.makeText(context, "Copied $text", Toast.LENGTH_SHORT).show()
}

// ---------------- Dialogs ----------------

@Composable
fun PlanDialogs(dialog: PlanDialog?, vm: PlanViewModel, onDismiss: () -> Unit) {
    when (dialog) {
        PlanDialog.POLL -> NewPollDialog(onDismiss) { q, opts -> vm.createPoll(q, opts); onDismiss() }
        PlanDialog.STOP -> NewStopDialog(onDismiss) { d, t, title, est -> vm.addStop(d, t, title, est); onDismiss() }
        PlanDialog.BOOKING -> NewBookingDialog(onDismiss) { t, r, n -> vm.addBooking(t, r, n); onDismiss() }
        null -> Unit
    }
}

@Composable
private fun autoFocus(): FocusRequester {
    val f = remember { FocusRequester() }
    LaunchedEffect(Unit) { f.requestFocus() }
    return f
}

@Composable
private fun NewPollDialog(onDismiss: () -> Unit, onCreate: (String, List<String>) -> Unit) {
    var question by rememberSaveable { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }
    val focus = autoFocus()
    val clean = Polls.cleanOptions(options)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New poll") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = question, onValueChange = { question = it.take(100) },
                    label = { Text("Question") }, placeholder = { Text("Where for dinner?") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.focusRequester(focus),
                )
                options.forEachIndexed { i, o ->
                    OutlinedTextField(
                        value = o, onValueChange = { options[i] = it.take(60) },
                        placeholder = { Text("Option ${i + 1}") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                }
                if (options.size < 6) TextButton(onClick = { options += "" }) { Text("+ Add option") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(question, options) }, enabled = question.isNotBlank() && clean.size >= 2) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NewStopDialog(onDismiss: () -> Unit, onAdd: (String, String, String, Long?) -> Unit) {
    var day by rememberSaveable { mutableStateOf("Day 1") }
    var time by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf("") }
    val focus = autoFocus()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to itinerary") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it.take(80) }, label = { Text("What") },
                    placeholder = { Text("Fort Aguada sunset") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.focusRequester(focus),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = day, onValueChange = { day = it.take(20) }, label = { Text("Day") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = time, onValueChange = { time = it.take(10) }, label = { Text("Time") }, placeholder = { Text("6 pm") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(
                    value = cost, onValueChange = { cost = it.filter { c -> c.isDigit() || c == '.' }.take(9) },
                    label = { Text("Rough cost for the group (optional)") }, prefix = { Text("₹") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(day, time, title, Money.parseToPaise(cost)) }, enabled = title.isNotBlank()) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NewBookingDialog(onDismiss: () -> Unit, onAdd: (String, String, String) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var ref by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    val focus = autoFocus()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a booking") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it.take(60) }, label = { Text("What") },
                    placeholder = { Text("Train to Goa") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.focusRequester(focus),
                )
                OutlinedTextField(
                    value = ref, onValueChange = { ref = it.take(40) }, label = { Text("PNR / confirmation no.") },
                    singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it.take(200) }, label = { Text("Notes (optional)") },
                    placeholder = { Text("Coach B2, seats 33–38, departs 06:10") },
                )
                Text("Visible to everyone in the trip. Don't store passwords or card numbers here.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(title, ref, notes) }, enabled = title.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
