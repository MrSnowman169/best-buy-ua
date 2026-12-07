package ua.pricefinder.bestbuy.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.pricefinder.bestbuy.AppViewModel
import ua.pricefinder.bestbuy.CompareState
import ua.pricefinder.bestbuy.CompareUi
import ua.pricefinder.bestbuy.data.AiException
import ua.pricefinder.bestbuy.data.Comparison
import ua.pricefinder.bestbuy.data.Lang
import ua.pricefinder.bestbuy.data.SavedItem
import ua.pricefinder.bestbuy.data.Settings

/** Two or three products side by side: price and shop from the app, characteristics from one catalogue site, the conclusion from the assistant. */
@Composable
fun CompareScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit, onAddKey: () -> Unit) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val ui by vm.compare.collectAsStateWithLifecycle()
    val lang = settings.lang ?: Lang.UK

    LaunchedEffect(ui.items.map { it.url }, settings.aiKeys.any) {
        val waitedForKey = (ui.state == CompareState.FAILED && ui.error == AiException.Kind.BAD_KEY) ||
            (ui.state == CompareState.DONE && ui.verdictError == AiException.Kind.BAD_KEY)
        if (ui.state == CompareState.IDLE || (waitedForKey && settings.aiKeys.any)) vm.runCompare(lang)
    }

    Column(Modifier.fillMaxSize().background(scheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, s.back) }
            Text(s.compareTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Surface(shape = MaterialTheme.shapes.medium, color = scheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 12.dp)) {
                    Columns(ui.items) { ProductHead(it) }
                    TableRow(s.comparePrice, ui.items.map { formatPrice(it.price) }, strong = true)
                    TableRow(s.compareShop, ui.items.map { it.sourceName })
                    AnimatedContent(ui.state, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) }, label = "compare") { state ->
                        Column {
                            when (state) {
                                CompareState.DONE -> ui.result?.let { SpecRows(it) }
                                CompareState.FAILED -> Unit
                                else -> {
                                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 16.dp))
                                    Column(Modifier.padding(16.dp)) {
                                        Text(s.compareLoading, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                                        Spacer(Modifier.height(10.dp))
                                        LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), trackColor = scheme.surfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Footer(ui, onRetry = { vm.runCompare(lang) }, onAddKey = onAddKey)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Footer(ui: CompareUi, onRetry: () -> Unit, onAddKey: () -> Unit) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    when (ui.state) {
        CompareState.DONE -> {
            val result = ui.result ?: return
            if (result.pros.isNotEmpty() || result.cons.isNotEmpty()) {
                ui.items.forEachIndexed { i, item ->
                    val pros = result.pros.getOrNull(i).orEmpty()
                    val cons = result.cons.getOrNull(i).orEmpty()
                    if (pros.isEmpty() && cons.isEmpty()) return@forEachIndexed
                    Surface(shape = MaterialTheme.shapes.medium, color = scheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Points(s.comparePros, "+", pros, scheme.primary)
                            Points(s.compareCons, "−", cons, scheme.error)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
            if (result.summary.isNotBlank()) {
                Surface(shape = MaterialTheme.shapes.medium, color = scheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(s.compareVerdict, style = MaterialTheme.typography.titleSmall, color = scheme.onPrimaryContainer)
                        Spacer(Modifier.height(6.dp))
                        Text(result.summary, style = MaterialTheme.typography.bodyMedium, color = scheme.onPrimaryContainer)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            val provider = ui.provider?.label.orEmpty()
            val note = when {
                result.sheetSource == null -> s.compareSource(ui.pagesRead, ui.items.size, provider)
                ui.provider != null -> s.compareSheetSource(result.sheetSource) + " " + s.compareEntries(result.entries) + " " + s.compareVerdictBy(provider)
                else -> s.compareSheetSource(result.sheetSource) + " " + s.compareEntries(result.entries)
            }
            Text(note, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            if (ui.verdictError != null) {
                val noKey = ui.verdictError == AiException.Kind.BAD_KEY
                Spacer(Modifier.height(12.dp))
                Text(
                    when (ui.verdictError) {
                        AiException.Kind.BAD_KEY -> s.compareNoKey
                        AiException.Kind.QUOTA -> s.keyQuota
                        AiException.Kind.NETWORK -> s.keyNetwork
                        else -> s.compareNoVerdict
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = if (noKey) onAddKey else onRetry) { Text(if (noKey) s.assistantAddKey else s.compareRetry) }
            }
        }
        CompareState.FAILED -> {
            val noKey = ui.error == AiException.Kind.BAD_KEY
            Text(
                when (ui.error) {
                    AiException.Kind.BAD_KEY -> s.compareNoKey
                    AiException.Kind.QUOTA -> s.keyQuota
                    AiException.Kind.NETWORK -> s.keyNetwork
                    else -> s.compareFailed
                },
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = if (noKey) onAddKey else onRetry) { Text(if (noKey) s.assistantAddKey else s.compareRetry) }
        }
        else -> Unit
    }
}

/** A titled list of short points; nothing when [points] is empty. */
@Composable
private fun Points(title: String, mark: String, points: List<String>, color: androidx.compose.ui.graphics.Color) {
    if (points.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    Text(title, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.Bold)
    points.forEach { point ->
        Row(Modifier.padding(top = 4.dp)) {
            Text(mark, style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp))
            Text(point, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/**
 * The characteristics. A table read from a catalogue is long, so it opens on the rows that matter
 * (most important first) with a button for the complete list in the site's order.
 */
@Composable
private fun SpecRows(result: Comparison) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val fromSheets = result.sheetSource != null
    val main = result.important.filter { it in result.rows.indices }
    val collapsible = main.isNotEmpty() && main.size < result.rows.size
    var showAll by rememberSaveable(result.rows.size) { mutableStateOf(false) }
    if (!fromSheets && result.rows.isNotEmpty()) {
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 16.dp))
        Text(s.compareUnverified, style = MaterialTheme.typography.labelMedium, color = scheme.tertiary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
    val shown = if (collapsible && !showAll) main.map { result.rows[it] } else result.rows
    shown.forEach { TableRow(it.name, it.values, strong = fromSheets && it.differs) }
    if (collapsible) {
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 16.dp))
        TextButton(onClick = { showAll = !showAll }, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(if (showAll) s.compareShowMain else s.compareShowAll(result.rows.size))
        }
    }
}

/** Lays [items] out in equal columns. */
@Composable
private fun <T> Columns(items: List<T>, cell: @Composable (T) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item -> Column(Modifier.weight(1f)) { cell(item) } }
    }
}

@Composable
private fun ProductHead(item: SavedItem) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { openUrl(context, item.url) }.padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProductThumb(item.image, 72.dp)
        Spacer(Modifier.height(8.dp))
        Text(item.title, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) { ConditionBadge(item.condition) }
    }
}

@Composable
private fun TableRow(name: String, values: List<String>, strong: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 16.dp))
    Column(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
        Text(name, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(3.dp))
        Columns(values) { value ->
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (strong && value != "—") FontWeight.SemiBold else FontWeight.Normal,
                color = if (value == "—") scheme.outline else scheme.onSurface,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}
