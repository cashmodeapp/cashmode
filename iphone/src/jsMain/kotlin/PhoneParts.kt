package com.invisia.financeiro.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.ledger.DailySummary
import com.invisia.financeiro.web.El
import com.invisia.financeiro.web.Look
import java.time.LocalDate
import java.time.YearMonth

/* O que no Android é do aparelho, com os mesmos nomes do PhoneParts.kt de lá. */

/** Página instalada não agenda aviso sem um servidor, e o app não tem servidor: o resumo aparece ao abrir. */
internal const val HAS_DAILY = false
/** No navegador há uma linha só: a conta sai na hora. */
@Composable internal fun <T> heavy(engine: Engine, empty: T, compute: () -> T): T = remember(engine) { compute() }

/** A marca num quadrado preto, como o ícone: serve no claro e no escuro. */
@Composable internal fun BrandTile() = El("img", Look("logo marca-quadro", "width:56px;height:56px", mapOf("src" to "icones/marca.svg", "alt" to "")))
/** No iPhone não há aviso: a linha nem aparece. */
internal fun clock(daily: DailySummary) = ""
/** De que tipo é este aparelho, e o outro: a cópia só abre no mesmo tipo. */
internal const val PHONE = "iPhone"
internal const val OTHER_PHONE = "Android"
/** O iPhone pode limpar os dados de uma página pouco usada: aqui a cópia é lembrada toda semana. */
internal const val COPY_DAYS = 7L
internal const val COPY_ENTRIES = 5
private const val SEEN = "ontem_visto"

@Composable internal fun systemBack(): () -> Unit = { androidx.activity.compose.BackStack.back(); Unit }

/** Uma pergunta da primeira vez ocupa a tela toda. A primeira é acesa: as cores trocam em app.css. */
@Composable internal fun TriageFrame(yellow: Boolean, content: @Composable () -> Unit) = El("div", Look("pergunta-inteira" + if (yellow) " acesa" else "")) { content() }

@Composable internal fun DarkFrame(content: @Composable () -> Unit) = El("div", Look("pergunta-inteira escura")) { content() }
@Composable internal fun BrandMark(size: androidx.compose.ui.unit.Dp) = El("img", Look("logo", "width:${size.value}px;height:${size.value}px;margin-left:-14px", mapOf("src" to "icones/marca.svg", "alt" to "")))

@Composable internal fun DailyBlock(daily: DailySummary, actions: Actions, files: FileActions) = Unit

/** Como o dia de ontem fechou, com o livro como estava naquele dia. */
internal fun yesterdayOf(engine: Engine, notes: Map<String, String>, actions: Actions, nav: Nav): Warning? {
    val day = engine.today.minusDays(1)
    val book = engine.book
    if (notes[SEEN] == engine.today.toString() || book.accounts.none { !it.archived && it.openedOn <= day } || book.accounts.any { !it.archived && it.balancePending }) return null
    val seen = { actions.note(SEEN, engine.today.toString()) }
    if (book.entries.none { !it.deleted && it.date == day && (it.kind == EntryKind.EXPENSE || it.kind == EntryKind.CARD_PURCHASE) })
        return Warning(null, "Ontem: nenhum gasto anotado. Faltou algum?", "Lançar de ontem", { nav.open(Panel.Add(Draft(date = day))) }, "Não faltou", seen)
    val o = Engine(book.copy(entries = book.entries.filter { it.date <= day }), day).overview()
    val text = if (o.remainingToday < 0) "Ontem você gastou ${money(o.weighedToday)}. Passou ${money(-o.remainingToday)} do valor do dia." else "Ontem você gastou ${money(o.weighedToday)} dos ${money(o.dayBudget)} do dia."
    return Warning(null, text, "Entendi", seen)
}

/** Calendário próprio: o do Safari muda de cara a cada versão e não abre por botão. */
@Composable
fun PickDate(current: LocalDate, onClose: () -> Unit, first: LocalDate? = null, last: LocalDate? = null, onPick: (LocalDate) -> Unit) {
    var month by remember { mutableStateOf(YearMonth.from(current)) }
    val today = LocalDate.parse(localToday())
    BackHandlerFor(onClose)
    El("div", Look("veu calendario"), click = onClose) {
        El("div", Look("folhinha", "", mapOf("role" to "dialog", "aria-modal" to "true", "aria-label" to "Escolher a data")), click = {}) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconAction(LedgerIcons.Previous, "Mês anterior") { month = month.minusMonths(1) }
                Text("${monthName(month).replaceFirstChar { it.uppercase() }} ${month.year}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                IconAction(LedgerIcons.Next, "Próximo mês") { month = month.plusMonths(1) }
            }
            El("div", Look("dias")) {
                "DSTQQSS".forEach { El("span", Look("labelMedium"), text = it.toString()) }
                repeat(month.atDay(1).dayOfWeek.value % 7) { El("span") }
                (1..month.lengthOfMonth()).forEach { n ->
                    val d = month.atDay(n)
                    val off = first != null && d < first || last != null && d > last
                    Press("$n", Modifier, "titleSmall" + (if (d == current) " on" else "") + if (d == today) " hoje" else "", attrs = buildMap { put("type", "button"); put("aria-label", longDay(d)); if (off) put("disabled", "") }) { onPick(d) }
                }
            }
            TextAction("Cancelar", onClick = onClose)
        }
    }
}

@Composable private fun BackHandlerFor(run: () -> Unit) = androidx.activity.compose.BackHandler(true, run)
internal fun localToday(): String { val d = kotlin.js.Date(); return "${d.getFullYear().toString().padStart(4, '0')}-${(d.getMonth() + 1).toString().padStart(2, '0')}-${d.getDate().toString().padStart(2, '0')}" }

/** No iPhone a página cuida da tela baixa pelo estilo (app.css): aqui a rolagem é a de sempre. */
@Composable
internal fun formScroll(alert: String?) = androidx.compose.foundation.rememberScrollState()
