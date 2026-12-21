package com.tivi.app.ui.vod

import android.view.KeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tivi.app.data.model.Episode
import com.tivi.app.data.model.VodItem
import com.tivi.app.data.model.VodSortOrder
import com.tivi.app.data.model.VodType
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
import com.tivi.app.ui.components.GlassProgressBar
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.components.TvGlassPillItem
import com.tivi.app.ui.theme.TiViColors
import kotlinx.coroutines.delay

/**
 * Apple TV-inspired Movies & Series showcase matching IMG_5048, IMG_5049, IMG_5050, IMG_5051:
 * - Full-bleed Hero Banner carousel (Badge, big Title, Metadata, Synopsis, CTA Pill + circular '+', dots)
 * - Horizontal shelves: "Highlights >", "Top 10 Filme/Serien >" (with bold rank numbers), "Neu >"
 * - Genre filter & D-Pad Sort pills switching cleanly into a 5-column poster grid or Watchlist empty-state.
 */
@Composable
fun VodCatalogScreen(
    vodType: VodType,
    allItems: List<VodItem>,
    selectedGenre: String,
    sortOrder: VodSortOrder = VodSortOrder.DEFAULT,
    onSelectGenre: (String) -> Unit,
    onSelectSortOrder: (VodSortOrder) -> Unit = {},
    onOpenDetail: (VodItem) -> Unit,
    onToggleWatchlist: (VodItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val typeItems = remember(allItems, vodType) { allItems.filter { it.type == vodType } }
    val genres = remember(typeItems) {
        val core = listOf("Action", "Komödie", "Drama", "Thriller", "Dokumentation")
        val present = typeItems.map { it.genre }.filter { it.isNotBlank() }.distinct()
        val extras = core.filter { c -> present.none { it.equals(c, ignoreCase = true) } }
        listOf("Alle", "Merkliste") + present + extras
    }
    val filtered = remember(typeItems, selectedGenre, sortOrder) {
        val base = when (selectedGenre) {
            "Alle" -> typeItems
            "Merkliste" -> typeItems.filter { it.isInWatchlist }
            else -> typeItems.filter { it.genre.contains(selectedGenre, ignoreCase = true) }
        }
        when (sortOrder) {
            VodSortOrder.DEFAULT -> base
            VodSortOrder.TITLE -> base.sortedBy { it.title.lowercase() }
            VodSortOrder.YEAR, VodSortOrder.RECENT -> base.sortedByDescending { it.year.toIntOrNull() ?: 0 }
            VodSortOrder.RATING -> base.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
        }
    }

    val heroItems = remember(typeItems) { typeItems.take(6) }
    var heroIndex by remember(vodType) { mutableIntStateOf(0) }

    LaunchedEffect(heroItems.size, selectedGenre, sortOrder) {
        if (selectedGenre == "Alle" && sortOrder == VodSortOrder.DEFAULT && heroItems.size > 1) {
            while (true) {
                delay(7_500L)
                heroIndex = (heroIndex + 1) % heroItems.size
            }
        }
    }

    val top10Items = remember(typeItems) {
        typeItems.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }.take(10)
    }
    val newItems = remember(typeItems) {
        typeItems.sortedByDescending { it.year.toIntOrNull() ?: 0 }.take(20)
    }
    val highlightItems = remember(typeItems) { typeItems.take(20) }

    val typePlural = if (vodType == VodType.SERIES) "Serien" else "Filme"
    val typeLabel = if (vodType == VodType.SERIES) "Serie" else "Film"

    if (selectedGenre != "Alle" || sortOrder != VodSortOrder.DEFAULT) {
        // Genre, Sorted, or Merkliste (Watchlist) Grid View
        Column(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(VodSortOrder.entries) { order ->
                    TvGlassPillItem(
                        text = "Sort: ${order.label}",
                        selected = order == sortOrder,
                        onClick = { onSelectSortOrder(order) },
                        shape = CircleShape
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (selectedGenre == "Merkliste") "Deine Merkliste ist leer" else "Keine Inhalte in dieser Kategorie",
                            color = TiViColors.TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (selectedGenre == "Merkliste") {
                                "Filme und Serien, die du über „+“ speicherst, erscheinen hier."
                            } else {
                                "Wähle oben eine andere Kategorie aus."
                            },
                            color = TiViColors.TextMuted,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp, start = 4.dp, end = 4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }) { item ->
                        VodPosterCard(item = item, onClick = { onOpenDetail(item) })
                    }
                }
            }
        }
    } else {
        // Apple TV Showcase View (IMG_5048, IMG_5049, IMG_5050)
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            // 1. Full-Bleed Hero Showcase Banner with Carousel Dots
            if (heroItems.isNotEmpty()) {
                val safeIdx = heroIndex.coerceIn(0, heroItems.lastIndex)
                val hero = heroItems[safeIdx]
                item(key = "hero") {
                    VodHeroBanner(
                        item = hero,
                        typeLabel = typeLabel,
                        count = heroItems.size,
                        activeIndex = safeIdx,
                        onPrev = { heroIndex = (safeIdx - 1 + heroItems.size) % heroItems.size },
                        onNext = { heroIndex = (safeIdx + 1) % heroItems.size },
                        onPrimaryClick = { onOpenDetail(hero) },
                        onPlusClick = { onToggleWatchlist(hero) }
                    )
                }
            }

            // 2. Compact Genre & Sort Pills Rows
            item(key = "genres") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp)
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
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        items(VodSortOrder.entries) { order ->
                            TvGlassPillItem(
                                text = "Sortierung: ${order.label}",
                                selected = order == sortOrder,
                                onClick = { onSelectSortOrder(order) },
                                shape = CircleShape
                            )
                        }
                    }
                }
            }

            // 3. Shelf: Highlights (StreamQuart expanding 16:9 focus cards)
            if (highlightItems.isNotEmpty()) {
                item(key = "highlights") {
                    StreamQuartExpandingVodRow(
                        title = if (vodType == VodType.SERIES) "Must-See Serien" else "Highlights",
                        items = highlightItems,
                        onOpenDetail = onOpenDetail
                    )
                }
            }

            // 4. Shelf: Top 10 with bold ranking numbers (IMG_5048–5050)
            if (top10Items.isNotEmpty()) {
                item(key = "top10") {
                    VodShelfHeader(
                        title = "Top 10 $typePlural",
                        subtitle = "Sortiert nach Bewertung"
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        itemsIndexed(top10Items, key = { _, it -> "top_${it.id}" }) { idx, item ->
                            VodRankedPosterCard(
                                rank = idx + 1,
                                item = item,
                                onClick = { onOpenDetail(item) }
                            )
                        }
                    }
                }
            }

            // 5. Shelf: Neu (StreamQuart expanding 16:9 focus cards)
            if (newItems.isNotEmpty()) {
                item(key = "new") {
                    StreamQuartExpandingVodRow(
                        title = "Neue $typePlural",
                        items = newItems,
                        onOpenDetail = onOpenDetail
                    )
                }
            }
        }
    }
}

