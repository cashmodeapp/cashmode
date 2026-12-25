package com.invisia.financeiro.export

import com.invisia.financeiro.engine.Scenario
import java.io.File

/** Roda um cenário pelo terminal: ./cenario.sh arquivo.txt [ano pasta-de-saida]. */
fun main(args: Array<String>) {
    val s = Scenario(File(args[0]).readText())
    s.log.forEach(::println)
    s.failures.forEach { println("FALHOU $it") }
    println("${s.checks} conferências, ${s.failures.size} falhas")
    if (args.size > 2) {
        val year = args[1].toInt()
        File(args[2], "ano-$year.xlsx").outputStream().use { Spreadsheet.writeYear(s.last, year, it) }
        File(args[2], "ano-$year.csv").writer().use { Spreadsheet.writeYearCsv(s.last, year, it) }
    }
}
