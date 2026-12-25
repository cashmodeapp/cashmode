package com.invisia.financeiro.export

import java.io.Writer

/**
 * CSV que abre certo no Excel em português: UTF-8 com BOM e ponto e vírgula.
 * O texto vem de outros apps, então célula que o Excel leria como fórmula recebe
 * um apóstrofo na frente. Quem for ler o CSV por código remove esse apóstrofo.
 */
class CsvWriter(private val out: Writer) {

    init { out.write("\uFEFF") }

    fun row(cells: List<String?>) {
        out.write(cells.joinToString(";") { escape(it.orEmpty()) })
        out.write("\r\n")
    }

    private fun escape(value: String): String {
        val safe = if (value.firstOrNull() in FORMULA_STARTERS && !NUMBER.matches(value)) "'$value" else value
        return if (safe.any { it in NEEDS_QUOTES }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    private companion object {
        val NUMBER = Regex("""-?\d+(,\d+)?""")
        val FORMULA_STARTERS = setOf('=', '+', '-', '@', '\t', '\r')
        val NEEDS_QUOTES = setOf(';', '"', '\n', '\r')
    }
}
