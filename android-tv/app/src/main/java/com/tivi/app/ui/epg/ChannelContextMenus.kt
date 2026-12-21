package com.tivi.app.ui.epg

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivi.app.data.model.Channel
import com.tivi.app.ui.components.StreamQuartBottomHintBar
import com.tivi.app.ui.components.StreamQuartTopClock
import com.tivi.app.ui.theme.TiViColors

@Composable
fun StreamQuartRightDrawer(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x8A000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.CenterEnd
    ) {
        Column(
            modifier = Modifier
                .width(380.dp)
                .fillMaxHeight()
                .background(Color(0xF50E151E))
                .border(0.8.dp, Color(0x28FFFFFF))
                .clickable(enabled = false) {}
                .padding(horizontal = 24.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "TiVi",
                        color = TiViColors.Accent,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    StreamQuartTopClock()
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = title,
                    color = TiViColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = TiViColors.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(16.dp))
                content()
            }

            Column {
                HorizontalDivider(color = Color(0x24FFFFFF))
                Spacer(Modifier.height(10.dp))
                StreamQuartBottomHintBar("OK · Wählen | Zurück")
            }
        }
    }
}

@Composable
fun DrawerMenuRow(
    icon: ImageVector,
    label: String,
    trailing: String? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg by animateColorAsState(
        targetValue = if (focused) Color(0x26E6C97A) else Color.Transparent,
        label = "drawerRowBg"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(
                width = if (focused) 1.3.dp else 0.dp,
                color = if (focused) TiViColors.Accent else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (focused || selected) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(TiViColors.Accent)
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (focused || selected) TiViColors.Accent else TiViColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            color = if (focused || selected) TiViColors.TextPrimary else TiViColors.TextSecondary,
            fontSize = 15.sp,
            fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                color = TiViColors.Accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun ChannelsMenuDrawer(
    channel: Channel?,
    onDismiss: () -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onStartManageFavorites: () -> Unit,
    onOpenCreateGroup: () -> Unit,
    onStartCopyChannels: () -> Unit,
    onStartReorderChannels: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    StreamQuartRightDrawer(
        title = "Sendermenü",
        subtitle = channel?.name,
        onDismiss = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (channel != null) {
                DrawerMenuRow(
                    icon = if (channel.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    label = if (channel.isFavorite) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen",
                    onClick = {
                        onToggleFavorite(channel)
                        onDismiss()
                    },
                    modifier = Modifier.focusRequester(firstFocus)
                )
            }
            DrawerMenuRow(
                icon = Icons.Rounded.Star,
                label = "Favoriten verwalten (Mehrfach)",
                onClick = {
                    onStartManageFavorites()
                    onDismiss()
                },
                modifier = if (channel == null) Modifier.focusRequester(firstFocus) else Modifier
            )
            DrawerMenuRow(
                icon = Icons.Rounded.AddCircleOutline,
                label = "Gruppe erstellen",
                onClick = {
                    onOpenCreateGroup()
                    onDismiss()
                }
            )
            DrawerMenuRow(
                icon = Icons.Rounded.ContentCopy,
                label = "Sender kopieren / verschieben",
                onClick = {
                    onStartCopyChannels()
                    onDismiss()
                }
            )
            HorizontalDivider(color = Color(0x1EFFFFFF), modifier = Modifier.padding(vertical = 6.dp))
            DrawerMenuRow(
                icon = Icons.Rounded.Sort,
                label = "Sender manuell sortieren",
                onClick = {
                    onStartReorderChannels()
                    onDismiss()
                }
            )
            DrawerMenuRow(
                icon = Icons.Rounded.Settings,
                label = "Einstellungen",
                onClick = {
                    onOpenSettings()
                    onDismiss()
                }
            )
        }
    }
}

@Composable
fun GroupsMenuDrawer(
    groupName: String,
    isCustomGroup: Boolean,
    isLocked: Boolean,
    allGroups: List<String>,
    hiddenGroups: Set<String>,
    onDismiss: () -> Unit,
    onDeleteGroup: (String) -> Unit,
    onToggleGroupVisibility: (String) -> Unit,
    onStartReorderGroups: () -> Unit,
    onToggleGroupLock: (String) -> Unit
) {
    var showManageList by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(showManageList) { runCatching { firstFocus.requestFocus() } }

    StreamQuartRightDrawer(
        title = if (showManageList) "Gruppen verwalten" else "Gruppenmenü",
        subtitle = groupName,
        onDismiss = onDismiss
    ) {
        if (!showManageList) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isCustomGroup) {
                    DrawerMenuRow(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Gruppe löschen",
                        onClick = {
                            onDeleteGroup(groupName)
                            onDismiss()
                        },
                        modifier = Modifier.focusRequester(firstFocus)
                    )
                }
                DrawerMenuRow(
                    icon = Icons.Rounded.Visibility,
                    label = "Gruppen verwalten (Ein/Aus)",
                    onClick = { showManageList = true },
                    modifier = if (!isCustomGroup) Modifier.focusRequester(firstFocus) else Modifier
                )
                DrawerMenuRow(
                    icon = Icons.Rounded.Sort,
                    label = "Gruppen manuell sortieren",
                    onClick = {
                        onStartReorderGroups()
                        onDismiss()
                    }
                )
                DrawerMenuRow(
                    icon = Icons.Rounded.Lock,
                    label = if (isLocked) "Gruppensperre aufheben" else "Gruppe sperren (PIN)",
                    trailing = if (isLocked) "Gesperrt" else "Offen",
                    onClick = {
                        onToggleGroupLock(groupName)
                        onDismiss()
                    }
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item {
                    DrawerMenuRow(
                        icon = Icons.Rounded.Sort,
                        label = "Gruppensortierung → Manuell",
                        onClick = {
                            onStartReorderGroups()
                            onDismiss()
                        },
                        modifier = Modifier.focusRequester(firstFocus)
                    )
                    HorizontalDivider(color = Color(0x1EFFFFFF), modifier = Modifier.padding(vertical = 6.dp))
                }
                items(allGroups, key = { it }) { g ->
                    val isHidden = g in hiddenGroups
                    DrawerMenuRow(
                        icon = if (isHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        label = g,
                        trailing = if (isHidden) "Aus" else "Ein",
                        selected = !isHidden,
                        onClick = { onToggleGroupVisibility(g) }
                    )
                }
            }
        }
    }
}

@Composable
fun CopyChannelsTargetDrawer(
    selectedCount: Int,
    targetGroups: List<String>,
    sourceGroup: String,
    onDismiss: () -> Unit,
    onCreateGroup: () -> Unit,
    onCopyToGroup: (String) -> Unit,
    onMoveToGroup: (String) -> Unit
) {
    var chosenGroup by remember { mutableStateOf<String?>(null) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(chosenGroup) { runCatching { firstFocus.requestFocus() } }

    StreamQuartRightDrawer(
        title = if (chosenGroup == null) "Zielgruppe wählen" else "Aktion wählen",
        subtitle = "$selectedCount Sender ausgewählt",
        onDismiss = onDismiss
    ) {
        if (chosenGroup == null) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item {
                    DrawerMenuRow(
                        icon = Icons.Rounded.AddCircleOutline,
                        label = "Neue Gruppe erstellen",
                        onClick = onCreateGroup,
                        modifier = Modifier.focusRequester(firstFocus)
                    )
                    HorizontalDivider(color = Color(0x1EFFFFFF), modifier = Modifier.padding(vertical = 6.dp))
                }
                items(targetGroups.filterNot { it == "Favoriten" || it == "Alle Kanäle" }, key = { it }) { g ->
                    DrawerMenuRow(
                        icon = Icons.Rounded.PlaylistAdd,
                        label = g,
                        onClick = { chosenGroup = g }
                    )
                }
            }
        } else {
            val target = chosenGroup!!
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DrawerMenuRow(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Nach \"$target\" kopieren",
                    onClick = {
                        onCopyToGroup(target)
                        onDismiss()
                    },
                    modifier = Modifier.focusRequester(firstFocus)
                )
                if (target != sourceGroup) {
                    DrawerMenuRow(
                        icon = Icons.Rounded.CheckBox,
                        label = "Nach \"$target\" verschieben",
                        onClick = {
                            onMoveToGroup(target)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
