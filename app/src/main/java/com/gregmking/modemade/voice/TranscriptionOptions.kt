package com.gregmking.modemade.voice

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import com.gregmking.modemade.design.api.AppAboutCard
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppIconMark
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppRowGroup
import com.gregmking.modemade.design.api.AppSettingIcon
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.AppTextField
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.GroupPosition
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.SettingTone
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.decisions
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dictation and privacy. */
@Composable
internal fun OptionsPage(settings: Settings, unreadable: Boolean, go: (Screen) -> Unit, back: (() -> Unit)?) = Page(stringResource(R.string.options), back) {
    val context = LocalContext.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0)).versionName.orEmpty() }.getOrDefault("")
    }
    val exact = settings.watch { verbatim }
    val words = settings.watch { liveWords }
    val hasKey = settings.watch { hasKey }
    val saving = settings.watch { saveHistory }
    val preview = settings.watch { showPreview }
    val aboutCard = Modemade.decisions.aboutCard
    if (aboutCard) AppAboutCard(
        name = stringResource(R.string.product_name),
        version = version,
        mark = { AppIconMark(painterResource(R.drawable.ic_launcher_foreground), painterResource(R.drawable.ic_launcher_background)) },
        summary = stringResource(R.string.options_about),
    )
    Section(R.string.style_title)
    AppRowGroup(
        { Option(it, R.string.style_smart, R.string.style_smart_info, !exact) { settings.verbatim = false } },
        { Option(it, R.string.style_exact, R.string.style_exact_info, exact) { settings.verbatim = true } },
    )
    Section(R.string.while_talking)
    AppRowGroup({ Switch(it, R.string.live_words, R.string.live_words_info, words, leading = { AppSettingIcon(UiSymbol.Transcript, SettingTone.Warm) }) { on -> settings.liveWords = on } })
    Section(R.string.terms_title)
    AppRowGroup({ position -> AppContentRow(position) { Vocabulary(settings, Modifier.weight(1f)) } })
    Section(R.string.gemini)
    AppRowGroup({
        val state = if (unreadable) R.string.check_needed else if (hasKey) R.string.key_saved else R.string.add_key
        Link(it, UiSymbol.Key, stringResource(R.string.api_key), stringResource(state), SettingTone.Green) { go(Screen.Gemini) }
    })
    Section(R.string.on_this_phone)
    AppRowGroup(
        { Switch(it, R.string.save_history, R.string.save_help, saving, leading = { AppSettingIcon(UiSymbol.History, SettingTone.Cool) }) { on -> settings.saveHistory = on } },
        if (saving) ({ Switch(it, R.string.show_preview, null, preview, leading = { AppSettingIcon(UiSymbol.List, SettingTone.Cool) }) { on -> settings.showPreview = on } }) else null,
    )
    Section(R.string.about)
    AppRowGroup(
        if (aboutCard) null else { position -> AppListRow(stringResource(R.string.product_name), trailingText = version, groupPosition = position) },
        { Link(it, UiSymbol.Info, stringResource(R.string.licenses), null, SettingTone.Neutral) { go(Screen.Licenses) } },
        { Outside(it, UiSymbol.Edit, R.string.feedback) { context.openWeb("$HOME/issues") } },
        { Outside(it, UiSymbol.Shield, R.string.privacy) { context.openWeb("$HOME/blob/main/PRIVACY.md") } },
    )
}

private const val HOME = "https://github.com/gregmking/modemade-voice"

/** Leads to a page on the web. */
@Composable
private fun Outside(position: GroupPosition, icon: UiSymbol, name: Int, onClick: () -> Unit) =
    AppListRow(stringResource(name), leading = { AppSettingIcon(icon, SettingTone.Neutral) }, trailing = { AppSymbol(UiSymbol.OpenLink) }, onClick = onClick, groupPosition = position)

/** What was typed and not saved yet. It outlives a turn of the phone without going into the activity's saved state, which isn't encrypted. */
internal class VocabularyDraft : ViewModel() {
    val field = TextFieldState()
    var stored by mutableStateOf<String?>(null)
}

@Composable
private fun Vocabulary(settings: Settings, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    val owner = checkNotNull(LocalActivity.current) as ViewModelStoreOwner
    val draft = remember(owner) { ViewModelProvider(owner)[VocabularyDraft::class.java] }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(settings) {
        if (draft.stored != null) return@LaunchedEffect
        val saved = try {
            withContext(Dispatchers.IO) { settings.vocabulary().joinToString("\n") }
        } catch (_: IOException) {
            status = R.string.terms_error
            ""
        }
        draft.field.setTextAndPlaceCursorAtEnd(saved)
        draft.stored = saved
    }
    val input = draft.field.text.toString()
    val terms = remember(input) { SpeechOptions.parse(input) }
    val changed = draft.stored != null && input != draft.stored
    AppText(stringResource(R.string.terms_label))
    AppText(stringResource(R.string.terms_help), role = TextRole.Supporting, tone = TextTone.Secondary)
    AppTextField(draft.field, stringResource(R.string.terms_label), error = if (terms == null) stringResource(R.string.terms_limit) else null,
        enabled = draft.stored != null && !busy, placeholder = stringResource(R.string.terms_hint), minLines = 2, maxLines = 8, showLabel = false)
    val note = if (terms == null) null else if (changed) R.string.terms_unsaved.takeIf { status != R.string.terms_error } ?: status else status
    if (note != null) AppText(stringResource(note), role = TextRole.Supporting, tone = if (note == R.string.terms_error) TextTone.Error else TextTone.Secondary)
    if (changed) AppButton(stringResource(R.string.terms_save), {
        busy = true
        scope.launch {
            val list = checkNotNull(terms)
            val saved = withContext(Dispatchers.IO) { try { settings.saveVocabulary(list) } catch (_: IOException) { false } }
            if (saved) {
                val text = list.joinToString("\n")
                draft.field.setTextAndPlaceCursorAtEnd(text)
                draft.stored = text
            }
            status = if (saved) R.string.terms_saved else R.string.terms_error
            busy = false
        }
    }, kind = ButtonKind.Secondary, enabled = terms != null && !busy)
}

@Composable
internal fun GeminiPage(settings: Settings, back: () -> Unit) = Page(stringResource(R.string.api_key), back) {
    Intro(R.string.gemini_setup_detail)
    GeminiKey(settings)
}

/** Of what is in the app from others: the skin's fonts and icons, and what tells speech from noise. */
internal val licenses: List<Pair<String, (Context) -> String>> = skinLicenses + ("Silero VAD" to { context: Context ->
    context.resources.openRawResource(R.raw.license_silero_mit).bufferedReader().use { it.readText() }
})

@Composable
internal fun LicensesPage(open: (Int) -> Unit, back: () -> Unit) = Page(stringResource(R.string.licenses), back) {
    AppRowGroup(*licenses.mapIndexed<Pair<String, *>, GroupRow> { index, (name, _) ->
        { position -> AppListRow(name, onClick = { open(index) }, groupPosition = position) }
    }.toTypedArray())
}

@Composable
internal fun LicensePage(index: Int, back: () -> Unit) {
    val context = LocalContext.current
    val (name, read) = licenses[index]
    Page(name, back) { Words(remember(index) { read(context) }, role = TextRole.Supporting) }
}
