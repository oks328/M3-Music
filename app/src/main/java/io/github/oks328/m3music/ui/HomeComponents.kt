@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.oks328.m3music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import io.github.oks328.m3music.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.oks328.m3music.account.*

@Composable
internal fun CollectionCard(item: AccountItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Artwork(item.artworkUrl, Modifier.fillMaxWidth().aspectRatio(1f))
            Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotBlank()) Text(item.subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun AccountSettingsDialog(
    state: AccountState,
    actions: AccountActions,
    wifiOnly: Boolean,
    onWifiOnlyChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    if (showAbout) {
        AboutDialog(onBack = { showAbout = false })
        return
    }
    if (showSettings) {
        val appearance = io.github.oks328.m3music.ui.theme.LocalMusicAppearance.current
        AlertDialog(onDismissRequest = { showSettings = false }, title = { Text("Settings") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SettingsSection("Downloads") {
                    SettingsToggle("Download on Wi-Fi only", wifiOnly, onWifiOnlyChanged)
                }
                SettingsSection("Appearance") {
                    Column {
                        Text("App style", Modifier.padding(top = 8.dp).semantics { heading() },
                            style = MaterialTheme.typography.bodyLarge)
                        Column(Modifier.selectableGroup()) {
                            StyleOption("M3 Expressive", !appearance.translucent) { appearance.changeTranslucent(false) }
                            StyleOption("Artwork", appearance.translucent) { appearance.changeTranslucent(true) }
                        }
                        if (android.os.Build.VERSION.SDK_INT >= 31) {
                            SettingsToggle("Use wallpaper colors", appearance.wallpaperColors, appearance.changeWallpaperColors)
                        }
                    }
                }
                FilledTonalButton(onClick = { showAbout = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("About")
                }
            }
        }, confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
            dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Back") } })
        return
    }
    var confirmDisconnect by remember { mutableStateOf(false) }
    if (confirmDisconnect) AlertDialog(onDismissRequest = { confirmDisconnect = false },
        title = { Text("Disconnect YouTube Music?") }, text = { Text("Removes the saved session. Your local playlists and downloads stay.") },
        confirmButton = { TextButton(onClick = { actions.disconnect(); onDismiss() }) { Text("Disconnect") } },
        dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text("Cancel") } })
    else AlertDialog(onDismissRequest = onDismiss, title = { Text("Your account") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.profile != null) {
                Text(state.profile.name, style = MaterialTheme.typography.titleLarge)
                if (state.profile.handle.isNotBlank()) Text(state.profile.handle)
                Text("Connected to YouTube Music", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { confirmDisconnect = true }) { Text("Disconnect account") }
            } else {
                Text("Connect your YouTube Music library to make yourself at home.")
                Button(onClick = { onDismiss(); actions.signIn() }) { Text("Connect Google account") }
            }
            OutlinedButton(onClick = { showSettings = true }) { Text("Settings") }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } })
}

@Composable
private fun AboutDialog(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    val uriHandler = LocalUriHandler.current
    var linkError by remember { mutableStateOf(false) }
    val openLink: (String) -> Unit = { url ->
        linkError = runCatching { uriHandler.openUri(url) }.isFailure
    }
    AlertDialog(
        onDismissRequest = onBack,
        title = { Text("About") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                    Text("Version $version", style = MaterialTheme.typography.bodyMedium)
                }
                Column {
                    TextButton(onClick = { openLink("https://github.com/oks328/M3-Music") }) {
                        Text("Project on GitHub")
                    }
                    TextButton(onClick = { openLink("https://github.com/oks328/M3-Music/blob/main/LICENSE") }) {
                        Text("GPL-3.0-or-later license")
                    }
                }
                Text("Credits", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Text("Square informed the YouTube Music integration. PixelPlayer inspired the player design. LRCLIB provides lyrics.")
                if (linkError) Text("Could not open the link.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = onBack) { Text("Back") } },
    )
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary)
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { content() }
        }
    }
}

@Composable
private fun StyleOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SettingsToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}


@Composable
internal fun OfflineNotice(onOpenDownloads: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Looks like you're offline", style = MaterialTheme.typography.titleLarge)
        Text("You can still play music you've saved in Downloads.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(onClick = onOpenDownloads) { Text("Go to Downloads") }
    }
}
