@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.kino.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toPath
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kino.MediaLibrary
import app.kino.R
import app.kino.ServerState
import app.kino.ServerState.Phase
import app.kino.SharedFolder
import app.kino.VideoAccess
import app.kino.kino
import app.kino.server.ActiveStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(onToggle: () -> Unit, onSettings: () -> Unit, onCinema: () -> Unit) {
    val context = LocalContext.current
    val state by context.kino.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var qr by rememberSaveable { mutableStateOf(false) }
    var batteryOk by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        batteryOk = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        onPauseOrDispose { }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    FilledTonalIconButton(onSettings, shapes = IconButtonDefaults.shapes(), modifier = Modifier.padding(end = 8.dp)) {
                        Icon(painterResource(R.drawable.settings), stringResource(R.string.settings))
                    }
                },
                scrollBehavior = scroll,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 16.dp)
                .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Hero(state, onToggle, { qr = true }, onCinema)
            Column(Modifier.widthIn(max = 640.dp).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.streams.forEach { NowPlaying(it) }
                if (state.phase == Phase.ON && state.addresses.isEmpty()) {
                    Hint(R.drawable.wifi_off, R.string.no_network_title, stringResource(R.string.no_network_text), error = true)
                }
                state.error?.let { Hint(R.drawable.info, R.string.app_name, stringResource(R.string.start_failed, it), error = true) }
                if (!batteryOk) {
                    @SuppressLint("BatteryLife") // Streaming to another device needs the CPU while the screen is off.
                    val ask = { context.startActivity(Intent(ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())) }
                    Hint(R.drawable.battery, R.string.battery_title, stringResource(R.string.battery_text), stringResource(R.string.allow), ask)
                }
                Sources(snackbar)
                Text(
                    stringResource(R.string.privacy), Modifier.fillMaxWidth().padding(16.dp, 12.dp), MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                )
            }
        }
    }
    if (qr && state.address != null) QrSheet(state) { qr = false }
}

