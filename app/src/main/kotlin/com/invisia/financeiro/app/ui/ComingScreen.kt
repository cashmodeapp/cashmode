package com.invisia.financeiro.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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

/** Uma linha do futuro: previsto, fatura ou lançamento agendado. */
private class Coming(val date: LocalDate, val occurrence: Occurrence? = null, val statement: Statement? = null, val entry: Entry? = null)

private val PlannedKind.done: String get() = when (this) { PlannedKind.INCOME -> "Recebi"; PlannedKind.EXPENSE -> "Paguei"; PlannedKind.TRANSFER -> "Guardei" }

@Composable
fun ComingScreen(engine: Engine, actions: Actions, nav: Nav) {
    var days by remember { mutableIntStateOf(30) }
    val today = engine.today
    val book = engine.book
    // A lista vai pelo menos até onde vai o resumo do topo.
    val end = remember(engine, days) { maxOf(today.plusDays(days.toLong()), engine.overview().freeDate) }
    val all = remember(engine, days) {
        engine.occurrences(end).map { Coming(it.date, occurrence = it) } +
            book.cards.filter { !it.archived }.flatMap { engine.statements(it.id) }.filter { it.outstanding > 0 && it.due <= end }.map { Coming(it.due, statement = it) } +
            book.entries.filter { !it.deleted && it.date > today && it.date <= end }.map { Coming(it.date, entry = it) }
    }
    val line = @Composable { c: Coming ->
        c.occurrence?.let { OccurrenceLine(engine, it, actions, nav) }
        c.statement?.let { s ->
            Line("Fatura ${book.cardName(s.cardId)}", subtitle = s.status.label, leading = { BankTile("Fatura") }, onClick = { nav.open(Screen.CardDetail(s.cardId)) }) {
                Money(s.outstanding, MaterialTheme.typography.titleMedium)
                if (s.status == StatementStatus.CLOSED || s.status == StatementStatus.OVERDUE) { HSpace(8.dp); SoftButton("Pagar") { nav.open(Panel.Pay(s.cardId, s.month)) } }
            }
        }
        c.entry?.let { e -> EntryLine(engine, e) { nav.openEntry(e) } }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = GUTTER, end = GUTTER, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TopBar("Vem aí", nav::back) { SoftButton("+ Previsto") { nav.open(Panel.EditPlanned()) } } }
        if (book.accounts.any { !it.archived }) item {
            val o = remember(engine) { engine.overview() }
            val p = o.parts
            Block {
                Text("Até ${shortDate(o.freeDate)}", style = MaterialTheme.typography.titleMedium)
                Sum("Entram, certo", p.income + maxOf(0, p.transfers) + maxOf(0, p.scheduled))
                // O que cai no cartão só sai da conta quando a fatura vencer: sem dizer isso, o "Saem" parece errado.
                val billed = engine.occurrences(o.freeDate).filter { it.planned.cardId != null && it.date >= today && engine.billedOn(it.planned.cardId, it.date)!! > o.freeDate }
                Sum(if (billed.isEmpty()) "Saem" else "Saem da conta", p.statements + p.fixed + maxOf(0, -p.transfers) + maxOf(0, -p.scheduled))
                if (billed.isNotEmpty()) {
                    Sum("Caem no cartão", billed.sumOf { it.amount })
                    Hint(billed.map { engine.billedOn(it.planned.cardId, it.date)!! }.distinct().sorted().map(engine::dateText).let { d -> if (d.size == 1) "Você paga na fatura de ${d.single()}." else "Você paga nas faturas de ${d.dropLast(1).joinToString()} e ${d.last()}." })
                }
            }
        }
        if (all.isEmpty()) item { Empty("Nada previsto. Conte o que entra e o que sai todo mês e eu separo o dinheiro antes de você gastar.", "+ Previsto") { nav.open(Panel.EditPlanned()) } }
        val late = all.filter { it.date < today }
        if (late.isNotEmpty()) item { Block { SectionTitle("Passou da data"); late.forEach { line(it) } } }
        all.filter { it.date >= today }.groupBy { it.date }.toList().sortedBy { it.first }.forEach { (date, list) ->
            item { Block { SectionTitle(dayLabel(date, today)); list.forEach { line(it) } } }
        }
        item { TextAction("Ver mais 30 dias") { days += 30 } }
    }
}

