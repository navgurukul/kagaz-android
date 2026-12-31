package org.kagaz.scanner.ui

import androidx.compose.ui.res.stringResource
import org.kagaz.scanner.R
import androidx.compose.ui.text.style.TextAlign
import android.graphics.Bitmap
import android.graphics.Color as AColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import org.kagaz.scanner.Analytics
import org.kagaz.scanner.Growth
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File

private enum class QrType(val label: Int) {
    TEXT(R.string.qr_type_text), WIFI(R.string.kind_wifi), UPI(R.string.qr_type_upi), PHONE(R.string.qr_type_phone)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrCreateScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var type by rememberSaveable { mutableStateOf(QrType.TEXT) }
    val types = remember { QrType.entries.filter { it != QrType.UPI || isIndia() } } // UPI only works in India
    var text by rememberSaveable { mutableStateOf("") }
    var ssid by rememberSaveable { mutableStateOf("") }
    var pass by rememberSaveable { mutableStateOf("") }
    var hidden by rememberSaveable { mutableStateOf(false) }
    var upiId by rememberSaveable { mutableStateOf("") }
    var payee by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }

    val payload = when (type) {
        QrType.TEXT -> text.trim()
        QrType.WIFI -> if (ssid.isBlank()) "" else
            "WIFI:T:${if (pass.isEmpty()) "nopass" else "WPA"};S:${esc(ssid)};${if (pass.isNotEmpty()) "P:${esc(pass)};" else ""}${if (hidden) "H:true;" else ""};"
        QrType.UPI -> if (!upiId.contains('@')) "" else buildString {
            append("upi://pay?pa=").append(Uri(upiId.trim()))
            if (payee.isNotBlank()) append("&pn=").append(Uri(payee.trim()))
            if (amount.toDoubleOrNull()?.let { it > 0 } == true) append("&am=").append(amount.trim())
            append("&cu=INR")
        }
        QrType.PHONE -> if (phone.isBlank()) "" else "tel:${phone.trim()}"
    }
    val bitmap = remember(payload) { if (payload.isEmpty()) null else runCatching { encode(payload, 768) }.getOrNull() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.create_qr)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Preview
            Box(
                Modifier.size(240.dp).clip(RoundedCornerShape(24.dp)).background(Color.White).padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) Image(bitmap.asImageBitmap(), stringResource(R.string.qr_preview), Modifier.fillMaxSize())
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.QrCode2, null, Modifier.size(72.dp), tint = Color(0xFFB0B8B4))
                    Text(stringResource(R.string.qr_fill), color = Color(0xFF7A847F), style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(enabled = bitmap != null, onClick = {
                    bitmap?.let { Analytics.event("create_qr", "type" to type.name.lowercase()); ctx.shareBitmap(it) }
                }) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.share_image))
                }
            }
            Spacer(Modifier.height(24.dp))

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                types.forEachIndexed { i, t ->
                    SegmentedButton(type == t, { type = t }, SegmentedButtonDefaults.itemShape(i, types.size), icon = {}) {
                        ShrinkText(stringResource(t.label), MaterialTheme.typography.labelMedium.copy(textAlign = TextAlign.Center), lines = 1, min = 9)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            val field = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            when (type) {
                QrType.TEXT -> OutlinedTextField(text, { text = it }, field, label = { Text(stringResource(R.string.qr_text_label)) }, minLines = 3)
                QrType.WIFI -> {
                    OutlinedTextField(ssid, { ssid = it }, field, label = { Text(stringResource(R.string.qr_ssid)) }, singleLine = true)
                    OutlinedTextField(pass, { pass = it }, field, label = { Text(stringResource(R.string.qr_wifi_pass)) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(hidden, { hidden = it }); Text(stringResource(R.string.qr_hidden))
                    }
                    Text(stringResource(R.string.qr_wifi_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                QrType.UPI -> {
                    OutlinedTextField(upiId, { upiId = it }, field, label = { Text(stringResource(R.string.qr_upi_id)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                    OutlinedTextField(payee, { payee = it }, field, label = { Text(stringResource(R.string.qr_upi_name)) }, singleLine = true)
                    OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, field, label = { Text(stringResource(R.string.qr_upi_amount)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Text(stringResource(R.string.qr_upi_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                QrType.PHONE -> OutlinedTextField(phone, { phone = it }, field, label = { Text(stringResource(R.string.qr_phone)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            }
        }
    }
}

@Suppress("FunctionName")
private fun Uri(s: String) = android.net.Uri.encode(s)

private fun esc(s: String) = s.replace(Regex("""([\;,:"])"""), "\\\\$1")

private fun encode(text: String, size: Int): Bitmap {
    val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val px = IntArray(m.width * m.height) { if (m[it % m.width, it / m.width]) AColor.BLACK else AColor.WHITE }
    return Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
}

private fun android.content.Context.shareBitmap(bmp: Bitmap) {
    val dir = File(cacheDir, "share").apply { mkdirs() }
    val f = File(dir, "kagaz-qr.png")
    val out = if (Growth.creditOn(this)) withCredit(bmp, getString(R.string.made_with)) else bmp
    f.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    shareFile(f, "image/png", getString(R.string.qr_file), Growth.caption(this))
}

/** Adds a small "Made with Doc Scanner" line under the QR (outside the code, so scanning is unaffected). */
private fun withCredit(qr: Bitmap, line: String): Bitmap {
    val pad = qr.width / 12
    val out = Bitmap.createBitmap(qr.width, qr.height + pad, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(out)
    c.drawColor(AColor.WHITE)
    c.drawBitmap(qr, 0f, 0f, null)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5F6B66.toInt(); textSize = pad * 0.55f; textAlign = android.graphics.Paint.Align.CENTER
    }
    p.textSize *= (qr.width * 0.94f / p.measureText(line)).coerceAtMost(1f) // so long translations still fit
    c.drawText(line, qr.width / 2f, qr.height + pad * 0.6f, p)
    return out
}
