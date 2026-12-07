package ua.pricefinder.bestbuy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import kotlin.math.roundToInt
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ua.pricefinder.bestbuy.AppViewModel
import ua.pricefinder.bestbuy.data.AiProvider
import ua.pricefinder.bestbuy.data.Lang
import ua.pricefinder.bestbuy.data.Ranking
import ua.pricefinder.bestbuy.data.Settings
import ua.pricefinder.bestbuy.data.ThemeMode
import ua.pricefinder.bestbuy.data.sources.Sources

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, settings: Settings, editKeyInitially: Boolean, onBack: () -> Unit) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    var historyCleared by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(scheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, s.back) }
            Text(s.settings, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section(s.language) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val options = listOf(Lang.UK to "Українська", Lang.RU to "Русский")
                    options.forEachIndexed { i, (lang, label) ->
                        SegmentedButton(
                            selected = settings.lang == lang,
                            onClick = { vm.setLang(lang) },
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        ) { Text(label) }
                    }
                }
            }
            Section(s.theme) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val options = listOf(ThemeMode.SYSTEM to s.themeSystem, ThemeMode.LIGHT to s.themeLight, ThemeMode.DARK to s.themeDark)
                    options.forEachIndexed { i, (mode, label) ->
                        SegmentedButton(
                            selected = settings.theme == mode,
                            onClick = { vm.setTheme(mode) },
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                            icon = {},
                        ) { Text(label, maxLines = 1) }
                    }
                }
            }
            Section(s.topSize) {
                var size by remember(settings.topSize) { mutableStateOf(settings.topSize.toFloat()) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.topSizeBody, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(s.topN(size.roundToInt()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = scheme.primary)
                }
                Slider(
                    value = size,
                    onValueChange = { size = it },
                    onValueChangeFinished = { vm.setTopSize(size.roundToInt()) },
                    valueRange = Ranking.TOP_SIZE.toFloat()..Ranking.MAX_TOP_SIZE.toFloat(),
                    steps = (Ranking.MAX_TOP_SIZE - Ranking.TOP_SIZE) / 10 - 1,
                )
            }
            Section(s.verifiedOnly) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.verifiedOnlyBody(Sources.all.filter { it.verified }.joinToString(", ") { it.name }),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = settings.verifiedOnly, onCheckedChange = vm::setVerifiedOnly)
                }
            }
            Section(s.noOlx) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.noOlxBody, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = settings.noOlx, onCheckedChange = vm::setNoOlx)
                }
            }
            Section(s.assistantsTitle) {
                KeyBlock(vm, AiProvider.GEMINI, s.geminiKey, null, settings.apiKey, editKeyInitially)
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = scheme.outlineVariant.copy(alpha = 0.5f))
                KeyBlock(vm, AiProvider.OPENROUTER, s.openRouterKey, s.openRouterBody, settings.openRouterKey, false)
            }
            Section(s.history) {
                OutlinedButton(
                    onClick = { vm.clearHistory(); historyCleared = true },
                    enabled = settings.history.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (historyCleared && settings.history.isEmpty()) s.historyCleared else s.clearHistory) }
            }
            Section(s.about) {
                Text(s.aboutBody(Sources.all.size), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text(Sources.all.joinToString(" · ") { it.name }, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** One assistant key: its state, and the form to add, replace or remove it. */
@Composable
private fun KeyBlock(vm: AppViewModel, provider: AiProvider, title: String, body: String?, key: String, editInitially: Boolean) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    var editing by rememberSaveable(provider) { mutableStateOf(editInitially) }
    val hasKey = key.isNotEmpty()
    Column(Modifier.animateContentSize()) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        if (body != null) {
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (hasKey) s.keySet + " · ••••" + key.takeLast(4) else s.keyNotSet,
                style = MaterialTheme.typography.bodyMedium,
                color = if (hasKey) scheme.secondary else scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (!editing) TextButton(onClick = { editing = true }) { Text(if (hasKey) s.keyChange else s.assistantAddKey) }
        }
        AnimatedVisibility(editing) {
            Column {
                Spacer(Modifier.height(8.dp))
                ApiKeyForm(vm = vm, provider = provider, saveLabel = s.save, onSaved = { editing = false })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { editing = false }) { Text(s.cancel) }
                    if (hasKey) TextButton(onClick = { vm.clearApiKey(provider); editing = false }) { Text(s.keyRemove, color = scheme.error) }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
