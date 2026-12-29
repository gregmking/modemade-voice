package com.gregmking.modemade.voice

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.gregmking.modemade.design.api.AppTextField
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.RowText
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppRowGroup
import android.Manifest
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppActionPair
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSymbol
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Main(label: Int, onClick: () -> Unit) = AppActionPair(LabeledAction(stringResource(label), onClick))

@Composable
private fun Quiet(label: Int, onClick: () -> Unit) = AppButton(stringResource(label), onClick, kind = ButtonKind.Text)

@Composable
internal fun Welcome(next: () -> Unit) = Page(stringResource(R.string.product_name), foot = { Main(R.string.setup_start, next) }, above = { SignalPicture() }, titleStyle = largeTitle) {
    Words(stringResource(R.string.welcome_text))
}

@Composable
internal fun AllowMicrophone(settingUp: Boolean, back: () -> Unit, next: () -> Unit) {
    val activity = LocalActivity.current
    val context = LocalContext.current
    // Android stops asking after a second no, and then only its settings can change it.
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) next() else refused = activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false
    }
    Page(stringResource(R.string.audio_title), back, if (settingUp) 1 else 0, foot = {
        if (refused) Main(R.string.grant_settings, context::openAppInfo)
        else Main(R.string.grant_audio) { ask.launch(Manifest.permission.RECORD_AUDIO) }
    }) {
        Words(stringResource(R.string.audio_detail))
        // Still, as nothing can be heard yet.
        SignalPanel({ 0f }, listening = false)
    }
}

/** The first thing it does is show that it hears you. What it hears is only measured here, and gone at once. */
@Composable
internal fun HearYou(back: () -> Unit, next: () -> Unit, ear: Ear = rememberEar()) =
    Page(stringResource(R.string.hear_title), back, 1, foot = { Main(R.string.hear_done, next) }, titleStyle = largeTitle) {
        if (ear.lost) Words(stringResource(R.string.hear_lost), TextTone.Error) else Words(stringResource(R.string.hear_about))
        val heard = stringResource(if (ear.heard) R.string.hear_voice else R.string.hear_quiet)
        SignalPanel({ ear.level }, listening = !ear.lost, Modifier.padding(top = 24.dp).semantics { contentDescription = heard })
    }

/** What the service can do is said before it is switched on. */
@Composable
internal fun AddButton(settingUp: Boolean, back: () -> Unit, blocked: () -> Unit, skip: () -> Unit) {
    val context = LocalContext.current
    Page(stringResource(R.string.keyboard_title), back, if (settingUp) 2 else 0, foot = {
        Main(R.string.agree, context::openAccessibility)
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Quiet(R.string.later, skip)
            Quiet(R.string.blocked, blocked)
        }
    }) {
        KeyboardPicture()
        Words(stringResource(R.string.keyboard_instructions))
        deviceHint()?.let { Words(stringResource(it)) }
        if (context.otherButtonOn()) Words(stringResource(R.string.other_button), TextTone.Error)
        fun point(title: Int, detail: Int): GroupRow = { AppContentRow(it) { RowText(stringResource(title), stringResource(detail)) } }
        AppRowGroup(point(R.string.permission_intent, R.string.permission_detail), point(R.string.sharing_title, R.string.sharing_detail), point(R.string.private_title, R.string.private_detail))
    }
}

/** The end of a keyboard, with the button where it will be. */
@Composable
private fun KeyboardPicture() {
    val colors = Modemade.tokens.colors
    // Keys are lighter than what is between them, also in the dark.
    val (board, cap) = if (colors.page.luminance() > 0.5f) colors.raised to colors.surface else colors.surface to colors.raised
    @Composable fun RowScope.Key(width: Float, color: Color = cap) = Box(Modifier.weight(width).height(34.dp).background(color, RoundedCornerShape(9.dp)))
    Column(
        Modifier.fillMaxWidth().background(board, Modemade.tokens.shapes.surface).padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 8.dp).clearAndSetSemantics {},
        Arrangement.spacedBy(7.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { repeat(9) { Key(1f) } }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Key(1.6f, colors.outline.copy(alpha = 0.4f))
            Key(6f)
            Key(1.6f, colors.outline.copy(alpha = 0.4f))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Box(Modifier.size(52.dp, 40.dp), Alignment.Center) { AppSymbol(UiSymbol.Down) }
            Box(Modifier.size(52.dp, 40.dp).background(colorResource(R.color.key_ready), RoundedCornerShape(20.dp)), Alignment.Center) {
                Glyph(R.drawable.ic_mark, color = colorResource(R.color.on_key_ready))
            }
        }
    }
}

