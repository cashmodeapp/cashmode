package com.invisia.financeiro.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import java.time.LocalDate

/* Peças montadas só com o Kit: valem para os dois aparelhos. */

@Composable
internal fun <T> Grid(items: List<T>, columns: Int, modifier: Modifier = Modifier, cell: @Composable (T, Modifier) -> Unit) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Com a letra do celular grande, três nomes lado a lado partem no meio.
        val columns = if (columns == 3 && bigLetters()) 2 else columns
        items.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { Box(Modifier.weight(1f)) { cell(it, Modifier.fillMaxWidth()) } }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) {} }
            }
        }
    }

/** De 1 a 31. Tocar no dia já responde. */
@Composable
internal fun DayGrid(selected: Int? = null, onPick: (Int) -> Unit) = Grid((1..31).toList(), 6) { day, m -> Tile("$day", m.semantics { contentDescription = "Dia $day" }, selected == day) { onPick(day) } }

/** O valor grande que o teclado escreve. */
@Composable
internal fun BigValue(value: Cents, typed: Boolean = value != 0L, shakes: Int = 0, start: Boolean = false) = Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).shake(shakes), horizontalAlignment = if (start) Alignment.Start else Alignment.CenterHorizontally) {
    // Com o olho fechado, o que já estava guardado continua escondido; o que a pessoa digita agora aparece.
    val first = remember { value }
    val veiled = Eye.shut && value == first && value != 0L
    Money(value, MaterialTheme.typography.displayMedium, Modifier.pop(value).semantics { contentDescription = "Valor, " + if (veiled) HIDDEN else typedMoney(value) }, color = if (typed) Ledger.colors.money else MaterialTheme.colorScheme.onSurfaceVariant, shown = !veiled)
}

/** Voltar um passo dentro de um painel, com a pergunta do passo. */
@Composable
internal fun StepTitle(title: String, onBack: (() -> Unit)?) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    if (onBack != null && !LocalTriage.current) IconAction(LedgerIcons.Back, "Voltar", onClick = onBack)
    Text(title, Modifier.weight(1f).padding(end = 32.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
}

/** Uma linha do cadastro com o que dá para mudar nela. */
@Composable
internal fun ChangeLine(text: String, onClick: () -> Unit) = Line(text, onClick = onClick) { Text("mudar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }

/** Uma pergunta já respondida, com a resposta embaixo. Tocar muda. */
@Composable
internal fun Answer(question: String, answer: String, onClick: () -> Unit) = Line(question, subtitle = answer, onClick = onClick) { Text("mudar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }

/** Contagens curtas, como "6 de 10": o teclado escreve, até [top]. */
internal fun typeCount(current: Int, key: String, top: Int = 120): Int = if (key == "⌫") current / 10 else "$current$key".toInt().let { if (it > top) current else it }

/** mar/2027 */
internal fun monthYear(date: LocalDate) = shortDate(date).substringAfter('/') + "/${date.year}"

/** O próximo dia [day], hoje inclusive. Mês sem esse dia usa o último. */
internal fun nextDay(day: Int, from: LocalDate): LocalDate {
    fun of(m: java.time.YearMonth) = m.atDay(minOf(day, m.lengthOfMonth()))
    val m = java.time.YearMonth.from(from)
    return of(m).let { if (it >= from) it else of(m.plusMonths(1)) }
}

/** Um nome que ainda não existe: Santander, Santander 2. */
internal fun freshName(name: String, taken: List<String>): String = generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name $it" }.first { n -> taken.none { it.equals(n, ignoreCase = true) } }