@Composable
private fun Hero(state: ServerState, onToggle: () -> Unit, onQr: () -> Unit, onCinema: () -> Unit) {
    val on = state.phase != Phase.OFF
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        PowerButton(on, onToggle)
        Spacer(Modifier.height(20.dp))
        val title = when {
            state.phase == Phase.STARTING -> R.string.status_starting
            state.streams.isNotEmpty() -> R.string.status_playing
            on -> R.string.status_on
            else -> R.string.status_off
        }
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
        val address = state.address
        AnimatedVisibility(!on) {
            Text(stringResource(R.string.tap_to_start), Modifier.padding(top = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
        AnimatedVisibility(on && address != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Address(address.orEmpty())
                Text(
                    stringResource(R.string.open_address), Modifier.padding(horizontal = 32.dp), MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                )
                FlowRow(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) {
                    val size = ButtonDefaults.MediumContainerHeight
                    BigButton(onQr, R.drawable.qr, R.string.qr_code, ButtonDefaults.buttonColors(), size)
                    BigButton(onCinema, R.drawable.theaters, R.string.cinema_mode, ButtonDefaults.filledTonalButtonColors(), size)
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun BigButton(onClick: () -> Unit, icon: Int, text: Int, colors: androidx.compose.material3.ButtonColors, height: androidx.compose.ui.unit.Dp) {
    Button(onClick, shapes = ButtonDefaults.shapesFor(height), colors = colors, modifier = Modifier.height(height),
        contentPadding = PaddingValues(horizontal = 22.dp)) {
        Icon(painterResource(icon), null, Modifier.size(22.dp))
        Spacer(Modifier.size(8.dp))
        Text(stringResource(text), style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

@Composable
private fun Address(address: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copy = stringResource(R.string.copy)
    Text(
        address,
        Modifier.padding(vertical = 4.dp).clip(MaterialTheme.shapes.large)
            .clickable(onClickLabel = copy) { scope.launch { clipboard.setClipEntry(ClipData.newPlainText("Kino", "http://$address").toClipEntry()) } }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center,
        style = MaterialTheme.typography.headlineMediumEmphasized,
    )
}

/** Calm cookie when off, a slowly turning, livelier one when on; the change is one continuous, springy morph. */
@Composable
private fun PowerButton(on: Boolean, onClick: () -> Unit) {
    val motion = MaterialTheme.motionScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val progress by animateFloatAsState(if (on) 1f else 0f, motion.slowSpatialSpec(), label = "morph")
    val scale by animateFloatAsState(if (pressed) .9f else 1f, motion.fastSpatialSpec(), label = "press")
    val container by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer, motion.defaultEffectsSpec(), label = "container")
    val content by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer, motion.defaultEffectsSpec(), label = "content")
    val angle = if (on) {
        rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "angle").value
    } else 0f
    val morph = remember { Morph(MaterialShapes.Cookie7Sided, MaterialShapes.Cookie12Sided) }
    val path = remember { Path() }
    val label = stringResource(if (on) R.string.turn_off else R.string.turn_on)
    Box(
        Modifier.padding(top = 8.dp).size(208.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(interaction, null, role = Role.Switch, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(208.dp).graphicsLayer { rotationZ = angle }) {
            // A spring overshoots past 0 and 1, which the morph extrapolates into the expressive bounce.
            morph.toPath(progress, path)
            path.transform(Matrix().apply { scale(size.width, size.height) })
            drawPath(path, container)
        }
        Icon(painterResource(if (on) R.drawable.ic_kino else R.drawable.power), null, Modifier.size(72.dp), content)
    }
}

@Composable
private fun NowPlaying(stream: ActiveStream) {
    Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Badge(R.drawable.devices, MaterialShapes.Cookie4Sided.toShape(), MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.onTertiary)
            Column(Modifier.weight(1f)) {
                Text(stream.path.last().substringBeforeLast('.'), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(stream.peer, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                val fraction by animateFloatAsState(stream.fraction.toFloat(), MaterialTheme.motionScheme.slowEffectsSpec(), label = "progress")
                LinearWavyProgressIndicator({ fraction }, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = .2f))
            }
        }
    }
}

@Composable
private fun Hint(icon: Int, title: Int, text: String, action: String? = null, onClick: () -> Unit = {}, error: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Card(shape = MaterialTheme.shapes.extraLarge, colors = if (error) CardDefaults.cardColors(c.errorContainer, c.onErrorContainer) else CardDefaults.cardColors(c.secondaryContainer, c.onSecondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(painterResource(icon), null)
                Column {
                    Text(stringResource(title), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (action != null) Button(onClick, shapes = ButtonDefaults.shapes(), modifier = Modifier.align(Alignment.End).padding(top = 8.dp)) { Text(action) }
        }
    }
}

@Composable
fun Badge(icon: Int, shape: Shape, container: androidx.compose.ui.graphics.Color, content: androidx.compose.ui.graphics.Color) {
    Box(Modifier.size(44.dp).background(container, shape), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), content)
    }
}

@Composable
fun SectionTitle(text: Int) = Text(
    stringResource(text), Modifier.padding(start = 16.dp, top = 12.dp, bottom = 0.dp), MaterialTheme.colorScheme.primary,
    style = MaterialTheme.typography.titleSmallEmphasized,
)

@Composable
private fun Sources(snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val app = context.kino
    val scope = rememberCoroutineScope()
    val prefs by app.settings.flow.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(app.library.videoAccess()) }
    var count by remember { mutableIntStateOf(0) }
    val available = remember { mutableStateMapOf<SharedFolder, Boolean>() }
    var asked by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        access = app.library.videoAccess()
        val job = scope.launch {
            while (true) { // An SSD can be plugged in or out at any time.
                withContext(Dispatchers.IO) {
                    val n = if (access != VideoAccess.NONE) app.library.countPhoneVideos() else 0
                    val state = app.settings.value.folders.associateWith(app.library::isAvailable)
                    withContext(Dispatchers.Main) { count = n; available.putAll(state) }
                }
                delay(3_000)
            }
        }
        onPauseOrDispose { job.cancel() }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = app.library.videoAccess()
        if (access != VideoAccess.NONE) {
            app.settings.setPhoneVideos(true)
        } else if (asked) {
            // Android no longer shows the dialog after two refusals; only the settings page helps then.
            context.startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
        }
        asked = true
    }
    val unsupported = stringResource(R.string.unsupported_folder)
    val duplicate = stringResource(R.string.already_added)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Only local storage supports jumping to any position in a film.
        if (uri.authority != "com.android.externalstorage.documents") {
            scope.launch { snackbar.showSnackbar(unsupported, duration = SnackbarDuration.Long) }
        } else if (prefs.folders.any { it.uri == uri }) {
            scope.launch { snackbar.showSnackbar(duplicate) }
        } else scope.launch {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val name = withContext(Dispatchers.IO) { app.library.displayName(uri) }
            app.settings.addFolder(uri, name ?: DocumentsContract.getTreeDocumentId(uri).substringAfter(':').substringAfterLast('/'))
        }
    }

    fun togglePhone(on: Boolean) {
        if (!on) app.settings.setPhoneVideos(false)
        else if (access == VideoAccess.FULL) app.settings.setPhoneVideos(true)
        else permission.launch(
            if (Build.VERSION.SDK_INT >= 34) arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            else arrayOf(MediaLibrary.VIDEO_PERMISSION),
        )
    }

    val rows = prefs.folders.size + 2
    val colors = MaterialTheme.colorScheme
    val rowColors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainer)
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SectionTitle(R.string.films)
        Spacer(Modifier.height(6.dp))
        val phoneOn = prefs.phoneVideos && access != VideoAccess.NONE
        SegmentedListItem(
            onClick = { togglePhone(!phoneOn) }, shapes = ListItemDefaults.segmentedShapes(0, rows), colors = rowColors,
            leadingContent = { Badge(R.drawable.phone, MaterialShapes.Circle.toShape(), colors.primaryContainer, colors.onPrimaryContainer) },
            trailingContent = { Switch(phoneOn, ::togglePhone) },
            supportingContent = {
                Text(when {
                    !phoneOn -> stringResource(R.string.phone_videos_off)
                    access == VideoAccess.PARTIAL -> stringResource(R.string.phone_videos_partial)
                    else -> pluralStringResource(R.plurals.video_count, count, count)
                })
            },
        ) { Text(stringResource(R.string.phone_videos)) }
        prefs.folders.forEachIndexed { i, folder ->
            val ok = available[folder] ?: true
            val removed = stringResource(R.string.removed, folder.name)
            val undo = stringResource(R.string.undo)
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(i + 1, rows), colors = rowColors,
                leadingContent = {
                    if (folder.isDrive) Badge(R.drawable.drive, MaterialShapes.Cookie6Sided.toShape(), if (ok) colors.tertiaryContainer else colors.surfaceContainerHighest, if (ok) colors.onTertiaryContainer else colors.onSurfaceVariant)
                    else Badge(R.drawable.folder, MaterialShapes.Square.toShape(), colors.secondaryContainer, colors.onSecondaryContainer)
                },
                supportingContent = {
                    Text(stringResource(if (!ok) R.string.not_connected else if (folder.isDrive) R.string.drive else R.string.folder), color = if (ok) colors.onSurfaceVariant else colors.error)
                },
                trailingContent = {
                    IconButton({
                        val before = app.settings.value.folders
                        app.settings.setFolders(before - folder)
                        scope.launch {
                            if (snackbar.showSnackbar(removed, undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) app.settings.setFolders(before)
                            else release(context, folder)
                        }
                    }, shapes = IconButtonDefaults.shapes()) { Icon(painterResource(R.drawable.delete), stringResource(R.string.remove)) }
                },
            ) { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        SegmentedListItem(
            onClick = { picker.launch(null) }, shapes = ListItemDefaults.segmentedShapes(rows - 1, rows), colors = rowColors,
            leadingContent = { Badge(R.drawable.add, MaterialShapes.Clover4Leaf.toShape(), colors.primary, colors.onPrimary) },
        ) { Text(stringResource(R.string.add_folder), color = colors.primary) }
    }
}

private fun release(context: Context, folder: SharedFolder) {
    if (context.kino.settings.value.folders.any { it.uri == folder.uri }) return
    runCatching { context.contentResolver.releasePersistableUriPermission(folder.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
}
