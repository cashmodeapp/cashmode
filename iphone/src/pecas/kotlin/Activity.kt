@file:Suppress("PackageDirectoryMismatch")

package androidx.activity.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

/** Quem trata o "voltar" (a tecla Esc e o gesto da borda). O último que entrou responde primeiro. */
object BackStack {
    internal class Handler { var on = false; var run = {} }
    internal val all = mutableListOf<Handler>()
    fun back(): Boolean = all.lastOrNull { it.on }?.let { it.run(); true } ?: false
}

@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val h = remember { BackStack.Handler() }
    SideEffect { h.on = enabled; h.run = onBack }
    DisposableEffect(Unit) { BackStack.all += h; onDispose { BackStack.all -= h } }
}
