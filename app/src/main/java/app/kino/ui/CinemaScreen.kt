package app.kino.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kino.R
import app.kino.ServerState
import app.kino.kino
import kotlinx.coroutines.delay
import kotlin.random.Random

/** An OLED screen showing black uses next to no power. The small status wanders to protect the display. */
@Composable
fun CinemaScreen(onExit: () -> Unit) {
    val state by LocalContext.current.kino.state.collectAsStateWithLifecycle()
    var intro by remember { mutableStateOf(true) }
    var place by remember { mutableStateOf(BiasAlignment(0f, 0f)) }
    // Without a running server there is no reason to keep the screen on.
    LaunchedEffect(state.phase) { if (state.phase == ServerState.Phase.OFF) onExit() }
    LaunchedEffect(Unit) {
        delay(7_000)
        intro = false
        while (true) {
            delay(60_000)
            place = BiasAlignment(Random.nextFloat() * 1.2f - .6f, Random.nextFloat() * 1.6f - .8f)
        }
    }
    val alpha by animateFloatAsState(if (intro) .9f else .3f, tween(1_500), label = "dim")
    Box(
        Modifier.fillMaxSize().background(Color.Black).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null,
            onClickLabel = stringResource(R.string.cinema_hint), onClick = onExit).padding(32.dp),
        place,
    ) {
        Column(Modifier.widthIn(max = 320.dp).alpha(alpha), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            Icon(painterResource(R.drawable.ic_kino), null, Modifier.size(32.dp), Color.White)
            val film = state.streams.firstOrNull()
            Text(film?.path?.last()?.substringBeforeLast('.') ?: state.address ?: stringResource(R.string.status_off),
                color = Color.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (intro) {
                Text(stringResource(R.string.cinema_text), color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                Text(stringResource(R.string.cinema_hint), color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
