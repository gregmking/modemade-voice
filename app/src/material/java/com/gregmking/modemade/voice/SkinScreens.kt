package com.gregmking.modemade.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppActionPair
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextTone

/** How far text on the page itself is moved in, to line up with what is in the rows. */
internal val WordsInset = 12.dp
internal val RowInset = 16.dp
/** The space modemade-ui leaves beside the label of a text button. */
internal val QuietInset = 12.dp
internal val SectionTone = TextTone.Accent
internal val LeadColor: Color @Composable @ReadOnlyComposable get() = Modemade.tokens.colors.accent

@Composable
internal fun Modifier.fieldLook(focused: Boolean, wrong: Boolean): Modifier {
    val colors = Modemade.tokens.colors
    val color = if (wrong) colors.error else if (focused) colors.accent else colors.secondaryText
    return border(if (focused || wrong) 2.dp else 1.dp, color, RoundedCornerShape(16.dp))
}

@Composable
internal fun Steps(step: Int, of: Int) = Row(Modifier.padding(horizontal = WordsInset), Arrangement.spacedBy(4.dp)) {
    val colors = Modemade.tokens.colors
    repeat(of) { Canvas(Modifier.weight(1f).height(6.dp).background(if (it < step) colors.accent else colors.raised, RoundedCornerShape(3.dp))) {} }
}

@Composable
private fun ink(live: Boolean) = if (live) colorResource(R.color.on_capsule) else Modemade.tokens.colors.onSelected

@Composable
private fun Modifier.panel(live: Boolean) =
    fillMaxWidth().background(if (live) colorResource(R.color.capsule) else Modemade.tokens.colors.selected, RoundedCornerShape(32.dp)).padding(22.dp)

/** The wave of the capsule, or a flat line when there is nothing to hear. */
@Composable
private fun Signal(live: Boolean) {
    val color = ink(live)
    Canvas(Modifier.fillMaxWidth().height(28.dp)) {
        val half = 12.dp.toPx()
        val middle = size.height / 2
        val end = 2.dp.toPx()
        val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
        val waves = ((size.width - 2 * end) / half).toInt()
        val path = Path().apply {
            moveTo((size.width - waves * half) / 2, middle)
            repeat(waves) { relativeQuadraticTo(half / 2, (if (it % 2 == 0) -11 else 11).dp.toPx() * if (live) 1 else 0, half, 0f) }
        }
        drawPath(path, color, style = stroke)
    }
}

@Composable
internal fun SignalPanel() = Column(Modifier.panel(true).padding(vertical = 40.dp)) { Signal(true) }

/** What the app is up to, at the top of the main page. */
@Composable
internal fun Hero(title: String, about: AnnotatedString, live: Boolean, action: LabeledAction) = Column(Modifier.panel(live), Arrangement.spacedBy(14.dp)) {
    val type = Modemade.tokens.typography
    val ink = ink(live)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(title, Modifier.semantics { heading() }, type.headline.copy(color = ink))
        BasicText(about, style = type.body.copy(color = ink), inlineContent = markInText(ink))
    }
    Signal(live)
    AppActionPair(action)
}
