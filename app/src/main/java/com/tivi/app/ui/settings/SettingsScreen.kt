package com.tivi.app.ui.settings

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivi.app.data.model.PlaylistConfig
import com.tivi.app.data.model.PlaylistType
import com.tivi.app.data.model.RemoteAction
import com.tivi.app.data.model.RemoteButton
import com.tivi.app.data.model.RemoteContext
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.components.TvGlassPillItem
import com.tivi.app.ui.theme.TiViColors

private enum class SettingsSection(val label: String) {
    PLAYLISTS("Wiedergabelisten"),
    REMOTE("Fernbedienung"),
    STORAGE("Speicher & SMB"),
    ABOUT("Über TiVi")
}

@Composable
fun SettingsScreen(
    playlistConfig: PlaylistConfig,
    isLoading: Boolean,
    statusMessage: String?,
    remoteMappings: Map<RemoteContext, Map<RemoteButton, RemoteAction>>,
    onLoadPlaylist: (PlaylistConfig) -> Unit,
    onUpdateRemoteBinding: (RemoteContext, RemoteButton, RemoteAction) -> Unit,
    onResetRemoteContext: (RemoteContext) -> Unit,
    onPreviewReminder: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeSection by remember { mutableStateOf(SettingsSection.PLAYLISTS) }

    Row(
        modifier = modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Left frosted glass settings navigation
        GlassPanel(
            modifier = Modifier
                .width(240.dp)
                .fillMaxHeight(),
            cornerRadius = 24.dp,
            backgroundColor = TiViColors.GlassSurfaceSubtle
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "EINSTELLUNGEN",
                    color = TiViColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
                SettingsSection.entries.forEach { sec ->
                    val icon = when (sec) {
                        SettingsSection.PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
                        SettingsSection.REMOTE -> Icons.Rounded.SettingsRemote
                        SettingsSection.STORAGE -> Icons.Rounded.Folder
                        SettingsSection.ABOUT -> Icons.Rounded.Info
                    }
                    TvGlassPillItem(
                        text = sec.label,
                        selected = sec == activeSection,
                        onClick = { activeSection = sec },
                        icon = icon,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Right panel content
        GlassPanel(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            cornerRadius = 24.dp,
            backgroundColor = TiViColors.GlassSurfaceSubtle
        ) {
            when (activeSection) {
                SettingsSection.PLAYLISTS -> PlaylistWizardPanel(
                    current = playlistConfig,
                    isLoading = isLoading,
                    statusMessage = statusMessage,
                    onSubmit = onLoadPlaylist
                )
                SettingsSection.REMOTE -> RemoteSettingsPanel(
                    remoteMappings = remoteMappings,
                    onUpdateBinding = onUpdateRemoteBinding,
                    onResetContext = onResetRemoteContext
                )
                SettingsSection.STORAGE -> StorageSmbPanel(onPreviewReminder = onPreviewReminder)
                SettingsSection.ABOUT -> AboutPanel()
            }
        }
    }
}

@Composable
private fun PlaylistWizardPanel(
    current: PlaylistConfig,
    isLoading: Boolean,
    statusMessage: String?,
    onSubmit: (PlaylistConfig) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    var selectedType by remember(current.type) { mutableStateOf(current.type) }
    var m3uUrl by remember(current.m3uUrl) { mutableStateOf(current.m3uUrl) }
    var epgUrl by remember(current.epgUrl) { mutableStateOf(current.epgUrl) }
    var host by remember(current.xtreamHost) { mutableStateOf(current.xtreamHost) }
    var user by remember(current.xtreamUsername) { mutableStateOf(current.xtreamUsername) }
    var pass by remember(current.xtreamPassword) { mutableStateOf(current.xtreamPassword) }

    // D-Pad up/down escape so Fire TV & Android TV remotes never get trapped inside text fields
    fun Modifier.tvFieldEscape(): Modifier = onPreviewKeyEvent { ev ->
        val n = ev.nativeKeyEvent
        if (n.action == KeyEvent.ACTION_DOWN) {
            when (n.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    keyboard?.hide()
                    focusManager.moveFocus(FocusDirection.Down)
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    keyboard?.hide()
                    focusManager.moveFocus(FocusDirection.Up)
                    true
                }
                else -> false
            }
        } else false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Playlist hinzufügen", color = TiViColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Text("Wähle den Typ deiner Quelle per Fernbedienung aus", color = TiViColors.TextSecondary, fontSize = 14.sp)

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlaylistType.entries.forEach { type ->
                TvGlassPillItem(
                    text = type.label,
                    selected = selectedType == type,
                    onClick = { selectedType = type }
                )
            }
        }

        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = TiViColors.GlassSurface,
            unfocusedContainerColor = TiViColors.GlassSurfaceSubtle,
            focusedBorderColor = TiViColors.FocusWhite,
            unfocusedBorderColor = TiViColors.GlassBorder,
            focusedTextColor = TiViColors.TextPrimary,
            unfocusedTextColor = TiViColors.TextPrimary,
            cursorColor = TiViColors.FocusWhite
        )

        when (selectedType) {
            PlaylistType.M3U -> {
                OutlinedTextField(
                    value = m3uUrl,
                    onValueChange = { m3uUrl = it },
                    label = { Text("M3U-URL") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().tvFieldEscape()
                )
                OutlinedTextField(
                    value = epgUrl,
                    onValueChange = { epgUrl = it },
                    label = { Text("XMLTV EPG-URL (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        keyboard?.hide()
                        focusManager.moveFocus(FocusDirection.Down)
                    }),
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().tvFieldEscape()
                )
            }
            PlaylistType.XTREAM -> {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Server-URL (z. B. http://server:8080)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().tvFieldEscape()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        label = { Text("Benutzername") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Right) }),
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).tvFieldEscape()
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Passwort") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            keyboard?.hide()
                            focusManager.moveFocus(FocusDirection.Down)
                        }),
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).tvFieldEscape()
                    )
                }
            }
            PlaylistType.DEMO -> {
                Text(
                    "Lädt sofort die vorinstallierten deutschen Demo-Sender, den EPG-Zeitplan sowie Demo-Filme & Serien im Apple TV Design.",
                    color = TiViColors.TextSecondary,
                    fontSize = 14.sp
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvActionButton(
                text = if (isLoading) "Lädt…" else "Speichern & Laden",
                primary = true,
                onClick = {
                    if (!isLoading) {
                        onSubmit(
                            PlaylistConfig(
                                type = selectedType,
                                name = selectedType.label,
                                m3uUrl = m3uUrl,
                                epgUrl = epgUrl,
                                xtreamHost = host,
                                xtreamUsername = user,
                                xtreamPassword = pass
                            )
                        )
                    }
                }
            )
        }

        if (!statusMessage.isNullOrBlank()) {
            Text(statusMessage, color = TiViColors.TextPrimary, fontSize = 13.sp)
        }
    }
}

