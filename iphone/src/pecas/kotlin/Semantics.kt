@file:Suppress("PackageDirectoryMismatch")

package androidx.compose.ui.semantics

import androidx.compose.ui.Modifier
import androidx.compose.ui.Step

enum class Role { Button, Tab, RadioButton }
class SemanticsPropertyReceiver { internal var label: String? = null }
var SemanticsPropertyReceiver.contentDescription: String
    get() = label.orEmpty()
    set(v) { label = v }

fun Modifier.semantics(block: SemanticsPropertyReceiver.() -> Unit): Modifier = SemanticsPropertyReceiver().apply(block).label?.let { add(Step.Attr("aria-label", it)) } ?: this
fun Modifier.clearAndSetSemantics(block: SemanticsPropertyReceiver.() -> Unit): Modifier = SemanticsPropertyReceiver().apply(block).label?.let { add(Step.Attr("aria-label", it), Step.Attr("role", "img")) } ?: add(Step.Attr("aria-hidden", "true"))
