@file:Suppress("PackageDirectoryMismatch")

package androidx.compose.ui.draw

import androidx.compose.ui.Modifier
import androidx.compose.ui.Step
import androidx.compose.foundation.shape.Shape

fun Modifier.clip(shape: Shape) = add(Step.Css("border-radius:${shape.radius};overflow:hidden", paints = true))
