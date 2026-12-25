@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")

package androidx.compose.animation.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos

/** A mesma curva de Bézier do CSS, para o que é animado quadro a quadro. */
class CubicBezierEasing(private val x1: Float, private val y1: Float, private val x2: Float, private val y2: Float) {
    private fun at(a: Float, b: Float, t: Float) = 3 * (1 - t) * (1 - t) * t * a + 3 * (1 - t) * t * t * b + t * t * t
    fun transform(x: Float): Float {
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        var low = 0f; var high = 1f
        repeat(16) { val t = (low + high) / 2; if (at(x1, x2, t) < x) low = t else high = t }
        return at(y1, y2, (low + high) / 2)
    }
}

class AnimationSpec<T>(internal val ms: Int, internal val easing: CubicBezierEasing?)
fun <T> tween(durationMillis: Int = 300, easing: CubicBezierEasing? = null) = AnimationSpec<T>(durationMillis, easing)
fun <T> snap() = AnimationSpec<T>(0, null)

@Composable
fun animateFloatAsState(target: Float, spec: AnimationSpec<Float> = tween(), label: String = ""): State<Float> {
    val value = remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        val from = value.value
        if (spec.ms > 0 && from != target) {
            val start = withFrameNanos { it }
            while (true) {
                val t = withFrameNanos { it - start } / 1e6f / spec.ms
                if (t >= 1f) break
                value.value = from + (target - from) * (spec.easing?.transform(t) ?: t)
            }
        }
        value.value = target
    }
    return value
}
