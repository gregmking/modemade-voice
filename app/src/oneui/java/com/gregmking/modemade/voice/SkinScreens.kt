package com.gregmking.modemade.voice

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppRowGroup
import com.gregmking.modemade.design.api.AppSegmented
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.AppSurface
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.oneui.OneUiLitPage
import com.gregmking.modemade.design.oneui.OneUiMenu
import com.gregmking.modemade.design.oneui.OneUiMenuItem
import com.gregmking.modemade.design.oneui.OneUiSideMenu
import com.gregmking.modemade.design.oneui.OneUiSideMenuItem

/** Of the pages that say one thing. */
internal val largeTitle: TextStyle @Composable @ReadOnlyComposable get() = Modemade.tokens.typography.hero

/** A part of the height of the screen, or nothing where there is none to spare. */
@Composable
private fun Gap(part: Float) = Spacer(Modifier.height(LocalConfiguration.current.screenHeightDp.let { if (it < 640) 0.dp else (it * part).dp }))

/** The first pages of setup show their wave under the words. */
internal val PictureAbove: UiSlot? = { Gap(0.06f) }
internal val PictureBelow: UiSlot? = {
    Gap(0.1f)
    Wave(WAVE, 130.dp)
}

/** Lit from below in the app's own blue. */
@Composable
internal fun ListeningPage(page: @Composable () -> Unit) = OneUiLitPage(colorResource(R.color.light), page)

/** Something said, as bars. With a [level], they stand as tall as it is loud now. */
@Composable
private fun Wave(bars: FloatArray, height: Dp, modifier: Modifier = Modifier, level: () -> Float = { 1f }) {
    val color = colorResource(R.color.voice)
    // It follows the voice more smoothly than ten steps a second.
    val loud by animateFloatAsState(level().coerceIn(0f, 1f), tween(120), label = "loud")
    Canvas(modifier.fillMaxWidth().height(height)) {
        val wide = 4.dp.toPx()
        val step = 9.dp.toPx()
        val left = (size.width - (bars.size - 1) * step - wide) / 2
        bars.forEachIndexed { i, part ->
            val tall = wide + (size.height - wide) * part * loud
            drawRoundRect(color, Offset(left + i * step, (size.height - tall) / 2), Size(wide, tall), CornerRadius(wide / 2))
        }
    }
}

private val WAVE = floatArrayOf(.2f, .35f, .25f, .5f, .8f, .55f, .95f, .7f, .4f, .6f, 1f, .75f, .5f, .85f, .6f, .35f, .7f, .9f, .5f, .3f, .55f, .4f, .25f, .45f, .3f, .2f, .15f)

/** Moves with the voice while [listening], with what was [said] about it under it. */
@Composable
internal fun SignalPanel(level: () -> Float, listening: Boolean, modifier: Modifier = Modifier, said: String? = null) =
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Gap(0.1f)
        Wave(WAVE, 130.dp) { if (listening) level() else 0f }
        // It is read out with the bars.
        if (said != null) AppStyledText(said, Modemade.tokens.typography.title, Modifier.padding(top = 26.dp).clearAndSetSemantics {}, align = TextAlign.Center)
    }

/** What the app is up to, at the top of the main page. The bars lie flat while it isn't ready. */
@Composable
internal fun Hero(title: String, about: AnnotatedString, live: Boolean, action: LabeledAction) = AppSurface(Modifier.fillMaxWidth()) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 24.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Wave(WAVE.copyOf(19), 48.dp) { if (live) 1f else 0f }
        AppStyledText(title, type.headline.copy(fontSize = 22.sp), Modifier.semantics { heading() }, align = TextAlign.Center)
        BasicText(about, style = type.body.copy(color = colors.onSurface, textAlign = TextAlign.Center, lineHeight = 26.sp), inlineContent = markInText(30.sp to 24.sp) {
            // As it is on the keyboard.
            Box(Modifier.fillMaxSize().background(colors.selected, CircleShape), Alignment.Center) { Glyph(R.drawable.ic_mark, Modifier.size(17.dp), colors.onSelected) }
        })
        AppButton(action.label, action.onClick)
    }
}

@Composable
internal fun ModePick(modes: List<String>, chosen: Int, choose: (Int) -> Unit) = AppSegmented(modes, chosen, choose)

