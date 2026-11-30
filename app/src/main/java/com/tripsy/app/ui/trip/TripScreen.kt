package com.tripsy.app.ui.trip

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import com.tripsy.app.domain.CsvExport
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import com.tripsy.app.model.Activity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tripsy.app.container
import com.tripsy.app.domain.Ledger
import com.tripsy.app.domain.Money
import com.tripsy.app.model.SplitMode
import com.tripsy.app.domain.Transfer
import com.tripsy.app.domain.Upi
import com.tripsy.app.model.Expense
import com.tripsy.app.model.Settlement
import com.tripsy.app.model.Trip
import com.tripsy.app.ui.components.Avatar
import com.tripsy.app.ui.components.firstName
import com.tripsy.app.ui.theme.LocalMoneyColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TripScreen(
    tripId: String,
    uid: String,
    onBack: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenWrapped: () -> Unit,
    onAddExpense: (expenseId: String?) -> Unit,
) {
    val c = LocalContext.current.container
    val vm: TripViewModel = viewModel(key = "trip_$tripId", factory = viewModelFactory { initializer { TripViewModel(c, tripId, uid) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val social by vm.social.collectAsStateWithLifecycle()
    val planVm: PlanViewModel = viewModel(key = "plan_$tripId", factory = viewModelFactory { initializer { PlanViewModel(c, tripId, uid) } })
    val plan by planVm.state.collectAsStateWithLifecycle()
    var planDialog by remember { mutableStateOf<PlanDialog?>(null) }
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(0) }
    var showInvite by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Expense?>(null) }
    var editBudget by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    // Switching tabs keeps the tab bar where it is if the header has already scrolled away.
    fun switchTab(i: Int) {
        tab = i
        if (listState.firstVisibleItemIndex > 3) scope.launch { listState.scrollToItem(3) }
    }

    // UPI: after returning from GPay/PhonePe we can't reliably read whether it succeeded, so we ask.
    var askedAbout by remember { mutableStateOf<Transfer?>(null) }
    var launched by remember { mutableStateOf<Transfer?>(null) }
    val upiLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        askedAbout = launched
        launched = null
    }
    fun payWithUpi(t: Transfer) {
        val trip = state.trip ?: return
        val payee = trip.member(t.to)
        val upi = payee.upiId ?: return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(Upi.payUri(upi, payee.name, t.amountPaise, trip.name)))
        try {
            launched = t
            upiLauncher.launch(Intent.createChooser(intent, "Pay with"))
        } catch (e: ActivityNotFoundException) {
            launched = null
            scope.launch { snackbar.showSnackbar("No UPI app found on this phone") }
        }
    }
    fun copyUpi(t: Transfer) {
        state.trip?.member(t.to)?.upiId?.let {
            copyToClipboard(context, it)
            scope.launch { snackbar.showSnackbar("UPI ID copied") }
        }
    }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    // A locked trip takes no new expenses, so stop offering payments to it.
    val locked = state.trip?.locked == true
    LaunchedEffect(state.trip?.id) {
        state.trip?.let { com.tripsy.app.live.LocationShareService.resumeIfNeeded(context, it) }
    }
    LaunchedEffect(locked) {
        if (locked && c.capture.activeTrip.value?.id == tripId) c.capture.disable()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.trip?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (state.trip != null) {
                        IconButton(onClick = onOpenMap) { Icon(Icons.Default.LocationOn, "Live map") }
                        IconButton(onClick = { showInvite = true }) { Icon(Icons.Default.Share, "Invite friends") }
                    }
                },
            )
        },
        floatingActionButton = {
            // Not on the Plan tab: it isn't about expenses, and it would cover the last items.
            if (state.trip != null && state.trip?.locked != true && tab != 3) {
                ExtendedFloatingActionButton(
                    onClick = { onAddExpense(null) },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("Add expense") },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val trip = state.trip
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            trip == null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { Text(state.error ?: "Trip not found") }
            // One scrolling list: the summary and switches scroll away, the tabs stick under the
            // top bar, so each tab gets the whole screen on small phones.
            else -> LazyColumn(
                state = listState,
                // Room to scroll the last item clear of the floating button.
                contentPadding = PaddingValues(bottom = 160.dp),
                modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            ) {
                if (state.sosNames.isNotEmpty()) {
                    item(key = "sos") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color(0xFFB91C1C), contentColor = androidx.compose.ui.graphics.Color.White),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable(onClick = onOpenMap),
                        ) {
                            Text(
                                "🆘 ${state.sosNames.joinToString()} pressed SOS. Tap to see where.",
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
                item(key = "summary") { SummaryCard(state) }
                if (!trip.locked) item(key = "capture") { AutoCaptureCard(trip) }
                item(key = "away") {
                    if (trip.locked) LockedBanner() else AwayRow(away = trip.member(uid).away, onChange = vm::setAway)
                }
                stickyHeader(key = "tabs") {
                    TabRow(selectedTabIndex = tab) {
                        listOf("Feed", "Settle up", "Insights", "Plan").forEachIndexed { i, label ->
                            Tab(selected = tab == i, onClick = { switchTab(i) }, text = { Text(label) })
                        }
                    }
                }
                when (tab) {
                    0 -> feedItems(
                        state, trip, uid, vm,
                        reactions = social.first,
                        comments = social.second,
                        onSelect = { selected = it },
                        onEdit = { onAddExpense(it) },
                        onInvite = { showInvite = true },
                    )
                    1 -> settleItems(state, trip, uid, vm, onPayUpi = ::payWithUpi, onCopyUpi = ::copyUpi)
                    3 -> planItems(plan, trip, uid, planVm, onOpen = { planDialog = it })
                    else -> insightsItems(
                        state, trip, uid,
                        onEditBudget = { editBudget = true },
                        onWrapped = onOpenWrapped,
                        onExport = { shareCsv(context, trip, CsvExport.build(trip, state.expenses, state.settlements, state.balances)) },
                    )
                }
            }
        }
    }

    PlanDialogs(planDialog, planVm, onDismiss = { planDialog = null })
    val trip = state.trip
    if (showInvite && trip != null) InviteDialog(trip, onDismiss = { showInvite = false })
    if (trip != null) {
        selected?.let { e ->
            ExpenseDetailsDialog(
                e, trip, uid, vm,
                reactions = social.first[e.id].orEmpty(),
                comments = social.second[e.id].orEmpty(),
                onEdit = { onAddExpense(it) },
                onDismiss = { selected = null },
            )
        }
        askedAbout?.let { t ->
            AlertDialog(
                onDismissRequest = { askedAbout = null },
                title = { Text("Did the payment go through?") },
                text = { Text("${Money.format(t.amountPaise)} to ${firstName(trip.member(t.to).name)}") },
                confirmButton = { TextButton(onClick = { vm.markPaid(t); askedAbout = null }) { Text("Yes, mark paid") } },
                dismissButton = { TextButton(onClick = { askedAbout = null }) { Text("No") } },
            )
        }
        if (editBudget) {
            BudgetDialog(
                current = trip.budgetPaise,
                onDismiss = { editBudget = false },
                onSave = { vm.setBudget(it); editBudget = false },
            )
        }
    }
}

