package ua.pricefinder.bestbuy

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import ua.pricefinder.bestbuy.data.ThemeMode
import ua.pricefinder.bestbuy.ui.AssistantScreen
import ua.pricefinder.bestbuy.ui.CompareScreen
import ua.pricefinder.bestbuy.ui.SavedScreen
import ua.pricefinder.bestbuy.ui.LocalStrings
import ua.pricefinder.bestbuy.ui.OnboardingScreen
import ua.pricefinder.bestbuy.ui.SearchScreen
import ua.pricefinder.bestbuy.ui.SettingsScreen
import ua.pricefinder.bestbuy.ui.stringsFor
import ua.pricefinder.bestbuy.ui.theme.BestBuyTheme
import java.io.File

private enum class Screen { SEARCH, SAVED, COMPARE, ASSISTANT, SETTINGS, SETTINGS_KEY }

class MainActivity : ComponentActivity() {

    /** Debug builds only: lets an adb intent switch screens. */
    private val debugScreen = MutableSharedFlow<String>(extraBufferCapacity = 4)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: AppViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val current = settings ?: return@setContent // first frame: settings still loading

            val dark = when (current.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Keep status/navigation bar icons readable for the theme chosen in the app.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }

            BestBuyTheme(dark) {
                // Surface sets the default text/icon colour for everything inside.
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                CompositionLocalProvider(LocalStrings provides stringsFor(current.lang)) {
                    if (!current.onboarded) {
                        OnboardingScreen(vm, current)
                    } else {
                        // A short back stack: Saved -> Compare -> Settings returns the way it came.
                        var stack by rememberSaveable { mutableStateOf(listOf(Screen.SEARCH)) }
                        val screen = stack.last()
                        var forward by remember { mutableStateOf(true) }
                        fun open(target: Screen) { forward = true; stack = stack + target }
                        fun back() { forward = false; if (stack.size > 1) stack = stack.dropLast(1) }
                        BackHandler(enabled = stack.size > 1) { back() }
                        if (BuildConfig.DEBUG) LaunchedEffect(Unit) { debugScreen.collect { name -> Screen.entries.firstOrNull { it.name == name }?.let(::open) } }
                        AnimatedContent(
                            targetState = screen,
                            transitionSpec = {
                                val dir = if (forward) 1 else -1
                                (slideInHorizontally(tween(300)) { it / 6 * dir } + fadeIn(tween(300))) togetherWith
                                    (slideOutHorizontally(tween(200)) { -it / 6 * dir } + fadeOut(tween(200)))
                            },
                            label = "screen",
                        ) { target ->
                            Box(Modifier.fillMaxSize()) {
                                when (target) {
                                    Screen.SEARCH -> SearchScreen(
                                        vm, current,
                                        onAssistant = { open(Screen.ASSISTANT) }, onSettings = { open(Screen.SETTINGS) },
                                        onSaved = { open(Screen.SAVED) }, onCompare = { open(Screen.COMPARE) },
                                    )
                                    Screen.SAVED -> SavedScreen(vm, current, onBack = ::back, onAssistant = { open(Screen.ASSISTANT) }, onCompare = { open(Screen.COMPARE) })
                                    Screen.COMPARE -> CompareScreen(vm, current, onBack = ::back, onAddKey = { open(Screen.SETTINGS_KEY) })
                                    Screen.ASSISTANT -> AssistantScreen(vm, current, onBack = ::back, onAddKey = { open(Screen.SETTINGS_KEY) })
                                    Screen.SETTINGS -> SettingsScreen(vm, current, editKeyInitially = false, onBack = ::back)
                                    Screen.SETTINGS_KEY -> SettingsScreen(vm, current, editKeyInitially = true, onBack = ::back)
                                }
                            }
                        }
                    }
                }
                }
            }
        }
        handleDebugIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDebugIntent(intent)
    }

    /**
     * Developer aid, compiled out of release builds: save the rendered HTML of a page so a
     * site's markup can be inspected when its parser needs updating.
     *   adb shell am start -n ua.pricefinder.bestbuy/.MainActivity --es probe_url "https://..."
     */
    private fun handleDebugIntent(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null) return
        val vm = androidx.lifecycle.ViewModelProvider(this)[AppViewModel::class.java]
        val lang = vm.settings.value?.lang ?: ua.pricefinder.bestbuy.data.Lang.RU
        // Test hooks, all driven from adb:  --es debug_query "sony a6400" [--ez debug_used true] [--ez debug_refurb true]
        intent.getStringExtra("debug_gemini_key")?.let { key -> lifecycleScope.launch { Log.d("BestBuy", "gemini key: " + (vm.saveApiKey(ua.pricefinder.bestbuy.data.AiProvider.GEMINI, key) ?: "saved")) } }
        intent.getStringExtra("debug_openrouter_key")?.let { key -> lifecycleScope.launch { Log.d("BestBuy", "openrouter key: " + (vm.saveApiKey(ua.pricefinder.bestbuy.data.AiProvider.OPENROUTER, key) ?: "saved")) } }
        if (intent.getBooleanExtra("debug_clear_gemini", false)) vm.clearApiKey(ua.pricefinder.bestbuy.data.AiProvider.GEMINI)
        intent.getStringExtra("debug_category")?.let { vm.setCategory(ua.pricefinder.bestbuy.data.Categories.byId(it)) }
        intent.getStringExtra("debug_query")?.let { query ->
            vm.setText(query)
            vm.setUsed(intent.getBooleanExtra("debug_used", false))
            vm.setRefurbished(intent.getBooleanExtra("debug_refurb", false))
            vm.submit()
        }
        // --ei debug_compare 2 : compare the first N offers of the current top list.
        intent.getIntExtra("debug_compare", 0).takeIf { it >= 2 }?.let { n ->
            vm.clearCompare()
            vm.search.value.top.take(n).forEach { vm.toggleCompare(it.toSaved()) }
            debugScreen.tryEmit("COMPARE")
        }
        // --es debug_compare_titles "vivo X300|vivo X300 Pro" : compare products given by name only.
        intent.getStringExtra("debug_compare_titles")?.let { names ->
            vm.clearCompare()
            names.split('|').map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                vm.toggleCompare(ua.pricefinder.bestbuy.data.SavedItem(url = "debug://" + it, title = it, price = 0.0, sourceId = "debug", sourceName = "debug"))
            }
            debugScreen.tryEmit("COMPARE")
        }
        // --ei debug_save 4 : bookmark the first N offers;  --ez debug_sort true : sort saved products into folders.
        intent.getIntExtra("debug_save", 0).takeIf { it > 0 }?.let { n -> vm.search.value.top.take(n).forEach { vm.save(it.toSaved(), null) } }
        if (intent.getBooleanExtra("debug_sort", false)) vm.sortIntoFolders(null, all = true, lang = lang)
        // --ei debug_ask 1 : open the chat about offer N of the top list;  --es debug_chat "text" : send a message.
        intent.getIntExtra("debug_ask", 0).takeIf { it > 0 }?.let { n -> vm.search.value.top.getOrNull(n - 1)?.let { vm.askAbout(it.toSaved()); debugScreen.tryEmit("ASSISTANT") } }
        intent.getStringExtra("debug_chat")?.let { vm.sendChat(it, lang) }
        intent.getStringExtra("debug_screen")?.let { debugScreen.tryEmit(it) }
        val url = intent.getStringExtra("probe_url") ?: return
        val wait = intent.getIntExtra("probe_wait", 8) * 1000L
        val name = intent.getStringExtra("probe_name") ?: "probe"
        // Optional script to run on the page before the snapshot (e.g. to type into a search box).
        val js = File(getExternalFilesDir(null), "probe.js").takeIf { it.exists() }?.readText()
        lifecycleScope.launch {
            val html = (application as App).web.renderedHtml(url, wait, js)
            val file = File(getExternalFilesDir(null), "$name.html")
            file.writeText(html)
            Log.d("BestBuy", "probe saved ${html.length} chars to ${file.absolutePath}")
        }
    }
}
