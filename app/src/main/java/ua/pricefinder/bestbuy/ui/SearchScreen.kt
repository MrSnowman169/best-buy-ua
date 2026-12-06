package ua.pricefinder.bestbuy.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Recycling
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import ua.pricefinder.bestbuy.AiFilter
import ua.pricefinder.bestbuy.AppViewModel
import ua.pricefinder.bestbuy.Phase
import ua.pricefinder.bestbuy.SearchUi
import ua.pricefinder.bestbuy.data.Filters
import ua.pricefinder.bestbuy.data.HistoryEntry
import ua.pricefinder.bestbuy.data.Offer
import ua.pricefinder.bestbuy.data.Settings
import ua.pricefinder.bestbuy.data.SortMode
import ua.pricefinder.bestbuy.data.SourceState
import ua.pricefinder.bestbuy.data.SourceStatus
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

@Composable
fun SearchScreen(vm: AppViewModel, settings: Settings, onAssistant: () -> Unit, onSettings: () -> Unit) {
    val ui by vm.search.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    var showSites by remember { mutableStateOf(false) }

    BackHandler(enabled = ui.phase != Phase.IDLE) { vm.reset() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Header(onAssistant, onSettings)
        SearchField(
            text = ui.text,
            onText = vm::setText,
            onSubmit = { focus.clearFocus(); vm.submit() },
        )
        UsedRow(used = ui.used, onUsed = vm::setUsed)

        AnimatedContent(
            targetState = ui.phase == Phase.IDLE,
            transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) },
            label = "content",
            modifier = Modifier.weight(1f),
        ) { idle ->
            if (idle) {
                HistoryList(settings.history, onPick = { focus.clearFocus(); vm.repeat(it) }, onRemove = vm::removeHistory, onClear = vm::clearHistory)
            } else {
                Results(ui, settings.filters, onFilters = vm::setFilters, onSites = { showSites = true })
            }
        }
    }

    if (showSites) SitesSheet(ui.statuses, onDismiss = { showSites = false })
}

