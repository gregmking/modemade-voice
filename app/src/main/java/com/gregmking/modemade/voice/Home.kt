package com.gregmking.modemade.voice

import com.gregmking.modemade.design.api.LocalUiMessages
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppRowGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppSegmented
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import java.io.File

/** What stands between the user and dictating, if anything. */
internal enum class Hitch(val title: Int, val about: Int, val fix: Int, val goTo: Screen) {
    Button(R.string.service_off, R.string.service_off_info, R.string.service_enable, Screen.Button),
    Disconnected(R.string.service_disconnected, R.string.service_disconnected_info, R.string.open_settings, Screen.Button),
    Microphone(R.string.service_off, R.string.audio_blocked, R.string.allow_audio, Screen.Microphone),
    Key(R.string.no_key, R.string.no_key_info, R.string.add_key, Screen.Gemini),
}

@Composable
internal fun Home(settings: Settings, hitch: Hitch?, history: History?, go: (Screen) -> Unit) = Page(stringResource(R.string.short_name)) {
    val context = LocalContext.current
    val said = history?.said?.collectAsState()?.value.orEmpty()
    val unsent = history?.unsent?.collectAsState()?.value.orEmpty()
    // Once nothing waits to be sent, there is nothing more to say about it.
    val trouble = settings.watch { trouble }.takeUnless { it == Trouble.Offline && unsent.isEmpty() }
    val exact = settings.watch { verbatim }
    val latest = said.firstOrNull()?.takeIf { settings.watch { showPreview && saveHistory } }
    val key = settings.watch { actionKey }

    Hero(
        stringResource(hitch?.title ?: if (trouble == null) R.string.ready else R.string.attention),
        (hitch?.about ?: trouble?.about)?.let { AnnotatedString(stringResource(it)) } ?: howTo(),
        live = hitch == null && trouble == null,
        LabeledAction(stringResource(hitch?.fix ?: R.string.try_here), { go(hitch?.goTo ?: Screen.Try) }),
    )
    AppSegmented(listOf(stringResource(R.string.style_smart), stringResource(R.string.style_exact)), if (exact) 1 else 0, { settings.verbatim = it == 1 })
    AppRowGroup(
        latest?.let { one ->
            { position ->
                AppContentRow(position) {
                    Column(Modifier.weight(1f)) {
                        AppText(stringResource(R.string.latest, context.moment(one.at)), role = TextRole.Supporting, tone = TextTone.Secondary)
                        AppText(one.text, maxLines = 3)
                    }
                    CopyButton(one.text)
                }
            }
        },
        { Link(it, UiSymbol.History, stringResource(R.string.recent_title), recentLine(unsent)) { go(Screen.Recent) } },
        {
            val ways = listOfNotNull(stringResource(R.string.button_title), key?.name(context)).joinToString()
            Link(it, UiSymbol.Keyboard, stringResource(R.string.ways_title), ways) { go(Screen.Ways) }
        },
        { Link(it, UiSymbol.Key, stringResource(R.string.options), stringResource(R.string.options_about)) { go(Screen.Options) } },
        { Link(it, UiSymbol.Shield, stringResource(R.string.diagnostics), stringResource(R.string.diagnostics_help)) { go(Screen.Diagnostics) } },
    )
}

/** With the mark in it, as that is what to look for. */
@Composable
private fun howTo(): AnnotatedString {
    val parts = stringResource(R.string.home_help, MARK).split(MARK)
    val name = stringResource(R.string.home_help_mark)
    return buildAnnotatedString {
        append(parts.first())
        appendInlineContent(MARK, name)
        append(parts.last())
    }
}

private const val MARK = "\u2060mark\u2060"

internal fun markInText(color: Color) =
    mapOf(MARK to InlineTextContent(Placeholder(19.sp, 19.sp, PlaceholderVerticalAlign.TextCenter)) { Glyph(R.drawable.ic_mark, Modifier.fillMaxWidth(), color) })

/** Those that were interrupted are only sent when asked for. */
@Composable
private fun recentLine(unsent: List<File>): String {
    val interrupted = unsent.count { it.extension == "recover" }
    val waiting = unsent.size - interrupted
    return when {
        interrupted > 0 -> pluralStringResource(R.plurals.interrupted_count, interrupted, interrupted)
        waiting > 0 -> pluralStringResource(R.plurals.waiting_count, waiting, waiting)
        else -> stringResource(R.string.recent_summary, History.MOST)
    }
}

@Composable
internal fun CopyButton(text: String) {
    val context = LocalContext.current
    val messages = LocalUiMessages.current
    val failed = stringResource(R.string.copy_failed)
    AppIconButton(UiSymbol.Copy, stringResource(R.string.copy_short), { if (!context.copy(text)) messages?.show(failed) }, filled = true)
}
