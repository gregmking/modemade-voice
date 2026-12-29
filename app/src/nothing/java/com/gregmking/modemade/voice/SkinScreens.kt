package com.gregmking.modemade.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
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

/** Nothing OS 5 stark technical keyboard schematic with hairline keycaps and red-accented dictation pill. */
@Composable
internal fun SkinKeyboardPicture() {
    val colors = Modemade.tokens.colors
    val keyReady = colorResource(R.color.key_ready)
    val onKeyReady = colorResource(R.color.on_key_ready)
    @Composable fun RowScope.HairlineKey(width: Float, filled: Boolean = false) = Box(
        Modifier.weight(width).height(26.dp)
            .background(if (filled) colors.raised else colors.surface, RoundedCornerShape(4.dp))
            .border(1.dp, colors.line, RoundedCornerShape(4.dp)),
    )
    Column(
        Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(16.dp))
            .border(1.dp, colors.line, RoundedCornerShape(16.dp))
            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 10.dp).clearAndSetSemantics {},
        Arrangement.spacedBy(5.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(10) { HairlineKey(1f) } }
        Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(9) { HairlineKey(1f) } }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            HairlineKey(1.5f, filled = true)
            HairlineKey(5.5f)
            HairlineKey(1.8f, filled = true)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).drawBehind {
                drawLine(colors.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
            }.padding(top = 8.dp, start = 4.dp, end = 4.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp, 34.dp), Alignment.Center) { AppSymbol(UiSymbol.Down) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(6.dp).background(colors.now, CircleShape))
                Box(Modifier.size(52.dp, 34.dp).background(keyReady, CircleShape), Alignment.Center) {
                    Glyph(R.drawable.ic_mark, color = onKeyReady)
                }
            }
        }
    }
}

/** Nothing OS 5 industrial blueprint diagram highlighting the physical Essential / Action Key in Nothing Red. */
@Composable
internal fun SkinHardwareKeyPicture(heard: Boolean) {
    val colors = Modemade.tokens.colors
    Canvas(Modifier.size(230.dp, 134.dp).clearAndSetSemantics {}) {
        val u = minOf(size.width / 230f, size.height / 134f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(3f * u, 4f * u))
        // Technical crosshair registration axes
        drawLine(colors.line, Offset(14f * u, 67f * u), Offset(216f * u, 67f * u), 1f * u, pathEffect = dash)
        drawLine(colors.line, Offset(115f * u, 8f * u), Offset(115f * u, 126f * u), 1f * u, pathEffect = dash)
        // Architectural device outline
        drawRoundRect(colors.page, Offset(81f * u, 13f * u), Size(68f * u, 108f * u), CornerRadius(13f * u))
        drawRoundRect(colors.onPage, Offset(81f * u, 13f * u), Size(68f * u, 108f * u), CornerRadius(13f * u), style = Stroke(1.6f * u))
        // Glyph Matrix circular hint in top-right corner
        drawCircle(colors.line, 6f * u, Offset(136f * u, 25f * u), style = Stroke(1f * u, pathEffect = dash))
        // Micro-dot internal screen grid
        for (r in 0..3) for (c in 0..4) {
            drawCircle(colors.off, 1.4f * u, Offset((97f + c * 9f) * u, (50f + r * 9f) * u))
        }
        // Active red capture dot + vertical caret inside screen
        drawCircle(colors.now, if (heard) 3.4f * u else 2.6f * u, Offset(115f * u, 63.5f * u))
        drawRoundRect(colors.onPage, Offset(123f * u, 55f * u), Size(2.2f * u, 17f * u), CornerRadius(1.1f * u))
        // Physical right-side Essential / Action key in Nothing Red + technical callout line
        drawRoundRect(colors.now, Offset(149f * u, 51f * u), Size(4.8f * u, 24f * u), CornerRadius(2.4f * u))
        drawCircle(colors.now, if (heard) 4.2f * u else 2.6f * u, Offset(162f * u, 63f * u))
        drawLine(colors.now, Offset(162f * u, 63f * u), Offset(198f * u, 63f * u), 1.4f * u)
    }
}
