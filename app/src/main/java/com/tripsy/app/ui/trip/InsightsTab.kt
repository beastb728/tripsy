package com.tripsy.app.ui.trip

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.tripsy.app.domain.Money
import com.tripsy.app.model.Trip
import com.tripsy.app.ui.components.Avatar
import com.tripsy.app.ui.components.firstName
import com.tripsy.app.ui.theme.LocalMoneyColors
import java.io.File

fun LazyListScope.insightsItems(
    state: TripUiState,
    trip: Trip,
    uid: String,
    onEditBudget: () -> Unit,
    onExport: () -> Unit,
    onWrapped: () -> Unit,
) {
    val pad = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
    item(key = "wrapped") {
        androidx.compose.material3.Button(onClick = onWrapped, modifier = pad.fillMaxWidth().padding(top = 8.dp)) {
            Text("🎁 See your Trip Wrapped")
        }
    }
    item(key = "budget") { Box(pad.padding(top = 8.dp)) { BudgetCard(state, trip, uid, onEdit = onEditBudget) } }

    item(key = "cat_title") { Box(pad) { SectionTitle("Where the money went") } }
    if (state.categories.isEmpty()) {
        item(key = "cat_none") { Text("Nothing spent yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = pad) }
    }
    val maxCat = state.categories.maxOfOrNull { it.second } ?: 1L
    items(state.categories, key = { "cat_" + it.first.name }) { (cat, paise) ->
        Box(pad) {
            BarRow(label = "${cat.emoji} ${cat.label}", amountPaise = paise, fraction = paise.toFloat() / maxCat, total = state.totalPaise)
        }
    }

    item(key = "people_title") { Box(pad) { SectionTitle("Spent per person (their share)") } }
    val maxPerson = state.spentBy.values.maxOrNull()?.takeIf { it > 0 } ?: 1L
    items(trip.orderedMembers, key = { "p_" + it.uid }) { m ->
        val spent = state.spentBy[m.uid] ?: 0L
        Row(pad, verticalAlignment = Alignment.CenterVertically) {
            Avatar(m, size = 28.dp)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                BarRow(
                    label = if (m.uid == uid) "You" else firstName(m.name),
                    amountPaise = spent,
                    fraction = spent.toFloat() / maxPerson,
                    total = null,
                )
            }
        }
    }

    // Column, not Box: the switch row and "Preview now" stack instead of overlapping.
    item(key = "recap") { Column(pad) { RecapSwitch() } }

    item(key = "export") {
        OutlinedButton(onClick = onExport, modifier = pad.fillMaxWidth().padding(top = 8.dp)) {
            Text("📤 Export trip as spreadsheet (CSV)")
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
}

/** "🍛 Food ███████░░ ₹1,200 · 34%" */
@Composable
private fun BarRow(label: String, amountPaise: Long, fraction: Float, total: Long?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val pct = if (total != null && total > 0) " · ${(amountPaise * 100 / total)}%" else ""
            Text(Money.format(amountPaise) + pct, fontWeight = FontWeight.SemiBold)
        }
        Box(
            Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun BudgetCard(state: TripUiState, trip: Trip, uid: String, onEdit: () -> Unit) {
    val money = LocalMoneyColors.current
    val budget = trip.budgetPaise
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🎯 Budget", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (!trip.locked) TextButton(onClick = onEdit) { Text(if (budget == null) "Set budget" else "Change") }
            }
            if (budget == null) {
                Text(
                    "Agree on a per-person budget and Tripsy shows everyone how close they are.",
                    style = MaterialTheme.typography.bodySmall,
                )
                return@Column
            }
            val mine = state.spentBy[uid] ?: 0L
            val fraction = mine.toFloat() / budget
            val color = when {
                fraction >= 1f -> money.negative
                fraction >= 0.8f -> MaterialTheme.colorScheme.secondary
                else -> MaterialTheme.colorScheme.primary
            }
            Text(
                "You've used ${Money.format(mine)} of ${Money.format(budget)} (${(fraction * 100).toInt()}%)",
                style = MaterialTheme.typography.bodyMedium,
            )
            LinearProgressIndicator(
                progress = { fraction.coerceIn(0f, 1f) },
                color = color,
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
            )
            Text(
                when {
                    fraction >= 1f -> "Over budget by ${Money.format(mine - budget)} 😬"
                    fraction >= 0.8f -> "Heads up: only ${Money.format(budget - mine)} left"
                    else -> "${Money.format(budget - mine)} left"
                },
                style = MaterialTheme.typography.bodySmall,
                color = color,
                fontWeight = FontWeight.SemiBold,
            )
            val over = trip.orderedMembers.filter { it.uid != uid && (state.spentBy[it.uid] ?: 0) > budget }
            if (over.isNotEmpty()) {
                Text(
                    "Over budget: " + over.joinToString { firstName(it.name) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun BudgetDialog(current: Long?, onDismiss: () -> Unit, onSave: (Long?) -> Unit) {
    var text by remember { mutableStateOf(current?.let { Money.toDecimalString(it).removeSuffix(".00") }.orEmpty()) }
    val parsed = Money.parseToPaise(text)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Budget per person") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() || c == '.' }.take(9) },
                    prefix = { Text("₹") },
                    placeholder = { Text("5000") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.focusRequester(focus),
                )
                Text("Everyone in the trip sees it, and the change shows in the feed.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(parsed) }, enabled = parsed != null && parsed > 0) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onSave(null) }) { Text("Remove") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

internal fun shareCsv(context: Context, trip: Trip, csv: String) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val safeName = trip.name.replace(Regex("""[^A-Za-z0-9 _-]"""), "").trim().ifEmpty { "trip" }
    val file = File(dir, "$safeName.csv").apply { writeText(csv) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "${trip.name}: Tripsy expenses")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Export ${trip.name}"))
}


/** Opt-in 9 PM summary on this phone. */
@Composable
private fun RecapSwitch() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(com.tripsy.app.recap.NightlyRecap.isOn(context)) }
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("🌙 Nightly recap", fontWeight = FontWeight.SemiBold)
            Text(
                "At 9 PM: what the group spent today, who paid most, chai count.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        androidx.compose.material3.Switch(checked = on, onCheckedChange = {
            on = it
            com.tripsy.app.recap.NightlyRecap.setOn(context, it)
            if (it && android.os.Build.VERSION.SDK_INT >= 33) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        })
    }
    if (on) {
        TextButton(onClick = { com.tripsy.app.recap.NightlyRecap.runNow(context) }) { Text("Preview now") }
    }
}
