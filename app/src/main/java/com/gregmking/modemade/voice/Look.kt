package com.gregmking.modemade.voice

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppListGroup
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppScaffold
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.AppToggle
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.GroupPosition
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSymbol
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/** A setting as it is now, also after the service or another screen changes it. */
@Composable
internal fun <T> Settings.watch(read: Settings.() -> T): T {
    val now by remember(this) { changes.onStart { emit(Unit) }.map { read() } }.collectAsState(read())
    return now
}

/** A page that scrolls when it has to, with [foot] at the bottom of the screen, or after the rest where that leaves too little room. [step] is its place in setup, if it has one. */
@Composable
internal fun Page(
    title: String, back: (() -> Unit)? = null, step: Int = 0, foot: (@Composable ColumnScope.() -> Unit)? = null,
    above: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) = AppScaffold(title, emptyList(), 0, {}, showHeader = false) {
    val spacing = Modemade.tokens.spacing
    val tight = LocalDensity.current.fontScale >= 1.5f || LocalConfiguration.current.screenHeightDp < 480
    Box(Modifier.fillMaxSize().imePadding(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = spacing.page, vertical = spacing.normal),
                Arrangement.spacedBy(16.dp),
            ) {
                if (back != null) RoundButton(stringResource(R.string.back), back) { AppSymbol(UiSymbol.Back) }
                if (step > 0) {
                    val place = stringResource(R.string.step, step, STEPS)
                    Box(Modifier.semantics { contentDescription = place }) { Steps(step, STEPS) }
                }
                above?.invoke()
                AppText(title, Modifier.padding(horizontal = WordsInset).semantics { heading() }, TextRole.Display)
                content()
                if (foot != null && tight) Column(verticalArrangement = Arrangement.spacedBy(spacing.compact), content = foot)
            }
            if (foot != null && !tight) Column(
                Modifier.fillMaxWidth().padding(horizontal = spacing.page).padding(top = spacing.compact, bottom = spacing.normal),
                Arrangement.spacedBy(spacing.compact), content = foot,
            )
        }
    }
}

private const val STEPS = 4

/** Text that stands on the page itself. */
@Composable
internal fun Words(text: String, tone: TextTone = TextTone.Secondary, role: TextRole = TextRole.Body) =
    AppText(text, Modifier.padding(horizontal = WordsInset), role, tone)

@Composable
internal fun Section(name: Int) =
    AppText(stringResource(name), Modifier.padding(horizontal = WordsInset).padding(top = 4.dp).semantics { heading() }, TextRole.Section, SectionTone)

@Composable
internal fun Glyph(@DrawableRes icon: Int, modifier: Modifier = Modifier.size(24.dp), color: Color = LeadColor) =
    Image(painterResource(icon), null, modifier, colorFilter = ColorFilter.tint(color))

@Composable
internal fun RoundButton(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) = Box(
    Modifier.size(48.dp).clip(CircleShape).background(Modemade.tokens.colors.raised).clickable(onClickLabel = null, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label },
    Alignment.Center,
) { icon() }

/** A text button whose label lines up with the text around it: on the page, or [inRow]. */
@Composable
internal fun QuietButton(label: Int, inRow: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) =
    AppButton(stringResource(label), onClick, Modifier.offset(x = (if (inRow) 0.dp else WordsInset) - QuietInset), ButtonKind.Text, enabled)

internal typealias GroupRow = @Composable (GroupPosition) -> Unit

/** Rows that belong together. Those that are null are left out. */
@Composable
internal fun Group(vararg rows: GroupRow?) {
    val shown = rows.filterNotNull()
    AppListGroup { shown.forEachIndexed { index, row -> row(GroupPosition(index, shown.size)) } }
}

