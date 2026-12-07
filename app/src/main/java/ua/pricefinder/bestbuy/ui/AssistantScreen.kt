package ua.pricefinder.bestbuy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.pricefinder.bestbuy.AppViewModel
import ua.pricefinder.bestbuy.data.ChatMessage
import ua.pricefinder.bestbuy.data.AiException
import ua.pricefinder.bestbuy.data.Lang
import ua.pricefinder.bestbuy.data.Settings

/** Chat with Google Gemini. It knows the latest search and the current top offers. */
@Composable
fun AssistantScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit, onAddKey: () -> Unit) {
    val s = LocalStrings.current
    val chat by vm.chat.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val lang = settings.lang ?: Lang.UK
    val hasKey = settings.aiKeys.any
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    val rows = chat.messages.size + (if (chat.sending) 1 else 0) + (if (chat.error != null) 1 else 0)
    LaunchedEffect(rows) { if (rows > 0) listState.animateScrollToItem(rows - 1) }

    fun send(text: String) {
        vm.sendChat(text, lang)
        input = ""
    }

    Column(Modifier.fillMaxSize().background(scheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, s.back) }
            Icon(Icons.Rounded.AutoAwesome, null, tint = scheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(s.assistant, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            AnimatedVisibility(chat.messages.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                IconButton(onClick = vm::clearChat) { Icon(Icons.Rounded.Refresh, s.newChat, tint = scheme.onSurfaceVariant) }
            }
        }

        // The product this conversation is about (opened from a product card).
        chat.about?.let { about ->
            Surface(shape = MaterialTheme.shapes.medium, color = scheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProductThumb(about.image, 44.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.assistantAbout, style = MaterialTheme.typography.labelSmall, color = scheme.primary)
                        Text(about.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatPrice(about.price) + " · " + about.sourceName, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }

        if (!hasKey) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(44.dp), tint = scheme.outline)
                Spacer(Modifier.height(14.dp))
                Text(s.assistantNoKey, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Button(onClick = onAddKey) { Text(s.assistantAddKey) }
            }
            return@Column
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            if (chat.messages.isEmpty()) {
                item(key = "intro") {
                    Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp)) {
                        Text(s.assistantIntro, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                        Spacer(Modifier.height(16.dp))
                        (if (chat.about != null) s.assistantProductSuggestions else s.assistantSuggestions).forEach { suggestion ->
                            Surface(
                                onClick = { send(suggestion) },
                                shape = MaterialTheme.shapes.medium,
                                color = scheme.surface,
                                shadowElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            ) {
                                Text(suggestion, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
                            }
                        }
                    }
                }
            }
            itemsIndexed(chat.messages, key = { i, _ -> i }) { _, m -> Bubble(m, Modifier.animateItem()) }
            if (chat.sending) item(key = "typing") { Typing(Modifier.animateItem()) }
            chat.error?.let { kind ->
                item(key = "error") {
                    Text(
                        when (kind) {
                            AiException.Kind.BAD_KEY -> s.keyBad
                            AiException.Kind.QUOTA -> s.keyQuota
                            AiException.Kind.NETWORK -> s.keyNetwork
                            AiException.Kind.OTHER -> s.keyOther
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                        modifier = Modifier.animateItem().padding(horizontal = 4.dp),
                    )
                }
            }
        }

        Surface(shape = RoundedCornerShape(26.dp), color = scheme.surface, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(Modifier.padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
                    if (input.isEmpty()) Text(s.assistantHint, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        maxLines = 4,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                val canSend = input.isNotBlank() && !chat.sending
                IconButton(onClick = { send(input) }, enabled = canSend) {
                    Icon(Icons.AutoMirrored.Rounded.Send, null, tint = if (canSend) scheme.primary else scheme.outline)
                }
            }
        }
    }
}

@Composable
private fun Bubble(message: ChatMessage, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), horizontalAlignment = if (message.fromUser) Alignment.End else Alignment.Start) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 20.dp, topEnd = 20.dp,
                bottomStart = if (message.fromUser) 20.dp else 6.dp,
                bottomEnd = if (message.fromUser) 6.dp else 20.dp,
            ),
            color = if (message.fromUser) scheme.primary else scheme.surface,
            shadowElevation = if (message.fromUser) 0.dp else 1.dp,
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            SelectionContainer {
                Text(
                    if (message.fromUser) AnnotatedString(message.text) else markdownLite(message.text),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (message.fromUser) scheme.onPrimary else scheme.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        // Which assistant answered: it changes when the spare key takes over.
        if (message.provider != null) {
            Text(message.provider.label, style = MaterialTheme.typography.labelSmall, color = scheme.outline, modifier = Modifier.padding(start = 8.dp, top = 2.dp))
        }
    }
}

@Composable
private fun Typing(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "typing")
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = modifier) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(3) { i ->
                val alpha by transition.animateFloat(
                    initialValue = 0.25f, targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(600, delayMillis = i * 150), RepeatMode.Reverse),
                    label = "dot$i",
                )
                Box(Modifier.size(7.dp).alpha(alpha).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant))
            }
        }
    }
}

private val BULLET = Regex("""(?m)^\s*[*-]\s+""")
private val HEADING = Regex("""(?m)^#{1,4}\s+""")

/** Models answer in Markdown; show its bold and bullets instead of the raw asterisks. */
private fun markdownLite(text: String): AnnotatedString = buildAnnotatedString {
    val clean = text.replace(BULLET, "• ").replace(HEADING, "")
    var at = 0
    for (m in INLINE.findAll(clean)) {
        append(clean.substring(at, m.range.first))
        val bold = m.groups[1]?.value
        val code = m.groups[2]?.value
        val italic = m.groups[3]?.value ?: m.groups[4]?.value
        when {
            bold != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
            code != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code) }
            italic != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic.replace("`", "")) }
        }
        at = m.range.last + 1
    }
    append(clean.substring(at))
}

/** **bold**, `code`, *italic* and _italic_: the marks are dropped, the text keeps its style. */
private val INLINE = Regex("""\*\*(.+?)\*\*|`([^`\n]+)`|(?<![\p{L}\p{N}*])\*(?!\s)([^*\n]+?)(?<!\s)\*(?![\p{L}\p{N}*])|(?<![\p{L}\p{N}_])_(?!\s)([^_\n]+?)(?<!\s)_(?![\p{L}\p{N}_])""")
