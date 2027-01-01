package com.gregmking.modemade.voice

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppBusyMark
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppDialog
import com.gregmking.modemade.design.api.AppRowGroup
import com.gregmking.modemade.design.api.AppSection
import com.gregmking.modemade.design.api.AppStatus
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.GroupPosition
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.LocalUiMessages
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.StatusKind
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.decisions
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Composable
internal fun RecentPage(history: History, settings: Settings, sendNow: (File) -> Boolean, sendingNow: StateFlow<File?> = DictationService.sending,
    back: (() -> Unit)?) {
    val said by history.said.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    val menus = SkinRecentMenus
    Page(stringResource(R.string.recent_title), back, aside = if (menus != null && said.isNotEmpty()) ({ menus.Page { confirm = true } }) else null) {
        RecentList(history, settings, sendNow, sendingNow) { confirm = true }
    }
    val scope = rememberCoroutineScope()
    if (confirm) AppDialog(
        stringResource(R.string.clear_confirm), stringResource(R.string.clear_detail), stringResource(R.string.clear_list), stringResource(R.string.cancel_short),
        onConfirm = {
            confirm = false
            scope.launch(Dispatchers.IO) { history.clear() }
        },
        onDismiss = { confirm = false },
        destructive = true,
    )
}

/** For a skin that lists dictations by day, with what can be done about them in menus. Otherwise it is in buttons under them. */
internal interface RecentMenus {
    /** At the top of the page. */
    @Composable fun Page(clear: () -> Unit)

    /** Over a dictation that was tapped. */
    @Composable fun Row(remove: () -> Unit, dismiss: () -> Unit)
}

@Composable
private fun RecentList(history: History, settings: Settings, sendNow: (File) -> Boolean, sendingNow: StateFlow<File?>, clear: () -> Unit) {
    val context = LocalContext.current
    val said by history.said.collectAsState()
    val unsent by history.unsent.collectAsState()
    val bytes by history.bytes.collectAsState()
    val sending by sendingNow.collectAsState()
    val saving = settings.watch { saveHistory }
    val trouble = settings.watch { trouble }
    val scope = rememberCoroutineScope()
    val messages = LocalUiMessages.current
    val needsService = stringResource(R.string.retry_needs_service)

    if (!saving) Words(stringResource(R.string.recent_off))
    if (unsent.isNotEmpty()) {
        Section(R.string.not_sent)
        trouble?.takeIf { it.sending && sending == null }?.let { Words(stringResource(it.about), TextTone.Error) }
        AppRowGroup(*unsent.map<File, GroupRow> { file ->
            { position ->
                AppContentRow(position) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        val seconds = file.length() / BYTES_PER_SECOND
                        AppText(context.moment(file.madeAt), role = TextRole.Supporting, tone = TextTone.Secondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (file == sending) AppBusyMark()
                            AppText(stringResource(when {
                                file == sending -> R.string.sending_audio
                                file.extension == "recover" -> R.string.interrupted_audio
                                else -> R.string.waiting_audio
                            }, seconds / 60, seconds % 60))
                        }
                        // Plain words line up with the text above them.
                        val plain = Modemade.decisions.rowAction == ButtonKind.Text
                        Buttons(if (plain) Modifier.offset(x = -Modemade.tokens.spacing.textButtonInset) else Modifier) {
                            if (saving && file != sending) AppButton(stringResource(R.string.retry), {
                                if (!sendNow(file)) messages?.show(needsService)
                            }, kind = Modemade.decisions.rowAction)
                            AppButton(stringResource(R.string.delete), {
                                DictationService.cancelRetry(file)
                                scope.launch(Dispatchers.IO) { history.drop(file) }
                            }, kind = ButtonKind.Text)
                        }
                    }
                }
            }
        }.toTypedArray())
        Words(stringResource(R.string.storage_used, Formatter.formatFileSize(context, bytes), Formatter.formatFileSize(context, History.BUDGET)), role = TextRole.Supporting)
        if (bytes + MAX_AUDIO + 16384 > History.BUDGET || unsent.size >= History.MAX_FILES - 1) Words(stringResource(R.string.storage_low), TextTone.Error, TextRole.Supporting)
    }
    if (said.isNotEmpty()) {
        fun remove(one: Said) { scope.launch(Dispatchers.IO) { history.remove(one.at) } }
        val menus = SkinRecentMenus
        // By when it was said: one that waited to be sent comes in later than what followed it.
        if (menus != null) for ((day, those) in said.sortedByDescending { it.at }.groupBy { it.at.day }) {
            AppSection(dayName(day))
            AppRowGroup(*those.map<Said, GroupRow> { one -> { SaidRow(it, one, menus) { remove(one) } } }.toTypedArray())
        } else {
            if (unsent.isNotEmpty()) Section(R.string.dictations)
            AppRowGroup(*said.map<Said, GroupRow> { one ->
                { position ->
                    AppContentRow(position) {
                        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                            AppText(context.moment(one.at), role = TextRole.Supporting, tone = TextTone.Secondary)
                            AppText(one.text)
                            QuietButton(R.string.remove_text, inRow = true) { remove(one) }
                        }
                        CopyButton(one.text)
                    }
                }
            }.toTypedArray())
            QuietButton(R.string.clear_list, onClick = clear)
        }
    } else if (saving && unsent.isEmpty()) AppStatus(StatusKind.Empty, stringResource(R.string.recent_empty), detail = stringResource(R.string.recent_empty_info))
}

/** Its day is above it, so it only says the time. */
@Composable
private fun SaidRow(position: GroupPosition, one: Said, menus: RecentMenus, remove: () -> Unit) {
    // A new dictation can take this place while the menu is open. Then the menu closes, as it was for the other one.
    var open by remember(one.at) { mutableStateOf(false) }
    AppContentRow(position, onClick = { open = true }) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            AppText(DateUtils.formatDateTime(LocalContext.current, one.at, DateUtils.FORMAT_SHOW_TIME), role = TextRole.Supporting, tone = TextTone.Secondary)
            AppText(one.text)
        }
        Box {
            CopyButton(one.text)
            if (open) menus.Row(remove) { open = false }
        }
    }
}

private val Long.day: LocalDate get() = LocalDate.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())

/** Today, yesterday, or its date. */
@Composable
private fun dayName(day: LocalDate): String {
    val start = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val today = LocalDate.now()
    return if (day < today.minusDays(1)) DateUtils.formatDateTime(LocalContext.current, start, DateUtils.FORMAT_SHOW_DATE)
    else DateUtils.getRelativeTimeSpanString(start, today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), DateUtils.DAY_IN_MILLIS).toString()
}

@Composable
internal fun ColumnScope.Buttons(modifier: Modifier = Modifier, content: @Composable () -> Unit) = FlowRow(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { content() }

/** The time, and the day unless it is today, in the order and with the clock that go with the phone's language and settings. */
internal fun Context.moment(time: Long): String = DateUtils.formatDateTime(
    this, time,
    if (time.day == LocalDate.now()) DateUtils.FORMAT_SHOW_TIME
    else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_SHOW_TIME,
)
