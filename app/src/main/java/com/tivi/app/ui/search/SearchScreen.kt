package com.tivi.app.ui.search

import android.view.KeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.VodItem
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.theme.TiViColors
import com.tivi.app.ui.vod.VodPosterCard

@Composable
fun SearchScreen(
    query: String,
    channels: List<Channel>,
    vodItems: List<VodItem>,
    onQueryChange: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onOpenVod: (VodItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val matchingChannels = remember(query, channels) {
        if (query.isBlank()) channels.take(10)
        else channels.filter { it.name.contains(query, true) || it.group.contains(query, true) }
    }
    val matchingVod = remember(query, vodItems) {
        if (query.isBlank()) vodItems.take(10)
        else vodItems.filter { it.title.contains(query, true) || it.genre.contains(query, true) }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TiViColors.TextSecondary) },
                placeholder = { Text("Sender, Filme oder Serien suchen (OK für Tastatur)…", color = TiViColors.TextMuted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboard?.hide()
                        focusManager.moveFocus(FocusDirection.Down)
                    }
                ),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TiViColors.GlassSurface,
                    unfocusedContainerColor = TiViColors.GlassSurfaceSubtle,
                    focusedBorderColor = TiViColors.FocusWhite,
                    unfocusedBorderColor = TiViColors.GlassBorder,
                    focusedTextColor = TiViColors.TextPrimary,
                    unfocusedTextColor = TiViColors.TextPrimary,
                    cursorColor = TiViColors.FocusWhite
                ),
                modifier = Modifier
                    .fillMaxWidth(0.62f)
                    .onPreviewKeyEvent { ev ->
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
            )

            if (query.isNotEmpty()) {
                TvActionButton(
                    text = "Löschen",
                    icon = Icons.Rounded.Close,
                    onClick = { onQueryChange("") }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Text(
                    text = "Live-Sender (${matchingChannels.size})",
                    color = TiViColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(10.dp))
                if (matchingChannels.isEmpty()) {
                    Text(
                        text = "Keine Sender für „$query“",
                        color = TiViColors.TextMuted,
                        fontSize = 14.sp
                    )
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp)
                    ) {
                        items(matchingChannels, key = { it.id }) { ch ->
                            SearchChannelCard(channel = ch, onClick = { onPlayChannel(ch) })
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Filme & Serien (${matchingVod.size})",
                    color = TiViColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(10.dp))
                if (matchingVod.isEmpty()) {
                    Text(
                        text = "Keine Treffer für „$query“",
                        color = TiViColors.TextMuted,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x26FFFFFF))
                            .border(1.dp, TiViColors.GlassBorder, RoundedCornerShape(12.dp))
                            .padding(14.dp)
                    )
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)
                    ) {
                        items(matchingVod, key = { it.id }) { vod ->
                            Row(modifier = Modifier.fillParentMaxWidth(0.18f)) {
                                VodPosterCard(item = vod, onClick = { onOpenVod(vod) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchChannelCard(
    channel: Channel,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(130), label = "searchChScale")
    val bg by animateColorAsState(
        if (focused) TiViColors.FocusWhite else TiViColors.GlassSurfaceSubtle,
        tween(130),
        label = "searchChBg"
    )
    val fg = if (focused) TiViColors.FocusDarkText else TiViColors.TextPrimary
    val sub = if (focused) Color(0xFF4A4A55) else TiViColors.TextMuted

    GlassPanel(
        modifier = Modifier
            .scale(scale)
            .shadow(if (focused) 14.dp else 0.dp, RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        cornerRadius = 16.dp,
        backgroundColor = bg,
        borderColor = if (focused) TiViColors.FocusWhite else TiViColors.GlassBorder
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.PlayArrow, null, tint = fg)
            Column {
                Text(channel.name, color = fg, fontWeight = FontWeight.SemiBold)
                Text(channel.group, color = sub, fontSize = 11.sp)
            }
            GlassBadge(channel.badge, onLightSurface = focused)
        }
    }
}
