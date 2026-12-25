@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")

package androidx.compose.foundation.layout

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.Step
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.web.El

annotation class ExperimentalLayoutApi

object Arrangement {
    class Gap(internal val px: Float)
    internal val None = Gap(0f)
    fun spacedBy(space: Dp) = Gap(space.value)
}

class PaddingValues(internal val start: Dp = 0.dp, internal val top: Dp = 0.dp, internal val end: Dp = 0.dp, internal val bottom: Dp = 0.dp) { constructor(all: Dp) : this(all, all, all, all) }

fun Modifier.padding(all: Dp) = padding(all, all, all, all)
fun Modifier.padding(horizontal: Dp = 0.dp, vertical: Dp = 0.dp) = padding(horizontal, vertical, horizontal, vertical)
fun Modifier.padding(start: Dp = 0.dp, top: Dp = 0.dp, end: Dp = 0.dp, bottom: Dp = 0.dp) = add(Step.Pad(start.value, top.value, end.value, bottom.value))
fun Modifier.padding(p: PaddingValues) = padding(p.start, p.top, p.end, p.bottom)
fun Modifier.fillMaxWidth() = add(Step.Cls("fw"))
fun Modifier.fillMaxSize() = add(Step.Cls("fw fh"))
fun Modifier.fillMaxHeight() = add(Step.Cls("fh"))
fun Modifier.height(h: Dp) = add(Step.Css("height:${h.value}px;flex-shrink:0"))
fun Modifier.width(w: Dp) = add(Step.Css("width:${w.value}px;flex-shrink:0"))
fun Modifier.size(s: Dp) = add(Step.Css("width:${s.value}px;height:${s.value}px;flex:none"))
fun Modifier.heightIn(min: Dp = 0.dp) = add(Step.Css("min-height:${min.value}px"))
fun Modifier.statusBarsPadding() = add(Step.Safe(true))
fun Modifier.navigationBarsPadding() = add(Step.Safe(false))

private fun weigh(m: Modifier, w: Float, fill: Boolean) = m.add(Step.Cls("peso"), Step.Css(if (fill) "flex:$w 1 0px;min-width:0" else "flex:0 1 auto;min-width:0"))

object RowScope {
    fun Modifier.weight(weight: Float, fill: Boolean = true) = weigh(this, weight, fill)
    fun Modifier.align(a: Alignment.Vertical) = add(Step.Css("align-self:${a.y}"))
}
object ColumnScope {
    fun Modifier.weight(weight: Float, fill: Boolean = true) = weigh(this, weight, fill)
    fun Modifier.align(a: Alignment.Horizontal) = add(Step.Css("align-self:${a.x}"))
}
object BoxScope { fun Modifier.align(a: Alignment) = add(Step.Css("justify-self:${a.x};align-self:${a.y}")) }

private fun gap(g: Arrangement.Gap) = if (g.px == 0f) "" else "gap:${g.px}px;"

@Composable
internal fun Box2(tag: String, cls: String, style: String, m: Modifier, content: @Composable () -> Unit) =
    El(tag, m.look(cls, style), click = m.click, setup = m::setup, change = if (m.changes.isEmpty()) NOTHING else m::change, content = content)
internal val NOTHING: (org.w3c.dom.HTMLElement) -> Unit = {}

@Composable
fun Column(modifier: Modifier = Modifier, verticalArrangement: Arrangement.Gap = Arrangement.None, horizontalAlignment: Alignment.Horizontal = Alignment.Start, content: @Composable ColumnScope.() -> Unit) =
    Box2("div", "col", gap(verticalArrangement) + (if (horizontalAlignment == Alignment.Start) "" else "align-items:${horizontalAlignment.x};"), modifier) { ColumnScope.content() }

@Composable
fun Row(modifier: Modifier = Modifier, horizontalArrangement: Arrangement.Gap = Arrangement.None, verticalAlignment: Alignment.Vertical = Alignment.Top, content: @Composable RowScope.() -> Unit) =
    Box2("div", "row", gap(horizontalArrangement) + (if (verticalAlignment == Alignment.Top) "" else "align-items:${verticalAlignment.y};"), modifier) { RowScope.content() }

@Composable
fun FlowRow(modifier: Modifier = Modifier, horizontalArrangement: Arrangement.Gap = Arrangement.None, content: @Composable RowScope.() -> Unit) =
    Box2("div", "row flui", gap(horizontalArrangement), modifier) { RowScope.content() }

@Composable
fun Box(modifier: Modifier = Modifier, contentAlignment: Alignment = Alignment.TopStart, content: @Composable BoxScope.() -> Unit = {}) =
    Box2("div", "box", if (contentAlignment === Alignment.TopStart) "" else "justify-items:${contentAlignment.x};align-items:${contentAlignment.y};", modifier) { BoxScope.content() }
