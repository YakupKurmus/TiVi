package com.tivi.app.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.VodItem
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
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
    val matchingChannels = remember(query, channels) {
        if (query.isBlank()) channels.take(6)
        else channels.filter { it.name.contains(query, true) || it.group.contains(query, true) }
    }
    val matchingVod = remember(query, vodItems) {
        if (query.isBlank()) vodItems.take(6)
        else vodItems.filter { it.title.contains(query, true) || it.genre.contains(query, true) }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TiViColors.TextSecondary) },
            placeholder = { Text("Sender, Filme oder Serien suchen…", color = TiViColors.TextMuted) },
            singleLine = true,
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
            modifier = Modifier.fillMaxWidth(0.6f)
        )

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
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(matchingChannels, key = { it.id }) { ch ->
                        GlassPanel(
                            modifier = Modifier
                                .clickable { onPlayChannel(ch) },
                            cornerRadius = 16.dp,
                            backgroundColor = TiViColors.GlassSurfaceSubtle
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = TiViColors.TextPrimary)
                                Column {
                                    Text(ch.name, color = TiViColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                                    Text(ch.group, color = TiViColors.TextMuted, fontSize = 11.sp)
                                }
                                GlassBadge(ch.badge)
                            }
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
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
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
