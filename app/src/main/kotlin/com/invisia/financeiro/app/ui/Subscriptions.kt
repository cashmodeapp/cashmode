package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import java.time.LocalDate

/* As assinaturas. Uma assinatura é um previsto comum que se repete: nada aqui guarda dado novo nem faz conta que o motor não faça. */

private fun Book.subscriptionCategory() = categories.firstOrNull { !it.archived && !it.income && it.name.startsWith("Assinatura", ignoreCase = true) }?.id

/** Está na categoria Assinaturas ou tem o nome de um serviço do catálogo, mesmo que a pessoa a tenha anotado por outro caminho. */
internal fun Book.isSubscription(p: Planned) = !p.archived && p.kind == PlannedKind.EXPENSE && p.repeat != Repeat.NONE &&
    (category(p.categoryId)?.name?.startsWith("Assinatura", ignoreCase = true) == true || serviceOf(p.name) != null)

/** Uma assinatura que ainda cobra, com a próxima cobrança. */
internal class Subscription(val planned: Planned, val next: Occurrence) { val service = serviceOf(planned.name) }

internal fun Engine.subscriptions(): List<Subscription> {
    val next = occurrences(today.plusDays(400)).groupBy { it.planned.id }
    return book.planned.filter(book::isSubscription).mapNotNull { p -> next[p.id]?.let { Subscription(p, it.first()) } }.sortedBy { it.next.date }
}

/** O dia em que se paga a fatura onde uma cobrança de [date] cai. */
internal fun Engine.billedOn(cardId: Long?, date: LocalDate): LocalDate? = book.cards.firstOrNull { it.id == cardId }?.let { dueOf(it, statementMonthFor(it, date)) }

/** De onde sai: a mesma da última assinatura; na primeira, o cartão mais usado, porque é onde quase toda assinatura cobra. */
internal fun Engine.subscriptionSource(): Source? = subscriptions().maxByOrNull { it.planned.id }?.planned?.let { p -> if (p.cardId != null) Source(cardId = p.cardId) else p.accountId?.let { Source(accountId = it) } }?.takeIf { it in sources() }
    ?: sources().let { all -> all.firstOrNull { it.cardId != null } ?: mainAccount()?.let { Source(accountId = it.id) } }

/** "No crédito Nubank" ou "Na conta Santander". */
internal fun Book.sourceWords(s: Source) = if (s.cardId != null) "No crédito ${cardName(s.cardId)}" else "Na conta ${accountName(s.accountId)}"

/** O que gravar. Com [charged], a cobrança de hoje entra junto, já ligada à assinatura, e a próxima é no período seguinte. */
internal fun Engine.subscribe(name: String, value: Cents, source: Source, repeat: Repeat, first: LocalDate, charged: Boolean): Pair<String, Change> {
    val p = Planned(0, PlannedKind.EXPENSE, name, value, first, repeat, accountId = source.accountId, cardId = source.cardId, categoryId = book.subscriptionCategory())
    val due = billedOn(source.cardId, first)?.let(::dateText)
    val often = if (repeat == Repeat.YEARLY) "todo ano" else "todo mês"
    val words = if (charged) "$name salva: ${money(value)}, $often. " + if (due != null) "A de hoje cai na fatura de $due." else "A de hoje já saiu."
    else "$name salva: ${money(value)}, $often. A próxima é em ${dateText(first)}" + if (due != null) " e cai na fatura de $due." else "."
    return words to Change(planned = listOf(p), add = if (charged) listOf(realize(Occurrence(p, first, first, value))) else emptyList())
}

/** O catálogo que combina com a busca. O que já é da pessoa vem marcado, com o valor e o dia; tocar corrige. */
@Composable
internal fun ServiceGrid(engine: Engine, mine: List<Subscription>, query: String, nav: Nav) {
    val found = remember(query) { findServices(query) }
    Grid(found + null, if (bigLetters()) 1 else 2) { s, m ->
        val has = if (s == null) null else mine.firstOrNull { it.service === s }
        if (s == null) Line("Outra assinatura", m, leading = { BankTile("+", letters = 2) }, onClick = { nav.open(Panel.Subscribe(query.trim(), other = true)) })
        else Line(s.name, m, subtitle = has?.let { "${plainMoney(it.next.amount)}, ${if (it.planned.repeat == Repeat.MONTHLY) "dia ${it.planned.date.dayOfMonth}" else engine.dateText(it.next.date)}" }, leading = { BankTile(s.name, letters = 2, done = has != null) }, onClick = { nav.open(Panel.Subscribe(s.name, has?.planned)) })
    }
}

