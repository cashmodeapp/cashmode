@file:Suppress("PackageDirectoryMismatch")

package androidx.compose.ui.focus

import androidx.compose.ui.Modifier
import androidx.compose.ui.Step

class FocusState(val hasFocus: Boolean)
interface FocusManager { fun clearFocus() }

fun Modifier.onFocusChanged(run: (FocusState) -> Unit) = add(
    Step.Change { it.asDynamic().__focus = run },
    Step.Setup { el -> listOf("focusin" to true, "focusout" to false).forEach { (name, on) -> el.addEventListener(name, { el.asDynamic().__focus.unsafeCast<(FocusState) -> Unit>()(FocusState(on)) }) } },
)
