package com.tivi.app.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.VodItem
import com.tivi.app.ui.components.ChannelLogoBox
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassProgressBar
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.theme.TiViColors

@Composable
fun HomeDashboardScreen(
    channels: List<Channel>,
    vodItems: List<VodItem>,
    recentChannels: List<Channel> = emptyList(),
    recentVodItems: List<VodItem> = emptyList(),
    currentProgramFor: (Channel) -> EpgProgram?,
    onPlayChannel: (Channel) -> Unit,
    onOpenVod: (VodItem) -> Unit,
    onToggleWatchlist: (VodItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val hero = remember(vodItems) {
        vodItems.maxByOrNull { it.rating.toFloatOrNull() ?: 0f } ?: vodItems.firstOrNull()
    }
    val continueItems = remember(vodItems) {
        vodItems.filter { item ->
            item.progress in 0.01f..0.94f || item.episodes.any { it.progress in 0.01f..0.94f }
        }.ifEmpty { vodItems.take(4) }
    }
    val favoriteChannels = remember(channels) { channels.filter { it.isFavorite }.ifEmpty { channels.take(6) } }
    val watchlistItems = remember(vodItems) { vodItems.filter { it.isInWatchlist } }
    val newestItems = remember(vodItems) { vodItems.sortedByDescending { it.year.toIntOrNull() ?: 0 }.take(12) }
    val popularItems = remember(vodItems) { vodItems.sortedByDescending { it.rating.toFloatOrNull() ?: 0f }.take(12) }
    val top10Items = remember(popularItems) { popularItems.take(10) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        // === HERO BANNER (Apple TV Watch Now style) ===
        if (hero != null) {
            item(key = "home_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(hero.accentHex).copy(alpha = 0.55f), Color(0xFF0A0A0F))
                            )
                        )
                        .border(1.dp, TiViColors.GlassBorder, RoundedCornerShape(26.dp))
                ) {
                    if (hero.posterUrl.isNotBlank()) {
                        AsyncImage(
                            model = hero.posterUrl,
                            contentDescription = hero.title,
                            contentScale = ContentScale.Crop,
                            alpha = 0.52f,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xDC080A10), Color(0x88080A10), Color(0x22080A10))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(28.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassBadge(text = "EMPFOHLEN")
                            GlassBadge(text = hero.quality)
                            Text(
                                text = "${hero.genre} • ${hero.year} • ★ ${hero.rating}",
                                color = TiViColors.TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        Text(
                            text = hero.title.uppercase(),
                            color = TiViColors.TextPrimary,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hero.synopsis.isNotBlank()) {
                            Text(
                                text = hero.synopsis,
                                color = TiViColors.TextSecondary,
                                fontSize = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(560.dp)
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            TvActionButton(
                                text = "Wiedergeben",
                                onClick = { onOpenVod(hero) },
                                icon = Icons.Rounded.PlayArrow,
                                primary = true
                            )
                            TvActionButton(
                                text = if (hero.isInWatchlist) "Gemerkt" else "Merkliste",
                                onClick = { onToggleWatchlist(hero) },
                                icon = if (hero.isInWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                                primary = false
                            )
                        }
                    }
                }
            }
        }

        // === WEITERSCHAUEN (16:9 Up Next) ===
        if (continueItems.isNotEmpty()) {
            item(key = "home_continue") {
                HomeShelfTitle("Weiterschauen", "Direkt dort weitermachen, wo du aufgehört hast")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(continueItems, key = { "cw_${it.id}" }) { item ->
                        val partialEp = item.episodes.firstOrNull { it.progress in 0.01f..0.94f }
                        val prog = partialEp?.progress ?: item.progress.takeIf { it > 0f } ?: 0.35f
                        HomeLandscapeCard(
                            item = item,
                            subtitle = partialEp?.let { "S${it.season} E${it.number} • ${it.title}" } ?: item.genre,
                            progress = prog,
                            onClick = { onOpenVod(item) }
                        )
                    }
                }
            }
        }

        // === ZULETZT ANGESEHEN (Chronological Live & VOD history) ===
        if (recentChannels.isNotEmpty() || recentVodItems.isNotEmpty()) {
            item(key = "home_recent") {
                HomeShelfTitle("Zuletzt angesehen", "Chronologische Übersicht deiner letzten Wiedergaben")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(recentChannels.take(8), key = { "rc_${it.id}" }) { ch ->
                        val prog = currentProgramFor(ch)
                        HomeChannelCard(
                            channel = ch,
                            showTitle = prog?.title ?: ch.group,
                            progress = prog?.progressAt(System.currentTimeMillis()) ?: 0.5f,
                            onClick = { onPlayChannel(ch) }
                        )
                    }
                    items(recentVodItems.take(8), key = { "rv_${it.id}" }) { item ->
                        HomeLandscapeCard(
                            item = item,
                            subtitle = "${item.year} • ${item.genre}",
                            progress = item.progress.takeIf { it > 0f } ?: 0.1f,
                            onClick = { onOpenVod(item) }
                        )
                    }
                }
            }
        }

        // === MEINE FAVORITEN (Live Channels) ===
        if (favoriteChannels.isNotEmpty()) {
            item(key = "home_fav_channels") {
                HomeShelfTitle("Meine Favoriten", "Bevorzugte Live-Sender")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(favoriteChannels.take(12), key = { "fc_${it.id}" }) { ch ->
                        val prog = currentProgramFor(ch)
                        HomeChannelCard(
                            channel = ch,
                            showTitle = prog?.title ?: ch.group,
                            progress = prog?.progressAt(System.currentTimeMillis()) ?: 0.45f,
                            onClick = { onPlayChannel(ch) }
                        )
                    }
                }
            }
        }

        // === MEINE MERKLISTE ===
        if (watchlistItems.isNotEmpty()) {
            item(key = "home_watchlist") {
                HomeShelfTitle("Meine Merkliste", "Für später gespeicherte Inhalte")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(watchlistItems, key = { "wl_${it.id}" }) { item ->
                        HomePosterCard(item = item, rank = null, onClick = { onOpenVod(item) })
                    }
                }
            }
        }

        // === TOP 10 ===
        if (top10Items.isNotEmpty()) {
            item(key = "home_top10") {
                HomeShelfTitle("Top 10", "Die beliebtesten Inhalte")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(top10Items, key = { _, it -> "t10_${it.id}" }) { idx, item ->
                        HomePosterCard(item = item, rank = idx + 1, onClick = { onOpenVod(item) })
                    }
                }
            }
        }

        // === NEU HINZUGEFÜGT ===
        if (newestItems.isNotEmpty()) {
            item(key = "home_newest") {
                HomeShelfTitle("Neu hinzugefügt", "Aktuelle Filme & Serien")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(newestItems, key = { "new_${it.id}" }) { item ->
                        HomePosterCard(item = item, rank = null, onClick = { onOpenVod(item) })
                    }
                }
            }
        }

        // === BELIEBTE INHALTE / EMPFEHLUNGEN ===
        if (popularItems.isNotEmpty()) {
            item(key = "home_popular") {
                HomeShelfTitle("Für dich empfohlen & Beliebt", "Basierend auf deiner Mediathek")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(popularItems, key = { "pop_${it.id}" }) { item ->
                        HomePosterCard(item = item, rank = null, onClick = { onOpenVod(item) })
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeShelfTitle(title: String, subtitle: String) {
    Column {
        Text(
            text = "$title ›",
            color = TiViColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = subtitle,
            color = TiViColors.TextMuted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun HomeLandscapeCard(
    item: VodItem,
    subtitle: String,
    progress: Float,
    onClick: () -> Unit
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, tween(130), label = "cwScale")

    Box(
        modifier = Modifier
            .scale(scale)
            .width(245.dp)
            .height(138.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(item.accentHex).copy(alpha = 0.65f), Color(0xFF101218))
                )
            )
            .border(
                width = if (focused) 3.dp else 1.dp,
                color = if (focused) TiViColors.FocusWhite else TiViColors.GlassBorder,
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(interactionSource = src, indication = null, onClick = onClick)
    ) {
        if (item.posterUrl.isNotBlank()) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                alpha = 0.72f,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD06080C))))
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = Color(0xCCFFFFFF),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            GlassProgressBar(progress = progress, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun HomeChannelCard(
    channel: Channel,
    showTitle: String,
    progress: Float,
    onClick: () -> Unit
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(130), label = "chCardScale")

    Column(
        modifier = Modifier
            .scale(scale)
            .width(210.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (focused) TiViColors.FocusWhite else TiViColors.GlassSurface)
            .border(
                width = if (focused) 3.dp else 1.dp,
                color = if (focused) TiViColors.FocusWhite else TiViColors.GlassBorder,
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChannelLogoBox(
                logoUrl = channel.logoUrl,
                name = channel.name,
                size = 38.dp,
                onLightSurface = focused
            )
            if (channel.isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = if (focused) Color(0xFFB58100) else Color(0xFFFFD54F),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = channel.name,
                color = if (focused) TiViColors.FocusDarkText else TiViColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = showTitle,
                color = if (focused) Color(0xB3000000) else TiViColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            GlassProgressBar(progress = progress, modifier = Modifier.fillMaxWidth(), onLightSurface = focused)
        }
    }
}

@Composable
private fun HomePosterCard(
    item: VodItem,
    rank: Int?,
    onClick: () -> Unit
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, tween(130), label = "homePosterScale")

    Column(
        modifier = Modifier
            .scale(scale)
            .width(152.dp)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(item.accentHex).copy(alpha = 0.7f), Color(0xFF0E1016))
                    )
                )
                .border(
                    width = if (focused) 3.dp else 1.dp,
                    color = if (focused) TiViColors.FocusWhite else TiViColors.GlassBorder,
                    shape = RoundedCornerShape(16.dp)
                )
        ) {
            if (item.posterUrl.isNotBlank()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                if (rank != null) Color(0x99000000) else Color.Transparent,
                                Color.Transparent,
                                Color(0xCC000000)
                            )
                        )
                    )
            )
            if (rank != null) {
                Text(
                    text = "$rank",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp, top = 4.dp)
                )
            }
            if (item.isInWatchlist) {
                Icon(
                    imageVector = Icons.Rounded.Bookmark,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(18.dp)
                )
            }
            if (item.posterUrl.isBlank()) {
                Text(
                    text = item.title.uppercase(),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            color = if (focused) TiViColors.FocusWhite else TiViColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "★ ${item.rating} • ${item.year}",
            color = TiViColors.TextMuted,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}
