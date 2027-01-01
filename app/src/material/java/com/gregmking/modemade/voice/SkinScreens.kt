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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.material.MaterialOnCard
import com.gregmking.modemade.design.material.MaterialWelcomeArt
import com.gregmking.modemade.design.material.lobed
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Of the pages that say one thing. */
internal val largeTitle: TextStyle @Composable @ReadOnlyComposable get() = Modemade.tokens.typography.hero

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

/** What the first pages of setup show: before their name, or under their words. */
internal val PictureAbove: UiSlot? = { SignalPicture() }
internal val PictureBelow: UiSlot? = null

/** A page that listens, or is about to. */
@Composable
internal fun ListeningPage(page: @Composable () -> Unit) = page()

internal val SkinRecentMenus: RecentMenus? = null

internal val SkinSidePages: SidePages? = null

/** As much of the screen as there is to spare. */
private val panelHeight: Dp @Composable get() = (LocalConfiguration.current.screenHeightDp * 0.3f).coerceIn(120f, 260f).dp

@Composable
private fun SignalPicture() = MaterialWelcomeArt { Bars(96.dp) }

/** The app's mark: bars of sound. */
@Composable
private fun Bars(height: Dp) {
    val ink = colorResource(R.color.on_capsule)
    Canvas(Modifier.size(height * 1.3f, height)) {
        val width = size.height * 0.14f
        val step = (size.width - width) / (BARS.size - 1)
        BARS.forEachIndexed { i, part ->
            val tall = size.height * part
            drawRoundRect(ink, Offset(i * step, (size.height - tall) / 2), Size(width, tall), CornerRadius(width / 2))
        }
    }
}

private val BARS = listOf(0.3f, 0.62f, 1f, 0.7f, 0.4f)

/** Moves with the voice while [listening]. Before that there is a picture instead. */
@Composable
internal fun SignalPanel(level: () -> Float, listening: Boolean, modifier: Modifier = Modifier, said: String? = null) =
    Box(modifier.fillMaxWidth().height(panelHeight).background(colorResource(R.color.capsule), RoundedCornerShape(28.dp)).padding(horizontal = 16.dp), Alignment.Center) {
        AppLevelMeter(level, listening, height = panelHeight * 0.72f, color = colorResource(R.color.capsule_action))
    }

/** What the app is up to, at the top of the main page. */
@Composable
internal fun Hero(title: String, about: AnnotatedString, live: Boolean, action: LabeledAction) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    val ink = if (live) colorResource(R.color.on_capsule) else colors.onSelected
    Column(Modifier.fillMaxWidth().background(if (live) colorResource(R.color.capsule) else colors.selected, RoundedCornerShape(28.dp)).padding(16.dp)) {
        Column(Modifier.padding(horizontal = 8.dp).padding(top = 8.dp)) {
            BasicText(title, Modifier.semantics { heading() }, type.headline.copy(color = ink))
            BasicText(about, Modifier.padding(top = 4.dp), type.body.copy(color = ink), inlineContent = markInText(ink))
        }
        Box(Modifier.padding(vertical = 16.dp, horizontal = 8.dp)) {
            Wave(44.dp, if (live) colorResource(R.color.on_capsule) else ink, 44.dp, 9.dp, if (live) 12.dp else 0.dp, spoken = false)
        }
        // The button stands on the card, so it takes the capsule's colors for one.
        if (live) MaterialOnCard(colorResource(R.color.capsule_action), colorResource(R.color.on_capsule_action)) { AppActionPair(action) } else AppActionPair(action)
    }
}

@Composable
internal fun ModePick(modes: List<String>, chosen: Int, choose: (Int) -> Unit) = AppSegmented(modes, chosen, choose)

/** What was said last, with the way to the rest, then everything there is to set up. */
@Composable
internal fun HomeList(latest: Said?, entries: List<Entry>) {
    // The key leads to the settings, which open from the top of the page here.
    val rows = entries.filter { it.screen != Screen.Options }.map<Entry, GroupRow> { one -> { Link(it, one.icon, one.name, one.note ?: one.about, onClick = one.open) } }
    Section(R.string.home_dictation)
    AppRowGroup(
        latest?.let { one ->
            { position ->
                AppContentRow(position) {
                    AppStyledText(one.text, Modemade.tokens.typography.body, Modifier.weight(1f), maxLines = 3)
                    CopyButton(one.text)
                }
            }
        },
        rows.first(),
    )
    Section(R.string.home_setup)
    AppRowGroup(*rows.drop(1).toTypedArray())
}

/** The bottom of a keyboard, a halo around the dictation button. */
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

/** A phone with an arrow to the button on its side. It lights up more once it is [heard]. */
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
        drawPath(Path().apply { lobed(12, 0.06f, 56f * u, Offset(115f * u, 67f * u)) }, backdrop.copy(alpha = 0.72f))
        drawCircle(accent.copy(alpha = if (heard) 0.26f else 0.14f), 24f * u, Offset(156f * u, 54f * u))
        drawCircle(accent.copy(alpha = if (heard) 0.42f else 0.24f), 15f * u, Offset(156f * u, 54f * u))
        drawRoundRect(shell, Offset(81f * u, 14f * u), Size(70f * u, 106f * u), CornerRadius(17f * u))
        drawRoundRect(ink, Offset(81f * u, 14f * u), Size(70f * u, 106f * u), CornerRadius(17f * u), style = Stroke(2.6f * u))
        drawRoundRect(screen, Offset(88f * u, 21f * u), Size(56f * u, 92f * u), CornerRadius(11f * u))
        drawCircle(ink.copy(alpha = 0.45f), 2.5f * u, Offset(116f * u, 28f * u))
        drawRoundRect(accent, Offset(98f * u, 58f * u), Size(36f * u, 14f * u), CornerRadius(7f * u))
        drawRoundRect(onAccent, Offset(106f * u, 62f * u), Size(2.6f * u, 6f * u), CornerRadius(1.3f * u))
        drawRoundRect(onAccent, Offset(111f * u, 60.5f * u), Size(2.6f * u, 9f * u), CornerRadius(1.3f * u))
        drawRoundRect(onAccent, Offset(116f * u, 62f * u), Size(2.6f * u, 6f * u), CornerRadius(1.3f * u))
        drawRoundRect(onAccent, Offset(122f * u, 60f * u), Size(2.2f * u, 10f * u), CornerRadius(1.1f * u))
        drawRoundRect(accent, Offset(151f * u, 42f * u), Size(5.5f * u, 24f * u), CornerRadius(2.75f * u))
        drawLine(accent, Offset(186f * u, 54f * u), Offset(166f * u, 54f * u), 2.4f * u, cap = StrokeCap.Round)
        drawLine(accent, Offset(172f * u, 48f * u), Offset(166f * u, 54f * u), 2.4f * u, cap = StrokeCap.Round)
        drawLine(accent, Offset(172f * u, 60f * u), Offset(166f * u, 54f * u), 2.4f * u, cap = StrokeCap.Round)
    }
}
