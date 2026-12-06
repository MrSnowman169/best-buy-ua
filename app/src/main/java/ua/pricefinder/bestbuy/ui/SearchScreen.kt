package ua.pricefinder.bestbuy.ui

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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.rotate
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.pricefinder.bestbuy.AiFilter
import ua.pricefinder.bestbuy.AppViewModel
import ua.pricefinder.bestbuy.Phase
import ua.pricefinder.bestbuy.SearchUi
import ua.pricefinder.bestbuy.data.Categories
import ua.pricefinder.bestbuy.data.Category
import ua.pricefinder.bestbuy.data.Condition
import ua.pricefinder.bestbuy.data.Filters
import ua.pricefinder.bestbuy.data.Lang
import ua.pricefinder.bestbuy.data.SavedItem
import ua.pricefinder.bestbuy.toSaved
import ua.pricefinder.bestbuy.data.HistoryEntry
import ua.pricefinder.bestbuy.data.Offer
import ua.pricefinder.bestbuy.data.Settings
import ua.pricefinder.bestbuy.data.SortMode
import ua.pricefinder.bestbuy.data.SourceState
import ua.pricefinder.bestbuy.data.SourceStatus
import java.util.Locale

@Composable
fun SearchScreen(vm: AppViewModel, settings: Settings, onAssistant: () -> Unit, onSettings: () -> Unit, onSaved: () -> Unit, onCompare: () -> Unit) {
    val ui by vm.search.collectAsStateWithLifecycle()
    val compare by vm.compare.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val lang = settings.lang ?: Lang.UK
    var showSites by remember { mutableStateOf(false) }
    var showCategories by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf<SavedItem?>(null) }
    val savedUrls = remember(settings.saved.items) { settings.saved.items.mapTo(HashSet()) { it.url } }
    val compareUrls = remember(compare.items) { compare.items.mapTo(HashSet()) { it.url } }

    BackHandler(enabled = ui.phase != Phase.IDLE) { vm.reset() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Header(hasSaved = settings.saved.items.isNotEmpty(), onSaved = onSaved, onAssistant = onAssistant, onSettings = onSettings)
        SearchField(
            text = ui.text,
            onText = vm::setText,
            onSubmit = { focus.clearFocus(); vm.submit() },
        )
        ScopeRow(
            ui = ui,
            lang = lang,
            onUsed = vm::setUsed,
            onRefurbished = vm::setRefurbished,
            onCategory = { focus.clearFocus(); showCategories = true },
            onClearCategory = { vm.setCategory(null) },
        )

        AnimatedContent(
            targetState = ui.phase == Phase.IDLE,
            transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) },
            label = "content",
            modifier = Modifier.weight(1f),
        ) { idle ->
            if (idle) {
                HistoryList(settings.history, onPick = { focus.clearFocus(); vm.repeat(it) }, onRemove = vm::removeHistory, onClear = vm::clearHistory)
            } else {
                Results(
                    ui = ui,
                    filters = settings.filters,
                    savedUrls = savedUrls,
                    compareUrls = compareUrls,
                    onFilters = vm::setFilters,
                    onSites = { showSites = true },
                    onSave = { offer ->
                        when {
                            offer.url in savedUrls -> vm.unsave(offer.url)
                            settings.saved.folders.isEmpty() -> vm.save(offer.toSaved(), null)
                            else -> saving = offer.toSaved()
                        }
                    },
                    onCompare = { vm.toggleCompare(it.toSaved()) },
                    onAsk = { vm.askAbout(it.toSaved()); onAssistant() },
                )
            }
        }
        CompareBar(compare.items.size, onCompare = onCompare, onClear = vm::clearCompare)
    }

    if (showSites) SitesSheet(ui.statuses, onDismiss = { showSites = false })
    if (showCategories) CategorySheet(
        lang = lang,
        current = ui.category,
        onPick = { vm.setCategory(it); showCategories = false },
        onDismiss = { showCategories = false },
    )
    saving?.let { item ->
        FolderPickerSheet(
            title = LocalStrings.current.saveTo,
            folders = settings.saved.folders,
            current = null,
            showCurrent = false,
            onPick = { vm.save(item, it); saving = null },
            onCreate = { name -> vm.save(item, vm.createFolder(name)); saving = null },
            onDismiss = { saving = null },
        )
    }
}

