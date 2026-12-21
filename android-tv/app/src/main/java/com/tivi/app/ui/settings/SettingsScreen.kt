package com.tivi.app.ui.settings

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivi.app.data.model.AppColorTheme
import com.tivi.app.data.model.ChannelNameCleanerConfig
import com.tivi.app.data.model.DesignConfig
import com.tivi.app.data.model.EpgDesignMode
import com.tivi.app.data.model.ParentalControlConfig
import com.tivi.app.data.model.PlayerOverlayDesign
import com.tivi.app.data.model.PlaylistConfig
import com.tivi.app.data.model.PlaylistType
import com.tivi.app.data.model.RemoteAction
import com.tivi.app.data.model.RemoteButton
import com.tivi.app.data.model.RemoteContext
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
import com.tivi.app.ui.components.PinEntryDialog
import com.tivi.app.ui.components.TextInputDialog
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.components.TvGlassPillItem
import com.tivi.app.ui.theme.TiViColors
import com.tivi.app.ui.theme.paletteFor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SettingsSection(val label: String) {
    PLAYLISTS("1. Playlist & Verbindungen"),
    PLAYBACK("2. Wiedergabe & Player"),
    DESIGN("3. Erscheinungsbild & Designs"),
    REMOTE("4. Fernbedienung & Tasten"),
    PARENTAL("5. Kindersicherung & TV-Guide"),
    STORAGE("6. Datenschutz & Speicher"),
    ABOUT("7. Informationen & Updates")
}

@Composable
fun SettingsScreen(
    playlistConfig: PlaylistConfig,
    designConfig: DesignConfig,
    channelCount: Int,
    groupCount: Int,
    vodCount: Int,
    epgCount: Int,
    isLoading: Boolean,
    loadingProgress: String?,
    statusMessage: String?,
    backupMessage: String? = null,
    remoteMappings: Map<RemoteContext, Map<RemoteButton, RemoteAction>>,
    onLoadPlaylist: (PlaylistConfig) -> Unit,
    onSyncPlaylist: () -> Unit,
    onUpdateDesign: ((DesignConfig) -> DesignConfig) -> Unit,
    onUpdateRemoteBinding: (RemoteContext, RemoteButton, RemoteAction) -> Unit,
    onResetRemoteContext: (RemoteContext) -> Unit,
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onClearHistory: () -> Unit = {},
    onClearFavorites: () -> Unit = {},
    onPreviewReminder: () -> Unit,
    parentalControl: ParentalControlConfig = ParentalControlConfig(),
    nameCleaner: ChannelNameCleanerConfig = ChannelNameCleanerConfig(),
    availableGroups: List<String> = emptyList(),
    onUpdateParentalControl: (ParentalControlConfig) -> Unit = {},
    onToggleGroupLock: (String) -> Unit = {},
    onUpdateNameCleaner: (ChannelNameCleanerConfig) -> Unit = {},
    onShowToast: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var activeSection by remember { mutableStateOf(SettingsSection.PLAYLISTS) }

    Row(
        modifier = modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Left frosted glass settings navigation (6 unified sections)
        GlassPanel(
            modifier = Modifier
                .width(275.dp)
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
                        SettingsSection.PLAYBACK -> Icons.Rounded.PlayCircle
                        SettingsSection.DESIGN -> Icons.Rounded.Palette
                        SettingsSection.REMOTE -> Icons.Rounded.SettingsRemote
                        SettingsSection.PARENTAL -> Icons.Rounded.Lock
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
                    channelCount = channelCount,
                    groupCount = groupCount,
                    vodCount = vodCount,
                    epgCount = epgCount,
                    isLoading = isLoading,
                    loadingProgress = loadingProgress,
                    statusMessage = statusMessage,
                    onSubmit = onLoadPlaylist,
                    onSyncNow = onSyncPlaylist
                )
                SettingsSection.PLAYBACK -> PlaybackSettingsPanel(
                    design = designConfig,
                    onUpdateDesign = onUpdateDesign
                )
                SettingsSection.DESIGN -> DesignSettingsPanel(
                    design = designConfig,
                    onUpdateDesign = onUpdateDesign
                )
                SettingsSection.REMOTE -> RemoteSettingsPanel(
                    remoteMappings = remoteMappings,
                    onUpdateBinding = onUpdateRemoteBinding,
                    onResetContext = onResetRemoteContext
                )
                SettingsSection.PARENTAL -> ParentalAndGuidePanel(
                    design = designConfig,
                    parental = parentalControl,
                    nameCleaner = nameCleaner,
                    availableGroups = availableGroups,
                    onUpdateDesign = onUpdateDesign,
                    onUpdateParental = onUpdateParentalControl,
                    onToggleGroupLock = onToggleGroupLock,
                    onUpdateNameCleaner = onUpdateNameCleaner,
                    onShowToast = onShowToast
                )
                SettingsSection.STORAGE -> StorageSmbPanel(
                    backupMessage = backupMessage,
                    onExportBackup = onExportBackup,
                    onImportBackup = onImportBackup,
                    onClearHistory = onClearHistory,
                    onClearFavorites = onClearFavorites,
                    onPreviewReminder = onPreviewReminder
                )
                SettingsSection.ABOUT -> AboutPanel()
            }
        }
    }
}