/** O que se repete, com a próxima data. Tocar abre as mesmas opções de Vem aí. */
@Composable
fun RepeatsScreen(engine: Engine, nav: Nav) = Page {
    val today = engine.today
    val next = engine.occurrences(today.plusDays(370)).groupBy { it.planned.id }
    val all = engine.book.planned.filter { !it.archived && it.repeat != Repeat.NONE }
    item { TopBar("Assinaturas e fixas", nav::back) }
    item { SoftButton("+ Previsto") { nav.open(Panel.EditPlanned()) } }
    if (all.isEmpty()) item { Empty("Nada se repete ainda. Conte uma assinatura ou conta fixa e eu separo o dinheiro antes.", "+ Previsto") { nav.open(Panel.EditPlanned()) } }
    listOf(PlannedKind.EXPENSE to "Saem", PlannedKind.TRANSFER to "Guardar", PlannedKind.INCOME to "Entram").forEach { (kind, title) ->
        val list = all.filter { it.kind == kind }.sortedBy { next[it.id]?.first()?.date }
        if (list.isNotEmpty()) item {
            Block {
                SectionTitle(title)
                list.forEach { p ->
                    val o = next[p.id]?.first()
                    Line(p.name, subtitle = listOfNotNull(p.repeat.label, o?.let { "${if (it.date < today) "era" else "próxima"} ${shortDate(it.date)}" } ?: "terminou", if (p.certain) null else "talvez").joinToString(" · "), onClick = { nav.open(if (o != null) Panel.Happened(o) else Panel.EditPlanned(p)) }) { Money(o?.amount ?: p.amount, MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

@Composable
internal fun OccurrenceLine(engine: Engine, o: Occurrence, actions: Actions, nav: Nav) {
    val p = o.planned
    val where = when {
        p.cardId != null -> engine.book.label(Source(cardId = p.cardId)) + (engine.billedOn(p.cardId, o.date)?.let { ", cai na fatura de ${engine.dateText(it)}" } ?: "")
        p.kind == PlannedKind.TRANSFER -> "Para ${engine.book.accountName(p.toAccountId)}"
        else -> (p.accountId ?: engine.mainAccount()?.id)?.let { engine.book.label(Source(accountId = it)) }
    }
    val tag = if (p.certain) null else "Talvez"
    Line(
        p.name, subtitle = listOfNotNull(money(o.amount), tag, if (o.date < engine.today) "era ${shortDate(o.date)}" else null, where).joinToString(" · "),
        leading = { BankTile(p.name) },
        onClick = { nav.open(Panel.Happened(o)) },
    ) {
        SoftButton(if (p.cardId != null) "Caiu na fatura" else if (engine.book.takesOut(p)) "Resgatei" else p.kind.done) {
            val entry = engine.realize(o)
            // Se a conta foi conferida depois da data prevista, o dinheiro pode já ter saído do saldo.
            if (engine.question(entry) == null) actions.add(listOf(entry)) else nav.open(Panel.Happened(o))
        }
    }
}

/** Veio menos que o previsto. Em salário que varia, o normal é ficar por isso. */
@Composable
internal fun RestView(engine: Engine, p: Planned, entry: Entry, actions: Actions, onClose: () -> Unit) {
    val missing = engine.missingFrom(entry)
    Text("Veio ${money(missing)} a menos. O resto ainda vem?".glued(), style = MaterialTheme.typography.headlineSmall)
    val done = { actions.add(listOf(entry)); onClose() }
    val more = {
        actions.add(listOf(entry), p.copy(id = 0, amount = missing, date = engine.today.plusDays(7), repeat = Repeat.NONE, until = null, name = "${p.name} (resto)"))
        onClose()
    }
    if (p.repeat == Repeat.NONE) { PrimaryButton("Ainda vem", onClick = more); SoftButton("Ficou por isso", Modifier.fillMaxWidth(), onClick = done) }
    else { PrimaryButton("Ficou por isso", onClick = done); SoftButton("Ainda vem", Modifier.fillMaxWidth(), onClick = more) }
}

/** Tudo o que dá para fazer com um previsto. */
@Composable
fun HappenedPanel(engine: Engine, o: Occurrence, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val p = o.planned
    var other by remember { mutableStateOf(false) }
    var empty by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf<Cents?>(o.amount) }
    var date by remember { mutableStateOf(minOf(o.date, engine.today)) }
    var pick by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf<Asked?>(null) }
    var rest by remember { mutableStateOf<Entry?>(null) }

    fun proceed(entry: Entry, done: List<Question>) {
        val q = engine.question(entry, done)
        when {
            q != null -> asked = Asked(entry, q, done + q, false)
            engine.missingFrom(entry) > 0 -> { asked = null; rest = entry }
            else -> { actions.add(listOf(entry)); onClose() }
        }
    }
    val current = asked
    val partial = rest
    if (current != null) {
        QuestionView(engine, current, { asked = null }) { yes ->
            val answer = engine.answer(current.entry, current.question!!, yes)
            if (answer.size > 1) { actions.add(answer); onClose() } else proceed(answer.single(), current.asked)
        }
        return
    }
    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (partial != null) {
            RestView(engine, p, partial, actions, onClose)
            return@Column
        }
        Text(p.name, style = MaterialTheme.typography.headlineSmall)
        Hint("${dayLabel(o.date, engine.today)} · ${p.repeat.label}${if (p.certain) "" else " · Talvez"}")
        Money(o.amount, MaterialTheme.typography.displaySmall)
        val verb = if (p.cardId != null) "Caiu na fatura" else if (engine.book.takesOut(p)) "Resgatei" else p.kind.done
        if (other) {
            MoneyField(amount, { amount = it }, "Valor de verdade")
            BorderedRow(onClick = { pick = true }) { Text("Data", Modifier.weight(1f)); Text(dayLabel(date, engine.today), color = MaterialTheme.colorScheme.primary) }
            ErrorText(if (empty) "Informe o valor" else null)
            PrimaryButton(verb) { empty = (amount ?: 0) <= 0; amount?.takeIf { it > 0 }?.let { proceed(engine.realize(o, it, date), listOf()) } }
        } else {
            PrimaryButton(verb) { proceed(engine.realize(o), emptyList()) }
            SoftButton("Outro valor ou outra data", Modifier.fillMaxWidth()) { other = true }
            if (p.repeat != Repeat.NONE) TextAction("Mudar só desta vez") { onClose(); nav.open(Panel.ChangeOnce(o)) }
            else if (p.kind == PlannedKind.INCOME) TextAction("Ainda não veio: mudar a data") { onClose(); nav.open(Panel.ChangeOnce(o)) }
            TextAction(if (p.repeat == Repeat.NONE) "Não vai acontecer" else "Pular desta vez") {
                actions.changeOnce(PlannedOverride(p.id, o.originalDate, skipped = true), engine.book.overrides.firstOrNull { it.plannedId == p.id && it.date == o.originalDate }, "Pulado."); onClose()
            }
            TextAction(if (p.repeat == Repeat.NONE) "Editar" else "Mudar daqui para a frente") { onClose(); nav.open(Panel.EditPlanned(p, p.kind, o)) }
            if (p.repeat != Repeat.NONE) TextAction("Encerrar", color = MaterialTheme.colorScheme.error) { actions.replacePlanned(p, p.copy(archived = true)); onClose() }
        }
    }
    if (pick) PickDate(date, onClose = { pick = false }, last = engine.today) { date = it; pick = false }
}

@Composable
fun ChangeOncePanel(engine: Engine, o: Occurrence, actions: Actions, onClose: () -> Unit) {
    var amount by remember { mutableStateOf<Cents?>(o.amount) }
    var date by remember { mutableStateOf(maxOf(o.date, engine.today)) }
    var empty by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("${o.planned.name}, só desta vez", style = MaterialTheme.typography.headlineSmall)
        MoneyField(amount, { amount = it }, "Valor")
        BorderedRow(onClick = { pick = true }) { Text("Data", Modifier.weight(1f)); Text(dayLabel(date, engine.today), color = MaterialTheme.colorScheme.primary) }
        ErrorText(if (empty) "Informe o valor" else null)
        PrimaryButton("Salvar") {
            val value = amount?.takeIf { it > 0 } ?: run { empty = true; return@PrimaryButton }
            val before = engine.book.overrides.firstOrNull { it.plannedId == o.planned.id && it.date == o.originalDate }
            actions.changeOnce(PlannedOverride(o.planned.id, o.originalDate, value, date), before, "Mudou só desta vez."); onClose()
        }
    }
    if (pick) PickDate(date, onClose = { pick = false }, first = engine.today) { date = it; pick = false }
}
