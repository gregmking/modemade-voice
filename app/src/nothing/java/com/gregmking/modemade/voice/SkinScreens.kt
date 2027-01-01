package com.gregmking.modemade.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppLevelMeter
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppRowGroup
import com.gregmking.modemade.design.api.AppSegmented
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.AppSurface
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.nothing.NothingSection
import com.gregmking.modemade.design.nothing.off
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** Of the pages that say one thing. */
internal val largeTitle: TextStyle @Composable @ReadOnlyComposable get() = Modemade.tokens.typography.hero

/** What the first pages of setup show: before their name, or under their words. */
internal val PictureAbove: UiSlot? = { SignalPicture() }
internal val PictureBelow: UiSlot? = null

/** A page that listens, or is about to. */
@Composable
internal fun ListeningPage(page: @Composable () -> Unit) = page()

internal val SkinRecentMenus: RecentMenus? = null

internal val SkinSidePages: SidePages? = null

/** As much of the screen as there is to spare, in whole rows of dots. */
private val gridHeight: Dp @Composable get() = ((LocalConfiguration.current.screenHeightDp * 0.32f / 12.6f).toInt().coerceIn(9, 21) * 12.6f).dp

/** The grid with something said on it, held still. */
@Composable
private fun SignalPicture() {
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
internal fun SignalPanel(level: () -> Float, listening: Boolean, modifier: Modifier = Modifier, said: String? = null) =
    AppLevelMeter(level, listening, modifier.padding(top = 24.dp), gridHeight)

/** What the app is up to, at the top of the main page: a card with a line of dots that lies flat until someone talks. */
@Composable
internal fun Hero(title: String, about: AnnotatedString, live: Boolean, action: LabeledAction) = AppSurface(Modifier.fillMaxWidth().clip(Modemade.tokens.shapes.surface)) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp)) {
        AppLevelMeter({ 0f }, false, Modifier.alpha(if (live) 1f else .4f), 63.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                BasicText(title, Modifier.semantics { heading() }, type.body.copy(color = colors.onSurface))
                BasicText(about, style = type.supporting.copy(color = colors.secondaryText), inlineContent = markInText(colors.onSurface))
            }
            AppButton(action.label, action.onClick)
        }
    }
}

@Composable
internal fun ModePick(modes: List<String>, chosen: Int, choose: (Int) -> Unit) = Column {
    NothingSection(stringResource(R.string.style_title))
    AppSegmented(modes, chosen, choose)
}

/** The latest text leads the group. Under it only names, and what there is to know at a glance. */
@Composable
internal fun HomeList(latest: Said?, entries: List<Entry>) = AppRowGroup(
    latest?.let { said ->
        { position ->
            AppContentRow(position) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    AppText(LocalContext.current.moment(said.at), role = TextRole.Supporting, tone = TextTone.Secondary)
                    AppStyledText(said.text, Modemade.tokens.typography.body, maxLines = 3)
                }
                CopyButton(said.text)
            }
        }
    },
    *entries.map<Entry, GroupRow> { one ->
        { position ->
            AppListRow(one.name, subtitle = one.note, trailingText = one.count ?: if (one.works) stringResource(R.string.works) else null,
                groupPosition = position, onClick = one.open)
        }
    }.toTypedArray(),
)

/** The bottom of a keyboard in flat keys, only the dictation button lit. */
@Composable
internal fun SkinKeyboardPicture() {
    val colors = Modemade.tokens.colors
    val keyReady = colorResource(R.color.key_ready)
    val onKeyReady = colorResource(R.color.on_key_ready)
    @Composable fun RowScope.Key(width: Float, filled: Boolean = false) = Box(
        Modifier.weight(width).height(26.dp)
            .background(if (filled) colors.page else colors.raised, RoundedCornerShape(4.dp)),
    )
    Column(
        Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(16.dp))
            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 10.dp).clearAndSetSemantics {},
        Arrangement.spacedBy(5.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(10) { Key(1f) } }
        Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(9) { Key(1f) } }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Key(1.5f, filled = true)
            Key(5.5f)
            Key(1.8f, filled = true)
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp, 34.dp), Alignment.Center) { AppSymbol(UiSymbol.Down) }
            Box(Modifier.size(52.dp, 34.dp).background(keyReady, CircleShape), Alignment.Center) {
                Glyph(R.drawable.ic_mark, color = onKeyReady)
            }
        }
    }
}

/** A phone drawn like a plan, with a line to the button on its side. Both turn red the moment it is [heard]. */
@Composable
internal fun SkinHardwareKeyPicture(heard: Boolean) {
    val colors = Modemade.tokens.colors
    val mark = if (heard) colors.now else colors.onPage
    Canvas(Modifier.size(230.dp, 134.dp).clearAndSetSemantics {}) {
        val u = minOf(size.width / 230f, size.height / 134f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(3f * u, 4f * u))
        drawLine(colors.line, Offset(14f * u, 67f * u), Offset(216f * u, 67f * u), 1f * u, pathEffect = dash)
        drawLine(colors.line, Offset(115f * u, 8f * u), Offset(115f * u, 126f * u), 1f * u, pathEffect = dash)
        drawRoundRect(colors.page, Offset(81f * u, 13f * u), Size(68f * u, 108f * u), CornerRadius(13f * u))
        drawRoundRect(colors.onPage, Offset(81f * u, 13f * u), Size(68f * u, 108f * u), CornerRadius(13f * u), style = Stroke(1.6f * u))
        drawCircle(colors.line, 6f * u, Offset(136f * u, 25f * u), style = Stroke(1f * u, pathEffect = dash))
        for (r in 0..3) for (c in 0..4) {
            drawCircle(colors.off, 1.4f * u, Offset((97f + c * 9f) * u, (50f + r * 9f) * u))
        }
        drawCircle(mark, if (heard) 3.4f * u else 2.6f * u, Offset(115f * u, 63.5f * u))
        drawRoundRect(colors.onPage, Offset(123f * u, 55f * u), Size(2.2f * u, 17f * u), CornerRadius(1.1f * u))
        drawRoundRect(mark, Offset(149f * u, 51f * u), Size(4.8f * u, 24f * u), CornerRadius(2.4f * u))
        drawCircle(mark, if (heard) 4.2f * u else 2.6f * u, Offset(162f * u, 63f * u))
        drawLine(mark, Offset(162f * u, 63f * u), Offset(198f * u, 63f * u), 1.4f * u)
    }
}
