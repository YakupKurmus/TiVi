package com.tivi.app.ui.vod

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tivi.app.data.model.Episode
import com.tivi.app.data.model.VodItem
import com.tivi.app.data.model.VodType
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
import com.tivi.app.ui.components.GlassProgressBar
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.components.TvGlassPillItem
import com.tivi.app.ui.theme.TiViColors

@Composable
fun VodCatalogScreen(
    vodType: VodType,
    allItems: List<VodItem>,
    selectedGenre: String,
    onSelectGenre: (String) -> Unit,
    onOpenDetail: (VodItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val typeItems = remember(allItems, vodType) { allItems.filter { it.type == vodType } }
    val genres = remember(typeItems) {
        listOf("Alle", "Merkliste") + typeItems.map { it.genre }.distinct()
    }
    val filtered = remember(typeItems, selectedGenre) {
        when (selectedGenre) {
            "Alle" -> typeItems
            "Merkliste" -> typeItems.filter { it.isInWatchlist }
            else -> typeItems.filter { it.genre == selectedGenre }
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Horizontal tvOS frosted-glass genre pills
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(genres) { genre ->
                TvGlassPillItem(
                    text = genre,
                    selected = genre == selectedGenre,
                    onClick = { onSelectGenre(genre) },
                    shape = CircleShape
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (selectedGenre == "Merkliste") "Noch keine Einträge auf deiner Merkliste." else "Keine Inhalte in dieser Kategorie.",
                    color = TiViColors.TextMuted,
                    fontSize = 15.sp
                )
            }
        } else {
            // 5-column poster grid with Apple TV white specular elevation on focus
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp, start = 4.dp, end = 4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.id }) { item ->
                    VodPosterCard(item = item, onClick = { onOpenDetail(item) })
                }
            }
        }
    }
}

@Composable
fun VodPosterCard(
    item: VodItem,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, tween(160), label = "posterScale")
    val shape = RoundedCornerShape(18.dp)

    Column(
        modifier = Modifier
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .shadow(if (focused) 22.dp else 8.dp, shape)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(item.accentHex), Color(0xFF0E0E14))
                    )
                )
                .border(
                    width = if (focused) 2.5.dp else 1.dp,
                    color = if (focused) TiViColors.FocusWhite else TiViColors.GlassBorder,
                    shape = shape
                )
        ) {
            if (item.posterUrl.isNotBlank()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp)
                ) {
                    GlassBadge(
                        text = item.quality,
                        modifier = Modifier.align(Alignment.TopStart)
                    )
                    Text(
                        text = item.title.uppercase(),
                        color = TiViColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 19.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            color = if (focused) TiViColors.FocusWhite else TiViColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = TiViColors.StarGold,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "${item.rating}  •  ${item.year}  •  ${item.genre}",
                color = TiViColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun VodDetailScreen(
    item: VodItem,
    onBack: () -> Unit,
    onPlay: (Episode?) -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Auto-focus primary Play CTA when detail page opens on TV
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(item.id) {
        runCatching { playFocus.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(item.accentHex), TiViColors.ObsidianBg)
                )
            )
            .border(1.dp, TiViColors.GlassBorder, RoundedCornerShape(26.dp))
    ) {
        if (item.backdropUrl.isNotBlank()) {
            AsyncImage(
                model = item.backdropUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                alpha = 0.32f,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x660A0A0D), Color(0xCC0A0A0D), Color(0xF50A0A0D))
                    )
                )
                .padding(32.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TvActionButton(
                    text = "Zurück",
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    onClick = onBack
                )
                GlassBadge(if (item.type == VodType.SERIES) "SERIE" else "FILM")
                GlassBadge(item.quality)
            }

            Column(
                modifier = Modifier.fillMaxWidth(0.72f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = item.title,
                    color = TiViColors.TextPrimary,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${item.year}  •  ${item.durationOrSeasons}  •  ${item.genre}  •  ★ ${item.rating}",
                    color = TiViColors.TextSecondary,
                    fontSize = 14.sp
                )
                Text(
                    text = item.synopsis.ifBlank { "Keine Beschreibung verfügbar." },
                    color = TiViColors.TextSecondary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val firstUnfinished = item.episodes.firstOrNull { it.progress in 0.01f..0.99f }
                        ?: item.episodes.firstOrNull()
                    val playLabel = when {
                        item.type == VodType.SERIES && firstUnfinished != null ->
                            "Folge ${firstUnfinished.number} starten"
                        else -> "Abspielen"
                    }
                    TvActionButton(
                        text = playLabel,
                        icon = Icons.Rounded.PlayArrow,
                        primary = true,
                        modifier = Modifier.focusRequester(playFocus),
                        onClick = { onPlay(firstUnfinished) }
                    )
                    TvActionButton(
                        text = if (item.isInWatchlist) "Auf Merkliste" else "Merkliste",
                        icon = if (item.isInWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                        onClick = onToggleWatchlist
                    )
                }
            }

            if (item.type == VodType.SERIES && item.episodes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Staffel ${item.episodes.first().season}",
                        color = TiViColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(item.episodes, key = { it.id }) { ep ->
                            EpisodeGlassCard(episode = ep, onClick = { onPlay(ep) })
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun EpisodeGlassCard(
    episode: Episode,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(130), label = "epScale")

    GlassPanel(
        modifier = Modifier
            .width(235.dp)
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        cornerRadius = 16.dp,
        backgroundColor = if (focused) TiViColors.FocusWhite else TiViColors.GlassSurfaceSubtle,
        borderColor = if (focused) TiViColors.FocusWhite else TiViColors.GlassBorder
    ) {
        val fg = if (focused) TiViColors.FocusDarkText else TiViColors.TextPrimary
        val sub = if (focused) Color(0xFF4A4A55) else TiViColors.TextMuted
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassBadge(text = "E${episode.number}", onLightSurface = focused)
                Text(episode.durationLabel, color = sub, fontSize = 11.sp)
            }
            Text(
                text = episode.title,
                color = fg,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (episode.progress > 0f) {
                GlassProgressBar(
                    progress = episode.progress,
                    modifier = Modifier.fillMaxWidth(),
                    onLightSurface = focused
                )
            }
        }
    }
}