@Composable
fun SubscriptionsScreen(engine: Engine, nav: Nav) {
    val book = engine.book
    var query by remember { mutableStateOf("") }
    val mine = remember(engine) { engine.subscriptions() }
    Page {
        item { TopBar("Assinaturas", nav::back) }
        item {
            Column {
                if (mine.isEmpty()) Text("Toque no que você assina.", style = MaterialTheme.typography.headlineSmall)
                else {
                    Money(mine.filter { it.planned.repeat == Repeat.MONTHLY }.sumOf { it.planned.amount }, MaterialTheme.typography.displaySmall)
                    Hint("por mês" + listOf(Repeat.YEARLY to "por ano", Repeat.WEEKLY to "por semana").mapNotNull { (r, w) -> mine.filter { it.planned.repeat == r }.sumOf { it.planned.amount }.takeIf { it > 0 }?.let { ", mais ${money(it)} $w" } }.joinToString("") + ".")
                    mine.firstOrNull { it.next.date >= engine.today }?.let { Text("Próxima: ${it.planned.name}, ${engine.dateText(it.next.date)}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall) }
                }
            }
        }
        if (mine.isNotEmpty()) item {
            Block {
                SectionTitle("As suas")
                mine.forEach { s ->
                    val p = s.planned
                    val due = engine.billedOn(p.cardId, s.next.date)?.let(engine::dateText)
                    Line(
                        p.name, subtitle = listOfNotNull(if (s.next.date < engine.today) "Era ${engine.dateText(s.next.date)}" else if (p.repeat == Repeat.MONTHLY) "Dia ${p.date.dayOfMonth}" else "${p.repeat.label}, ${engine.dateText(s.next.date)}", if (due != null) "cai na fatura de $due" else book.sourceWords(Source(p.accountId ?: engine.mainAccount()?.id)).replaceFirstChar { it.lowercase() }).joinToString(", "),
                        leading = { BankTile(p.name, letters = 2) }, onClick = { nav.open(Panel.Subscribe(p.name, p)) },
                    ) { Money(s.next.amount, MaterialTheme.typography.titleMedium) }
                }
            }
        }
        item { Field(query, { query = it }, "Buscar assinatura") }
        item { ServiceGrid(engine, mine, query, nav) }
        item {
            Column {
                Hint("Nomes usados só para identificação. Sem vínculo.")
                TextAction("Tudo o que se repete") { nav.open(Screen.Repeats) }
            }
        }
    }
}

private enum class SubStep { MAIN, SOURCE, DAY, TODAY }

/** Valor e "Assinei hoje", ou valor, "Cobra outro dia" e o dia. Com [Panel.Subscribe.existing], corrige ou cancela. */
@Composable
fun SubscribePanel(engine: Engine, panel: Panel.Subscribe, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val book = engine.book
    val today = engine.today
    val old = panel.existing
    val upcoming = remember { old?.let { p -> engine.occurrences(today.plusDays(400)).filter { it.planned.id == p.id }.let { all -> all.firstOrNull { it.date >= today } ?: all.firstOrNull() } } }
    var step by remember { mutableStateOf(SubStep.MAIN) }
    var name by remember { mutableStateOf(panel.name) }
    var value by remember { mutableStateOf(old?.amount ?: 0) }
    var fresh by remember { mutableStateOf(old != null) }
    var source by remember { mutableStateOf(if (old == null) engine.subscriptionSource() else if (old.cardId != null) Source(cardId = old.cardId) else Source(accountId = old.accountId ?: engine.mainAccount()?.id)) }
    var repeat by remember { mutableStateOf(old?.repeat ?: Repeat.MONTHLY) }
    /** Na correção, o dia novo, se a pessoa trocou. */
    var moved by remember { mutableStateOf<LocalDate?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var shakes by remember { mutableIntStateOf(0) }
    val often = if (repeat == Repeat.YEARLY) "todo ano" else if (repeat == Repeat.WEEKLY) "toda semana" else "todo mês"

    fun ready(): Boolean {
        error = if (name.isBlank()) "Qual é o nome?" else if (value == 0L) (if (repeat == Repeat.YEARLY) "Quanto custa por ano?" else "Quanto custa por mês?") else if (source == null) "Diga de onde sai" else null
        if (error != null) shakes++
        return error == null
    }
    fun store(first: LocalDate, charged: Boolean) {
        val (words, change) = engine.subscribe(name.trim(), value, source!!, repeat, first, charged)
        actions.change(words, change); onClose()
    }
    fun correct(p: Planned) {
        val next = p.copy(name = name.trim(), amount = value, repeat = repeat, accountId = source!!.accountId, cardId = source!!.cardId)
        // Mudou o dia ou de quanto em quanto tempo: começa outra, senão datas antigas voltariam como atrasadas.
        val first = moved ?: if (repeat != p.repeat) upcoming?.date?.let { maxOf(it, today) } ?: today else null
        if (first != null) actions.replacePlanned(p, next.copy(id = 0, date = first))
        else actions.replacePlanned(p, next, engine.occurrences(today.minusDays(1)).filter { it.planned.id == p.id }.map { PlannedOverride(p.id, it.originalDate, it.amount, it.date) })
        onClose()
    }
    fun picked(date: LocalDate) {
        val done = old != null && book.entries.any { !it.deleted && it.plannedId == old.id && it.date == today }
        when {
            old != null -> { moved = if (date == today && done) (if (repeat == Repeat.YEARLY) today.plusYears(1) else nextDay(today.dayOfMonth, today.plusDays(1))) else date; step = SubStep.MAIN }
            date == today -> step = SubStep.TODAY
            else -> store(date, false)
        }
    }
    BackHandler(step != SubStep.MAIN) { step = SubStep.MAIN }

    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (step) {
            SubStep.SOURCE -> {
                StepTitle("De onde sai?") { step = SubStep.MAIN }
                Segments(listOf(Repeat.MONTHLY to "Todo mês", Repeat.YEARLY to "Todo ano"), if (repeat == Repeat.YEARLY) repeat else Repeat.MONTHLY) { repeat = it; moved = null }
                Column(Modifier.fillMaxWidth()) {
                    engine.sources().forEach { s ->
                        Line(book.label(s), leading = { BankTile(book.label(s)) }, onClick = { source = s; error = null; step = SubStep.MAIN }) { if (s == source) Text("✓", style = MaterialTheme.typography.titleLarge) }
                    }
                }
                SoftButton("Adicionar banco ou cartão", Modifier.fillMaxWidth()) { nav.open(Panel.AddBank { made -> source = if (made.cardId != null) Source(cardId = made.cardId) else made; step = SubStep.MAIN }) }
                PrimaryButton("Pronto") { step = SubStep.MAIN }
            }
            SubStep.DAY -> {
                StepTitle(if (old == null) "Cobra que dia?" else "Cobra que dia agora?") { step = SubStep.MAIN }
                if (old == null) Hint("Tocar no dia já salva.")
                DayGrid((moved ?: old?.date)?.dayOfMonth) { picked(nextDay(it, today)) }
            }
            SubStep.TODAY -> {
                StepTitle("Já cobrou?") { step = SubStep.MAIN }
                PrimaryButton("Já cobrou") { store(today, true) }
                SoftButton("Ainda vai cobrar hoje", Modifier.fillMaxWidth()) { store(today, false) }
            }
            SubStep.MAIN -> {
                Row(Modifier.fillMaxWidth().padding(end = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BankTile(name, 44.dp, 2)
                    Text(if (old != null) old.name else name.takeIf { !panel.other }.orEmpty().ifEmpty { "Outra assinatura" }, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 2)
                }
                if (panel.other) Field(name, { name = it; error = null }, "Nome")
                BigValue(value, shakes = shakes)
                val s = source
                ChangeLine(if (s == null) "De onde sai?" else "${book.sourceWords(s)}, $often") { step = SubStep.SOURCE }
                if (old != null) {
                    val next = moved ?: upcoming?.date
                    ChangeLine(if (repeat == Repeat.MONTHLY) "Dia ${(moved ?: old.date).dayOfMonth}" else "Próxima em ${next?.let(engine::dateText) ?: "?"}") { step = SubStep.DAY }
                    if (next != null) Hint((if (next < today) "Era ${engine.dateText(next)}" else "A próxima é em ${engine.dateText(next)}") + (engine.billedOn(s?.cardId, next)?.let { " e cai na fatura de ${engine.dateText(it)}" } ?: "") + ".")
                } else engine.billedOn(s?.cardId, today)?.let { Hint("Cobrada hoje, cai na fatura de ${engine.dateText(it)}.") }
                ErrorText(error)
                Keypad({ key -> error = null; value = typeKey(if (fresh && key != "⌫") 0 else value, key); fresh = false }, { value = 0 })
                if (old == null) Grid(listOf("Assinei hoje", "Cobra outro dia"), 2) { n, m -> Tile(n, m, faint = value == 0L) { if (ready()) { if (n == "Assinei hoje") store(today, true) else step = SubStep.DAY } } }
                else {
                    PrimaryButton("Salvar mudanças") { if (ready()) correct(old) }
                    if (upcoming != null) TextAction("Já cobrou, pular ou mudar só desta vez") { onClose(); nav.open(Panel.Happened(upcoming)) }
                    TextAction("Nome, categoria e até quando") { onClose(); nav.open(Panel.EditPlanned(old, old.kind, upcoming)) }
                    Hint("Tirar daqui não cancela a cobrança. Para parar de pagar, cancele em ${old.name}.")
                    TextAction("Tirar do app", color = MaterialTheme.colorScheme.error) { actions.replacePlanned(old, old.copy(archived = true)); onClose() }
                }
            }
        }
    }
    if (step == SubStep.DAY && repeat == Repeat.YEARLY) PickDate(moved ?: upcoming?.date?.let { maxOf(it, today) } ?: today, onClose = { if (step == SubStep.DAY) step = SubStep.MAIN }, first = today) { picked(it) }
}
