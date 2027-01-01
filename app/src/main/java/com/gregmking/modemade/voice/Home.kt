package com.gregmking.modemade.voice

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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.LocalUiMessages
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.decisions
import java.io.File

/** What stands between the user and dictating, if anything. */
internal enum class Hitch(val title: Int, val about: Int, val fix: Int, val goTo: Screen) {
    Button(R.string.service_off, R.string.service_off_info, R.string.service_enable, Screen.Button),
    Disconnected(R.string.service_disconnected, R.string.service_disconnected_info, R.string.open_settings, Screen.Button),
    Microphone(R.string.microphone_off, R.string.audio_blocked, R.string.allow_audio, Screen.Microphone),
    Key(R.string.no_key, R.string.no_key_info, R.string.add_key, Screen.Gemini),
}

/** Beside [SidePages], which lead to the other pages, this one is only about dictating. */
@Composable
internal fun Home(settings: Settings, hitch: Hitch?, history: History?, beside: Boolean = false, go: (Screen) -> Unit) = Page(
    stringResource(if (beside) R.string.dictate else R.string.short_name),
    aside = if (Modemade.decisions.titleInBar && !beside) ({ OptionsButton { go(Screen.Options) } }) else null,
) {
    val context = LocalContext.current
    val said = history?.said?.collectAsState()?.value.orEmpty()
    val trouble = troubleNow(settings, history)
    val exact = settings.watch { verbatim }
    val latest = said.firstOrNull()?.takeIf { settings.watch { showPreview && saveHistory } }

    Hero(
        stringResource(hitch?.title ?: if (trouble == null) R.string.ready else R.string.attention),
        (hitch?.about ?: trouble?.about)?.let { AnnotatedString(stringResource(it)) } ?: howTo(),
        live = hitch == null && trouble == null,
        when {
            hitch != null -> LabeledAction(stringResource(hitch.fix), { go(hitch.goTo) })
            // Trying again with the same key can't work.
            trouble == Trouble.Key -> LabeledAction(stringResource(R.string.api_key), { go(Screen.Gemini) })
            else -> LabeledAction(stringResource(R.string.try_here), { go(Screen.Try) })
        },
    )
    ModePick(listOf(stringResource(R.string.style_smart), stringResource(R.string.style_exact)), if (exact) 1 else 0) { settings.verbatim = it == 1 }
    val entries = if (beside) emptyList() else homeEntries(settings, hitch, history, go)
    if (latest != null || entries.isNotEmpty()) HomeList(latest, entries)
}

/** Once nothing waits to be sent, there is nothing more to say about being offline. */
@Composable
private fun troubleNow(settings: Settings, history: History?): Trouble? {
    val unsent = history?.unsent?.collectAsState()?.value.orEmpty()
    return settings.watch { trouble }.takeUnless { it == Trouble.Offline && unsent.isEmpty() }
}

/** The pages that Home leads to, from a list on it or [SidePages]. */
@Composable
internal fun homeEntries(settings: Settings, hitch: Hitch?, history: History?, go: (Screen) -> Unit): List<Entry> {
    val said = history?.said?.collectAsState()?.value.orEmpty()
    val unsent = history?.unsent?.collectAsState()?.value.orEmpty()
    val key = settings.watch { actionKey }
    val ways = listOfNotNull(stringResource(R.string.button_title), key?.name(LocalContext.current)).joinToString()
    val works = hitch == null && troubleNow(settings, history) == null
    return listOf(
        Entry(Screen.Recent, UiSymbol.History, stringResource(R.string.recent_title), stringResource(R.string.recent_summary, History.MOST), unsentLine(unsent), "${said.size}".takeIf { said.isNotEmpty() }) { go(Screen.Recent) },
        Entry(Screen.Ways, UiSymbol.Keyboard, stringResource(R.string.ways_title), ways) { go(Screen.Ways) },
        Entry(Screen.Options, UiSymbol.Key, stringResource(R.string.options), stringResource(R.string.options_about)) { go(Screen.Options) },
        Entry(Screen.Diagnostics, UiSymbol.Shield, stringResource(R.string.diagnostics), stringResource(if (works) R.string.diagnostics_fine else R.string.diagnostics_help), works = works) { go(Screen.Diagnostics) },
    )
}

/** For a skin that keeps the app's pages in a list at the side of a large screen, beside the page that is open. Otherwise Home leads to them. */
internal interface SidePages {
    val width: Dp

    /** [open] is Home or one of the [entries]. */
    @Composable fun Menu(entries: List<Entry>, open: Screen, home: () -> Unit)
}

/** Where a skin has its settings beside the page's name, not in the list. */
@Composable
private fun OptionsButton(open: () -> Unit) = AppIconButton(UiSymbol.Settings, stringResource(R.string.options), open)

/** A page that Home leads to. A skin shows as much [about] it as it likes, but always a [note]: something waits there. */
internal class Entry(
    val screen: Screen, val icon: UiSymbol, val name: String, val about: String, val note: String? = null,
    /** How many there are. */
    val count: String? = null,
    val works: Boolean = false, val open: () -> Unit,
)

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

/** [size] is how much room the [mark] takes. */
internal fun markInText(size: Pair<TextUnit, TextUnit> = 19.sp to 19.sp, mark: @Composable () -> Unit) =
    mapOf(MARK to InlineTextContent(Placeholder(size.first, size.second, PlaceholderVerticalAlign.TextCenter)) { mark() })

internal fun markInText(color: Color) = markInText { Glyph(R.drawable.ic_mark, Modifier.fillMaxWidth(), color) }

/** Those that were interrupted are only sent when asked for. */
@Composable
private fun unsentLine(unsent: List<File>): String? {
    val interrupted = unsent.count { it.extension == "recover" }
    val waiting = unsent.size - interrupted
    return when {
        interrupted > 0 -> pluralStringResource(R.plurals.interrupted_count, interrupted, interrupted)
        waiting > 0 -> pluralStringResource(R.plurals.waiting_count, waiting, waiting)
        else -> null
    }
}

@Composable
internal fun CopyButton(text: String) {
    val context = LocalContext.current
    val messages = LocalUiMessages.current
    val failed = stringResource(R.string.copy_failed)
    AppIconButton(UiSymbol.Copy, stringResource(R.string.copy_short), { if (!context.copy(text)) messages?.show(failed) }, filled = true)
}
