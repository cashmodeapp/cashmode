@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")

package com.invisia.financeiro.export

import java.util.Locale

/** O que no Java já vem pronto para textos. */
internal fun String.toByteArray() = encodeToByteArray()
internal fun Char.uppercase(locale: Locale) = uppercase()
/** Só "%02d/%d", o mês e o ano da fatura. */
internal fun String.format(month: Int, year: Int) = "${month.toString().padStart(2, '0')}/$year".also { require(this == "%02d/%d") }

internal object Math { fun abs(n: Long) = kotlin.math.abs(n) }
internal fun <K : Comparable<K>, V : Any> sortedMapOf(): MutableMap<K, V> = com.invisia.financeiro.engine.SortedMap()
