package com.invisia.financeiro.engine

import kotlin.math.abs

/** 123456 vira "1.234,56", sem símbolo. */
fun plainMoney(cents: Cents): String {
    val whole = (abs(cents) / 100).toString().reversed().chunked(3).joinToString(".").reversed()
    return (if (cents < 0) "−" else "") + whole + "," + (abs(cents) % 100).toString().padStart(2, '0')
}

fun money(cents: Cents): String = (if (cents < 0) "−" else "") + "R$ " + plainMoney(abs(cents))

/** Lê "1.234,56", "R$ 6,97", "12.50" ou "1500". Ponto seguido de três dígitos é milhar. */
fun parseMoney(text: String): Cents? {
    val clean = text.replace("R$", "").replace("−", "-").filterNot { it.isWhitespace() }
    val negative = clean.startsWith("-")
    val digits = clean.removePrefix("-")
    if (digits.isEmpty() || digits.any { !it.isDigit() && it != '.' && it != ',' }) return null
    val comma = digits.lastIndexOf(',')
    val dot = digits.lastIndexOf('.')
    val decimalAt = when {
        comma >= 0 -> comma
        dot >= 0 && digits.length - dot - 1 in 1..2 -> dot
        else -> -1
    }
    val whole = (if (decimalAt >= 0) digits.take(decimalAt) else digits).filter(Char::isDigit)
    val fraction = if (decimalAt >= 0) digits.drop(decimalAt + 1) else ""
    if (fraction.length > 2 || fraction.any { !it.isDigit() } || whole.length > 13) return null
    val cents = (whole.ifEmpty { "0" }).toLong() * 100 + fraction.padEnd(2, '0').toLong()
    return if (negative) -cents else cents
}
