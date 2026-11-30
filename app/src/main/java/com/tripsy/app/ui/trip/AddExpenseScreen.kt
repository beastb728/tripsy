package com.tripsy.app.ui.trip

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tripsy.app.container
import com.tripsy.app.domain.ExpenseDiff
import com.tripsy.app.domain.Ledger
import com.tripsy.app.domain.Money
import com.tripsy.app.model.Member
import com.tripsy.app.model.SplitMode

import com.tripsy.app.ui.components.FaceChip
import com.tripsy.app.ui.components.firstName

private val quickLabels = listOf("🍛 Food", "☕ Chai", "⛽ Fuel", "🏨 Stay", "🚕 Travel", "🎟️ Tickets", "🍺 Drinks", "🛒 Shopping")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddExpenseScreen(
    tripId: String,
    expenseId: String?,
    uid: String,
    onDone: () -> Unit,
    prefillAmountPaise: Long = 0,
    prefillDescription: String? = null,
) {
    val c = LocalContext.current.container
    val vm: AddExpenseViewModel = viewModel(
        key = "add_${tripId}_${expenseId}_$prefillAmountPaise",
        factory = viewModelFactory {
            initializer { AddExpenseViewModel(c, tripId, expenseId, uid, prefillAmountPaise, prefillDescription) }
        },
    )
    val trip by vm.trip.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (expenseId == null) "Add expense" else "Edit expense") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (expenseId != null) {
                        IconButton(onClick = { if (vm.delete()) onDone() }) { Icon(Icons.Default.Delete, "Delete expense") }
                    }
                },
            )
        },
    ) { padding ->
        val t = trip
        if (t == null || !vm.ready) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        val members = t.orderedMembers

        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Amount
                Text(
                    "₹" + vm.amountText.ifEmpty { "0" },
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = if (vm.amountText.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )

                // What was it
                OutlinedTextField(
                    value = vm.description,
                    onValueChange = { vm.description = it.take(60) },
                    placeholder = { Text("What was it? (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    quickLabels.forEach { label -> AssistChip(onClick = { vm.description = label }, label = { Text(label) }) }
                }

                // Who paid
                Text("Paid by", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    members.forEach { m ->
                        FaceChip(
                            member = m,
                            selected = vm.paidBy == m.uid,
                            onClick = { vm.paidBy = m.uid },
                            label = if (m.uid == uid) "You" else firstName(m.name),
                        )
                    }
                }

                // Who it was for
                if (vm.needsSplit) {
                    Text(
                        "⏳ Saved with \"Split later\". Pick who it was for, then save.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Text("Split with", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val present = t.presentIds.toSet()
                    FilterChip(
                        selected = vm.splitAmong == present,
                        onClick = vm::selectPresent,
                        label = { Text(if (present.size == members.size) "Everyone" else "Everyone here") },
                    )
                    val last = vm.lastSplit
                    if (last != null && last != present) {
                        FilterChip(
                            selected = vm.splitAmong == last,
                            onClick = vm::selectLast,
                            label = { Text("Same as last time (${last.size})") },
                        )
                    }
                    FilterChip(selected = false, onClick = vm::clearSplit, label = { Text("Clear") })
                }
                FlowRow {
                    members.forEach { m ->
                        val name = if (m.uid == uid) "You" else firstName(m.name)
                        FaceChip(
                            member = m,
                            selected = m.uid in vm.splitAmong,
                            onClick = { vm.toggle(m.uid) },
                            label = if (m.away) "$name · away" else name,
                        )
                    }
                }
                SplitModePicker(vm)
                when (vm.splitMode) {
                    SplitMode.EQUAL -> SplitSummary(vm.amountPaise, vm.splitAmong)
                    SplitMode.SHARES -> SharesEditor(vm, members, uid)
                    SplitMode.EXACT -> ExactEditor(vm, members, uid)
                }
                vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            // Typing an exact amount opens the system keyboard; hide our pad so the split stays visible.
            if (!WindowInsets.isImeVisible) NumberPad(onKey = { vm.error = null; vm.press(it) })
            Button(
                onClick = { if (vm.save()) onDone() },
                modifier = Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding().height(52.dp),
            ) {
                Text(
                    when {
                        expenseId == null -> "Save"
                        vm.needsSplit -> "Save split"
                        else -> "Save changes"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }

    vm.duplicateOf?.let { dup ->
        val who = trip?.member(dup.paidBy)?.let { if (it.uid == uid) "You" else firstName(it.name) } ?: "Someone"
        AlertDialog(
            onDismissRequest = vm::dismissDuplicate,
            title = { Text("Already added? 🤔") },
            text = {
                Text(
                    "$who added ${ExpenseDiff.label(dup)} a few minutes ago. " +
                        "If it's the same payment, adding it again would count it twice.",
                )
            },
            confirmButton = { TextButton(onClick = { if (vm.save(force = true)) onDone() }) { Text("Add anyway") } },
            dismissButton = { TextButton(onClick = { vm.dismissDuplicate(); onDone() }) { Text("Don't add") } },
        )
    }
}

@Composable
private fun SplitSummary(amountPaise: Long?, split: Set<String>) {
    val text = when {
        split.isEmpty() -> "Tap faces to choose who it was for"
        amountPaise == null || amountPaise <= 0 -> "${split.size} ${if (split.size == 1) "person" else "people"}"
        else -> {
            val shares = Ledger.splitShares(amountPaise, split).values
            val each = shares.max()
            "${Money.format(each)} each · ${split.size} ${if (split.size == 1) "person" else "people"}" +
                if (shares.min() != each) " (paise rounded)" else ""
        }
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SplitModePicker(vm: AddExpenseViewModel) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            SplitMode.EQUAL to "Equally",
            SplitMode.SHARES to "By shares",
            SplitMode.EXACT to "Exact amounts",
        ).forEach { (mode, label) ->
            FilterChip(
                selected = vm.splitMode == mode,
                onClick = { vm.splitMode = mode; vm.error = null },
                label = { Text(label) },
            )
        }
    }
}

private fun displayName(m: Member, uid: String) = if (m.uid == uid) "You" else firstName(m.name)

/** One line per person in the split: name, − n +, and what that works out to. */
@Composable
private fun SharesEditor(vm: AddExpenseViewModel, members: List<Member>, uid: String) {
    val inSplit = members.filter { it.uid in vm.splitAmong }
    if (inSplit.isEmpty()) {
        SplitSummary(vm.amountPaise, vm.splitAmong)
        return
    }
    val preview = vm.preview
    Text(
        "Someone had twice as much? Give them 2 shares.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    inSplit.forEach { m ->
        val w = vm.weightOf(m.uid)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(displayName(m, uid), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { vm.changeWeight(m.uid, -1) }, enabled = w > 1) { Text("−", fontSize = 20.sp) }
            Text("$w×", fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.width(36.dp))
            TextButton(
                onClick = { vm.changeWeight(m.uid, +1) },
                enabled = w < AddExpenseViewModel.MAX_WEIGHT,
            ) { Text("+", fontSize = 20.sp) }
            Text(
                preview?.get(m.uid)?.let { Money.format(it) } ?: "—",
                textAlign = TextAlign.End,
                modifier = Modifier.width(88.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One amount field per person in the split, with a running "left to assign". */
@Composable
private fun ExactEditor(vm: AddExpenseViewModel, members: List<Member>, uid: String) {
    val inSplit = members.filter { it.uid in vm.splitAmong }
    if (inSplit.isEmpty()) {
        SplitSummary(vm.amountPaise, vm.splitAmong)
        return
    }
    inSplit.forEach { m ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(displayName(m, uid), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            OutlinedTextField(
                value = vm.exactText[m.uid].orEmpty(),
                onValueChange = { vm.setExact(m.uid, it) },
                prefix = { Text("₹") },
                placeholder = { Text("0") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                modifier = Modifier.width(140.dp),
            )
        }
    }
    val left = vm.exactLeft
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            when {
                vm.amountPaise == null -> "Enter the total first"
                left == null -> "One of the amounts isn't a valid number"
                left == 0L -> "Adds up ✓"
                left > 0 -> "${Money.format(left)} left to assign"
                else -> "${Money.format(-left)} over the total"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                left == 0L -> MaterialTheme.colorScheme.primary
                left != null && left < 0 -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.weight(1f),
        )
        if (left != null && left > 0) {
            TextButton(onClick = vm::fillRestEqually) { Text("Split the rest equally") }
        }
    }
}

@Composable
private fun NumberPad(onKey: (Char) -> Unit) {
    val rows = listOf("123", "456", "789", ".0<")
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { key ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clickable { onKey(key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (key == '<') "⌫" else key.toString(),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}