@Composable
private fun StorageSmbPanel(onPreviewReminder: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Speicher, Backup & Overlays", color = TiViColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        SettingsInfoRow("Aufnahmeordner", "Vorbereitet für lokal / SMB-Netzlaufwerk")
        SettingsInfoRow("Senderlogos-Ordner", "Automatisch über M3U / Xtream geladen")
        SettingsInfoRow("Backup & Wiederherstellen", "Einstellungen werden automatisch in DataStore gesichert")
        Spacer(Modifier.height(6.dp))
        TvActionButton(
            text = "Erinnerungs-Overlay testen",
            icon = Icons.Rounded.Notifications,
            onClick = onPreviewReminder
        )
    }
}

@Composable
private fun AboutPanel() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("TiVi für Android TV & Fire TV", color = TiViColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassBadge("Version 1.0.0")
            GlassBadge("100% Fernbedienung")
            GlassBadge("Media3 ExoPlayer")
            GlassBadge("tvOS Glass UI")
        }
        Text(
            "Optimiert für Android TV, Google TV und Amazon Fire TV (ohne Touch). Unterstützt M3U-Playlists, XMLTV-EPG, Xtream Codes (Live TV, Filme & Serien), Bild-in-Bild und frei belegbare Fernbedienungstasten.",
            color = TiViColors.TextSecondary,
            fontSize = 14.sp,
            lineHeight = 21.sp
        )
        Spacer(Modifier.height(4.dp))
        SettingsInfoRow("Live-Player (Standard)", "OK = Senderliste  •  OK (lang) = Schnellmenü  •  ▲/▼ / CH± = Zappen  •  ◀ = Vorheriger Sender  •  ▶ = Info-Leiste  •  0–9 = Kanalnummer")
        SettingsInfoRow("Filme & Serien (VOD)", "Play/Pause = Pause  •  ◀/▶ = ±10 Sek.  •  RW/FF = ±30 Sek.  •  Zurück = Beenden")
        SettingsInfoRow("Fire TV & TV-Tasten", "Menü (≡) = Einstellungen/Schnellmenü  •  Rot = Favorit  •  Grün = Senderliste  •  Gelb = Vorheriger Sender  •  Blau = Bild-in-Bild")
    }
}

@Composable
private fun SettingsInfoRow(title: String, value: String) {
    GlassPanel(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        backgroundColor = TiViColors.GlassSurfaceSubtle
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(title, color = TiViColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(value, color = TiViColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}
