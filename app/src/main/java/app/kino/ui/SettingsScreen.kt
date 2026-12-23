@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.kino.ui

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kino.R
import app.kino.Settings
import app.kino.kino
import kotlinx.coroutines.launch

private enum class Dialog { PASSWORD, NAME, PORT, AUTO_OFF, LANGUAGE }

private class Item(val icon: Int, val title: Int, val text: String?, val onClick: (() -> Unit)?, val trailing: (@Composable () -> Unit)? = null)

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = context.kino.settings
    val prefs by settings.flow.collectAsStateWithLifecycle()
    val state by context.kino.state.collectAsStateWithLifecycle()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var dialog by rememberSaveable { mutableStateOf<Dialog?>(null) }
    var visible by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    FilledTonalIconButton(onBack, shapes = IconButtonDefaults.shapes(), modifier = Modifier.padding(start = 8.dp)) {
                        Icon(painterResource(R.drawable.back), stringResource(R.string.back))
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
        ) {
            val signedOut = stringResource(R.string.signed_out)
            Section(R.string.access, buildList {
                add(Item(R.drawable.lock, R.string.password_required, stringResource(if (prefs.passwordRequired) R.string.password_on else R.string.password_off),
                    { settings.setPasswordRequired(!prefs.passwordRequired) }) { Switch(prefs.passwordRequired, settings::setPasswordRequired) })
                if (prefs.passwordRequired) {
                    add(Item(R.drawable.key, R.string.password, if (visible) prefs.password else "•".repeat(10), { dialog = Dialog.PASSWORD }) {
                        IconButton({ visible = !visible }, shapes = IconButtonDefaults.shapes()) {
                            Icon(painterResource(if (visible) R.drawable.visibility_off else R.drawable.visibility), stringResource(if (visible) R.string.hide else R.string.show))
                        }
                    })
                    add(Item(R.drawable.logout, R.string.sign_out_all, null, { settings.signOutEveryone(); scope.launch { snackbar.showSnackbar(signedOut) } }))
                }
            })
            Section(R.string.connection, listOf(
                Item(R.drawable.router, R.string.network_name, "${prefs.networkName}.local", { dialog = Dialog.NAME }),
                Item(R.drawable.lan, R.string.port, prefs.port.toString(), { dialog = Dialog.PORT }),
                Item(R.drawable.dns, R.string.webdav, "http://${state.host ?: "${prefs.networkName}.local"}:${if (state.phase == app.kino.ServerState.Phase.ON) state.port else prefs.port}/dav", null),
            ))
            Section(R.string.general, buildList {
                add(Item(R.drawable.timer, R.string.auto_off, autoOffLabel(prefs.autoOffMinutes), { dialog = Dialog.AUTO_OFF }))
                // Before Android 13 apps always follow the system language.
                if (Build.VERSION.SDK_INT >= 33) add(Item(R.drawable.language, R.string.language, languageLabel(currentLanguage()), { dialog = Dialog.LANGUAGE }))
            })
        }
    }

    val close = { dialog = null }
    when (dialog) {
        Dialog.PASSWORD -> EditDialog(R.string.change_password, prefs.password, R.string.password_rule, { it.length >= 6 }, { settings.setPassword(it) }, close,
            note = R.string.change_password_text, suggest = Settings::suggestPassword)
        Dialog.NAME -> EditDialog(R.string.network_name, prefs.networkName, R.string.network_name_rule, { Regex("[a-z0-9]([a-z0-9-]{0,30}[a-z0-9])?").matches(it.lowercase()) },
            { settings.setNetworkName(it.lowercase()) }, close, suffix = ".local")
        Dialog.PORT -> EditDialog(R.string.port, prefs.port.toString(), R.string.port_rule, { (it.toIntOrNull() ?: 0) in 1024..65535 }, { settings.setPort(it.toInt()) }, close,
            note = R.string.restart_note, number = true)
        Dialog.AUTO_OFF -> ChoiceDialog(R.string.auto_off, listOf(30, 60, 120, 240, 0), prefs.autoOffMinutes, { autoOffLabel(it) }, settings::setAutoOff, close)
        Dialog.LANGUAGE -> if (Build.VERSION.SDK_INT >= 33) ChoiceDialog(R.string.language, listOf("", "de", "en"), currentLanguage(), { languageLabel(it) }, {
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(it)
        }, close)
        null -> {}
    }
}

@RequiresApi(33)
@Composable
private fun currentLanguage(): String =
    LocalContext.current.getSystemService(LocaleManager::class.java)?.applicationLocales?.takeIf { !it.isEmpty }?.get(0)?.language.orEmpty()

@Composable
private fun languageLabel(tag: String) = when (tag) {
    "de" -> "Deutsch"
    "en" -> "English"
    else -> stringResource(R.string.language_system)
}

@Composable
private fun autoOffLabel(minutes: Int) =
    if (minutes == 0) stringResource(R.string.auto_off_never) else pluralStringResource(R.plurals.after_minutes, minutes, minutes)

@Composable
private fun Section(title: Int, items: List<Item>) {
    val c = MaterialTheme.colorScheme
    val colors = ListItemDefaults.segmentedColors(containerColor = c.surfaceContainer)
    Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SectionTitle(title)
        Spacer(Modifier.height(6.dp))
        items.forEachIndexed { i, item ->
            val shapes = ListItemDefaults.segmentedShapes(i, items.size)
            val leading: @Composable () -> Unit = { Badge(item.icon, MaterialShapes.Cookie9Sided.toShape(), c.secondaryContainer, c.onSecondaryContainer) }
            val support: (@Composable () -> Unit)? = item.text?.let { { Text(it) } }
            if (item.onClick != null) SegmentedListItem(onClick = item.onClick, shapes = shapes, colors = colors, leadingContent = leading, supportingContent = support, trailingContent = item.trailing) { Text(stringResource(item.title)) }
            else SegmentedListItem(shapes = shapes, colors = colors, leadingContent = leading, supportingContent = support, trailingContent = item.trailing) { Text(stringResource(item.title)) }
        }
    }
}

@Composable
private fun EditDialog(
    title: Int, initial: String, rule: Int, valid: (String) -> Boolean, onSave: (String) -> Unit, onClose: () -> Unit,
    note: Int? = null, suffix: String? = null, number: Boolean = false, suggest: (() -> String)? = null,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val ok = valid(text.trim())
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (note != null) Text(stringResource(note))
                OutlinedTextField(
                    text, { text = it.take(64) }, Modifier.fillMaxWidth(), singleLine = true, isError = !ok, shape = MaterialTheme.shapes.large,
                    supportingText = { Text(stringResource(rule)) }, suffix = suffix?.let { { Text(it) } },
                    trailingIcon = suggest?.let { { IconButton({ text = it() }, shapes = IconButtonDefaults.shapes()) { Icon(painterResource(R.drawable.refresh), stringResource(R.string.suggest)) } } },
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
                )
            }
        },
        confirmButton = { Button({ if (text.trim() != initial) onSave(text.trim()); onClose() }, enabled = ok, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClose, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun <T> ChoiceDialog(title: Int, options: List<T>, selected: T, label: @Composable (T) -> String, onPick: (T) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(title)) },
        text = {
            Column {
                options.forEach { o ->
                    Row(Modifier.fillMaxWidth().selectable(o == selected, role = Role.RadioButton) { onPick(o); onClose() }.padding(vertical = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                        RadioButton(o == selected, null)
                        Text(label(o), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.cancel)) } },
    )
}
