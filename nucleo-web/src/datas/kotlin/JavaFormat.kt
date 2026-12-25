@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")

package java.time.format

import java.time.LocalDate
import java.util.Locale

enum class TextStyle { FULL_STANDALONE }

internal val months = listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")
private val days = listOf("segunda-feira", "terça-feira", "quarta-feira", "quinta-feira", "sexta-feira", "sábado", "domingo")

/** Só os três formatos que o app escreve, com os mesmos nomes que o Android dá em português. */
class DateTimeFormatter private constructor(private val run: (LocalDate) -> String) {
    fun format(d: LocalDate) = run(d)
    companion object {
        fun ofPattern(pattern: String, locale: Locale? = null) = DateTimeFormatter(
            when (pattern) {
                "EEEE, d 'de' MMMM" -> { d -> "${days[d.dayOfWeek.ordinal]}, ${d.dayOfMonth} de ${months[d.monthValue - 1]}" }
                "EEE" -> { d -> days[d.dayOfWeek.ordinal].take(3) }
                "dd/MM/yyyy" -> { d -> "${d.dayOfMonth.toString().padStart(2, '0')}/${d.monthValue.toString().padStart(2, '0')}/${d.year}" }
                else -> error("formato de data sem tradução: $pattern")
            },
        )
    }
}
