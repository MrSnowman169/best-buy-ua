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
import androidx.compose.material3.Surface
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
import ua.pricefinder.bestbuy.data.Lang
import ua.pricefinder.bestbuy.data.Settings
import ua.pricefinder.bestbuy.data.ThemeMode
import ua.pricefinder.bestbuy.data.sources.Sources

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, settings: Settings, editKeyInitially: Boolean, onBack: () -> Unit) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    var editingKey by rememberSaveable { mutableStateOf(editKeyInitially) }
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
            Section(s.geminiKey) {
                val hasKey = settings.apiKey.isNotEmpty()
                Column(Modifier.animateContentSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (hasKey) s.keySet + " · ••••" + settings.apiKey.takeLast(4) else s.keyNotSet,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (hasKey) scheme.onSurface else scheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (!editingKey) TextButton(onClick = { editingKey = true }) { Text(s.keyChange) }
                    }
                    AnimatedVisibility(editingKey) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            ApiKeyForm(vm = vm, saveLabel = s.save, onSaved = { editingKey = false })
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(onClick = { editingKey = false }) { Text(s.cancel) }
                                if (hasKey) TextButton(onClick = { vm.clearApiKey(); editingKey = false }) { Text(s.keyRemove, color = scheme.error) }
                            }
                        }
                    }
                }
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
                Spacer(Modifier.height(8.dp))
                Text(s.rateNote, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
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
