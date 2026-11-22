package com.tripsy.app.ui.trip

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.tripsy.app.domain.JoinCode
import com.tripsy.app.model.Trip

@Composable
fun InviteDialog(trip: Trip, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val link = JoinCode.link(trip.joinCode)
    val qr = remember(link) { qrBitmap(link, 512).asImageBitmap() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Invite to ${trip.name}") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(
                    qr,
                    contentDescription = "QR code to join",
                    modifier = Modifier.size(220.dp).background(androidx.compose.ui.graphics.Color.White).padding(8.dp),
                )
                Text("Friends scan this, or enter the code:", style = MaterialTheme.typography.bodyMedium)
                Text(
                    trip.joinCode,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                    letterSpacing = 6.sp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val text = "Join \"${trip.name}\" on Tripsy 🧳\n$link\nor open Tripsy → Join → code ${trip.joinCode}"
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, "Send invite"))
            }) { Text("Share invite") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

private fun qrBitmap(content: String, size: Int): Bitmap {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size) { i -> if (matrix[i % size, i / size]) Color.BLACK else Color.WHITE }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.RGB_565)
}