@Composable
private fun VodHeroBanner(
    item: VodItem,
    typeLabel: String,
    count: Int,
    activeIndex: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPrimaryClick: () -> Unit,
    onPlusClick: () -> Unit
) {
    val shape = RoundedCornerShape(26.dp)
    val playInteraction = remember { MutableInteractionSource() }
    val playFocused by playInteraction.collectIsFocusedAsState()
    val plusInteraction = remember { MutableInteractionSource() }
    val plusFocused by plusInteraction.collectIsFocusedAsState()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(276.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(listOf(Color(item.accentHex), TiViColors.ObsidianBg))
            )
            .border(1.dp, TiViColors.GlassBorder, shape)
            .onPreviewKeyEvent { ev ->
                val n = ev.nativeKeyEvent
                if (n.action == KeyEvent.ACTION_DOWN) {
                    when (n.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (playFocused) {
                                onPrev()
                                true
                            } else false
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (plusFocused) {
                                onNext()
                                true
                            } else false
                        }
                        else -> false
                    }
                } else false
            }
    ) {
        if (item.backdropUrl.isNotBlank() || item.posterUrl.isNotBlank()) {
            AsyncImage(
                model = item.backdropUrl.ifBlank { item.posterUrl },
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                alpha = 0.45f,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Apple TV soft dark scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x44000000),
                            0.55f to Color(0x9908080C),
                            1.0f to Color(0xF008080C)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.76f)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassBadge(if (item.type == VodType.SERIES) "NEUE FOLGEN" else "NEU")

            Text(
                text = item.title.uppercase(),
                color = Color.White,
                fontSize = 36.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.8).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            Text(
                text = "$typeLabel  ·  ${item.genre}  ·  ${item.year}  ·  ★ ${item.rating}",
                color = TiViColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )

            if (item.synopsis.isNotBlank()) {
                Text(
                    text = item.synopsis,
                    color = TiViColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(4.dp))

            // Primary white CTA pill + circular glass '+' button (IMG_5048–5050)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .scale(if (playFocused) 1.06f else 1f)
                        .shadow(if (playFocused) 18.dp else 8.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(
                            interactionSource = playInteraction,
                            indication = null,
                            onClick = onPrimaryClick
                        )
                        .padding(horizontal = 26.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (item.type == VodType.SERIES) Icons.Rounded.PlayArrow else Icons.Rounded.Info,
                        contentDescription = null,
                        tint = Color(0xFF0E0E12),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (item.type == VodType.SERIES) "Wiedergeben" else "Weitere Infos",
                        color = Color(0xFF0E0E12),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .scale(if (plusFocused) 1.1f else 1f)
                        .clip(CircleShape)
                        .background(if (plusFocused) Color.White else Color(0x4DFFFFFF))
                        .border(1.dp, Color(0x55FFFFFF), CircleShape)
                        .clickable(
                            interactionSource = plusInteraction,
                            indication = null,
                            onClick = onPlusClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (item.isInWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = "Merkliste",
                        tint = if (plusFocused) Color(0xFF0E0E12) else Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Carousel Pagination Dots
            if (count > 1) {
                Spacer(Modifier.height(2.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(count) { idx ->
                        val active = idx == activeIndex
                        val w by animateDpAsState(if (active) 22.dp else 6.dp, tween(200), label = "dotW")
                        val c by animateColorAsState(
                            if (active) Color.White else Color(0x55FFFFFF),
                            tween(200),
                            label = "dotC"
                        )
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(w)
                                .clip(CircleShape)
                                .background(c)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VodShelfHeader(
    title: String,
    subtitle: String? = null
) {
    Column(
        modifier = Modifier.padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                color = TiViColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TiViColors.TextMuted,
                modifier = Modifier.size(22.dp)
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = TiViColors.TextMuted,
                fontSize = 12.sp
            )
        }
    }
}

/**
 * StreamQuart-Stil VOD-Reihe: Unfokussierte Karten sind Hochformat-Poster;
 * die fokussierte Karte klappt breit im 16:9-Backdrop-Format auf und zeigt darunter Metadaten + Handlung.
 */
@Composable
private fun StreamQuartExpandingVodRow(
    title: String,
    items: List<VodItem>,
    onOpenDetail: (VodItem) -> Unit
) {
    var focusedItem by remember(items) { mutableStateOf<VodItem?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Text(
                text = title,
                color = TiViColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "(${items.size})",
                color = TiViColors.TextMuted,
                fontSize = 14.sp
            )
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
        ) {
            items(items, key = { "sq_${title}_${it.id}" }) { item ->
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                LaunchedEffect(focused) {
                    if (focused) focusedItem = item
                }
                val width by animateDpAsState(
                    targetValue = if (focused) 340.dp else 142.dp,
                    animationSpec = tween(190),
                    label = "sqCardW"
                )
                val shape = RoundedCornerShape(12.dp)
                val imageUrl = if (focused && item.backdropUrl.isNotBlank()) item.backdropUrl else item.posterUrl

                Box(
                    modifier = Modifier
                        .width(width)
                        .height(210.dp)
                        .clip(shape)
                        .background(Brush.verticalGradient(listOf(Color(item.accentHex), Color(0xFF0B0F16))))
                        .border(
                            width = if (focused) 1.8.dp else 0.8.dp,
                            color = if (focused) TiViColors.Accent else Color(0x22FFFFFF),
                            shape = shape
                        )
                        .clickable(interactionSource = interaction, indication = null) {
                            onOpenDetail(item)
                        }
                ) {
                    if (imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = imageUrl,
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
                                    colorStops = arrayOf(
                                        0.0f to Color(0x77000000),
                                        0.45f to Color.Transparent,
                                        1.0f to Color(0xCC000000)
                                    )
                                )
                            )
                    )
                    if (focused) {
                        Text(
                            text = item.title.uppercase(),
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(14.dp)
                        )
                    }
                }
            }
        }

        val active = focusedItem
        if (active != null) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = listOfNotNull(
                        active.year.takeIf { it.isNotBlank() },
                        active.durationOrSeasons.takeIf { it.isNotBlank() },
                        active.rating.takeIf { it.isNotBlank() }?.let { "TMDB $it" },
                        active.genre.takeIf { it.isNotBlank() }
                    ).joinToString("  •  "),
                    color = TiViColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (active.synopsis.isNotBlank()) {
                    Text(
                        text = active.synopsis,
                        color = TiViColors.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(0.78f)
                    )
                }
            }
        }
    }
}

/**
 * Top 10 ranked poster card with bold ranking number in top-left corner (IMG_5048–5050).
 */
@Composable
private fun VodRankedPosterCard(
    rank: Int,
    item: VodItem,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, tween(160), label = "rankScale")
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .width(156.dp)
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
                    Brush.verticalGradient(listOf(Color(item.accentHex), Color(0xFF0E0E14)))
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
            }
            // Top-left & bottom gradient scrims for crisp readability
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0x88000000),
                                0.35f to Color.Transparent,
                                0.72f to Color.Transparent,
                                1.0f to Color(0xCC000000)
                            )
                        )
                    )
            )
            Text(
                text = rank.toString(),
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (item.posterUrl.isBlank()) {
                    Text(
                        text = item.title.uppercase(),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                Text(
                    text = item.genre,
                    color = Color(0xCCFFFFFF),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun VodPosterCard(
    item: VodItem,
    onClick: () -> Unit,
    cardWidth: androidx.compose.ui.unit.Dp? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, tween(160), label = "posterScale")
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .then(if (cardWidth != null) Modifier.width(cardWidth) else Modifier.fillMaxWidth())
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
            val effectiveProgress = if (item.progress > 0f) item.progress else (item.episodes.firstOrNull { it.progress > 0f }?.progress ?: 0f)
            if (effectiveProgress > 0.01f) {
                GlassProgressBar(
                    progress = effectiveProgress.coerceIn(0f, 1f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(Modifier.height(7.dp))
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
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = TiViColors.StarGold,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = "${item.rating}  •  ${item.year}",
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
    isLoadingEpisodes: Boolean = false,
    autoPlayNextEpisode: Boolean = true,
    onToggleAutoNext: () -> Unit = {},
    onToggleEpisodeWatched: (Episode) -> Unit = {},
    onBack: () -> Unit,
    onPlay: (Episode?) -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(item.id) {
        runCatching { playFocus.requestFocus() }
    }

    val seasons = remember(item.episodes) {
        item.episodes.map { it.season }.distinct().sorted()
    }
    var selectedSeason by remember(item.id, seasons) {
        mutableIntStateOf(seasons.firstOrNull() ?: 1)
    }
    val seasonEpisodes = remember(item.episodes, selectedSeason) {
        if (seasons.size <= 1) item.episodes else item.episodes.filter { it.season == selectedSeason }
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
                alpha = 0.35f,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x550A0A0D), Color(0xCC0A0A0D), Color(0xF50A0A0D))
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
                if (item.progress in 0.02f..0.94f) {
                    GlassBadge("${(item.progress * 100).toInt()} % gesehen")
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(0.78f),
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
                    val firstUnfinished = item.episodes.firstOrNull { !it.isWatched && it.progress < 0.95f }
                        ?: seasonEpisodes.firstOrNull()
                        ?: item.episodes.firstOrNull()
                    val playLabel = when {
                        item.type == VodType.SERIES && firstUnfinished != null ->
                            if (firstUnfinished.progress in 0.02f..0.94f) {
                                "S${firstUnfinished.season} E${firstUnfinished.number} fortsetzen"
                            } else {
                                "S${firstUnfinished.season} E${firstUnfinished.number} starten"
                            }
                        item.progress in 0.02f..0.94f ->
                            "Fortsetzen (${(item.progress * 100).toInt()} %)"
                        else -> "Wiedergeben"
                    }
                    TvActionButton(
                        text = playLabel,
                        icon = Icons.Rounded.PlayArrow,
                        primary = true,
                        modifier = Modifier.focusRequester(playFocus),
                        onClick = { onPlay(firstUnfinished) }
                    )
                    if (item.type == VodType.SERIES && item.episodes.size > 1 && firstUnfinished != null) {
                        val curIdx = item.episodes.indexOfFirst { it.id == firstUnfinished.id }
                        val following = item.episodes.getOrNull((curIdx + 1) % item.episodes.size)
                        if (following != null) {
                            TvActionButton(
                                text = "Nächste Folge (S${following.season}E${following.number})",
                                icon = Icons.Rounded.SkipNext,
                                onClick = { onPlay(following) }
                            )
                        }
                    }
                    TvActionButton(
                        text = if (item.isInWatchlist) "Auf Merkliste" else "Merkliste",
                        icon = if (item.isInWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                        onClick = onToggleWatchlist
                    )
                }
            }

            if (item.type == VodType.SERIES) {
                when {
                    isLoadingEpisodes -> {
                        Text(
                            text = "Lade Staffeln & Episoden…",
                            color = TiViColors.TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                    seasonEpisodes.isNotEmpty() -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (seasons.size > 1) {
                                    LazyRow(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(seasons) { s ->
                                            TvGlassPillItem(
                                                text = "Staffel $s",
                                                selected = s == selectedSeason,
                                                onClick = { selectedSeason = s },
                                                shape = CircleShape
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "Staffel ${seasons.firstOrNull() ?: 1}  •  ● Rot / ≡ = Gesehen umschalten",
                                        color = TiViColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                TvGlassPillItem(
                                    text = "Auto-Next: ${if (autoPlayNextEpisode) "An" else "Aus"}",
                                    selected = autoPlayNextEpisode,
                                    onClick = onToggleAutoNext,
                                    shape = CircleShape
                                )
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(vertical = 4.dp)
                            ) {
                                items(seasonEpisodes, key = { it.id }) { ep ->
                                    EpisodeGlassCard(
                                        episode = ep,
                                        onClick = { onPlay(ep) },
                                        onToggleWatched = { onToggleEpisodeWatched(ep) }
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = "Keine Episoden verfügbar.",
                            color = TiViColors.TextMuted,
                            fontSize = 13.sp
                        )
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
    onClick: () -> Unit,
    onToggleWatched: () -> Unit = {}
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(130), label = "epScale")

    GlassPanel(
        modifier = Modifier
            .width(245.dp)
            .scale(scale)
            .onPreviewKeyEvent { ev ->
                val n = ev.nativeKeyEvent
                if (n.action == KeyEvent.ACTION_DOWN &&
                    (n.keyCode == KeyEvent.KEYCODE_PROG_RED || n.keyCode == KeyEvent.KEYCODE_BOOKMARK || n.keyCode == KeyEvent.KEYCODE_MENU)
                ) {
                    onToggleWatched()
                    true
                } else false
            }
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
        val watched = episode.isWatched || episode.progress >= 0.95f
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassBadge(text = "S${episode.season} E${episode.number}", onLightSurface = focused)
                    if (watched) {
                        GlassBadge(text = "✓ Gesehen", onLightSurface = focused)
                    }
                }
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
            val barProg = if (watched) 1f else episode.progress
            if (barProg > 0f) {
                GlassProgressBar(
                    progress = barProg,
                    modifier = Modifier.fillMaxWidth(),
                    onLightSurface = focused
                )
            }
        }
    }
}