@Composable
private fun Header(onAssistant: () -> Unit, onSettings: () -> Unit) {
    val s = LocalStrings.current
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Sell, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Text("Best Buy", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        IconButton(onClick = onAssistant) { Icon(Icons.Rounded.AutoAwesome, s.assistant, tint = MaterialTheme.colorScheme.primary) }
        IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, s.settings, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun SearchField(text: String, onText: (String) -> Unit, onSubmit: () -> Unit) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = scheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(56.dp),
    ) {
        Row(Modifier.padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text(s.searchHint, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                BasicTextField(
                    value = text,
                    onValueChange = onText,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, capitalization = KeyboardCapitalization.None),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            AnimatedVisibility(text.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                IconButton(onClick = { onText("") }) { Icon(Icons.Rounded.Close, null, tint = scheme.onSurfaceVariant) }
            }
            val enabled = text.trim().length >= 2
            val bg by animateColorAsState(if (enabled) scheme.primary else scheme.surfaceVariant, label = "findBg")
            val fg by animateColorAsState(if (enabled) scheme.onPrimary else scheme.onSurfaceVariant, label = "findFg")
            Surface(onClick = onSubmit, enabled = enabled, shape = CircleShape, color = bg, modifier = Modifier.height(44.dp)) {
                Box(Modifier.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                    Text(s.find, color = fg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun UsedRow(used: Boolean, onUsed: (Boolean) -> Unit) {
    val s = LocalStrings.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(
            selected = used,
            onClick = { onUsed(!used) },
            label = { Text(s.used) },
            leadingIcon = { Icon(Icons.Rounded.Recycling, null, Modifier.size(FilterChipDefaults.IconSize)) },
            shape = CircleShape,
        )
        Spacer(Modifier.width(10.dp))
        AnimatedVisibility(used, enter = fadeIn(), exit = fadeOut()) {
            Text(s.usedOnHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- results

@Composable
private fun Results(ui: SearchUi, filters: Filters, onFilters: (Filters) -> Unit, onSites: () -> Unit) {
    val s = LocalStrings.current
    val done = ui.statuses.count { it.state != SourceState.LOADING && it.state != SourceState.WAITING }
    val total = ui.statuses.size.coerceAtLeast(1)
    val searching = ui.phase == Phase.SEARCHING

    Column(Modifier.fillMaxSize()) {
        FilterChips(filters, onFilters)

        // Progress / summary line. Tapping it shows what every site answered.
        Column(Modifier.fillMaxWidth().clickable(onClick = onSites).padding(horizontal = 20.dp, vertical = 6.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (searching) s.checked(done, total) else s.foundOffers(ui.offers.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                AnimatedVisibility(ui.ai == AiFilter.RUNNING || ui.ai == AiFilter.APPLIED, enter = fadeIn(), exit = fadeOut()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (ui.ai == AiFilter.RUNNING) s.aiChecking else s.aiApplied,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            AnimatedVisibility(searching, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                val progress by animateFloatAsState(done / total.toFloat(), tween(500), label = "progress")
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp).clip(CircleShape),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }

        // New, cheaper offers are inserted above the ones already shown. Keep the list pinned to
        // the top while results stream in — until the user starts scrolling themselves.
        val listState = rememberLazyListState()
        var touched by remember(ui.query, ui.used, filters) { mutableStateOf(false) }
        LaunchedEffect(listState) {
            listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) touched = true }
        }
        LaunchedEffect(ui.top, filters) { if (!touched) listState.requestScrollToItem(0) }

        when {
            ui.top.isNotEmpty() -> LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            ) {
                itemsIndexed(ui.top, key = { _, o -> o.sourceId + o.url }) { index, offer ->
                    OfferCard(index + 1, offer, Modifier.animateItem())
                }
            }
            searching -> CenterMessage(Icons.Rounded.Search, s.searching, null)
            ui.annotated.isNotEmpty() -> CenterMessage(Icons.Rounded.SearchOff, s.nothingFound, s.filteredOutHint)
            else -> CenterMessage(Icons.Rounded.SearchOff, s.nothingFound, s.nothingFoundHint)
        }
    }
}

@Composable
private fun FilterChips(filters: Filters, onFilters: (Filters) -> Unit) {
    val s = LocalStrings.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Chip(s.sortPrice, filters.sort == SortMode.PRICE) { onFilters(filters.copy(sort = SortMode.PRICE)) }
        Chip(s.sortReviews, filters.sort == SortMode.SELLER_REVIEWS) { onFilters(filters.copy(sort = SortMode.SELLER_REVIEWS)) }
        Chip(s.noAccessories, filters.hideAccessories) { onFilters(filters.copy(hideAccessories = !filters.hideAccessories)) }
        Chip(s.inStockOnly, filters.hideOutOfStock) { onFilters(filters.copy(hideOutOfStock = !filters.hideOutOfStock)) }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
        } else null,
        shape = CircleShape,
    )
}

@Composable
private fun OfferCard(rank: Int, offer: Offer, modifier: Modifier = Modifier) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Surface(
        onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(offer.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        },
        shape = MaterialTheme.shapes.medium,
        color = scheme.surface,
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp)) {
            Box {
                Box(Modifier.size(84.dp).clip(RoundedCornerShape(14.dp)).background(scheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Sell, null, tint = scheme.outline, modifier = Modifier.size(28.dp))
                    if (offer.image != null) {
                        // Product photos assume a white backdrop; show it only once the photo is there.
                        var loaded by remember(offer.image) { mutableStateOf(false) }
                        val backdrop by animateColorAsState(
                            if (loaded) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Transparent,
                            label = "backdrop",
                        )
                        AsyncImage(
                            model = offer.image,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            onSuccess = { loaded = true },
                            modifier = Modifier.fillMaxSize().background(backdrop),
                        )
                    }
                }
                Surface(shape = CircleShape, color = if (rank == 1) scheme.secondary else scheme.primary, modifier = Modifier.padding(4.dp).size(22.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("$rank", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = if (rank == 1) scheme.onSecondary else scheme.onPrimary)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(offer.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = scheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    if (offer.priceIsFrom) {
                        Text(s.from + " ", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 2.dp))
                    }
                    Text(formatPrice(offer.price), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (offer.inStock) scheme.onSurface else scheme.onSurfaceVariant)
                    if (offer.oldPrice != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            formatPrice(offer.oldPrice),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textDecoration = TextDecoration.LineThrough,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Badge(offer.sourceName, scheme.primaryContainer, scheme.onPrimaryContainer)
                    if (offer.used) Badge(s.usedBadge, scheme.tertiaryContainer, scheme.onTertiaryContainer)
                    if (!offer.inStock) Badge(s.outOfStock, scheme.errorContainer, scheme.onErrorContainer)
                }
                val details = buildList {
                    offer.seller?.let { add(it) }
                    offer.offersCount?.let { add(s.offers(it)) }
                }
                if (details.isNotEmpty() || offer.rating != null || offer.reviews != null) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (offer.rating != null) {
                            Icon(Icons.Rounded.Star, null, Modifier.size(14.dp), tint = scheme.tertiary)
                            Spacer(Modifier.width(2.dp))
                            Text(String.format(Locale.US, "%.1f", offer.rating), style = MaterialTheme.typography.bodySmall, color = scheme.onSurface)
                            Spacer(Modifier.width(6.dp))
                        }
                        val tail = (listOfNotNull(offer.reviews?.let { s.reviews(it) }) + details).joinToString(" · ")
                        Text(tail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun Badge(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun CenterMessage(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String?) {
    Column(Modifier.fillMaxSize().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(6.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------- history

@Composable
private fun HistoryList(history: List<HistoryEntry>, onPick: (HistoryEntry) -> Unit, onRemove: (HistoryEntry) -> Unit, onClear: () -> Unit) {
    val s = LocalStrings.current
    if (history.isEmpty()) {
        CenterMessage(Icons.Rounded.Sell, s.historyEmpty, s.historyEmptyHint)
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s.history, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = onClear) { Text(s.clear) }
            }
        }
        items(history, key = { it.query + "|" + it.used }) { entry ->
            Row(
                Modifier.animateItem().fillMaxWidth().clickable { onPick(entry) }.padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(14.dp))
                Text(entry.query, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (entry.used) {
                    Badge(s.usedBadge, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                }
                IconButton(onClick = { onRemove(entry) }) {
                    Icon(Icons.Rounded.Close, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- per-site status

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SitesSheet(statuses: List<SourceStatus>, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = scheme.surface) {
        LazyColumn(contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
            item {
                Text(s.sitesTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(s.rateNote, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
            }
            items(statuses, key = { it.id }) { st ->
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    val dot = when (st.state) {
                        SourceState.DONE -> scheme.secondary
                        SourceState.FAILED -> scheme.error
                        SourceState.EMPTY -> scheme.outline
                        else -> scheme.primary
                    }
                    Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                    Spacer(Modifier.width(12.dp))
                    Text(st.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(
                        when (st.state) {
                            SourceState.DONE -> s.siteOk(st.found)
                            SourceState.EMPTY -> s.siteEmpty
                            SourceState.FAILED -> s.siteFailed
                            else -> s.siteLoading
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private val priceFormat = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US).apply { groupingSeparator = ' ' })

fun formatPrice(value: Double): String = priceFormat.format(value) + " ₴"
