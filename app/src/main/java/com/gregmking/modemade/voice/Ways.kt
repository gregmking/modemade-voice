package com.gregmking.modemade.voice

import com.gregmking.modemade.design.api.RowText
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppRowGroup
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.graphics.drawable.Icon
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gregmking.modemade.design.api.AppActionPair
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.GroupPosition
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import kotlinx.coroutines.delay

/** One way to start, and [act], what can be done about it. */
@Composable
private fun Way(position: GroupPosition, name: Int, about: String, act: Int?, onClick: () -> Unit = {}) = AppContentRow(position, onClick = onClick.takeIf { act != null }) {
    RowText(stringResource(name), about)
    if (act != null) AppText(stringResource(act), role = TextRole.Label, tone = TextTone.Accent)
}

@Composable
internal fun WaysPage(settings: Settings, go: (Screen) -> Unit, back: () -> Unit) = Page(stringResource(R.string.ways_title), back) {
    val context = LocalContext.current
    var widget by remember { mutableStateOf(DictateWidget.placed(context)) }
    var tile by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        widget = DictateWidget.placed(context)
        onPauseOrDispose {}
    }
    val key = settings.watch { actionKey }
    val hold = settings.watch { actionHold }
    val dictate = stringResource(R.string.dictate)
    Words(stringResource(R.string.ways_help))
    AppRowGroup(
        { Way(it, R.string.button_title, stringResource(R.string.button_about), null) },
        {
            val use = when {
                key != null -> stringResource(if (hold) R.string.key_use_hold else R.string.key_use_press, key.name(context))
                DictateActivity.listed(context) -> stringResource(R.string.key_opens)
                else -> stringResource(R.string.key_about)
            }
            Way(it, R.string.key_title, use, if (key == null) R.string.set_up else R.string.change) { go(Screen.Key) }
        },
        {
            Way(it, R.string.widget_title, stringResource(if (widget) R.string.widget_added else R.string.widget_about), R.string.add) {
                AppWidgetManager.getInstance(context).requestPinAppWidget(DictateWidget.of(context), null, null)
            }
        },
        {
            Way(it, R.string.tile_title, stringResource(if (tile) R.string.tile_added else R.string.tile_about), if (tile) null else R.string.add) {
                context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
                    DictateTile.of(context), dictate, Icon.createWithResource(context, R.drawable.ic_mark), context.mainExecutor,
                ) { result -> tile = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED || result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED }
            }
        },
    )
    val copies = settings.watch { autoCopy }
    AppRowGroup({ Switch(it, R.string.auto_copy, R.string.auto_copy_info, copies) { on -> settings.autoCopy = on } })
}

/** Learns a button by having it pressed, on any phone. */
@Composable
internal fun KeyPage(settings: Settings, connected: Boolean, go: (Screen) -> Unit, back: () -> Unit) = Page(stringResource(R.string.key_title), back) {
    val known = settings.watch { actionKey }
    when {
        !connected -> {
            Words(stringResource(R.string.key_needs_service))
            AppActionPair(LabeledAction(stringResource(R.string.service_enable), { go(Screen.Button) }))
        }
        known == null -> FindKey(settings, go)
        else -> {
            val hold = settings.watch { actionHold }
            val canHold = settings.watch { actionCanHold }
            AppRowGroup({
                AppContentRow(it) {
                    RowText(known.name(LocalContext.current), stringResource(R.string.key_ready))
                    Glyph(R.drawable.ic_check)
                }
            })
            Column(Modifier.selectableGroup()) {
                AppRowGroup(
                    if (canHold) ({ Option(it, R.string.key_hold, R.string.key_hold_info, hold) { settings.actionHold = true } }) else null,
                    { Option(it, R.string.key_press, R.string.key_press_info, !hold) { settings.actionHold = false } },
                )
            }
            AppActionPair(LabeledAction(stringResource(R.string.try_out), { go(Screen.Try) }))
            AppRowGroup({ Way(it, R.string.key_double, stringResource(R.string.key_double_info), R.string.show_how) { go(Screen.KeyHelp) } })
            QuietButton(R.string.key_other) { settings.actionKey = null }
        }
    }
}

@Composable
private fun FindKey(settings: Settings, go: (Screen) -> Unit) {
    LifecycleResumeEffect(Unit) {
        KeyEar.heard.value = null
        KeyEar.listening.value = true
        onPauseOrDispose { KeyEar.listening.value = false }
    }
    val heard by KeyEar.heard.collectAsState()
    LaunchedEffect(heard) {
        val one = heard ?: return@LaunchedEffect
        if (one.held == null) delay(3_000) // It may still be down.
        settings.actionCanHold = one.canHold
        settings.actionHold = one.canHold
        settings.actionKey = one.key
    }
    val colors = Modemade.tokens.colors
    Column(
        Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(Modemade.tokens.shapes.groupOuter)).padding(horizontal = 24.dp, vertical = 40.dp),
        Arrangement.spacedBy(24.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(96.dp, 150.dp)) {
            Box(Modifier.offset(14.dp, 3.dp).size(76.dp, 144.dp).background(colors.raised, RoundedCornerShape(16.dp)).border(3.dp, colors.onSurface, RoundedCornerShape(16.dp)))
            Box(Modifier.offset(4.dp, 46.dp).size(8.dp, 34.dp).background(colors.accent, CircleShape))
        }
        AppText(stringResource(if (heard == null) R.string.key_ask else R.string.key_let_go), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, TextRole.Title)
    }
    Words(stringResource(R.string.key_rest))
    QuietButton(R.string.key_silent) { go(Screen.KeyHelp) }
}

/** The only page that knows about particular phones, and only about the one it is on. */
@Composable
internal fun KeyHelpPage(back: () -> Unit, maker: String = Build.MANUFACTURER) = Page(stringResource(R.string.key_help_title), back) {
    val context = LocalContext.current
    var listed by remember { mutableStateOf(DictateActivity.listed(context)) }
    Section(R.string.key_double)
    if (maker.equals("nothing", ignoreCase = true)) {
        Words(stringResource(R.string.key_nothing_keyboard), TextTone.Content)
        Words(stringResource(R.string.key_nothing_tap), TextTone.Content)
        Words(stringResource(R.string.key_nothing_catch))
    } else Words(stringResource(R.string.key_double_help))
    Section(R.string.key_silent)
    Words(stringResource(R.string.key_app))
    AppRowGroup({
        Switch(it, R.string.key_app_switch, R.string.key_app_info, listed) { on ->
            DictateActivity.list(context, on)
            listed = DictateActivity.listed(context)
        }
    })
    Words(stringResource(if (maker.equals("samsung", ignoreCase = true)) R.string.key_app_samsung else R.string.key_app_then))
}
