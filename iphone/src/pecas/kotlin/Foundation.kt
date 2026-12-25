@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")

package androidx.compose.foundation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Step
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role

fun Modifier.background(color: Color) = add(Step.Css("background:${color.css}", paints = true))
fun Modifier.background(brush: Brush) = add(Step.Css("background:${brush.css}", paints = true))
fun Modifier.clickable(onClickLabel: String? = null, role: Role? = null, onClick: () -> Unit) = (if (onClickLabel == null) this else add(Step.Attr("title", onClickLabel))).add(Step.Click(onClick))

class ScrollState
@Composable fun rememberScrollState() = ScrollState()
fun Modifier.verticalScroll(state: ScrollState) = add(Step.Cls("rola"))
