package com.gregmking.modemade.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppLevelMeter
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.nothing.off
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

internal val homeTitle: TextStyle @Composable @ReadOnlyComposable
    get() = Modemade.tokens.typography.hero.copy(fontSize = 64.sp, lineHeight = 70.sp, letterSpacing = (-1.6).sp)

/** Of the pages that say one thing. */
internal val largeTitle: TextStyle @Composable @ReadOnlyComposable
    get() = Modemade.tokens.typography.hero.copy(fontSize = 56.sp, lineHeight = 58.sp, letterSpacing = (-1.6).sp)

/** As much of the screen as there is to spare, in whole rows of dots. */
private val gridHeight: Dp @Composable get() = ((LocalConfiguration.current.screenHeightDp * 0.32f / 12.6f).toInt().coerceIn(9, 21) * 12.6f).dp

/** The grid with something said on it, held still. */
@Composable
internal fun SignalPicture() {
    val colors = Modemade.tokens.colors
    Canvas(Modifier.fillMaxWidth().height(gridHeight)) {
        val pitch = 12.6.dp.toPx()
        val columns = (size.width / pitch).toInt()
        val middle = (size.height / pitch).roundToInt() / 2
        for (column in 0 until columns) {
            val high = (abs(sin(column * .9f) * sin(column * 2.3f + 1)) * (.35f + .65f * abs(sin(column / 9f))) * middle).roundToInt()
            for (row in -middle..middle) drawCircle(
                if (abs(row) <= high) colors.onPage else colors.off, pitch * .325f,
                Offset((size.width - columns * pitch) / 2 + (column + .5f) * pitch, size.height / 2 + row * pitch),
            )
        }
    }
}

/** Moves with the voice while [listening]. */
@Composable
internal fun SignalPanel(level: () -> Float, listening: Boolean, modifier: Modifier = Modifier) =
    AppLevelMeter(level, listening, modifier.padding(top = 24.dp), gridHeight)

@Composable
private fun Modifier.under(color: Color): Modifier = fillMaxWidth().drawBehind { drawLine(color, Offset(0f, .5.dp.toPx()), Offset(size.width, .5.dp.toPx()), 1.dp.toPx()) }

/** What the app is up to, at the top of the main page: a line of dots that lies flat until someone talks. */
@Composable
internal fun Hero(title: String, about: AnnotatedString, live: Boolean, action: LabeledAction) = Column(Modifier.under(Modemade.tokens.colors.onPage).padding(top = 16.dp)) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    AppLevelMeter({ 0f }, false, Modifier.alpha(if (live) 1f else .4f), 63.dp)
    Row(Modifier.padding(top = 16.dp, bottom = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            BasicText(title, Modifier.semantics { heading() }, type.title.copy(color = colors.onPage, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight(600)))
            BasicText(about, style = type.supporting.copy(color = colors.secondaryText), inlineContent = markInText(colors.onPage))
        }
        AppButton(action.label, action.onClick)
    }
}

/** On one line with its name, the way a dial is labeled. */
@Composable
internal fun ModePick(modes: List<String>, chosen: Int, choose: (Int) -> Unit) = FlowRow(
    Modifier.under(Modemade.tokens.colors.line).padding(top = 4.dp), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically,
) {
    val haptic = com.gregmking.modemade.design.api.rememberUiHaptics()
    AppText(stringResource(R.string.style_title), Modifier.padding(vertical = 12.dp))
    Row(Modifier.selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        modes.forEachIndexed { index, name ->
            val on = index == chosen
            AppStyledText(
                name, Modemade.tokens.typography.body.copy(fontWeight = FontWeight(if (on) 600 else 400)),
                Modifier.selectable(on, role = Role.RadioButton) { if (!on) { haptic(com.gregmking.modemade.design.api.UiHaptic.Select); choose(index) } }
                    .heightIn(min = 48.dp).padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                if (on) Color.Unspecified else Modemade.tokens.colors.secondaryText,
            )
        }
    }
}

/** The latest text stands on the page. Under it only names, and what there is to know at a glance. */
@Composable
internal fun HomeList(latest: Said?, entries: List<Entry>) = Column {
    val line = Modemade.tokens.colors.line
    if (latest != null) Row(Modifier.under(line).padding(top = 16.dp, bottom = 24.dp), Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            AppText(LocalContext.current.moment(latest.at), role = TextRole.Numeric, tone = TextTone.Secondary)
            AppStyledText(latest.text, Modemade.tokens.typography.body.copy(fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight(500)), Modifier.padding(top = 4.dp), maxLines = 3)
        }
        CopyButton(latest.text)
    }
    for (one in entries) Row(
        Modifier.under(line).clickable(role = Role.Button, onClick = one.open).heightIn(min = 62.dp).padding(vertical = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            AppStyledText(one.name, Modemade.tokens.typography.body.copy(fontSize = 17.sp))
            if (one.note != null) AppText(one.note, role = TextRole.Supporting, tone = TextTone.Secondary)
        }
        when {
            one.count != null -> AppText(one.count, role = TextRole.Numeric)
            one.works -> AppText(stringResource(R.string.works), role = TextRole.Supporting, tone = TextTone.Secondary)
            else -> AppSymbol(UiSymbol.ChevronRight, modifier = Modifier, tint = Modemade.tokens.colors.secondaryText)
        }
    }
}
