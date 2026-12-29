package com.gregmking.modemade.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.material.lobed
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

/** Gboard / Material 3 Expressive keyboard schematic highlighting the dictation button with a tonal halo. */
@Composable
internal fun SkinKeyboardPicture() {
    val colors = Modemade.tokens.colors
    val light = colors.page.luminance() > 0.5f
    val board = if (light) colors.raised else colors.surface
    val cap = if (light) colors.surface else colors.raised
    val accentCap = colors.selected
    val keyReady = colorResource(R.color.key_ready)
    val onKeyReady = colorResource(R.color.on_key_ready)
    @Composable fun RowScope.Key(width: Float, color: Color = cap, radius: Dp = 8.dp) =
        Box(Modifier.weight(width).height(30.dp).background(color, RoundedCornerShape(radius)))
    Column(
        Modifier.fillMaxWidth().background(board, RoundedCornerShape(24.dp))
            .border(1.dp, colors.outline.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 10.dp).clearAndSetSemantics {},
        Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(10) { Key(1f) } }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(9) { Key(1f) } }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Key(1.5f, accentCap, 15.dp)
            Key(5.5f, cap, 15.dp)
            Key(1.8f, colors.accent.copy(alpha = 0.24f), 15.dp)
        }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Box(Modifier.size(48.dp, 36.dp), Alignment.Center) { AppSymbol(UiSymbol.Down) }
            Box(
                Modifier.background(keyReady.copy(alpha = 0.18f), CircleShape).padding(5.dp),
                Alignment.Center,
            ) {
                Box(Modifier.size(54.dp, 38.dp).background(keyReady, CircleShape), Alignment.Center) {
                    Glyph(R.drawable.ic_mark, color = onKeyReady)
                }
            }
        }
    }
}

/** Pixel hardware silhouette over a lobed M3 Expressive backdrop, highlighting the physical side button. */
@Composable
internal fun SkinHardwareKeyPicture(heard: Boolean) {
    val colors = Modemade.tokens.colors
    val accent = colors.accent
    val backdrop = colors.selected
    val shell = colors.surface
    val screen = colors.raised
    val ink = colors.onSurface
    val onAccent = colors.onAccent
    Canvas(Modifier.size(230.dp, 134.dp).clearAndSetSemantics {}) {
        val u = minOf(size.width / 230f, size.height / 134f)
        // Soft 12-lobe expressive backdrop
        drawPath(Path().apply { lobed(12, 0.06f, 56f * u, Offset(115f * u, 67f * u)) }, backdrop.copy(alpha = 0.72f))
        // Concentric pulse halo on side hardware key
        drawCircle(accent.copy(alpha = if (heard) 0.26f else 0.14f), 24f * u, Offset(76f * u, 54f * u))
        drawCircle(accent.copy(alpha = if (heard) 0.42f else 0.24f), 15f * u, Offset(76f * u, 54f * u))
        // Sculpted Pixel phone chassis & inset display
        drawRoundRect(shell, Offset(81f * u, 14f * u), Size(70f * u, 106f * u), CornerRadius(17f * u))
        drawRoundRect(ink, Offset(81f * u, 14f * u), Size(70f * u, 106f * u), CornerRadius(17f * u), style = Stroke(2.6f * u))
        drawRoundRect(screen, Offset(88f * u, 21f * u), Size(56f * u, 92f * u), CornerRadius(11f * u))
        drawCircle(ink.copy(alpha = 0.45f), 2.5f * u, Offset(116f * u, 28f * u))
        // Mini dictation capsule on screen
        drawRoundRect(accent, Offset(98f * u, 58f * u), Size(36f * u, 14f * u), CornerRadius(7f * u))
        drawRoundRect(onAccent, Offset(106f * u, 62f * u), Size(2.6f * u, 6f * u), CornerRadius(1.3f * u))
        drawRoundRect(onAccent, Offset(111f * u, 60.5f * u), Size(2.6f * u, 9f * u), CornerRadius(1.3f * u))
        drawRoundRect(onAccent, Offset(116f * u, 62f * u), Size(2.6f * u, 6f * u), CornerRadius(1.3f * u))
        drawRoundRect(onAccent, Offset(122f * u, 60f * u), Size(2.2f * u, 10f * u), CornerRadius(1.1f * u))
        // Physical side hardware button + pointer arrow
        drawRoundRect(accent, Offset(75.5f * u, 42f * u), Size(5.5f * u, 24f * u), CornerRadius(2.75f * u))
        drawLine(accent, Offset(46f * u, 54f * u), Offset(66f * u, 54f * u), 2.4f * u, cap = StrokeCap.Round)
        drawLine(accent, Offset(60f * u, 48f * u), Offset(66f * u, 54f * u), 2.4f * u, cap = StrokeCap.Round)
        drawLine(accent, Offset(60f * u, 60f * u), Offset(66f * u, 54f * u), 2.4f * u, cap = StrokeCap.Round)
    }
}
