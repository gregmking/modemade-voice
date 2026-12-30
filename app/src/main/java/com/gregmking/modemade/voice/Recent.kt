package com.gregmking.modemade.voice

import com.gregmking.modemade.design.api.LocalUiMessages
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppRowGroup
import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.gregmking.modemade.design.api.AppDialog
import com.gregmking.modemade.design.api.AppStatus
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.StatusKind
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Composable
internal fun RecentPage(history: History, settings: Settings, sendNow: (File) -> Boolean, sendingNow: StateFlow<File?> = DictationService.sending,
    back: () -> Unit) = Page(stringResource(R.string.recent_title), back) {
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
    var confirm by remember { mutableStateOf(false) }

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
                        Buttons {
                            if (saving && file != sending) AppButton(stringResource(R.string.retry), {
                                if (!sendNow(file)) messages?.show(needsService)
                            }, kind = ButtonKind.Secondary)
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
        if (unsent.isNotEmpty()) Section(R.string.dictations)
        AppRowGroup(*said.map<Said, GroupRow> { one ->
            { position ->
                AppContentRow(position) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        AppText(context.moment(one.at), role = TextRole.Supporting, tone = TextTone.Secondary)
                        AppText(one.text)
                        QuietButton(R.string.remove_text, inRow = true) { scope.launch(Dispatchers.IO) { history.remove(one.at) } }
                    }
                    CopyButton(one.text)
                }
            }
        }.toTypedArray())
        QuietButton(R.string.clear_list) { confirm = true }
    } else if (saving && unsent.isEmpty()) AppStatus(StatusKind.Empty, stringResource(R.string.recent_empty), detail = stringResource(R.string.recent_empty_info))
    if (confirm) AppDialog(
        stringResource(R.string.clear_confirm), stringResource(R.string.clear_detail), stringResource(R.string.clear_list), stringResource(R.string.cancel_short),
        onConfirm = {
            confirm = false
            scope.launch(Dispatchers.IO) { history.clear() }
        },
        onDismiss = { confirm = false },
    )
}

@Composable
internal fun ColumnScope.Buttons(content: @Composable () -> Unit) = FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { content() }

/** The time, and the day unless it is today, in the order and with the clock that go with the phone's language and settings. */
internal fun Context.moment(time: Long): String = DateUtils.formatDateTime(
    this, time,
    if (LocalDate.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault()) == LocalDate.now()) DateUtils.FORMAT_SHOW_TIME
    else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_SHOW_TIME,
)
