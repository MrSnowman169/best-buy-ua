package ua.pricefinder.bestbuy.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ua.pricefinder.bestbuy.AppViewModel
import ua.pricefinder.bestbuy.data.Gemini
import ua.pricefinder.bestbuy.data.AiException
import ua.pricefinder.bestbuy.data.AiProvider
import ua.pricefinder.bestbuy.data.OpenRouter
import ua.pricefinder.bestbuy.data.Lang
import ua.pricefinder.bestbuy.data.Settings

/** First launch: pick a language, then (optionally) add a Gemini API key. */
@Composable
fun OnboardingScreen(vm: AppViewModel, settings: Settings) {
    var step by rememberSaveable { mutableStateOf(if (settings.lang == null) 0 else 1) }
    BackHandler(enabled = step == 1) { step = 0 }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(320)) { it / 4 * dir } + fadeIn(tween(320))) togetherWith
                    (slideOutHorizontally(tween(220)) { -it / 4 * dir } + fadeOut(tween(220)))
            },
            label = "onboarding",
        ) { current ->
            if (current == 0) {
                LanguageStep(selected = settings.lang, onPick = vm::setLang, onContinue = { step = 1 })
            } else {
                ApiKeyStep(vm = vm, onBack = { step = 0 }, onDone = vm::finishOnboarding)
            }
        }
    }
}

@Composable
private fun LanguageStep(selected: Lang?, onPick: (Lang) -> Unit, onContinue: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(84.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Sell, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(20.dp))
        Text("Best Buy", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Оберіть мову · Выберите язык",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(28.dp))
        LanguageOption("Українська", selected == Lang.UK) { onPick(Lang.UK) }
        Spacer(Modifier.height(12.dp))
        LanguageOption("Русский", selected == Lang.RU) { onPick(Lang.RU) }
        Spacer(Modifier.weight(1.4f))
        Button(
            onClick = onContinue,
            enabled = selected != null,
            modifier = Modifier.fillMaxWidth().height(54.dp),
        ) { Text(stringsFor(selected).continueBtn, style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun LanguageOption(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) scheme.primaryContainer else scheme.surface,
        border = BorderStroke(1.5.dp, if (selected) scheme.primary else scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            AnimatedVisibility(selected) { Icon(Icons.Rounded.Check, null, tint = scheme.primary) }
        }
    }
}

@Composable
private fun ApiKeyStep(vm: AppViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val s = LocalStrings.current
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(64.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(s.keyTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(s.keyBody, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        ApiKeyForm(vm = vm, provider = AiProvider.GEMINI, saveLabel = s.continueBtn, onSaved = onDone)
        Spacer(Modifier.height(8.dp))
        Text(s.keyLater, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack) { Text(s.back) }
            TextButton(onClick = onDone) { Text(s.skip) }
        }
    }
}

/** Key field + "get a key" link + validating save button. Shared by onboarding and settings. */
@Composable
fun ApiKeyForm(vm: AppViewModel, provider: AiProvider, saveLabel: String, onSaved: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by rememberSaveable { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<AiException.Kind?>(null) }
    val gemini = provider == AiProvider.GEMINI

    fun save() {
        if (key.isBlank() || checking) return
        checking = true
        error = null
        scope.launch {
            error = vm.saveApiKey(provider, key)
            checking = false
            if (error == null) onSaved()
        }
    }

    Column {
        OutlinedTextField(
            value = key,
            onValueChange = { key = it.trim(); error = null },
            label = { Text(if (gemini) s.keyHint else s.openRouterHint) },
            singleLine = true,
            isError = error != null,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            supportingText = {
                val message = when (error) {
                    AiException.Kind.BAD_KEY -> s.keyBad
                    AiException.Kind.QUOTA -> s.keyQuota
                    AiException.Kind.NETWORK -> s.keyNetwork
                    AiException.Kind.OTHER -> s.keyOther
                    null -> null
                }
                if (message != null) Text(message)
            },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        FilledTonalButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (gemini) Gemini.KEY_PAGE else OpenRouter.KEY_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (gemini) s.keyGet else s.openRouterGet, maxLines = 1)
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = ::save,
            enabled = key.isNotBlank() && !checking,
            modifier = Modifier.fillMaxWidth().height(54.dp),
        ) {
            if (checking) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(10.dp))
                Text(s.keyChecking)
            } else {
                Text(saveLabel, style = MaterialTheme.typography.titleMedium)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(s.keyPrivacy, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Start)
        }
    }
}