@Composable
private fun PlaylistWizardPanel(
    current: PlaylistConfig,
    channelCount: Int,
    groupCount: Int,
    vodCount: Int,
    epgCount: Int,
    isLoading: Boolean,
    loadingProgress: String?,
    statusMessage: String?,
    onSubmit: (PlaylistConfig) -> Unit,
    onSyncNow: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    var selectedType by remember(current.type) { mutableStateOf(current.type) }
    var playlistName by remember(current.name) { mutableStateOf(current.name) }
    var m3uUrl by remember(current.m3uUrl) { mutableStateOf(current.m3uUrl) }
    var epgUrl by remember(current.epgUrl) { mutableStateOf(current.epgUrl) }
    var host by remember(current.xtreamHost) { mutableStateOf(current.xtreamHost) }
    var user by remember(current.xtreamUsername) { mutableStateOf(current.xtreamUsername) }
    var pass by remember(current.xtreamPassword) { mutableStateOf(current.xtreamPassword) }
    var xtreamFormat by remember(current.xtreamFormat) { mutableStateOf(current.xtreamFormat) }
    var autoSyncOnStart by remember(current.autoSyncOnStart) { mutableStateOf(current.autoSyncOnStart) }
    var loadEpg by remember(current.loadEpg) { mutableStateOf(current.loadEpg) }

    val syncFmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY) }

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

    fun buildConfig(): PlaylistConfig = PlaylistConfig(
        type = selectedType,
        name = playlistName.trim().ifBlank { selectedType.label },
        m3uUrl = m3uUrl.trim(),
        epgUrl = epgUrl.trim(),
        xtreamHost = host.trim(),
        xtreamUsername = user.trim(),
        xtreamPassword = pass.trim(),
        xtreamFormat = xtreamFormat,
        autoSyncOnStart = autoSyncOnStart,
        loadEpg = loadEpg,
        lastSyncedMillis = current.lastSyncedMillis
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Playlist anlegen, bearbeiten & synchronisieren",
            color = TiViColors.TextPrimary,
            fontSize = 23.sp,
            fontWeight = FontWeight.SemiBold
        )

        // Current playlist overview card
        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            backgroundColor = TiViColors.GlassSurfaceSubtle
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Aktiv: ${current.name} (${current.type.label})",
                        color = TiViColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "$channelCount Live-Sender  •  $groupCount Gruppen  •  $vodCount Filme/Serien  •  $epgCount EPG",
                        color = TiViColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    if (current.lastSyncedMillis > 0L) {
                        Text(
                            text = "Zuletzt vollständig synchronisiert: ${syncFmt.format(Date(current.lastSyncedMillis))}",
                            color = TiViColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }
                TvActionButton(
                    text = if (isLoading) "Synchronisiert…" else "Aktualisieren",
                    icon = Icons.Rounded.Refresh,
                    onClick = { if (!isLoading) onSyncNow() }
                )
            }
        }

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

        OutlinedTextField(
            value = playlistName,
            onValueChange = { playlistName = it },
            label = { Text("Playlist-Name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth().tvFieldEscape()
        )

        when (selectedType) {
            PlaylistType.M3U -> {
                OutlinedTextField(
                    value = m3uUrl,
                    onValueChange = { m3uUrl = it },
                    label = { Text("M3U / M3U8 / M3U.GZ URL") },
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
                    label = { Text("XMLTV EPG-URL (optional – sonst automatisch aus M3U)") },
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
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).tvFieldEscape()
                    )
                }
                OutlinedTextField(
                    value = epgUrl,
                    onValueChange = { epgUrl = it },
                    label = { Text("Eigene XMLTV EPG-URL (leer lassen für Server-EPG)") },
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Stream-Format:", color = TiViColors.TextSecondary, fontSize = 13.sp)
                    TvGlassPillItem(
                        text = "HLS (.m3u8)",
                        selected = xtreamFormat == "m3u8",
                        onClick = { xtreamFormat = "m3u8" }
                    )
                    TvGlassPillItem(
                        text = "MPEG-TS (.ts)",
                        selected = xtreamFormat == "ts",
                        onClick = { xtreamFormat = "ts" }
                    )
                }
            }
            PlaylistType.DEMO -> {
                Text(
                    "Lädt sofort die vorinstallierten Demo-Sender, den EPG-Zeitplan sowie Demo-Filme & Serien.",
                    color = TiViColors.TextSecondary,
                    fontSize = 14.sp
                )
            }
        }

        // Playlist sync options
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvGlassPillItem(
                text = if (autoSyncOnStart) "✓ Auto-Sync beim Start" else "Auto-Sync beim Start: Aus",
                selected = autoSyncOnStart,
                onClick = { autoSyncOnStart = !autoSyncOnStart }
            )
            TvGlassPillItem(
                text = if (loadEpg) "✓ EPG komplett laden" else "EPG laden: Aus",
                selected = loadEpg,
                onClick = { loadEpg = !loadEpg }
            )
        }

        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvActionButton(
                text = if (isLoading) "Lädt komplette Playlist…" else "Speichern & Komplett laden",
                primary = true,
                onClick = {
                    if (!isLoading) onSubmit(buildConfig())
                }
            )
            TvActionButton(
                text = "Jetzt synchronisieren",
                icon = Icons.Rounded.Refresh,
                onClick = {
                    if (!isLoading) onSubmit(buildConfig())
                }
            )
        }

        if (!loadingProgress.isNullOrBlank()) {
            Text(loadingProgress, color = TiViColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        if (!statusMessage.isNullOrBlank()) {
            Text(statusMessage, color = TiViColors.TextPrimary, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DesignSettingsPanel(
    design: DesignConfig,
    onUpdateDesign: ((DesignConfig) -> DesignConfig) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Design & Layout auswählen", color = TiViColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Wähle dein bevorzugtes TV-Guide-Layout, Player-Overlay und Farbschema",
            color = TiViColors.TextSecondary,
            fontSize = 13.sp
        )

        // 1. EPG / Playlist Layout Design (IMG_5039, IMG_5040, IMG_5041, Apple Glass)
        Text("PLAYLIST- & TV-GUIDE-DESIGN", color = TiViColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EpgDesignMode.entries.forEach { mode ->
                val selected = design.epgDesign == mode
                TvGlassPillItem(
                    text = "${mode.label}  —  ${mode.subtitle}",
                    selected = selected,
                    icon = if (selected) Icons.Rounded.Check else null,
                    onClick = { onUpdateDesign { it.copy(epgDesign = mode) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 2. Player Overlay Design (IMG_5037 & IMG_5038 vs Apple Compact)
        Text("PLAYER-OVERLAY (BEI 1× / 2× ◀ LINKS)", color = TiViColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayerOverlayDesign.entries.forEach { overlay ->
                val selected = design.playerOverlay == overlay
                TvGlassPillItem(
                    text = "${overlay.label}  —  ${overlay.subtitle}",
                    selected = selected,
                    icon = if (selected) Icons.Rounded.Check else null,
                    onClick = { onUpdateDesign { it.copy(playerOverlay = overlay) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 3. Color Theme selector
        Text("FARBSCHEMA", color = TiViColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppColorTheme.entries.forEach { theme ->
                val selected = design.colorTheme == theme
                val pal = paletteFor(theme)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(pal.accent)
                    )
                    TvGlassPillItem(
                        text = "${theme.label}  —  ${theme.subtitle}",
                        selected = selected,
                        icon = if (selected) Icons.Rounded.Check else null,
                        onClick = { onUpdateDesign { it.copy(colorTheme = theme) } },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4. Live Video Preview toggle inside EPG
        Text("EPG-OPTIONEN", color = TiViColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        TvGlassPillItem(
            text = if (design.livePreviewInEpg) "✓ Live-Video im EPG-Vorschaufenster abspielen: Ein" else "Live-Video im EPG-Vorschaufenster abspielen: Aus",
            selected = design.livePreviewInEpg,
            onClick = { onUpdateDesign { it.copy(livePreviewInEpg = !it.livePreviewInEpg) } },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun PlaybackSettingsPanel(
    design: DesignConfig,
    onUpdateDesign: ((DesignConfig) -> DesignConfig) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Wiedergabe & Player", color = TiViColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Konfiguriere TV-Autostart, Episoden-Automatik, Live-Vorschau und die MKV/H.265/VLC-Wiedergabe.",
            color = TiViColors.TextSecondary,
            fontSize = 13.sp
        )

        TvGlassPillItem(
            text = if (design.autoStartLastChannel) "✓ TV-Autostart beim Öffnen (letzten Sender sofort im Vollbild starten): Ein"
            else "TV-Autostart beim Öffnen (letzten Sender sofort im Vollbild starten): Aus",
            selected = design.autoStartLastChannel,
            icon = if (design.autoStartLastChannel) Icons.Rounded.Check else null,
            onClick = { onUpdateDesign { it.copy(autoStartLastChannel = !it.autoStartLastChannel) } },
            modifier = Modifier.fillMaxWidth()
        )

        TvGlassPillItem(
            text = if (design.autoPlayNextEpisode) "✓ Automatisch nächste Episode starten (Serien Auto-Next): Ein"
            else "Automatisch nächste Episode starten (Serien Auto-Next): Aus",
            selected = design.autoPlayNextEpisode,
            icon = if (design.autoPlayNextEpisode) Icons.Rounded.Check else null,
            onClick = { onUpdateDesign { it.copy(autoPlayNextEpisode = !it.autoPlayNextEpisode) } },
            modifier = Modifier.fillMaxWidth()
        )

        TvGlassPillItem(
            text = if (design.livePreviewInEpg) "✓ Live-Video im EPG-Vorschaufenster abspielen: Ein"
            else "Live-Video im EPG-Vorschaufenster abspielen: Aus",
            selected = design.livePreviewInEpg,
            icon = if (design.livePreviewInEpg) Icons.Rounded.Check else null,
            onClick = { onUpdateDesign { it.copy(livePreviewInEpg = !it.livePreviewInEpg) } },
            modifier = Modifier.fillMaxWidth()
        )

        SettingsInfoRow(
            "VOD- & Live-Engine (iOS VLCKit-Parität)",
            "VLC/3.0.20 User-Agent • Media3 MKV/MP4/TS/HLS Hardware- & Software-Decoder-Fallback • Automatischer MP4-Fallback • Tonspur- & Untertitelwahl • Bildformat (Einpassen / Zoom / Strecken) • Direkte Übergabe an VLC für Android TV / Fire TV im Schnellmenü (OK lang / ≡)."
        )
    }
}

@Composable
private fun StorageSmbPanel(
    backupMessage: String?,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onClearHistory: () -> Unit,
    onClearFavorites: () -> Unit,
    onPreviewReminder: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Datenschutz, Backup & Speicher", color = TiViColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        SettingsInfoRow(
            "Plattformübergreifendes JSON-Backup",
            "Sichert Playlist-Zugangsdaten, Favoriten, Merkliste, Wiedergabefortschritte, gesehene Episoden und Design-Einstellungen lokal als tivi-backup.json (kompatibel mit Windows, macOS & iOS)."
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvActionButton(
                text = "Backup exportieren (JSON)",
                icon = Icons.Rounded.Download,
                primary = true,
                onClick = onExportBackup
            )
            TvActionButton(
                text = "Backup importieren (JSON)",
                icon = Icons.Rounded.Upload,
                onClick = onImportBackup
            )
        }
        if (!backupMessage.isNullOrBlank()) {
            Text(backupMessage, color = TiViColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }

        SettingsInfoRow(
            "Verlauf & persönliche Daten",
            "Zuletzt gesehene Sender, Filme/Serien-Fortschritte (Weiterschauen) sowie Favoriten & Merkliste verwalten."
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvActionButton(
                text = "Wiedergabeverlauf löschen",
                icon = Icons.Rounded.Delete,
                onClick = onClearHistory
            )
            TvActionButton(
                text = "Favoriten & Merkliste leeren",
                icon = Icons.Rounded.Delete,
                onClick = onClearFavorites
            )
            TvActionButton(
                text = "Erinnerungs-Overlay testen",
                icon = Icons.Rounded.Notifications,
                onClick = onPreviewReminder
            )
        }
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
            GlassBadge("Version 1.9.0 (Build 190)")
            GlassBadge("100% Fernbedienung")
            GlassBadge("Multi-Plattform-Parität")
            GlassBadge("MKV / H.265 / VLC")
        }
        Text(
            "Optimiert für Android TV, Google TV und Amazon Fire TV (ohne Touch) – vollständig abgestimmt auf iOS, Windows und macOS. Unterstützt komplette M3U- & Xtream-Playlists ohne Kanal-Limit, MKV/AVI/MP4/TS-Wiedergabe mit kompletter Player-Steuerleiste (Play/Pause, ±10s/±30s, Vorherige/Nächste, Stumm, Geschwindigkeit, Tonspur, Untertitel, Zoom & VLC), Auto-Next und JSON-Backup.",
            color = TiViColors.TextSecondary,
            fontSize = 14.sp,
            lineHeight = 21.sp
        )
        Spacer(Modifier.height(4.dp))
        SettingsInfoRow("Live-Player (Fernbedienung)", "OK = Sender & EPG  •  1× ◀ = Senderliste ohne EPG  •  2× ◀ = Gruppen  •  ▶ = Info & letzte Sender  •  OK (lang) / ≡ = Schnellmenü (inkl. Play/Pause, Vorh./Nächst., Stumm)  •  ▲/▼ = Zappen  •  0–9 = Kanalnummer")
        SettingsInfoRow("Filme & Serien (VOD-Player)", "▲/▼ = Komplette Player-Button-Leiste einblenden (Vorherige, -30s, -10s, Play/Pause, +10s, +30s, Nächste, Stumm, Speed, Menü)  •  OK / Play = Pause  •  ◀/▶ = ±10 Sek.  •  OK (lang) / ≡ = Tonspur, Untertitel, Zoom & VLC")
        SettingsInfoRow("TV-Guide (EPG)", "◀ = Gruppen / Menü öffnen  •  ▶ = EPG-Sendungen  •  OK = Vollbild starten  •  ● Rot = Favorit")
        SettingsInfoRow("Releases & Updates", "github.com/YakupKurmus/TiVi/releases  —  Installierte Version: v1.9.0 (Build 190)")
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

@Composable
private fun ParentalAndGuidePanel(
    design: DesignConfig,
    parental: ParentalControlConfig,
    nameCleaner: ChannelNameCleanerConfig,
    availableGroups: List<String>,
    onUpdateDesign: ((DesignConfig) -> DesignConfig) -> Unit,
    onUpdateParental: (ParentalControlConfig) -> Unit,
    onToggleGroupLock: (String) -> Unit,
    onUpdateNameCleaner: (ChannelNameCleanerConfig) -> Unit,
    onShowToast: (String) -> Unit
) {
    var showPinVerifyForToggle by remember { mutableStateOf(false) }
    var pinChangeStage by remember { mutableStateOf(0) } // 0=none, 1=old, 2=new, 3=confirm
    var pendingNewPin by remember { mutableStateOf("") }
    var showPrefixesDialog by remember { mutableStateOf(false) }
    var showSuffixesDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Kindersicherung & TV-Guide", color = TiViColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)

            // 1. Appearance -> Groups (Standardgruppen ausblenden)
            Text("Darstellung → Gruppen", color = TiViColors.Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvGlassPillItem(
                    text = if (design.hideFavoritesGroup) "Favoriten-Gruppe: Ausgeblendet" else "Favoriten-Gruppe: Sichtbar",
                    selected = design.hideFavoritesGroup,
                    onClick = { onUpdateDesign { it.copy(hideFavoritesGroup = !it.hideFavoritesGroup) } }
                )
                TvGlassPillItem(
                    text = if (design.hideAllChannelsGroup) "Alle-Kanäle-Gruppe: Ausgeblendet" else "Alle-Kanäle-Gruppe: Sichtbar",
                    selected = design.hideAllChannelsGroup,
                    onClick = { onUpdateDesign { it.copy(hideAllChannelsGroup = !it.hideAllChannelsGroup) } }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Zuletzt gesehene Sender:", color = TiViColors.TextSecondary, fontSize = 13.sp)
                listOf(5, 10, 15, 20).forEach { limit ->
                    TvGlassPillItem(
                        text = "$limit",
                        selected = design.recentChannelsLimit == limit,
                        onClick = { onUpdateDesign { it.copy(recentChannelsLimit = limit) } }
                    )
                }
            }

            // 2. Appearance -> TV Guide -> Channel names editor
            Spacer(Modifier.height(6.dp))
            Text("Darstellung → TV-Guide → Sendernamen-Editor", color = TiViColors.Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvGlassPillItem(
                    text = if (nameCleaner.enabled) "Sendernamen-Editor: Ein" else "Sendernamen-Editor: Aus",
                    selected = nameCleaner.enabled,
                    onClick = { onUpdateNameCleaner(nameCleaner.copy(enabled = !nameCleaner.enabled)) }
                )
                TvActionButton(
                    text = "Präfixe (${nameCleaner.prefixesToRemove.size})",
                    onClick = { showPrefixesDialog = true }
                )
                TvActionButton(
                    text = "Suffixe (${nameCleaner.suffixesToRemove.size})",
                    onClick = { showSuffixesDialog = true }
                )
            }
            Text(
                text = "Entfernte Präfixe: ${nameCleaner.prefixesToRemove.joinToString(", ").ifBlank { "Keine" }}  •  Suffixe: ${nameCleaner.suffixesToRemove.joinToString(", ").ifBlank { "Keine" }}",
                color = TiViColors.TextMuted,
                fontSize = 12.sp
            )

            // 3. Parental controls
            Spacer(Modifier.height(6.dp))
            Text("Kindersicherung", color = TiViColors.Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvGlassPillItem(
                    text = if (parental.enabled) "Kindersicherung: Ein" else "Kindersicherung: Aus",
                    selected = parental.enabled,
                    onClick = { showPinVerifyForToggle = true }
                )
                TvActionButton(
                    text = "PIN ändern",
                    onClick = { pinChangeStage = 1 }
                )
            }
            Text(
                text = "Standard-PIN: 0000. Hinweis: Die geänderte PIN kann nicht zurückgesetzt werden.",
                color = TiViColors.TextMuted,
                fontSize = 12.sp
            )

            if (availableGroups.isNotEmpty()) {
                Text("Gesperrte Gruppen:", color = TiViColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableGroups.take(6).forEach { grp ->
                        val locked = grp in parental.lockedGroups
                        TvGlassPillItem(
                            text = if (locked) "🔒 $grp" else grp,
                            selected = locked,
                            onClick = { onToggleGroupLock(grp) }
                        )
                    }
                }
            }
        }

        if (showPinVerifyForToggle) {
            PinEntryDialog(
                title = "Kindersicherung umschalten",
                onDismiss = { showPinVerifyForToggle = false },
                onConfirmPin = { entered ->
                    if (entered == parental.pin) {
                        onUpdateParental(parental.copy(enabled = !parental.enabled))
                        onShowToast(if (!parental.enabled) "Kindersicherung aktiviert" else "Kindersicherung deaktiviert")
                        showPinVerifyForToggle = false
                    } else {
                        onShowToast("Falsche PIN")
                    }
                }
            )
        }

        if (pinChangeStage > 0) {
            PinEntryDialog(
                title = when (pinChangeStage) {
                    1 -> "Alte PIN eingeben"
                    2 -> "Neue PIN eingeben"
                    else -> "Neue PIN bestätigen"
                },
                subtitle = "Hinweis: Die PIN kann nicht zurückgesetzt werden.",
                onDismiss = { pinChangeStage = 0 },
                onConfirmPin = { entered ->
                    when (pinChangeStage) {
                        1 -> if (entered == parental.pin) pinChangeStage = 2 else onShowToast("Falsche alte PIN")
                        2 -> {
                            pendingNewPin = entered
                            pinChangeStage = 3
                        }
                        3 -> if (entered == pendingNewPin) {
                            onUpdateParental(parental.copy(pin = entered))
                            onShowToast("Neue PIN gespeichert")
                            pinChangeStage = 0
                        } else {
                            onShowToast("PINs stimmen nicht überein")
                            pinChangeStage = 2
                        }
                    }
                }
            )
        }

        if (showPrefixesDialog) {
            TextInputDialog(
                title = "Präfixe entfernen (kommagetrennt)",
                initialValue = nameCleaner.prefixesToRemove.joinToString(", "),
                placeholder = "z. B. NL | , 4K | , DE | ",
                onDismiss = { showPrefixesDialog = false },
                onConfirm = { raw ->
                    val list = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    onUpdateNameCleaner(nameCleaner.copy(prefixesToRemove = list))
                    showPrefixesDialog = false
                }
            )
        }

        if (showSuffixesDialog) {
            TextInputDialog(
                title = "Suffixe entfernen (kommagetrennt)",
                initialValue = nameCleaner.suffixesToRemove.joinToString(", "),
                placeholder = "z. B. SD, HD, FHD",
                onDismiss = { showSuffixesDialog = false },
                onConfirm = { raw ->
                    val list = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    onUpdateNameCleaner(nameCleaner.copy(suffixesToRemove = list))
                    showSuffixesDialog = false
                }
            )
        }
    }
}