@Composable
internal fun Blocked(settingUp: Boolean, back: () -> Unit) {
    val context = LocalContext.current
    Page(stringResource(R.string.blocked_title), back, if (settingUp) 2 else 0, foot = { Main(R.string.app_info, context::openAppInfo) }) {
        Words(stringResource(R.string.blocked_body))
        AppRowGroup(*listOf(R.string.blocked_info, R.string.blocked_menu, R.string.blocked_allow, R.string.blocked_return).mapIndexed<Int, GroupRow> { index, step ->
            { position ->
                AppContentRow(position) {
                    AppText("${index + 1}", Modifier.widthIn(min = 24.dp), TextRole.Title, TextTone.Accent)
                    RowText(stringResource(step))
                }
            }
        }.toTypedArray())
        Words(stringResource(R.string.blocked_protection))
    }
}

@Composable
internal fun ConnectGemini(settings: Settings, back: () -> Unit, next: () -> Unit) {
    var ready by remember { mutableStateOf(false) }
    Page(stringResource(R.string.gemini_setup_title), back, 3, foot = { if (ready) Main(R.string.next_step, next) else Quiet(R.string.later, next) }) {
        Words(stringResource(R.string.gemini_setup_detail))
        GeminiKey(settings) { ready = it }
    }
}

/** The key is never shown again, and never goes into the activity's saved state. */
@Composable
internal fun GeminiKey(settings: Settings, verify: suspend (String) -> Unit = { GeminiTranscriber(it).verify() }, onReady: (Boolean) -> Unit = {}) {
    val links = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val field = remember { TextFieldState() }
    var stored by remember { mutableStateOf(settings.hasKey) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }
    var failed by remember { mutableStateOf(false) }
    fun say(text: Int?, problem: Boolean = false) {
        status = text
        failed = problem
    }
    LaunchedEffect(settings) {
        val readable = withContext(Dispatchers.IO) { settings.geminiKey.isNotEmpty() }
        if (settings.hasKey && !readable) say(R.string.unreadable_key, true)
        onReady(readable)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val note = stringResource(status ?: R.string.gemini_help)
        AppTextField(field, stringResource(R.string.gemini_label), secret = true, error = note.takeIf { failed },
            placeholder = stringResource(if (stored) R.string.key_saved else R.string.key_paste))
        if (!failed) Words(note, role = TextRole.Supporting)
    }
    AppActionPair(LabeledAction(stringResource(R.string.verify_again), enabled = !busy && field.text.isNotBlank(), onClick = {
        val key = field.text.toString().trim()
        if (!validKey(key)) return@LabeledAction say(R.string.key_format, true)
        busy = true
        say(R.string.key_check)
        scope.launch {
            try {
                verify(key)
                val saved = withContext(Dispatchers.IO) {
                    settings.geminiKey = key
                    settings.geminiKey == key
                }
                stored = settings.hasKey
                if (saved) {
                    field.clearText()
                    onReady(true)
                    say(R.string.key_verified)
                } else say(R.string.key_storage_error, true)
            } catch (e: IOException) {
                say(when (Trouble.of(e)) {
                    Trouble.Key -> R.string.key_refused
                    Trouble.Limit -> R.string.error_limit
                    Trouble.Offline -> R.string.key_offline
                    else -> R.string.key_unknown
                }, true)
            } finally {
                busy = false
            }
        }
    }))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton(R.string.gemini_get) { links.openUri("https://aistudio.google.com/apikey") }
        if (stored) QuietButton(R.string.key_remove, enabled = !busy) {
            settings.geminiKey = ""
            stored = settings.hasKey
            if (stored) say(R.string.key_remove_error, true)
            else {
                say(null)
                onReady(false)
            }
        }
    }
}

@Composable
internal fun TryIt(settingUp: Boolean, connected: Boolean, back: () -> Unit, done: () -> Unit) {
    val context = LocalContext.current
    // Android needs a moment to start the service.
    var lost by remember { mutableStateOf(false) }
    LaunchedEffect(connected) {
        if (!connected) delay(2_000)
        lost = !connected
    }
    val field = remember { TextFieldState() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Page(stringResource(R.string.try_title), back, if (settingUp) 4 else 0, foot = {
        if (lost) Main(R.string.open_settings, context::openAccessibility)
        else if (field.text.isNotEmpty()) Main(R.string.done, done)
        if (settingUp && field.text.isEmpty()) Quiet(R.string.skip, done)
    }) {
        AppTextField(field, stringResource(R.string.try_title), Modifier.focusRequester(focus), placeholder = stringResource(R.string.try_help), minLines = 5, maxLines = 8, showLabel = false)
        Words(stringResource(if (lost) R.string.service_disconnected_info else R.string.try_position), role = TextRole.Supporting)
    }
}
