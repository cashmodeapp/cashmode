@file:Suppress("PackageDirectoryMismatch")

package androidx.compose.ui.geometry

class Offset(val x: Float, val y: Float) { operator fun plus(o: Offset) = Offset(x + o.x, y + o.y); companion object { val Zero = Offset(0f, 0f) } }
class Size(val width: Float, val height: Float)
class CornerRadius(val x: Float)
