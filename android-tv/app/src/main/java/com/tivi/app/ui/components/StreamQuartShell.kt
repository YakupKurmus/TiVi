package com.tivi.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivi.app.data.model.AppTab
import com.tivi.app.ui.theme.TiViColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StreamQuartTopClock(modifier: Modifier = Modifier) {
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(15_000L)
        }
    }
    val formatted = remember(nowMillis) {
        SimpleDateFormat("EEE d MMM  HH:mm", Locale.GERMAN).format(Date(nowMillis))
    }
    Text(
        text = formatted,
        color = TiViColors.TextSecondary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
    )
}

@Composable
fun StreamQuartToastBar(
    message: String?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
        exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xEB0E151E))
                .border(1.2.dp, TiViColors.Accent, RoundedCornerShape(12.dp))
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            Text(
                text = message.orEmpty(),
                color = TiViColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun StreamQuartBottomHintBar(
    hint: String = "OK · Wählen | Zurück",
    modifier: Modifier = Modifier
) {
    Text(
        text = hint,
        color = TiViColors.TextMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        modifier = modifier
    )
}

@Composable
fun StreamQuartLeftRail(
    activeTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    groups: List<String> = emptyList(),
    selectedGroup: String = "",
    onSelectGroup: (String) -> Unit = {}
) {
    var railFocused by remember { mutableStateOf(false) }
    val width by animateDpAsState(
        targetValue = if (railFocused) 224.dp else 64.dp,
        animationSpec = tween(180),
        label = "railWidth"
    )

    val items = remember {
        listOf(
            Triple(AppTab.SEARCH, "Suchen", Icons.Rounded.Search),
            Triple(AppTab.LIVE_TV, "Live TV", Icons.Rounded.LiveTv),
            Triple(AppTab.MOVIES, "Filme", Icons.Rounded.Movie),
            Triple(AppTab.SERIES, "Serien", Icons.Rounded.Tv),
            Triple(AppTab.HOME, "Home Theater", Icons.Rounded.Home),
            Triple(AppTab.SETTINGS, "Einstellungen", Icons.Rounded.Settings)
        )
    }

    Column(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .background(Color(0xE80D131C))
            .border(0.5.dp, Color(0x1FFFFFFF))
            .onFocusChanged { railFocused = it.hasFocus }
            .padding(vertical = 20.dp, horizontal = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Brand wordmark
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (railFocused) "TiVi" else "TV",
                    color = TiViColors.Accent,
                    fontSize = if (railFocused) 22.sp else 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }

            Spacer(Modifier.height(4.dp))

            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(items.dropLast(1), key = { it.first.name }) { (tab, label, icon) ->
                    val itemModifier = if (tab == AppTab.LIVE_TV && focusRequester != null) {
                        Modifier.focusRequester(focusRequester)
                    } else Modifier
                    RailNavItem(
                        icon = icon,
                        label = label,
                        selected = activeTab == tab,
                        expanded = railFocused,
                        onClick = { onSelectTab(tab) },
                        modifier = itemModifier
                    )
                }

                if (railFocused && groups.isNotEmpty()) {
                    item(key = "groups_divider") {
                        Column(modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Color(0x1FFFFFFF))
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "GRUPPEN",
                                color = TiViColors.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )
                        }
                    }
                    items(groups, key = { "rail_grp_$it" }) { group ->
                        RailGroupItem(
                            label = group,
                            selected = group == selectedGroup,
                            onClick = { onSelectGroup(group) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        val (settingsTab, settingsLabel, settingsIcon) = items.last()
        RailNavItem(
            icon = settingsIcon,
            label = settingsLabel,
            selected = activeTab == settingsTab,
            expanded = railFocused,
            onClick = { onSelectTab(settingsTab) }
        )
    }
}

@Composable
private fun RailGroupItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg by animateColorAsState(
        targetValue = when {
            focused -> Color(0x28E6C97A)
            selected -> Color(0x1CFFFFFF)
            else -> Color.Transparent
        },
        label = "railGrpBg"
    )
    val border = if (focused) TiViColors.Accent else Color.Transparent

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (focused || selected) TiViColors.TextPrimary else TiViColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RailNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg by animateColorAsState(
        targetValue = when {
            focused -> Color(0x28E6C97A)
            selected -> Color(0x1CFFFFFF)
            else -> Color.Transparent
        },
        label = "railBg"
    )
    val border = if (focused) TiViColors.Accent else Color.Transparent
    val tint = if (focused || selected) TiViColors.Accent else TiViColors.TextSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.2.dp, border, RoundedCornerShape(10.dp))
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        if (expanded) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = label,
                color = if (focused || selected) TiViColors.TextPrimary else TiViColors.TextSecondary,
                fontSize = 14.sp,
                fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PinEntryDialog(
    title: String,
    subtitle: String = "4-stellige PIN eingeben (Standard: 0000)",
    onDismiss: () -> Unit,
    onConfirmPin: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    val firstDigitFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstDigitFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(380.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xF2121A24))
                .border(1.5.dp, TiViColors.Accent, RoundedCornerShape(16.dp))
                .clickable(enabled = false) {}
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = TiViColors.Accent)
                Text(title, color = TiViColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            Text(subtitle, color = TiViColors.TextSecondary, fontSize = 13.sp)

            // 4 PIN dots
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(4) { idx ->
                    val filled = idx < pin.length
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (filled) Color(0x33E6C97A) else Color(0x22FFFFFF))
                            .border(1.dp, if (filled) TiViColors.Accent else Color(0x40FFFFFF), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (filled) "•" else "",
                            color = TiViColors.TextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // D-Pad 3x4 keypad
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("⌫", "0", "OK")
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEachIndexed { rIdx, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEachIndexed { cIdx, key ->
                            val mod = if (rIdx == 0 && cIdx == 0) Modifier.focusRequester(firstDigitFocus) else Modifier
                            PinKeyButton(
                                label = key,
                                onClick = {
                                    when (key) {
                                        "⌫" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                        "OK" -> if (pin.length == 4) onConfirmPin(pin)
                                        else -> if (pin.length < 4) {
                                            pin += key
                                            if (pin.length == 4) onConfirmPin(pin)
                                        }
                                    }
                                },
                                modifier = mod
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinKeyButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .size(width = 86.dp, height = 42.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) TiViColors.Accent else Color(0x24FFFFFF))
            .border(1.dp, if (focused) TiViColors.FocusWhite else Color(0x28FFFFFF), RoundedCornerShape(8.dp))
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (focused) TiViColors.FocusDarkText else TiViColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun TextInputDialog(
    title: String,
    initialValue: String = "",
    placeholder: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialValue) }
    val inputFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { inputFocus.requestFocus() } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xF2121A24))
                .border(1.5.dp, TiViColors.Accent, RoundedCornerShape(16.dp))
                .clickable(enabled = false) {}
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(title, color = TiViColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x24FFFFFF))
                    .border(1.dp, TiViColors.Accent, RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (text.isEmpty()) {
                    Text(placeholder, color = TiViColors.TextMuted, fontSize = 15.sp)
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = TextStyle(color = TiViColors.TextPrimary, fontSize = 15.sp),
                    cursorBrush = SolidColor(TiViColors.Accent),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(inputFocus)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                TvActionButton(
                    text = "Abbrechen",
                    icon = Icons.Rounded.Close,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                TvActionButton(
                    text = "Fertig",
                    icon = Icons.Rounded.Check,
                    onClick = { onConfirm(text) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
