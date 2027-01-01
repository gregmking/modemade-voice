package com.gregmking.modemade.voice

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppOptionRow
import com.gregmking.modemade.design.api.AppPage
import com.gregmking.modemade.design.api.AppPageIntro
import com.gregmking.modemade.design.api.AppSection
import com.gregmking.modemade.design.api.AppSettingIcon
import com.gregmking.modemade.design.api.AppSteps
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.AppToggle
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.GroupPosition
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.SettingTone
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

// Short names for this app's many small pages. The components themselves are modemade-ui's.

/** A setting as it is now, also after the service or another screen changes it. */
@Composable
internal fun <T> Settings.watch(read: Settings.() -> T): T {
    val now by remember(this) { changes.onStart { emit(Unit) }.map { read() } }.collectAsState(read())
    return now
}

/** [step] is its place in setup, if it has one. [titleStyle] is for the few pages that open with a large title. */
@Composable
internal fun Page(
    title: String, back: (() -> Unit)? = null, step: Int = 0, foot: (@Composable ColumnScope.() -> Unit)? = null,
    above: (@Composable () -> Unit)? = null, aside: (@Composable () -> Unit)? = null, titleStyle: TextStyle = Modemade.tokens.typography.hero, content: @Composable ColumnScope.() -> Unit,
) = AppPage(title, stringResource(R.string.back), back, foot = foot, above = above, titleStyle = titleStyle, content = content,
    aside = if (step == 0) aside else ({ AppSteps(step, STEPS, stringResource(R.string.step, step, STEPS)) }))

private const val STEPS = 4

/** Text that stands on the page itself. */
@Composable
internal fun Words(text: String, tone: TextTone = TextTone.Secondary, role: TextRole = TextRole.Body) =
    AppText(text, Modifier.padding(horizontal = Modemade.tokens.spacing.textInset), role, tone)

/** What a page says right under its name. */
@Composable
internal fun Intro(text: Int) = AppPageIntro(stringResource(text))

@Composable
internal fun Section(name: Int) = AppSection(stringResource(name))

/** One of this app's own drawings. */
@Composable
internal fun Glyph(@DrawableRes icon: Int, modifier: Modifier = Modifier.size(24.dp), color: Color = Modemade.tokens.colors.leading) =
    Image(painterResource(icon), null, modifier, colorFilter = ColorFilter.tint(color))

/** A text button whose label lines up with the text around it: on the page, or [inRow]. */
@Composable
internal fun QuietButton(label: Int, inRow: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val spacing = Modemade.tokens.spacing
    AppButton(stringResource(label), onClick, Modifier.offset(x = (if (inRow) 0.dp else spacing.textInset) - spacing.textButtonInset), ButtonKind.Text, enabled)
}

/** Leads to another page. */
@Composable
internal fun Link(position: GroupPosition, icon: UiSymbol, name: String, about: String?, tone: SettingTone = SettingTone.Accent, onClick: () -> Unit) = AppListRow(
    name, subtitle = about, leading = { AppSettingIcon(icon, tone) }, trailing = { AppSymbol(UiSymbol.ChevronRight) },
    onClick = onClick, groupPosition = position,
)

@Composable
internal fun Switch(position: GroupPosition, name: Int, about: Int?, on: Boolean, leading: UiSlot? = null, onChange: (Boolean) -> Unit) =
    AppToggle(stringResource(name), on, onChange, detail = about?.let { stringResource(it) }, groupPosition = position, leading = leading)

/** One of several, of which one is chosen. */
@Composable
internal fun Option(position: GroupPosition, name: Int, about: Int, chosen: Boolean, choose: () -> Unit) =
    AppOptionRow(stringResource(name), stringResource(about), chosen, choose, position)