@Composable
private fun Header(hasSaved: Boolean, onSaved: () -> Unit, onAssistant: () -> Unit, onSettings: () -> Unit) {
    val s = LocalStrings.current
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Sell, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Text("Best Buy", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        IconButton(onClick = onSaved) {
            Icon(if (hasSaved) Icons.Rounded.Bookmarks else Icons.Outlined.Bookmarks, s.saved, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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

/** What to look for: condition switches and the optional product category. */
@Composable
private fun ScopeRow(
    ui: SearchUi,
    lang: Lang,
    onUsed: (Boolean) -> Unit,
    onRefurbished: (Boolean) -> Unit,
    onCategory: () -> Unit,
    onClearCategory: () -> Unit,
) {
    val s = LocalStrings.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val category = ui.category
        FilterChip(
            selected = category != null,
            onClick = onCategory,
            label = {
                Text(
                    if (category == null) s.category else Categories.name(category, lang) + if (ui.categoryAuto) " · " + s.categoryAuto else "",
                    maxLines = 1,
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Category, null, Modifier.size(FilterChipDefaults.IconSize)) },
            trailingIcon = if (category != null) {
                { Icon(Icons.Rounded.Close, s.clear, Modifier.size(FilterChipDefaults.IconSize).clip(CircleShape).clickable(onClick = onClearCategory)) }
            } else null,
            shape = CircleShape,
        )
        FilterChip(
            selected = ui.used,
            onClick = { onUsed(!ui.used) },
            label = { Text(s.used) },
            leadingIcon = { Icon(Icons.Rounded.Recycling, null, Modifier.size(FilterChipDefaults.IconSize)) },
            shape = CircleShape,
        )
        FilterChip(
            selected = ui.refurbished,
            onClick = { onRefurbished(!ui.refurbished) },
            label = { Text(s.refurbished) },
            leadingIcon = { Icon(Icons.Rounded.Build, null, Modifier.size(FilterChipDefaults.IconSize)) },
            shape = CircleShape,
        )
    }
}

// ---------------------------------------------------------------- results

@Composable
private fun Results(
    ui: SearchUi,
    filters: Filters,
    savedUrls: Set<String>,
    compareUrls: Set<String>,
    onFilters: (Filters) -> Unit,
    onSites: () -> Unit,
    onSave: (Offer) -> Unit,
    onCompare: (Offer) -> Unit,
    onAsk: (Offer) -> Unit,
) {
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
                            if (ui.ai == AiFilter.RUNNING) s.aiChecking else s.aiApplied + (ui.aiProvider?.let { " · " + it.label } ?: ""),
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
        var touched by remember(ui.query, ui.conditions, ui.category, filters) { mutableStateOf(false) }
        LaunchedEffect(listState) {
            listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) touched = true }
        }
        LaunchedEffect(ui.top, filters) { if (!touched) listState.requestScrollToItem(0) }

        when {
            ui.top.isNotEmpty() -> LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(ui.top, key = { _, o -> o.sourceId + o.url }) { index, offer ->
                    OfferCard(
                        rank = index + 1,
                        offer = offer,
                        shopsLoading = offer.url in ui.shopsLoading,
                        saved = offer.url in savedUrls,
                        comparing = offer.url in compareUrls,
                        onSave = { onSave(offer) },
                        onCompare = { onCompare(offer) },
                        onAsk = { onAsk(offer) },
                        modifier = Modifier.animateItem(),
                    )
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
private fun OfferCard(
    rank: Int,
    offer: Offer,
    shopsLoading: Boolean,
    saved: Boolean,
    comparing: Boolean,
    onSave: () -> Unit,
    onCompare: () -> Unit,
    onAsk: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Surface(
        onClick = { openUrl(context, offer.url) },
        shape = MaterialTheme.shapes.medium,
        color = scheme.surface,
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.animateContentSize()) {
            Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
                Box {
                    ProductThumb(offer.image, 84.dp)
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
                        ConditionBadge(offer.condition)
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
                Column {
                    CardAction(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, s.actionSave, active = saved, onClick = onSave)
                    CardAction(Icons.Rounded.Balance, s.actionCompare, active = comparing, onClick = onCompare)
                    CardAction(Icons.Rounded.AutoAwesome, s.actionAsk, active = false, onClick = onAsk)
                }
            }
            // Price-comparison sites: the cheapest shops that really sell it, each one tap away.
            val shops = offer.shops
            if (shopsLoading || shops != null) {
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 12.dp))
                when {
                    shops.isNullOrEmpty() -> Text(
                        if (shopsLoading) s.shopsLoading else s.shopsNone,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                    else -> Column(Modifier.padding(vertical = 4.dp)) {
                        shops.forEach { shop ->
                            Row(
                                Modifier.fillMaxWidth().clickable { openUrl(context, shop.url) }.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Storefront, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
                                Spacer(Modifier.width(8.dp))
                                Text(shop.shop, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (!shop.inStock) {
                                    Text(s.outOfStock, style = MaterialTheme.typography.labelSmall, color = scheme.error)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(formatPrice(shop.price), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(14.dp), tint = scheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint by animateColorAsState(if (active) scheme.primary else scheme.outline, label = "action")
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) { Icon(icon, label, Modifier.size(20.dp), tint = tint) }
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
        items(history, key = { it.query + "|" + it.used + "|" + it.refurbished }) { entry ->
            Row(
                Modifier.animateItem().fillMaxWidth().clickable { onPick(entry) }.padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(14.dp))
                Text(entry.query, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (entry.used) ConditionBadge(Condition.USED)
                if (entry.refurbished) {
                    Spacer(Modifier.width(4.dp))
                    ConditionBadge(Condition.REFURBISHED)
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

// ---------------------------------------------------------------- category picker

/** Catalogue tree with a search box: type "ско…" to jump to frying pans, or browse the sections. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategorySheet(lang: Lang, current: Category?, onPick: (Category?) -> Unit, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    var text by remember { mutableStateOf("") }
    var open by remember { mutableStateOf(current?.parentId ?: current?.id) }
    val found = remember(text) { if (text.isBlank()) emptyList() else Categories.search(text).take(40) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = scheme.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.86f)) {
            Text(s.categoryTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(4.dp))
            Text(s.categoryHint, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(s.categorySearch) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = if (text.isNotEmpty()) {
                    { IconButton(onClick = { text = "" }) { Icon(Icons.Rounded.Close, s.clear) } }
                } else null,
                singleLine = true,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            )
            LazyColumn(contentPadding = PaddingValues(bottom = 28.dp), modifier = Modifier.fillMaxSize()) {
                if (text.isBlank()) {
                    item(key = "any") {
                        CategoryRow(s.categoryAny, null, selected = current == null, bold = false, indent = false) { onPick(null) }
                    }
                    for (root in Categories.roots) {
                        val expanded = open == root.id
                        item(key = root.id) {
                            Row(
                                Modifier.animateItem().fillMaxWidth().clickable { open = if (expanded) null else root.id }.padding(start = 24.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    Categories.name(root, lang),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (current?.id == root.id || current?.parentId == root.id) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f),
                                )
                                val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
                                Icon(Icons.Rounded.ExpandMore, null, tint = scheme.onSurfaceVariant, modifier = Modifier.rotate(turn))
                            }
                        }
                        if (expanded) {
                            item(key = root.id + "/all") {
                                CategoryRow(s.categoryWhole(Categories.name(root, lang)), null, selected = current?.id == root.id, bold = false, indent = true, modifier = Modifier.animateItem()) { onPick(root) }
                            }
                            items(Categories.children(root.id), key = { it.id }) { child ->
                                CategoryRow(Categories.name(child, lang), null, selected = current?.id == child.id, bold = false, indent = true, modifier = Modifier.animateItem()) { onPick(child) }
                            }
                        }
                    }
                } else if (found.isEmpty()) {
                    item { Text(s.categoryNotFound, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(24.dp)) }
                } else {
                    items(found, key = { it.id }) { c ->
                        CategoryRow(
                            Categories.name(c, lang),
                            Categories.byId(c.parentId)?.let { Categories.name(it, lang) },
                            selected = current?.id == c.id, bold = c.parentId == null, indent = false,
                            modifier = Modifier.animateItem(),
                        ) { onPick(c) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(label: String, parent: String?, selected: Boolean, bold: Boolean, indent: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = if (indent) 40.dp else 24.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = if (bold || selected) FontWeight.SemiBold else FontWeight.Normal, color = if (selected) scheme.primary else scheme.onSurface)
            if (parent != null) Text(parent, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Rounded.Check, null, tint = scheme.primary, modifier = Modifier.size(20.dp))
    }
}
