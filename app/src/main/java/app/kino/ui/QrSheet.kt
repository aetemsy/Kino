@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.kino.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kino.R
import app.kino.ServerState
import app.kino.kino
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import kotlinx.coroutines.delay

@Composable
fun QrSheet(state: ServerState, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss) { QrContent(state) }
}

@Composable
fun QrContent(state: ServerState) {
    val auth = LocalContext.current.kino.auth
    var byName by rememberSaveable { mutableStateOf(true) }
    // The code is valid for ten minutes, so an open sheet refreshes it in time.
    val token by produceState(auth.pairingToken()) { while (true) { delay(5 * 60_000); value = auth.pairingToken() } }
    val host = if (byName && state.host != null) state.host else state.addresses.firstOrNull().orEmpty()
    val base = "http://$host:${state.port}"
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.qr_title), style = MaterialTheme.typography.headlineSmallEmphasized)
        QrCode("$base/?k=$token", stringResource(R.string.qr_code), Modifier.widthIn(max = 280.dp))
        Text("$host:${state.port}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLargeEmphasized)
        Text(stringResource(R.string.qr_text), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        if (state.host != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                ToggleButton(byName, { byName = true }, shapes = ButtonGroupDefaults.connectedLeadingButtonShapes()) { Text(stringResource(R.string.qr_by_name)) }
                ToggleButton(!byName, { byName = false }, shapes = ButtonGroupDefaults.connectedTrailingButtonShapes()) { Text(stringResource(R.string.qr_by_ip)) }
            }
            Text(stringResource(R.string.qr_ip_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Always dark on white: cameras read inverted or low-contrast codes unreliably. */
@Composable
private fun QrCode(text: String, label: String, modifier: Modifier) {
    val matrix = remember(text) { Encoder.encode(text, ErrorCorrectionLevel.M).matrix }
    val ink = Color(0xFF1B1B21)
    Canvas(
        modifier.fillMaxWidth().aspectRatio(1f).background(Color.White, RoundedCornerShape(32.dp)).padding(28.dp)
            .semantics { contentDescription = label },
    ) {
        val n = matrix.width
        val cell = size.width / n
        fun finder(x: Int, y: Int) = (x < 7 && y < 7) || (x >= n - 7 && y < 7) || (x < 7 && y >= n - 7)
        for (y in 0 until n) for (x in 0 until n) {
            if (matrix.get(x, y).toInt() == 1 && !finder(x, y)) drawCircle(ink, cell * .47f, Offset((x + .5f) * cell, (y + .5f) * cell))
        }
        for ((x, y) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
            fun ring(inset: Int, color: Color, r: Float) = drawRoundRect(color, Offset((x + inset) * cell, (y + inset) * cell),
                Size((7 - 2 * inset) * cell, (7 - 2 * inset) * cell), CornerRadius(r * cell))
            ring(0, ink, 2.2f)
            ring(1, Color.White, 1.5f)
            ring(2, ink, 1f)
        }
    }
}
