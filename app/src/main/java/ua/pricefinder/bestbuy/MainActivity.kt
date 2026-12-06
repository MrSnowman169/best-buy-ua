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
import ua.pricefinder.bestbuy.ui.LocalStrings
import ua.pricefinder.bestbuy.ui.OnboardingScreen
import ua.pricefinder.bestbuy.ui.SearchScreen
import ua.pricefinder.bestbuy.ui.SettingsScreen
import ua.pricefinder.bestbuy.ui.stringsFor
import ua.pricefinder.bestbuy.ui.theme.BestBuyTheme
import java.io.File

private enum class Screen { SEARCH, ASSISTANT, SETTINGS, SETTINGS_KEY }

class MainActivity : ComponentActivity() {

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
                        var screen by rememberSaveable { mutableStateOf(Screen.SEARCH) }
                        BackHandler(enabled = screen != Screen.SEARCH) { screen = Screen.SEARCH }
                        AnimatedContent(
                            targetState = screen,
                            transitionSpec = {
                                val forward = targetState != Screen.SEARCH
                                val dir = if (forward) 1 else -1
                                (slideInHorizontally(tween(300)) { it / 6 * dir } + fadeIn(tween(300))) togetherWith
                                    (slideOutHorizontally(tween(200)) { -it / 6 * dir } + fadeOut(tween(200)))
                            },
                            label = "screen",
                        ) { target ->
                            Box(Modifier.fillMaxSize()) {
                                when (target) {
                                    Screen.SEARCH -> SearchScreen(vm, current, onAssistant = { screen = Screen.ASSISTANT }, onSettings = { screen = Screen.SETTINGS })
                                    Screen.ASSISTANT -> AssistantScreen(vm, current, onBack = { screen = Screen.SEARCH }, onAddKey = { screen = Screen.SETTINGS_KEY })
                                    Screen.SETTINGS -> SettingsScreen(vm, current, editKeyInitially = false, onBack = { screen = Screen.SEARCH })
                                    Screen.SETTINGS_KEY -> SettingsScreen(vm, current, editKeyInitially = true, onBack = { screen = Screen.SEARCH })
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
        if (!BuildConfig.DEBUG) return
        // adb shell am start ... --es debug_query "sony a6400" [--ez debug_used true] runs a search and logs it.
        intent?.getStringExtra("debug_query")?.let { query ->
            val vm = androidx.lifecycle.ViewModelProvider(this)[AppViewModel::class.java]
            vm.setText(query)
            vm.setUsed(intent.getBooleanExtra("debug_used", false))
            vm.submit()
        }
        val url = intent?.getStringExtra("probe_url") ?: return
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
