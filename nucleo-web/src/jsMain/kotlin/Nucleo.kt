@file:OptIn(kotlin.js.ExperimentalJsExport::class)

import com.invisia.financeiro.engine.Scenario

/** Roda um cenário e devolve quantos valores conferiu e o que não bateu. É o teste de que o motor é o mesmo. */
@JsExport
fun rodarCenario(texto: String): Array<String> = Scenario(texto).let { arrayOf(it.checks.toString()) + it.failures }

/** Para o teste do calendário: dia seguinte, um mês depois e distância em dias desde 1970. */
@JsExport
fun provarData(iso: String, meses: Int): Array<String> = java.time.LocalDate.parse(iso).let { d ->
    arrayOf(d.plusDays(1).toString(), d.plusMonths(meses.toLong()).toString(), d.toEpochDay().toString(), d.dayOfWeek.value.toString(), java.time.LocalDate.ofEpochDay(d.toEpochDay()).toString())
}