@Composable
private fun SummaryCard(state: TripUiState) {
    val money = LocalMoneyColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Trip total", style = MaterialTheme.typography.labelLarge)
                Text(Money.format(state.totalPaise), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Your share ${Money.format(state.mySpend)}", style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                when {
                    state.myBalance > 0 -> {
                        Text("You get back", style = MaterialTheme.typography.labelLarge)
                        Text(Money.format(state.myBalance), color = money.positive, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    state.myBalance < 0 -> {
                        Text("You owe", style = MaterialTheme.typography.labelLarge)
                        Text(Money.format(-state.myBalance), color = money.negative, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    else -> Text("All square ✨", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun LockedBanner() {
    Text(
        "🔒 Trip locked: expenses are final. Settle up below.",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** "I'm away": stepped out of the group for a while, so new splits leave you out by default. */
@Composable
private fun AwayRow(away: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (away) "🚶 You're away: new splits leave you out" else "🙋 You're with the group",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onChange(!away) }) { Text(if (away) "I'm back" else "I'm away") }
    }
}

// ---------------- Feed ----------------

private fun LazyListScope.feedItems(
    state: TripUiState,
    trip: Trip,
    uid: String,
    vm: TripViewModel,
    reactions: Map<String, Map<String, String>>,
    comments: Map<String, List<com.tripsy.app.model.Comment>>,
    onSelect: (Expense) -> Unit,
    onEdit: (String) -> Unit,
    onInvite: () -> Unit,
) {
    if (state.feed.isEmpty()) {
        item(key = "empty") {
            Column(
                Modifier.fillMaxWidth().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("🧾", style = MaterialTheme.typography.displayMedium)
                Text("Nothing logged yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Paid for something? Add it right away so nobody has to remember later.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (trip.memberIds.size == 1) {
                    Spacer(Modifier.padding(4.dp))
                    OutlinedButton(onClick = onInvite) { Text("Invite your friends first") }
                }
            }
        }
        return
    }

    val unsplit = state.feed.count { it is FeedItem.Spend && it.expense.needsSplit }
    val toCheck = state.sharesToCheck.map { it.id }.toSet()
    state.payNext?.takeIf { !trip.locked }?.let { next ->
        item(key = "paynext") {
            val who = if (next.uid == uid) "Your" else firstName(trip.member(next.uid).name) + "'s"
            Text(
                "👀 $who turn to pay next: ${Money.format(next.behindPaise)} behind the group",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
    if (toCheck.isNotEmpty()) {
        item(key = "tocheck") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "🧾 ${toCheck.size} ${if (toCheck.size == 1) "share" else "shares"} to check",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Wasn't there? Tap \"Not me\" now. Silence counts as yes after 6 hours.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = vm::confirmAll) { Text("Yes to all") }
                }
            }
        }
    }
    if (unsplit > 0) {
        item(key = "unsplit") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "⏳ $unsplit ${if (unsplit == 1) "payment needs" else "payments need"} splitting",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "They don't count toward anyone's balance yet. Tap one to pick who it was for.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
    // Runs of history lines fold into one row so they don't push the expenses off screen.
    val rows = mutableListOf<Any>()
    for (item in state.feed) {
        val last = rows.lastOrNull()
        if (item is FeedItem.Log && last is LogGroup) last.logs += item.activity
        else if (item is FeedItem.Log) rows += LogGroup(mutableListOf(item.activity))
        else rows += item
    }
    items(rows, key = { if (it is LogGroup) "logs_" + it.logs.first().id else (it as FeedItem).id }) { item ->
        when (item) {
            is LogGroup -> LogGroupRow(item.logs, trip, uid)
            is FeedItem.Spend -> ExpenseRow(
                item.expense, trip, uid,
                toCheck = item.expense.id in toCheck,
                possibleDuplicate = item.expense.id in state.possibleDuplicates,
                onClick = { if (item.expense.needsSplit && !trip.locked) onEdit(item.expense.id) else onSelect(item.expense) },
                onConfirm = { vm.confirmShare(item.expense) },
                onNotMe = { vm.leaveSplit(item.expense) },
                reactions = reactions[item.expense.id].orEmpty(),
                commentCount = comments[item.expense.id]?.size ?: 0,
            )
            is FeedItem.Payback -> SettlementRow(item.settlement, trip, uid, vm)
        }
        HorizontalDivider(Modifier.padding(start = 72.dp))
    }
}

@Composable
private fun ExpenseDetailsDialog(
    e: Expense,
    trip: Trip,
    uid: String,
    vm: TripViewModel,
    reactions: Map<String, String>,
    comments: List<com.tripsy.app.model.Comment>,
    onEdit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val inSplit = uid in e.splitAmong
    var draft by rememberSaveable(e.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(e.description.ifBlank { "Expense" }) },
        text = {
            Column(
                Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val uneven = e.splitMode != SplitMode.EQUAL
                val shares = Ledger.sharesOf(e)
                Text(
                    "${firstName(trip.member(e.paidBy).name)} paid ${Money.format(e.amountPaise)}" + when {
                        e.needsSplit -> ". Not split yet."
                        uneven -> ", split unevenly:"
                        else -> ", split between " + e.splitAmong.joinToString { firstName(trip.member(it).name) } + "."
                    },
                )
                if (uneven && !e.needsSplit) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        e.splitAmong.forEach { id ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(
                                    (if (id == uid) "You" else firstName(trip.member(id).name)) +
                                        (e.customShares[id]?.takeIf { e.splitMode == SplitMode.SHARES }?.let { " · $it×" } ?: ""),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(Money.format(shares[id] ?: 0L), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (!trip.locked && !e.needsSplit && e.splitMode == SplitMode.EXACT) {
                    Text(
                        "Split by exact amounts. Tap Edit to change who pays what.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (!trip.locked && !e.needsSplit) {
                    if (inSplit && e.paidBy != uid) {
                        OutlinedButton(onClick = { onDismiss(); vm.leaveSplit(e) }) { Text("Remove me: I wasn't part of this") }
                    } else if (!inSplit) {
                        OutlinedButton(onClick = { onDismiss(); vm.joinSplit(e) }) { Text("Add me: I was part of this") }
                    }
                }
                if (trip.locked) Text("🔒 The trip is locked, so this can't change.", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                // Reactions: one per person; tap yours again to remove it.
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val counts = com.tripsy.app.domain.Reactions.tally(reactions).toMap()
                    com.tripsy.app.domain.Reactions.EMOJIS.forEach { emoji ->
                        androidx.compose.material3.FilterChip(
                            selected = reactions[uid] == emoji,
                            onClick = { vm.react(e, emoji) },
                            label = { Text(emoji + (counts[emoji]?.let { " $it" } ?: "")) },
                        )
                    }
                }
                comments.forEach { cm ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            "${if (cm.from == uid) "You" else firstName(trip.member(cm.from).name)}: ",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(cm.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        if (cm.from == uid) {
                            Text(
                                "✕",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable { vm.deleteComment(cm.id) }.padding(start = 8.dp),
                            )
                        }
                    }
                }
                androidx.compose.material3.OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(300) },
                    placeholder = { Text("Add a comment…") },
                    singleLine = true,
                    trailingIcon = {
                        if (draft.isNotBlank()) TextButton(onClick = { vm.comment(e, draft); draft = "" }) { Text("Send") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            if (trip.locked) TextButton(onClick = onDismiss) { Text("Close") }
            else TextButton(onClick = { onDismiss(); onEdit(e.id) }) { Text("Edit") }
        },
        dismissButton = {
            if (!trip.locked) {
                TextButton(onClick = { onDismiss(); vm.deleteExpense(e) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        },
    )
}

@Composable
private fun ExpenseRow(
    e: Expense,
    trip: Trip,
    uid: String,
    toCheck: Boolean,
    possibleDuplicate: Boolean,
    onClick: () -> Unit,
    onConfirm: () -> Unit,
    onNotMe: () -> Unit,
    reactions: Map<String, String> = emptyMap(),
    commentCount: Int = 0,
) {
    val money = LocalMoneyColors.current
    val payer = trip.member(e.paidBy)
    val myShare = Ledger.sharesOf(e)[uid] ?: 0
    val payerName = if (e.paidBy == uid) "You" else firstName(payer.name)
    val splitText = when {
        e.needsSplit -> "split later"
        e.splitAmong.size == trip.memberIds.size -> "everyone"
        e.splitAmong.size == 1 -> "for " + (if (e.splitAmong[0] == uid) "you" else firstName(trip.member(e.splitAmong[0]).name))
        else -> "${e.splitAmong.size} people"
    } + if (!e.needsSplit && e.splitMode != SplitMode.EQUAL && e.splitAmong.size > 1) " (uneven)" else ""

    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(payer, size = 40.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                e.description.ifBlank { "Expense" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "$payerName paid ${Money.format(e.amountPaise)} · $splitText · ${relativeTime(e.createdAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (reactions.isNotEmpty() || commentCount > 0) {
                Text(
                    (com.tripsy.app.domain.Reactions.tally(reactions).joinToString("  ") { "${it.first} ${it.second}" } +
                        if (commentCount > 0) (if (reactions.isNotEmpty()) "  ·  " else "") + "💬 $commentCount" else ""),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (possibleDuplicate) {
                Text(
                    "⚠️ Same amount logged twice? Check and delete one.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (toCheck && !trip.locked) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    FilledTonalButton(onClick = onConfirm, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("✓ Mine") }
                    OutlinedButton(onClick = onNotMe, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Not me") }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        // What this expense means for *me*
        val lent = if (e.paidBy == uid) e.amountPaise - myShare else 0
        Column(horizontalAlignment = Alignment.End) {
            when {
                e.needsSplit -> {
                    Text("⏳ tap to", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    Text("split", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.SemiBold)
                }
                e.paidBy == uid && lent > 0 -> {
                    Text("you lent", style = MaterialTheme.typography.labelSmall, color = money.positive)
                    Text(Money.format(lent), color = money.positive, fontWeight = FontWeight.SemiBold)
                }
                myShare > 0 -> {
                    Text("your share", style = MaterialTheme.typography.labelSmall, color = money.negative)
                    Text(Money.format(myShare), color = money.negative, fontWeight = FontWeight.SemiBold)
                }
                else -> Text("not involved", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private class LogGroup(val logs: MutableList<Activity>)

/** One or more history lines in a row; more than one folds into "+N more changes". */
@Composable
private fun LogGroupRow(logs: List<Activity>, trip: Trip, uid: String) {
    var expanded by rememberSaveable(logs.first().id) { mutableStateOf(false) }
    Column {
        LogRow(logs.first(), trip, uid)
        if (logs.size > 1) {
            if (expanded) logs.drop(1).forEach { LogRow(it, trip, uid) }
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(start = 60.dp)) {
                Text(if (expanded) "Show less" else "+${logs.size - 1} more ${if (logs.size == 2) "change" else "changes"}")
            }
        }
    }
}

/** A history line, e.g. "📝 Karan left the split for Sharma Dhaba (₹300) · 2 min ago". */
@Composable
private fun LogRow(a: Activity, trip: Trip, uid: String) {
    Text(
        "📝 ${if (a.actor == uid) "You" else firstName(trip.member(a.actor).name)} ${a.text} · ${relativeTime(a.createdAt)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 72.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettlementRow(s: Settlement, trip: Trip, uid: String, vm: TripViewModel) {
    val from = if (s.from == uid) "You" else firstName(trip.member(s.from).name)
    val to = if (s.to == uid) "you" else firstName(trip.member(s.to).name)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(trip.member(s.from), size = 40.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("💸 $from paid $to ${Money.format(s.amountPaise)}", style = MaterialTheme.typography.titleSmall)
            Text(
                if (s.confirmed) "Confirmed ✅ · ${relativeTime(s.createdAt)}"
                else "Waiting for $to to confirm · ${relativeTime(s.createdAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!s.confirmed && s.to == uid) {
            Button(onClick = { vm.confirm(s) }) { Text("Got it") }
        } else if (!s.confirmed && s.from == uid) {
            TextButton(onClick = { vm.cancel(s) }) { Text("Undo") }
        }
    }
}

// ---------------- Settle up ----------------

private fun LazyListScope.settleItems(
    state: TripUiState,
    trip: Trip,
    uid: String,
    vm: TripViewModel,
    onPayUpi: (Transfer) -> Unit,
    onCopyUpi: (Transfer) -> Unit,
) {
    val pad = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
    item(key = "settle_title") {
        Text(
            "Suggested payments",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        )
    }
    if (state.transfers.isEmpty()) {
        item(key = "settle_none") {
            Text("Everyone's even. Nothing to settle 🎉", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = pad)
        }
    }
    items(state.transfers, key = { "${it.from}|${it.to}" }) { t ->
        Box(pad) {
            TransferCard(
                t = t,
                trip = trip,
                uid = uid,
                pending = "${t.from}|${t.to}" in state.pendingPairs,
                onPayUpi = { onPayUpi(t) },
                onCopyUpi = { onCopyUpi(t) },
                onMarkPaid = { vm.markPaid(t) },
                onMarkReceived = { vm.markReceived(t) },
            )
        }
    }
    item(key = "balances_title") {
        Text(
            "Balances",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        )
    }
    items(trip.orderedMembers, key = { "bal_" + it.uid }) { m ->
        val money = LocalMoneyColors.current
        val b = state.balances[m.uid] ?: 0
        Row(pad, verticalAlignment = Alignment.CenterVertically) {
            Avatar(m, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Text(if (m.uid == uid) "You" else m.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    b > 0 -> "gets ${Money.format(b)}"
                    b < 0 -> "owes ${Money.format(-b)}"
                    else -> "settled"
                },
                color = when {
                    b > 0 -> money.positive
                    b < 0 -> money.negative
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    item(key = "lock") { Box(pad) { LockCard(trip, uid, state.sharesToCheck.size, onLock = vm::setLocked) } }
}

/**
 * Once the trip is over and everyone agrees, the creator locks it: no more expense changes, so the
 * settle-up numbers can't shift while people are paying each other.
 */
@Composable
private fun LockCard(trip: Trip, uid: String, myUnchecked: Int, onLock: (Boolean) -> Unit) {
    val isAdmin = trip.createdBy == uid
    var confirm by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (trip.locked) "🔒 Trip locked" else "🔒 Lock the trip",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                when {
                    trip.locked -> "Expenses are final. Repayments still work."
                    isAdmin -> "When the trip's over and everyone agrees, lock it so the numbers can't change while people pay each other."
                    else -> "${firstName(trip.member(trip.createdBy).name)} (who created the trip) can lock it once everyone agrees."
                },
                style = MaterialTheme.typography.bodySmall,
            )
            if (isAdmin) {
                if (trip.locked) {
                    OutlinedButton(onClick = { onLock(false) }) { Text("Unlock") }
                } else {
                    Button(onClick = { confirm = true }) { Text("Lock trip") }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Lock ${trip.name}?") },
            text = {
                Text(
                    "Nobody will be able to add, edit or delete expenses. Everyone will see that you locked it, and you can unlock it later." +
                        if (myUnchecked > 0) "\n\nYou still have $myUnchecked ${if (myUnchecked == 1) "share" else "shares"} to check." else "",
                )
            },
            confirmButton = { TextButton(onClick = { confirm = false; onLock(true) }) { Text("Lock") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TransferCard(
    t: Transfer,
    trip: Trip,
    uid: String,
    pending: Boolean,
    onPayUpi: () -> Unit,
    onCopyUpi: () -> Unit,
    onMarkPaid: () -> Unit,
    onMarkReceived: () -> Unit,
) {
    val from = trip.member(t.from)
    val to = trip.member(t.to)
    val fromName = if (t.from == uid) "You" else firstName(from.name)
    val toName = if (t.to == uid) "you" else firstName(to.name)
    val mine = t.from == uid || t.to == uid

    Card(
        colors = if (mine) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(from, size = 32.dp)
                Text("  →  ", style = MaterialTheme.typography.titleMedium)
                Avatar(to, size = 32.dp)
                Spacer(Modifier.width(12.dp))
                Text("$fromName pay $toName", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Money.format(t.amountPaise), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            when {
                pending -> Text(
                    "Marked as paid · waiting for $toName to confirm",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                t.from == uid -> {
                    if (to.upiId != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onPayUpi) { Text("Pay with UPI") }
                            OutlinedButton(onClick = onCopyUpi) { Text("Copy UPI ID") }
                        }
                    } else {
                        Text(
                            "${firstName(to.name)} hasn't added a UPI ID yet. Pay them any way you like, then mark it paid.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = onMarkPaid) { Text("I paid another way (cash etc.)") }
                }
                t.to == uid -> OutlinedButton(onClick = onMarkReceived) { Text("I got this money") }
            }
        }
    }
}

private fun relativeTime(millis: Long): String =
    if (millis == 0L || System.currentTimeMillis() - millis < DateUtils.MINUTE_IN_MILLIS) "just now"
    else DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("UPI ID", text))
}