/** What was said last, then the other pages. The settings open from the top of the page. */
@Composable
internal fun HomeList(latest: Said?, entries: List<Entry>) = AppRowGroup(
    latest?.let { one ->
        { position ->
            AppContentRow(position) {
                AppStyledText(one.text, Modemade.tokens.typography.body, Modifier.weight(1f), maxLines = 3)
                CopyButton(one.text)
            }
        }
    },
    *entries.filter { it.screen != Screen.Options }.map<Entry, GroupRow> { one ->
        { position ->
            AppListRow(one.name, subtitle = one.note ?: one.about, leading = { AppSymbol(one.icon) }, trailingText = one.count,
                trailing = if (one.works) ({ Glyph(R.drawable.ic_check, Modifier.size(21.dp), colorResource(R.color.works)) }) else null, groupPosition = position, onClick = one.open)
        }
    }.toTypedArray(),
)

internal val SkinSidePages: SidePages? = object : SidePages {
    override val width = 340.dp

    @Composable override fun Menu(entries: List<Entry>, open: Screen, home: () -> Unit) = OneUiSideMenu(
        stringResource(R.string.short_name),
        listOf(OneUiSideMenuItem(stringResource(R.string.dictate), { Glyph(R.drawable.ic_mark) }, open == Screen.Home, onClick = home)) + entries.map {
            val icon = if (it.screen == Screen.Options) UiSymbol.Settings else it.icon
            OneUiSideMenuItem(it.name, { AppSymbol(icon) }, open == it.screen, it.note, it.open)
        },
    )
}

internal val SkinRecentMenus: RecentMenus? = object : RecentMenus {
    @Composable override fun Page(clear: () -> Unit) = Box {
        var open by remember { mutableStateOf(false) }
        AppIconButton(UiSymbol.More, stringResource(R.string.more), { open = true })
        if (open) OneUiMenu(listOf(listOf(OneUiMenuItem(stringResource(R.string.clear_list), { open = false; clear() }, removes = true))), { open = false })
    }

    @Composable override fun Row(remove: () -> Unit, dismiss: () -> Unit) =
        OneUiMenu(listOf(listOf(OneUiMenuItem(stringResource(R.string.remove_text), { dismiss(); remove() }, removes = true))), dismiss)
}

/** The bottom of a keyboard, its keys in one quiet color and the dictation button lit. */
@Composable
internal fun SkinKeyboardPicture() {
    val cap = colorResource(R.color.key_ready)
    @Composable fun RowScope.Key(width: Float) = Box(Modifier.weight(width).height(32.dp).background(cap, RoundedCornerShape(8.dp)))
    Column(
        Modifier.fillMaxWidth().background(colorResource(R.color.keyboard), RoundedCornerShape(26.dp))
            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 10.dp).clearAndSetSemantics {},
        Arrangement.spacedBy(7.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(10) { Key(1f) } }
        Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(9) { Key(1f) } }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { Key(1.6f); Key(6f); Key(1.6f) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 2.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            AppSymbol(UiSymbol.Down)
            Box(Modifier.size(52.dp, 40.dp).background(colorResource(R.color.key_recording), CircleShape), Alignment.Center) {
                Glyph(R.drawable.ic_mark, color = colorResource(R.color.on_key_recording))
            }
        }
    }
}

/** A phone with the button on its side. A light spreads from it once it is [heard]. */
@Composable
internal fun SkinHardwareKeyPicture(heard: Boolean) {
    val colors = Modemade.tokens.colors
    val voice = colorResource(R.color.voice)
    Canvas(Modifier.size(230.dp, 134.dp).clearAndSetSemantics {}) {
        val u = minOf(size.width / 230f, size.height / 134f)
        for ((reach, strength) in listOf(34f to 0.12f, 22f to 0.2f)) if (heard) drawCircle(voice.copy(alpha = strength), reach * u, Offset(152f * u, 50f * u))
        drawRoundRect(voice, Offset(148f * u, 38f * u), Size(6f * u, 26f * u), CornerRadius(3f * u))
        drawRoundRect(colors.raised, Offset(80f * u, 10f * u), Size(70f * u, 114f * u), CornerRadius(14f * u))
        drawRoundRect(colors.outline, Offset(80f * u, 10f * u), Size(70f * u, 114f * u), CornerRadius(14f * u), style = Stroke(2f * u))
        drawCircle(colors.outline, 2.4f * u, Offset(115f * u, 19f * u))
        val tall = listOf(10f, 20f, 14f, 24f, 12f, 18f, 9f)
        tall.forEachIndexed { i, high ->
            drawRoundRect(if (heard) voice else colors.outline, Offset((94.5f + i * 6.5f) * u, (67f - high / 2) * u), Size(3.5f * u, high * u), CornerRadius(1.75f * u))
        }
    }
}
