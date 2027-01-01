package com.gregmking.modemade.voice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.Dp
import com.gregmking.modemade.design.api.LocalPageBeside
import com.gregmking.modemade.design.api.handOverLaunch
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import com.gregmking.modemade.design.api.AppMessageBar
import com.gregmking.modemade.design.api.LocalUiMessages
import com.gregmking.modemade.design.api.UiMessageTimeout
import com.gregmking.modemade.design.api.UiMessages
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.ModemadeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        DictateActivity.offerShortcut(this)
        // The key may be from before an update.
        SearchRecognizer.offer(this, Settings(this).hasKey)
        window.isNavigationBarContrastEnforced = false
        handOverLaunch(SelectedSkin)
        setContent { ModemadeTheme(SelectedSkin) { App() } }
    }
}

/** Setup goes through the first ones in this order. */
internal enum class Screen { Welcome, Microphone, Hear, Button, Blocked, ConnectGemini, Try, Home, Recent, Options, Gemini, Ways, Key, KeyHelp, Diagnostics, Licenses, License }

@Composable
internal fun App() {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val history by produceState(History.loaded, context) { value = withContext(Dispatchers.IO) { History.of(context) } }
    val unreadable by produceState(false, settings) {
        settings.changes.onStart { emit(Unit) }.collect {
            value = withContext(Dispatchers.IO) { settings.hasKey && settings.geminiKey.isEmpty() }
        }
    }
    val hasKey = settings.watch { hasKey }
    val connected by DictationService.connected.collectAsState()
    var micAllowed by remember { mutableStateOf(context.micAllowed()) }
    var buttonOn by remember { mutableStateOf(context.buttonOn()) }
    /** The screens gone through to get here. In setup it starts at the welcome, afterwards at home. */
    var path by rememberSaveable { mutableStateOf(arrayListOf(if (settings.setUp) Screen.Home else Screen.Welcome)) }
    var license by rememberSaveable { mutableIntStateOf(0) }
    val settingUp = path.first() == Screen.Welcome

    fun go(screen: Screen) { path = ArrayList(path + screen) }

    /** What such a screen asks for is there, so there is no reason to come back to it. */
    fun settled(screen: Screen) = when (screen) {
        Screen.Microphone -> micAllowed
        Screen.Button, Screen.Blocked -> buttonOn && (settingUp || connected)
        else -> false
    }

    fun back() { if (path.size > 1) path = ArrayList(path.dropLast(1).dropLastWhile(::settled)) }

    /** In setup, on to the next thing that isn't done yet. Afterwards these screens are visits, and end where they began. */
    fun next() {
        if (!settingUp) return back()
        micAllowed = context.micAllowed()
        buttonOn = context.buttonOn()
        val at = path.last()
        when {
            at < Screen.Microphone && !micAllowed -> go(Screen.Microphone)
            at < Screen.Hear -> go(Screen.Hear)
            at < Screen.Button && !buttonOn -> go(Screen.Button)
            at < Screen.ConnectGemini -> go(Screen.ConnectGemini)
            at < Screen.Try && buttonOn && micAllowed && settings.hasKey -> go(Screen.Try)
            else -> {
                settings.setUp = true
                path = arrayListOf(Screen.Home)
            }
        }
    }

    // Both are changed in Android's settings: coming back from there moves on.
    LifecycleResumeEffect(connected) {
        micAllowed = context.micAllowed()
        buttonOn = context.buttonOn()
        if (settled(path.last())) next()
        onPauseOrDispose {}
    }
    BackHandler(path.size > 1) { back() }

    val hitch = when {
        !buttonOn -> Hitch.Button
        !connected -> Hitch.Disconnected
        !micAllowed -> Hitch.Microphone
        !hasKey || unreadable -> Hitch.Key
        else -> null
    }
    val side = SkinSidePages

    val messages = remember { UiMessages() }
    UiMessageTimeout(messages)
    // Each screen keeps its place while another one is open on top of it.
    val places = rememberSaveableStateHolder()
    CompositionLocalProvider(LocalUiMessages provides messages) { BoxWithConstraints {
    // A phone turned on its side is wide enough, but too low.
    val roomy = side != null && maxWidth >= side.width + NARROWEST_PAGE && maxHeight >= 480.dp
    // Setup, and trying it out, take the whole screen.
    if (side != null) AnimatedVisibility(roomy && path.last() >= Screen.Home, Modifier.width(side.width).fillMaxHeight(), fadeIn(Modemade.tokens.motion.fadeSpec), fadeOut(Modemade.tokens.motion.fadeSpec)) {
        side.Menu(homeEntries(settings, hitch, history) { path = arrayListOf(Screen.Home, it) }, path.last { it == Screen.Home || it in sidePages }) { path = arrayListOf(Screen.Home) }
    }
    Crossfade(path.last(), animationSpec = Modemade.tokens.motion.fadeSpec, label = "screen") { screen ->
        val beside = side != null && roomy && screen >= Screen.Home
        // The list beside such a page leads away from it. A page that is open on the way out is no longer on the path.
        val leave = if (beside && screen in sidePages && path.indexOf(screen) <= 1) null else ::back
        places.SaveableStateProvider(screen) { Beside(side?.width.takeIf { beside }) {
            when (screen) {
                Screen.Welcome -> Welcome(::next)
                Screen.Microphone -> AllowMicrophone(settingUp, ::back, ::next)
                Screen.Hear -> HearYou(::back, ::next)
                Screen.Button -> AddButton(settingUp, ::back, { go(Screen.Blocked) }, ::next)
                Screen.Blocked -> Blocked(settingUp, ::back)
                Screen.ConnectGemini -> ConnectGemini(settings, ::back, ::next)
                Screen.Try -> TryIt(settingUp, connected, ::back, ::next)
                Screen.Home -> Home(
                    settings,
                    hitch,
                    history, beside, ::go,
                )
                Screen.Recent -> history?.let { RecentPage(it, settings, DictationService::sendNow, back = leave) }
                Screen.Options -> OptionsPage(settings, unreadable, ::go, leave)
                Screen.Gemini -> GeminiPage(settings, ::back)
                Screen.Ways -> WaysPage(settings, ::go, leave)
                Screen.Key -> KeyPage(settings, connected, ::go, ::back)
                Screen.KeyHelp -> KeyHelpPage(::back)
                Screen.Diagnostics -> Diagnostics(settings, buttonOn, connected, micAllowed, ::go, leave)
                Screen.Licenses -> LicensesPage({ license = it; go(Screen.License) }, ::back)
                Screen.License -> LicensePage(license, ::back)
            }
        } }
    }
    AppMessageBar(stringResource(R.string.close), Modifier.align(Alignment.BottomCenter).safeDrawingPadding().widthIn(max = 560.dp))
    } }
}

/** As wide as a page on a small phone. An unfolded phone held upright has room for it and the list. */
private val NARROWEST_PAGE = 340.dp

/** What [SidePages] lead to, apart from Home. */
private val sidePages = setOf(Screen.Recent, Screen.Ways, Screen.Options, Screen.Diagnostics)

/** A page [start] away from the side of the screen, if something stands there. */
@Composable
private fun Beside(start: Dp?, page: @Composable () -> Unit) {
    val room = PaddingValues(start = start ?: 0.dp)
    CompositionLocalProvider(LocalPageBeside provides (start != null)) { Box(Modifier.padding(room).consumeWindowInsets(room)) { page() } }
}
