package com.tripsy.app.ui.wrapped

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tripsy.app.AppContainer
import com.tripsy.app.container
import com.tripsy.app.domain.Money
import com.tripsy.app.domain.WrappedMaker
import com.tripsy.app.domain.WrappedStats
import com.tripsy.app.model.Trip
import com.tripsy.app.ui.components.Avatar
import com.tripsy.app.ui.components.firstName
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.io.File

class WrappedViewModel(c: AppContainer, tripId: String) : ViewModel() {
    val state: StateFlow<Pair<Trip, WrappedStats>?> = combine(c.trips.observeTrip(tripId), c.trips.observeExpenses(tripId)) { trip, expenses ->
        trip?.let { it to WrappedMaker.make(it, expenses) }
    }.catch { emit(null) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private val slideColors = listOf(
    listOf(Color(0xFF0F766E), Color(0xFF14B8A6)),
    listOf(Color(0xFFEA580C), Color(0xFFF59E0B)),
    listOf(Color(0xFF7C3AED), Color(0xFFDB2777)),
    listOf(Color(0xFF2563EB), Color(0xFF06B6D4)),
    listOf(Color(0xFF65A30D), Color(0xFF16A34A)),
    listOf(Color(0xFFBE123C), Color(0xFFF97316)),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WrappedScreen(tripId: String, uid: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.container
    val vm: WrappedViewModel = viewModel(key = "wrapped_$tripId", factory = viewModelFactory { initializer { WrappedViewModel(c, tripId) } })
    val data by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Trip Wrapped") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        floatingActionButton = {
            data?.let { (trip, w) ->
                if (w.expenseCount > 0) {
                    ExtendedFloatingActionButton(
                        onClick = { shareWrapped(context, trip, w) },
                        icon = { Icon(Icons.Default.Share, null) },
                        text = { Text("Share") },
                    )
                }
            }
        },
    ) { padding ->
        val d = data
        if (d == null) {
            Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        val (trip, w) = d
        fun name(u: String) = if (u == uid) "You" else firstName(trip.member(u).name)
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (w.expenseCount == 0) {
                item { Slide(0, "🎁", "Nothing to wrap yet", "Log a few expenses and come back.") }
                return@LazyColumn
            }
            item {
                Slide(0, "🎁", "${trip.name} Wrapped", "${Money.format(w.totalPaise)} spent", sub =
                    "${w.expenseCount} expenses over ${w.days} ${if (w.days == 1) "day" else "days"} · ${Money.format(w.perPersonPaise)} per person")
            }
            w.topFunder?.let { (u, amt) ->
                item { Slide(1, "🏦", "Who funded the trip", name(u), sub = "paid ${Money.format(amt)} up front") }
            }
            w.priciest?.let { e ->
                item { Slide(2, "💸", "Priciest moment", e.description.ifBlank { "One big expense" }, sub = Money.format(e.amountPaise) + " · paid by " + name(e.paidBy)) }
            }
            w.busiestDay?.let { (day, amt) ->
                item { Slide(3, "📅", "Biggest spending day", day, sub = Money.format(amt)) }
            }
            w.topCategory?.let { (cat, amt) ->
                item {
                    Slide(4, cat.emoji, "Top category", cat.label, sub = Money.format(amt) +
                        if (w.chaiCount > 0) " · and ${w.chaiCount} chai ☕" else "")
                }
            }
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(slideColors[5])).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("🎭 Trip personalities", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    trip.orderedMembers.forEach { m ->
                        val p = w.personalities[m.uid] ?: return@forEach
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(m, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("${name(m.uid)}: ${p.emoji} ${p.title}", color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(p.reason, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Slide(colorIndex: Int, emoji: String, label: String, headline: String, sub: String? = null) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(slideColors[colorIndex % slideColors.size])).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(emoji, fontSize = 40.sp)
        Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleSmall)
        Text(headline, color = Color.White, fontWeight = FontWeight.Black, fontSize = 32.sp, lineHeight = 36.sp)
        sub?.let { Text(it, color = Color.White, style = MaterialTheme.typography.bodyLarge) }
    }
}

/** Draws a 1080×1920 story-sized card and opens the share sheet. */
private fun shareWrapped(context: Context, trip: Trip, w: WrappedStats) {
    val width = 1080
    val height = 1920
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val bg = Paint().apply {
        shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), 0xFF0F766E.toInt(), 0xFF7C3AED.toInt(), Shader.TileMode.CLAMP)
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)
    val white = { size: Float, bold: Boolean ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt(); textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }
    // Text is drawn from its baseline, so move down by the line's height first, then draw.
    var y = 120f
    fun line(text: String, size: Float, bold: Boolean = false, gap: Float = 24f) {
        y += size
        canvas.drawText(text, 90f, y, white(size, bold))
        y += gap
    }
    fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
    fun name(u: String) = firstName(trip.member(u).name)

    line("🎁 ${trip.name}", 72f, bold = true)
    line("Wrapped", 72f, bold = true, gap = 80f)
    line("Total spent", 40f)
    line(Money.format(w.totalPaise), 110f, bold = true, gap = 20f)
    line("${plural(w.days, "day", "days")} · ${Money.format(w.perPersonPaise)} each", 40f, gap = 90f)
    w.topFunder?.let { (u, a) -> line("🏦 Funded by ${name(u)}: ${Money.format(a)}", 44f) }
    w.priciest?.let { line("💸 Priciest: ${it.description.ifBlank { "one big bill" }.take(22)} (${Money.format(it.amountPaise)})", 44f) }
    w.topCategory?.let { (cat, a) -> line("${cat.emoji} Top: ${cat.label} (${Money.format(a)})", 44f) }
    if (w.chaiCount > 0) line("☕ ${plural(w.chaiCount, "chai stop", "chai stops")}", 44f)
    y += 50f
    line("🎭 Personalities", 52f, bold = true)
    trip.orderedMembers.take(8).forEach { m ->
        w.personalities[m.uid]?.let { p -> line("${name(m.uid)}: ${p.emoji} ${p.title}", 44f) }
    }
    canvas.drawText("Made with Tripsy 🧳", 90f, height - 110f, white(40f, false))

    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val file = File(dir, "wrapped.png")
    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TEXT, "${trip.name} Wrapped: ${Money.format(w.totalPaise)} in ${w.days} ${if (w.days == 1) "day" else "days"} 🧳")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share ${trip.name} Wrapped"))
}
