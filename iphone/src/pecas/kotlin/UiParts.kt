@file:Suppress("PackageDirectoryMismatch")

package androidx.compose.ui.unit

value class Dp(val value: Float) : Comparable<Dp> { override fun compareTo(other: Dp) = value.compareTo(other.value) }
val Int.dp get() = Dp(toFloat())
val Float.dp get() = Dp(this)
val Double.dp get() = Dp(toFloat())
