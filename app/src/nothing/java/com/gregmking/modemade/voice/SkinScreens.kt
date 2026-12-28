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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppActionPair
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import kotlin.math.abs

/** How far text on the page itself is moved in, to line up with what is in the rows. */
internal val WordsInset = 0.dp
internal val RowInset = 12.dp
/** The space modemade-ui leaves beside the label of a text button. */
internal val QuietInset = 20.dp
internal val SectionTone = TextTone.Content
internal val LeadColor: Color @Composable @ReadOnlyComposable get() = Modemade.tokens.colors.onSurface

@Composable
internal fun Modifier.fieldLook(focused: Boolean, wrong: Boolean): Modifier {
    val colors = Modemade.tokens.colors
    val shape = RoundedCornerShape(10.dp)
    val line = if (wrong) colors.error else if (focused) colors.onSurface else colors.outline
    return background(colors.raised, shape).border(if (focused || wrong) 2.dp else 1.dp, line, shape)
}

@Composable
internal fun Steps(step: Int, of: Int) = Row(Modifier, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
    val colors = Modemade.tokens.colors
    repeat(of) { Canvas(Modifier.size(7.dp).background(if (it == step - 1) colors.accent else if (it < step) colors.onPage else colors.outline, CircleShape)) {} }
    AppText("$step/$of", Modifier.padding(start = 6.dp), TextRole.Numeric, TextTone.Secondary)
}

@Composable
private fun Modifier.panel() = fillMaxWidth().background(Modemade.tokens.colors.surface, RoundedCornerShape(16.dp)).padding(20.dp)

/** The dots of the capsule, with a red column where the text will be. Only the middle ones are lit when there is nothing to hear. */
@Composable
private fun Signal(live: Boolean) {
    val colors = Modemade.tokens.colors
    Canvas(Modifier.fillMaxWidth().height(40.dp)) {
        val columns = (size.width / 8.dp.toPx()).toInt()
        val pitch = size.width / columns
        for (column in 0 until columns) for (row in 0 until 5) {
            val lit = abs(row - 2) <= (if (live) VOICE.getOrElse(column) { 1 } - 1 else 0) / 2
            val color = if (!lit) colors.raised else if (!live) colors.outline else if (column == VOICE.size) colors.accent else colors.onSurface
            drawCircle(color, 2.3f.dp.toPx(), Offset((column + 0.5f) * pitch, size.height / 2 + (row - 2) * 8.dp.toPx()))
        }
    }
}

private val VOICE = intArrayOf(1, 1, 3, 1, 3, 5, 3, 1, 3, 5, 5, 3, 1, 3, 5, 3, 1, 3, 3)

@Composable
internal fun SignalPanel() = Column(Modifier.panel().padding(vertical = 40.dp)) { Signal(true) }

/** What the app is up to, at the top of the main page. */
@Composable
internal fun Hero(title: String, about: AnnotatedString, live: Boolean, action: LabeledAction) = Column(Modifier.panel(), Arrangement.spacedBy(16.dp)) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    Signal(live)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicText(title, Modifier.semantics { heading() }, type.title.copy(color = colors.onSurface))
        BasicText(about, style = type.body.copy(color = colors.secondaryText), inlineContent = markInText(colors.onSurface))
    }
    AppActionPair(action)
}
