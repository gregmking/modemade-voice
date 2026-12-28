package com.gregmking.modemade.voice

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppDialog
import com.gregmking.modemade.design.api.AppScaffold
import com.gregmking.modemade.design.api.AppSegmented
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.AppToggle
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One plain page with all it takes to dictate, and to see and delete what is kept. The designed setup, home and
 * settings screens replace it.
 */
@Composable
internal fun Shell() {
    var license by rememberSaveable { mutableStateOf<Int?>(null) }
    BackHandler(license != null) { license = null }
    AppScaffold(
        title = stringResource(if (license == null) R.string.product_name else R.string.licenses),
        destinations = emptyList(), selectedIndex = 0, onNavigate = {},
    ) {
        val spacing = Modemade.tokens.spacing
        // Each page has its own place to scroll to.
        val scroll = androidx.compose.runtime.key(license) { rememberScrollState() }
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(scroll).padding(horizontal = spacing.page, vertical = spacing.normal),
            Arrangement.spacedBy(spacing.normal),
        ) {
            license?.let { License(it) { license = null } } ?: Main { license = it }
        }
    }
}

@Composable
private fun License(index: Int, back: () -> Unit) {
    val context = LocalContext.current
    val (name, read) = skinLicenses[index]
    AppButton(stringResource(R.string.back), back, kind = ButtonKind.Secondary)
    AppText(name, role = TextRole.Title)
    AppText(remember(index) { read(context) }, role = TextRole.Supporting)
}

@Composable
private fun Main(openLicense: (Int) -> Unit) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val history by produceState(History.loaded, context) { value = withContext(Dispatchers.IO) { History.of(context) } }
    val connected by DictationService.connected.collectAsState()
    var micAllowed by remember { mutableStateOf(context.micAllowed()) }
    var buttonOn by remember { mutableStateOf(context.buttonOn()) }
    var keyReady by remember { mutableStateOf(settings.hasKey) }
    var trouble by remember { mutableStateOf(settings.trouble) }
    LaunchedEffect(settings) { settings.changes.collect { trouble = settings.trouble } }
    LifecycleResumeEffect(Unit) {
        micAllowed = context.micAllowed()
        buttonOn = context.buttonOn()
        onPauseOrDispose {}
    }

    val ready = micAllowed && buttonOn && connected && keyReady
    AppText(
        stringResource(when {
            !micAllowed || !buttonOn || !keyReady -> R.string.setup_heading
            !connected -> R.string.service_disconnected
            trouble != null -> R.string.attention
            else -> R.string.ready
        }),
        role = TextRole.Headline,
    )
    if (ready) trouble?.let { AppText(stringResource(it.about), tone = TextTone.Error) }
    if (!micAllowed) Microphone { micAllowed = it }
    if (!buttonOn) KeyboardButton()
    else if (!connected) {
        AppText(stringResource(R.string.service_disconnected_info))
        AppButton(stringResource(R.string.open_settings), context::openAccessibility)
    }
    GeminiKey(settings) { keyReady = it }
    Style(settings)
    TryIt()
    history?.let { Recent(it, settings) }
    Heading(R.string.licenses)
    skinLicenses.forEachIndexed { index, (name, _) -> AppButton(name, { openLicense(index) }, kind = ButtonKind.Text) }
}

@Composable
private fun Heading(text: Int) = AppText(stringResource(text), Modifier.padding(top = Modemade.tokens.spacing.normal), TextRole.Title)

@Composable
private fun Microphone(allowed: (Boolean) -> Unit) {
    val activity = LocalActivity.current
    val context = LocalContext.current
    // Android stops asking after a second no, and then only its settings can change it.
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) allowed(true) else refused = activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false
    }
    Heading(R.string.audio_title)
    AppText(stringResource(R.string.audio_detail))
    if (refused) AppButton(stringResource(R.string.grant_settings), context::openAppInfo)
    else AppButton(stringResource(R.string.grant_audio), { ask.launch(Manifest.permission.RECORD_AUDIO) })
}

/** What the service can do is said before it is switched on. */
@Composable
private fun KeyboardButton() {
    val context = LocalContext.current
    Heading(R.string.keyboard_title)
    AppText(stringResource(R.string.keyboard_instructions))
    deviceHint()?.let { AppText(stringResource(it)) }
    for ((start, rest) in listOf(
        R.string.permission_intent to R.string.permission_detail,
        R.string.sharing_title to R.string.sharing_detail,
        R.string.private_title to R.string.private_detail,
    )) AppText(stringResource(start) + " " + stringResource(rest), tone = TextTone.Secondary)
    AppButton(stringResource(R.string.agree), context::openAccessibility)
    AppText(stringResource(R.string.blocked_title), role = TextRole.Label)
    AppText(stringResource(R.string.blocked_body) + " " + stringResource(R.string.blocked_allow), tone = TextTone.Secondary)
    AppButton(stringResource(R.string.app_info), context::openAppInfo, kind = ButtonKind.Secondary)
}