/** The background of one row, like that of modemade-ui's own list rows. */
@Composable
private fun Modifier.row(position: GroupPosition): Modifier {
    val tokens = Modemade.tokens
    val top = if (position.index == 0) tokens.shapes.groupOuter else tokens.shapes.groupInner
    val bottom = if (position.index == position.count - 1) tokens.shapes.groupOuter else tokens.shapes.groupInner
    // Rows without a gap have a line between them.
    val line = if (position.index < position.count - 1 && tokens.spacing.groupGap == 0.dp) tokens.colors.outline.copy(alpha = 0.22f) else Color.Transparent
    return fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(tokens.colors.surface).drawBehind {
        drawLine(line, Offset(12.dp.toPx(), size.height - 0.5f.dp.toPx()), Offset(size.width - 12.dp.toPx(), size.height - 0.5f.dp.toPx()), 1.dp.toPx())
    }
}

/** For what modemade-ui's list rows don't hold: longer text, buttons and fields. */
@Composable
internal fun Cell(position: GroupPosition, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) = Row(
    Modifier.row(position).then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
        .heightIn(min = 56.dp).padding(horizontal = RowInset, vertical = 12.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically, content,
)

@Composable
internal fun RowScope.CellText(name: String, about: String? = null, tone: TextTone = TextTone.Content, more: (@Composable ColumnScope.() -> Unit)? = null) =
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        AppText(name, tone = tone)
        if (about != null) AppText(about, role = TextRole.Supporting, tone = TextTone.Secondary)
        more?.invoke(this)
    }

/** Leads to another page. */
@Composable
internal fun Link(position: GroupPosition, @DrawableRes icon: Int, name: String, about: String?, onClick: () -> Unit) = AppListRow(
    name, subtitle = about, leading = { Glyph(icon) }, trailing = { AppSymbol(UiSymbol.ChevronRight) }, onClick = onClick, groupPosition = position,
)

@Composable
internal fun Switch(position: GroupPosition, name: Int, about: Int?, on: Boolean, onChange: (Boolean) -> Unit) = Box(Modifier.row(position)) {
    AppToggle(stringResource(name), on, onChange, detail = about?.let { stringResource(it) })
}

/** One of several, of which one is chosen. */
@Composable
internal fun Option(position: GroupPosition, name: Int, about: Int, chosen: Boolean, choose: () -> Unit) = Row(
    Modifier.row(position).selectable(chosen, role = Role.RadioButton, onClick = choose).padding(horizontal = RowInset, vertical = 12.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    val colors = Modemade.tokens.colors
    val color = if (chosen) colors.accent else colors.secondaryText
    Canvas(Modifier.size(20.dp)) {
        drawCircle(color, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        if (chosen) drawCircle(color, 5.dp.toPx())
    }
    CellText(stringResource(name), stringResource(about))
}

/** modemade-ui has no text field yet. What is typed is never saved with the activity's state, which isn't encrypted. */
@Composable
internal fun Field(
    state: TextFieldState, label: String, hint: String, modifier: Modifier = Modifier,
    secret: Boolean = false, wrong: Boolean = false, enabled: Boolean = true, lines: Int = 1, least: Dp = 56.dp,
) {
    val tokens = Modemade.tokens
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val style = tokens.typography.body.copy(color = tokens.colors.onSurface)
    val cursor = SolidColor(if (wrong) tokens.colors.error else tokens.colors.accent)
    val box = Modifier.fieldLook(focused, wrong)
    val decorator = TextFieldDecorator { inner ->
        Box(box.fillMaxWidth().heightIn(min = least).padding(16.dp), if (lines == 1 && least <= 56.dp) Alignment.CenterStart else Alignment.TopStart) {
            if (state.text.isEmpty()) AppText(hint, tone = TextTone.Secondary)
            inner()
        }
    }
    val field = modifier.fillMaxWidth().semantics { contentDescription = label }
    if (secret) BasicSecureTextField(
        state, field, enabled, textStyle = style, interactionSource = source, cursorBrush = cursor, decorator = decorator,
        textObfuscationMode = TextObfuscationMode.Hidden, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
    ) else BasicTextField(
        state, field, enabled, textStyle = style, interactionSource = source, cursorBrush = cursor, decorator = decorator,
        lineLimits = TextFieldLineLimits.MultiLine(lines, maxOf(lines, 8)),
    )
}
