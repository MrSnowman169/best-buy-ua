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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import ua.pricefinder.bestbuy.data.Lang
import ua.pricefinder.bestbuy.data.SavedItem
import ua.pricefinder.bestbuy.data.Settings

/** Two or three products side by side: price and shop from the app, characteristics from shop pages + the assistant. */
@Composable
fun CompareScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit, onAddKey: () -> Unit) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val ui by vm.compare.collectAsStateWithLifecycle()
    val lang = settings.lang ?: Lang.UK

    LaunchedEffect(ui.items.map { it.url }, settings.aiKeys.any) {
        if (ui.state == CompareState.IDLE || (ui.state == CompareState.FAILED && ui.error == AiException.Kind.BAD_KEY && settings.aiKeys.any)) vm.runCompare(lang)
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
                                CompareState.DONE -> ui.result?.rows?.forEach { TableRow(it.name, it.values) }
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
            Text(
                s.compareSource(ui.pagesRead, ui.items.size, ui.provider?.label.orEmpty()),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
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
                style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal,
                color = if (value == "—") scheme.outline else scheme.onSurface,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}
