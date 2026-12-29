package com.gregmking.modemade.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppActionPair
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppLevelMeter
import com.gregmking.modemade.design.api.AppRowGroup
import com.gregmking.modemade.design.api.AppSegmented
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

internal val homeTitle: TextStyle @Composable @ReadOnlyComposable get() = Modemade.tokens.typography.hero

/** Of the pages that say one thing. */
internal val largeTitle: TextStyle @Composable @ReadOnlyComposable
    get() = Modemade.tokens.typography.hero.copy(fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-1.2).sp)

/** The wave of the capsule, held still: as if someone were talking, or all of one height. */
@Composable
private fun Wave(height: Dp, color: Color, length: Dp, stroke: Dp, reach: Dp, spoken: Boolean) = Canvas(Modifier.fillMaxWidth().height(height)) {
    val width = stroke.toPx()
    val end = width / 2 + 1.dp.toPx()
    val ease = 10.dp.toPx()
    val path = Path()
    var x = end
    while (x <= size.width - end) {
        val edge = minOf(1f, (x - end) / ease, (size.width - end - x) / ease)
        val size = if (spoken) .45f + .55f * abs(sin(x / 47.dp.toPx())) else 1f
        val y = this.size.height / 2 + sin(2 * PI * x / length.toPx()).toFloat() * reach.toPx() * size * edge
        if (path.isEmpty) path.moveTo(x, y) else path.lineTo(x, y)
        x += 2
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** As much of the screen as there is to spare. */
private val panelHeight: Dp @Composable get() = (LocalConfiguration.current.screenHeightDp * 0.42f).coerceIn(150f, 360f).dp

@Composable
private fun Panel(modifier: Modifier, content: @Composable () -> Unit) =
    Box(modifier.fillMaxWidth().height(panelHeight).background(colorResource(R.color.capsule), RoundedCornerShape(56.dp)).padding(horizontal = 12.dp), Alignment.Center) { content() }

@Composable
internal fun SignalPicture() = Panel(Modifier) { Wave(180.dp, colorResource(R.color.capsule_action), 58.dp, 16.dp, 64.dp, spoken = true) }

/** Moves with the voice while [listening]. */
@Composable
internal fun SignalPanel(level: () -> Float, listening: Boolean, modifier: Modifier = Modifier) = Panel(modifier) {
    AppLevelMeter(level, listening, height = panelHeight * 0.72f, color = colorResource(R.color.capsule_action))
}

/** What the app is up to, at the top of the main page. */
@Composable
internal fun Hero(title: String, about: AnnotatedString, live: Boolean, action: LabeledAction) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    val ink = if (live) colorResource(R.color.on_capsule) else colors.onSelected
    Column(Modifier.fillMaxWidth().background(if (live) colorResource(R.color.capsule) else colors.selected, RoundedCornerShape(44.dp)).padding(14.dp)) {
        Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 10.dp)) {
            BasicText(title, Modifier.semantics { heading() }, type.hero.copy(color = ink, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.4).sp))
            BasicText(about, Modifier.padding(top = 4.dp), type.body.copy(color = ink, lineHeight = 23.sp), inlineContent = markInText(ink))
        }
        Box(Modifier.padding(vertical = 14.dp, horizontal = 4.dp)) {
            Wave(44.dp, if (live) colorResource(R.color.capsule_action) else ink, 44.dp, 9.dp, if (live) 12.dp else 0.dp, spoken = false)
        }
        AppActionPair(action)
    }
}

@Composable
internal fun ModePick(modes: List<String>, chosen: Int, choose: (Int) -> Unit) = AppSegmented(modes, chosen, choose)

/** The latest text in the group, as the first of its rows. */
@Composable
internal fun HomeList(latest: Said?, entries: List<Entry>) = AppRowGroup(
    latest?.let { one ->
        { position ->
            AppContentRow(position) {
                AppStyledText(one.text, Modemade.tokens.typography.body.copy(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight(600)), Modifier.weight(1f), maxLines = 3)
                CopyButton(one.text)
            }
        }
    },
    *entries.map<Entry, GroupRow> { one -> { Link(it, one.icon, one.name, one.note ?: one.about, one.open) } }.toTypedArray(),
)
