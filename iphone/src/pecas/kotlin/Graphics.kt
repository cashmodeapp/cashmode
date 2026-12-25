@file:Suppress("PackageDirectoryMismatch")

package androidx.compose.ui.graphics

import androidx.compose.ui.geometry.Offset
import org.w3c.dom.CanvasGradient
import org.w3c.dom.CanvasRenderingContext2D

/** Cor fixa, com conta de mistura e transparência, ou um nome do tema, que o CSS troca entre claro e escuro. */
class Color private constructor(internal val r: Float, internal val g: Float, internal val b: Float, val alpha: Float, private val name: String?) {
    constructor(argb: Long) : this((argb shr 16 and 255).toFloat(), (argb shr 8 and 255).toFloat(), (argb and 255).toFloat(), (argb shr 24 and 255) / 255f, null)
    constructor(argb: Int) : this(argb.toLong() and 0xFFFFFFFF)

    val css: String get() = name ?: "rgba(${r.toInt()},${g.toInt()},${b.toInt()},$alpha)"
    fun copy(alpha: Float) = if (name != null) theme("color-mix(in srgb,$name ${alpha * 100}%,transparent)") else Color(r, g, b, alpha, null)

    companion object {
        val White = Color(0xFFFFFFFF); val Black = Color(0xFF000000); val Transparent = Color(0x00000000L)
        fun theme(css: String) = Color(0f, 0f, 0f, 1f, css)
        internal fun mix(x: Color, y: Color, t: Float): Color {
            fun m(p: Float, q: Float) = p + (q - p) * t
            return Color(m(x.r, y.r), m(x.g, y.g), m(x.b, y.b), m(x.alpha, y.alpha), null)
        }
    }
}

fun lerp(start: Color, stop: Color, fraction: Float) = Color.mix(start, stop, fraction)

class Brush private constructor(private val stops: List<Pair<Float, Color>>, private val y0: Float, private val y1: Float, private val center: Offset?, private val radius: Float) {
    internal val css get() = "linear-gradient(180deg,${stops.joinToString(",") { (at, c) -> "${c.css} ${at * 100}%" }})"
    internal fun on(ctx: CanvasRenderingContext2D, top: Float, height: Float): CanvasGradient =
        (if (center != null) ctx.createRadialGradient(center.x.toDouble(), center.y.toDouble(), 0.0, center.x.toDouble(), center.y.toDouble(), radius.toDouble())
        else ctx.createLinearGradient(0.0, (if (y0.isNaN()) top else y0).toDouble(), 0.0, (if (y1.isNaN()) top + height else y1).toDouble()))
            .also { g -> stops.forEach { (at, c) -> g.addColorStop(at.coerceIn(0f, 1f).toDouble(), c.css) } }

    companion object {
        fun verticalGradient(colors: List<Color>) = Brush(colors.mapIndexed { i, c -> i / (colors.size - 1f) to c }, Float.NaN, Float.NaN, null, 0f)
        fun verticalGradient(vararg stops: Pair<Float, Color>, startY: Float = Float.NaN, endY: Float = Float.NaN) = Brush(stops.toList(), startY, endY, null, 0f)
        fun radialGradient(vararg stops: Pair<Float, Color>, center: Offset, radius: Float) = Brush(stops.toList(), 0f, 0f, center, radius)
    }
}

enum class BlendMode(internal val css: String) { SrcOver("source-over"), Screen("screen"), Overlay("overlay") }
enum class StrokeCap(internal val css: String) { Round("round"), Butt("butt") }
class PathEffect(internal val dash: FloatArray, internal val phase: Float) { companion object { fun dashPathEffect(intervals: FloatArray, phase: Float = 0f) = PathEffect(intervals, phase) } }

class Path {
    internal val steps = mutableListOf<(CanvasRenderingContext2D) -> Unit>()
    fun moveTo(x: Float, y: Float) { steps += { it.moveTo(x.toDouble(), y.toDouble()) } }
    fun lineTo(x: Float, y: Float) { steps += { it.lineTo(x.toDouble(), y.toDouble()) } }
    fun cubicTo(a: Float, b: Float, c: Float, d: Float, e: Float, f: Float) { steps += { it.bezierCurveTo(a.toDouble(), b.toDouble(), c.toDouble(), d.toDouble(), e.toDouble(), f.toDouble()) } }
    fun close() { steps += { it.closePath() } }
}