/** The key is never shown again, and never goes into the activity's saved state. */
@Composable
internal fun GeminiKey(settings: Settings, verify: suspend (String) -> Unit = { GeminiTranscriber(it).verify() }, onReady: (Boolean) -> Unit) {
    val links = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val field = remember { TextFieldState() }
    var stored by remember { mutableStateOf(settings.hasKey) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }
    var failed by remember { mutableStateOf(false) }
    fun say(text: Int, problem: Boolean = false) {
        status = text
        failed = problem
    }
    LaunchedEffect(settings) {
        val readable = withContext(Dispatchers.IO) { settings.geminiKey.isNotEmpty() }
        if (settings.hasKey && !readable) say(R.string.unreadable_key, true)
        onReady(readable)
    }

    Heading(R.string.gemini_setup_title)
    AppText(stringResource(R.string.gemini_setup_detail))
    Field(field, stringResource(R.string.gemini_label), stringResource(if (stored) R.string.key_saved else R.string.key_paste), secret = true)
    AppText(stringResource(status ?: R.string.gemini_help), role = TextRole.Supporting, tone = if (failed) TextTone.Error else TextTone.Secondary)
    AppButton(stringResource(R.string.verify_again), enabled = !busy && field.text.isNotBlank(), onClick = {
        val key = field.text.toString().trim()
        if (!validKey(key)) return@AppButton say(R.string.key_format, true)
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
    })
    AppButton(stringResource(R.string.gemini_get), { links.openUri("https://aistudio.google.com/apikey") }, kind = ButtonKind.Secondary)
    if (stored) AppButton(stringResource(R.string.key_remove), enabled = !busy, kind = ButtonKind.Text, onClick = {
        settings.geminiKey = ""
        stored = settings.hasKey
        if (stored) say(R.string.key_remove_error, true)
        else {
            status = null
            failed = false
            onReady(false)
        }
    })
}

@Composable
private fun Style(settings: Settings) {
    var exact by remember { mutableStateOf(settings.verbatim) }
    Heading(R.string.style_title)
    AppSegmented(listOf(stringResource(R.string.style_smart), stringResource(R.string.style_exact)), if (exact) 1 else 0, {
        exact = it == 1
        settings.verbatim = exact
    })
    AppText(stringResource(if (exact) R.string.style_exact_info else R.string.style_smart_info), role = TextRole.Supporting, tone = TextTone.Secondary)
}

@Composable
private fun TryIt() {
    Heading(R.string.try_here)
    AppText(stringResource(R.string.try_help))
    Field(rememberTextFieldState(), stringResource(R.string.try_here), stringResource(R.string.try_hint))
}

@Composable
internal fun Recent(history: History, settings: Settings) {
    val context = LocalContext.current
    val said by history.said.collectAsState()
    val unsent by history.unsent.collectAsState()
    val sending by DictationService.sending.collectAsState()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(settings.saveHistory) }
    var confirm by remember { mutableStateOf(false) }
    Heading(R.string.recent_title)
    AppToggle(stringResource(R.string.save_history), saving, {
        settings.saveHistory = it
        saving = it
    }, detail = stringResource(R.string.save_help))
    for (file in unsent) {
        val seconds = file.length() / BYTES_PER_SECOND
        AppText(stringResource(when {
            file == sending -> R.string.sending_audio
            file.extension == "recover" -> R.string.interrupted_audio
            else -> R.string.waiting_audio
        }, seconds / 60, seconds % 60))
        if (saving && file != sending) AppButton(stringResource(R.string.retry), {
            if (!DictationService.sendNow(file)) Toast.makeText(context, R.string.retry_needs_service, Toast.LENGTH_LONG).show()
        }, kind = ButtonKind.Secondary)
        AppButton(stringResource(R.string.delete), {
            DictationService.cancelRetry(file)
            scope.launch(Dispatchers.IO) { history.drop(file) }
        }, kind = ButtonKind.Text)
    }
    for (one in said) {
        AppText(one.text)
        AppButton(stringResource(R.string.copy_short), {
            if (!context.copy(one.text)) Toast.makeText(context, R.string.copy_failed, Toast.LENGTH_SHORT).show()
        }, kind = ButtonKind.Secondary)
        AppButton(stringResource(R.string.remove_text), { scope.launch(Dispatchers.IO) { history.remove(one.at) } }, kind = ButtonKind.Text)
    }
    if (said.isNotEmpty()) AppButton(stringResource(R.string.clear_list), { confirm = true }, kind = ButtonKind.Text)
    if (confirm) AppDialog(
        stringResource(R.string.clear_confirm), stringResource(R.string.clear_detail),
        stringResource(R.string.clear_action), stringResource(R.string.cancel_short),
        onConfirm = {
            confirm = false
            scope.launch(Dispatchers.IO) { history.clear() }
        },
        onDismiss = { confirm = false },
    )
}

/** Shared Modemade UI has no text field yet. */
@Composable
private fun Field(state: TextFieldState, label: String, hint: String, secret: Boolean = false) {
    val tokens = Modemade.tokens
    val style = tokens.typography.body.copy(color = tokens.colors.onPage)
    val modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }
    val decorator = TextFieldDecorator { inner ->
        Box(
            Modifier.border(1.dp, tokens.colors.outline, tokens.shapes.surface).heightIn(min = 56.dp).padding(16.dp),
            Alignment.CenterStart,
        ) {
            if (state.text.isEmpty()) AppText(hint, tone = TextTone.Secondary)
            inner()
        }
    }
    val cursor = SolidColor(tokens.colors.accent)
    if (secret) BasicSecureTextField(
        state, modifier, textStyle = style, cursorBrush = cursor, decorator = decorator, textObfuscationMode = TextObfuscationMode.Hidden,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
    ) else BasicTextField(state, modifier, textStyle = style, cursorBrush = cursor, decorator = decorator)
}
