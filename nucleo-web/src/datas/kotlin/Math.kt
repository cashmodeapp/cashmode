@file:Suppress("PackageDirectoryMismatch")

package com.invisia.financeiro.engine

/** No Java, Math já vem pronto. Aqui, só o que o motor chama. */
internal object Math {
    fun abs(n: Long) = kotlin.math.abs(n)
    fun abs(n: Int) = kotlin.math.abs(n)
    fun floorDiv(a: Long, b: Long): Long = a.floorDiv(b)
    fun floorDiv(a: Long, b: Int): Long = a.floorDiv(b.toLong())
    fun floorDiv(a: Int, b: Int): Int = a.floorDiv(b)
}
