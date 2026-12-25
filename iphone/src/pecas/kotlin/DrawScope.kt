@file:Suppress("PackageDirectoryMismatch")

package androidx.compose.ui.graphics.drawscope

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Dp
import org.w3c.dom.CanvasRenderingContext2D
import kotlin.math.PI

class Stroke(val width: Float, val cap: StrokeCap = StrokeCap.Butt, val pathEffect: PathEffect? = null)

/** O lápis do Compose em cima do canvas da página, só com os traços que o céu usa. */
class DrawScope(internal val ctx: CanvasRenderingContext2D, val size: Size) {
    fun Dp.toPx() = value

    private fun paint(color: Color?, brush: Brush?, top: Float, height: Float, alpha: Float, blend: BlendMode, stroke: Stroke?, shape: () -> Unit) {
        ctx.save()
        ctx.globalAlpha = alpha.toDouble()
        if (blend != BlendMode.SrcOver) ctx.asDynamic().globalCompositeOperation = blend.css
        val ink: dynamic = brush?.on(ctx, top, height) ?: color!!.css
        ctx.beginPath(); shape()
        if (stroke == null) { ctx.fillStyle = ink; ctx.fill() } else {
            ctx.strokeStyle = ink; ctx.lineWidth = stroke.width.toDouble(); ctx.asDynamic().lineCap = stroke.cap.css
            stroke.pathEffect?.let { e -> ctx.setLineDash(e.dash.map { it.toDouble() }.toTypedArray()); ctx.lineDashOffset = e.phase.toDouble() }
            ctx.stroke()
        }
        ctx.restore()
    }
    private fun rect(o: Offset, s: Size) = ctx.rect(o.x.toDouble(), o.y.toDouble(), s.width.toDouble(), s.height.toDouble())
    private fun circle(c: Offset, r: Float) = ctx.arc(c.x.toDouble(), c.y.toDouble(), maxOf(0f, r).toDouble(), 0.0, 2 * PI)

    fun drawRect(brush: Brush, topLeft: Offset = Offset.Zero, size: Size = this.size, alpha: Float = 1f, blendMode: BlendMode = BlendMode.SrcOver) = paint(null, brush, topLeft.y, size.height, alpha, blendMode, null) { rect(topLeft, size) }
    fun drawCircle(color: Color, radius: Float, center: Offset, style: Stroke? = null, blendMode: BlendMode = BlendMode.SrcOver) = paint(color, null, 0f, 0f, 1f, blendMode, style) { circle(center, radius) }
    fun drawCircle(brush: Brush, radius: Float, center: Offset, blendMode: BlendMode = BlendMode.SrcOver) = paint(null, brush, center.y - radius, radius * 2, 1f, blendMode, null) { circle(center, radius) }
    fun drawRoundRect(color: Color, topLeft: Offset, size: Size, cornerRadius: CornerRadius) = paint(color, null, 0f, 0f, 1f, BlendMode.SrcOver, null) {
        // Canto redondo à mão: o roundRect do canvas só existe do iOS 16 em diante.
        val r = minOf(cornerRadius.x, size.width / 2, size.height / 2).coerceAtLeast(0f).toDouble()
        val x = topLeft.x.toDouble(); val y = topLeft.y.toDouble(); val w = size.width.toDouble(); val h = size.height.toDouble()
        ctx.moveTo(x + r, y); ctx.arcTo(x + w, y, x + w, y + h, r); ctx.arcTo(x + w, y + h, x, y + h, r); ctx.arcTo(x, y + h, x, y, r); ctx.arcTo(x, y, x + w, y, r); ctx.closePath()
    }
    fun drawOval(color: Color, topLeft: Offset, size: Size, style: Stroke) = paint(color, null, 0f, 0f, 1f, BlendMode.SrcOver, style) {
        ctx.ellipse((topLeft.x + size.width / 2).toDouble(), (topLeft.y + size.height / 2).toDouble(), (size.width / 2).toDouble(), (size.height / 2).toDouble(), 0.0, 0.0, 2 * PI)
    }
    fun drawLine(color: Color, start: Offset, end: Offset, strokeWidth: Float, cap: StrokeCap = StrokeCap.Butt) = paint(color, null, 0f, 0f, 1f, BlendMode.SrcOver, Stroke(strokeWidth, cap)) {
        ctx.moveTo(start.x.toDouble(), start.y.toDouble()); ctx.lineTo(end.x.toDouble(), end.y.toDouble())
    }
    fun drawPath(path: Path, color: Color) = paint(color, null, 0f, 0f, 1f, BlendMode.SrcOver, null) { path.steps.forEach { it(ctx) } }
}

fun DrawScope.clipRect(left: Float, top: Float, right: Float, bottom: Float, block: DrawScope.() -> Unit) {
    ctx.save(); ctx.beginPath(); ctx.rect(left.toDouble(), top.toDouble(), (right - left).toDouble(), (bottom - top).toDouble()); ctx.clip()
    block(); ctx.restore()
}
