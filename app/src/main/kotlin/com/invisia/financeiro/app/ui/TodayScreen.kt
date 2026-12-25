package com.invisia.financeiro.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Um aviso da tela inicial. [key] serve para dispensar até amanhã; nulo não se dispensa. */
internal class Warning(val key: String?, val text: String, val action: String? = null, val run: () -> Unit = {}, val other: String? = null, val runOther: () -> Unit = {})

/** A tela inicial. Os números vêm do motor; aqui só se decide o que ela diz e o que vai por baixo. */
@Composable
fun TodayScreen(engine: Engine, notes: Map<String, String>, actions: Actions, nav: Nav) {
    val o = remember(engine) { engine.overview() }
    val shut = Eye.shut
    val real = remember(engine, shut) { headlineOf(engine, o) }
    // Quem ainda não disse o saldo não tem valor para esconder: a pergunta continua.
    val head = if (shut && real.ask == null) HiddenHead else real
    // As linhas carregam frases prontas com valor ("hoje conta R$ ..."): fechou ou abriu o olho, são escritas de novo.
    val pages = remember(engine, shut) { LinePages(engine, o) }
    LitHome(engine, head, if (head.hidden) emptyList() else noticesOf(engine, o, notes, actions, nav), pages, actions, nav)
}

/** O que está abaixo do valor do dia e pede resposta. A tela inicial mostra o primeiro; os outros ficam a um toque. */
internal fun noticesOf(engine: Engine, o: Overview, notes: Map<String, String>, actions: Actions, nav: Nav): List<Warning> {
    val book = engine.book
    val list = mutableListOf<Warning>()
    unusualOf(engine, o)?.let { e -> list += Warning("incomum-${e.id}", "Foi um gasto fora do comum? Então ${book.title(e)}, ${money(e.amount)}, sai do valor de hoje.", "Foi fora do comum", { actions.update(e.copy(outsideDay = true)) }) }
    list += warningsOf(engine, o, notes, actions, nav)
    yesterdayOf(engine, notes, actions, nav)?.let { list += it }
    val setup = setupItems(engine, notes, actions, nav)
    if (setup.isNotEmpty()) list += Warning("falta", "Falta contar: ${setup.joinToString(", ") { it.text.lowercase() }}.", "Completar", { nav.open(Panel.Setup) })
    return list.filter { it.key == null || notes["dispensado-${it.key}"] != engine.today.toString() }
}

@Composable
internal fun NoticesPanel(engine: Engine, notes: Map<String, String>, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val o = remember(engine) { engine.overview() }
    val all = noticesOf(engine, o, notes, actions, nav)
    LaunchedEffect(all.isEmpty()) { if (all.isEmpty()) onClose() }
    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Avisos", style = MaterialTheme.typography.headlineSmall)
        all.forEach { WarningCard(it, engine.today, actions, onClose) }
    }
}

/** O que ainda falta contar para o valor ficar certo, com a saída "não preciso". */
@Composable
internal fun SetupPanel(engine: Engine, notes: Map<String, String>, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val setup = setupItems(engine, notes, actions, nav)
    LaunchedEffect(setup.isEmpty()) { if (setup.isEmpty()) onClose() }
    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 24.dp)) {
        Text("Deixe o número mais certo", style = MaterialTheme.typography.headlineSmall)
        setup.forEach { s ->
            // Em tela estreita ou com letra grande, o nome inteiro em cima e os dois botões embaixo: ao lado, "Contas que vêm todo mês" saía cortado.
            if (narrow()) Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(s.text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) { TextAction("Não preciso", color = MaterialTheme.colorScheme.onSurfaceVariant, onClick = s.runOther); SoftButton("Fazer", onClick = s.run) }
            } else Line(s.text) { TextAction("Não preciso", color = MaterialTheme.colorScheme.onSurfaceVariant, onClick = s.runOther); SoftButton("Fazer", onClick = s.run) }
        }
    }
}

/** Ajuste e fatura inicial não têm o que editar no painel: abrem só para excluir, pelo extrato. */
fun Nav.openEntry(entry: Entry) { if (entry.kind != EntryKind.ADJUSTMENT && entry.kind != EntryKind.CARD_OPENING) open(Panel.Add(Draft(editing = entry))) else open(Panel.Remove(entry)) }

@Composable
internal fun Leftover(o: Overview) {
    var open by remember { mutableStateOf(false) }
    Block(onClick = { open = !open }) {
        Text("Depois de pagar tudo até ${shortDate(o.leftoverDate)}" + seen(if (o.leftover < 0) ", faltam" else ", sobra"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Money(Math.abs(o.leftover), MaterialTheme.typography.displaySmall, color = if (o.leftover < 0) MaterialTheme.colorScheme.error else Ledger.colors.money)
        if (o.leftoverIncome > 0) Hint("Já conta ${money(o.leftoverIncome)} que entram até lá.")
        if (o.leftoverOptimistic > o.leftover) Hint("Se vier o incerto: ${money(o.leftoverOptimistic)}")
        if (open) Hint("Conta o que você tem e o que entra certo, menos faturas e contas fixas. Não desconta os gastos do dia a dia que você ainda vai fazer.", Modifier.padding(top = 8.dp))
    }
}

@Composable
internal fun StatementTag(status: StatementStatus) {
    val scheme = MaterialTheme.colorScheme
    when (status) {
        StatementStatus.OVERDUE -> Tag(status.label, scheme.error, scheme.onError)
        StatementStatus.PAID -> Tag(status.label, scheme.primaryContainer, scheme.onPrimaryContainer)
        else -> Tag(status.label)
    }
}

@Composable
internal fun EntryLine(engine: Engine, entry: Entry, showDate: Boolean = false, line: SpendLine? = null, onClick: () -> Unit) {
    val book = engine.book
    val gain = entry.kind == EntryKind.INCOME || entry.kind == EntryKind.ACCOUNT_REFUND || entry.kind == EntryKind.CARD_REFUND || entry.kind == EntryKind.ADJUSTMENT && entry.cardId == null && entry.amount > 0
    val part = if (entry.installments > 1) "${line?.number ?: entry.firstInstallment}/${entry.installments}" else null
    val where = when (entry.kind) {
        EntryKind.TRANSFER -> if (entry.description.isBlank()) "Entre contas" else "${book.accountName(entry.accountId)} → ${book.accountName(entry.toAccountId)}"
        EntryKind.STATEMENT_PAYMENT -> "Pago com ${book.accountName(entry.accountId)}"
        else -> book.label(Source(entry.accountId, entry.cardId))
    }
    val category = book.category(entry.categoryId)?.name?.takeIf { it != book.title(entry) }
    Line(
        book.title(entry), subtitle = listOfNotNull(if (showDate) dayLabel(entry.date, engine.today) else null, category, where, part, if (entry.date > engine.today) "Agendado" else null).joinToString(" · "),
        leading = { BankTile(book.title(entry)) }, onClick = onClick,
    ) { Money(Math.abs(line?.amount ?: entry.amount), MaterialTheme.typography.titleMedium, prefix = if (gain) "+ " else "") }
}

// -------------------------------------------------------------------- avisos

internal fun warningsOf(engine: Engine, o: Overview, notes: Map<String, String>, actions: Actions, nav: Nav): List<Warning> {
    val book = engine.book
    val today = engine.today
    val list = mutableListOf<Warning>()
    val statements = book.cards.filter { !it.archived }.flatMap { engine.statements(it.id) }.filter { it.outstanding > 0 }
    statements.filter { it.status == StatementStatus.OVERDUE }.forEach { s ->
        list += Warning(
            null, "A fatura do ${book.cardName(s.cardId)} venceu em ${shortDate(s.due)}. Faltam ${money(s.outstanding)}.", "Pagar", { nav.open(Panel.Pay(s.cardId, s.month)) },
            "Foi para a próxima fatura", { actions.addLinked(engine.rollOver(s.cardId, s.month), "Passei ${money(s.outstanding)} para a fatura que vence ${shortDate(engine.openStatement(s.cardId).due)}. Os juros entram quando você conferir essa fatura.") },
        )
    }
    val short = o.shortfall
    if (short != null && o.dayBudget > 0) list += Warning(null, "A partir de ${shortDate(short.date)} falta dinheiro. No pior dia, ${money(short.missing)}.", "Ver o que vem aí", { nav.go(Tab.COMING) })
    val active = book.accounts.filter { !it.archived && !it.balancePending }
    active.filter { !it.balancePending && engine.balance(it.id) < 0 }.forEach { a ->
        list += Warning("negativo-${a.id}", "${a.name} está ${money(-engine.balance(a.id))} no negativo. Pode estar cobrando juros.", "Mover dinheiro", { nav.open(Panel.Add(Draft(Verb.MOVED, -engine.balance(a.id), toAccountId = a.id))) })
    }
    // As faturas da mesma conta pagadora somam: cada uma sozinha pode caber, juntas não.
    if (active.size > 1) active.forEach { payer ->
        val due = engine.unpaidFrom(payer.id)
        if (due.isEmpty()) return@forEach
        val total = due.sumOf { it.outstanding }
        val missing = total - maxOf(0, engine.balance(payer.id))
        val first = due.minOf { it.due }
        if (missing > 0) list += Warning(
            "curta-${payer.id}-$first",
            "${if (due.size == 1) "A fatura" else "As ${due.size} faturas"} de ${money(total)} ${if (due.size == 1) "sai" else "saem"} de ${payer.name}, que tem ${money(engine.balance(payer.id))}. Faltam ${money(missing)} lá até ${shortDate(maxOf(first, today))}.",
            "Mover", { nav.open(Panel.Add(Draft(Verb.MOVED, missing, toAccountId = payer.id))) },
        )
    }
    o.late.filter { it.planned.kind == PlannedKind.INCOME && it.planned.certain }.take(1).forEach { l ->
        list += Warning("atraso-${l.planned.id}-${l.originalDate}", "${l.planned.name} era para ${shortDate(l.date)}. O valor de hoje está sem ${money(l.amount)}. Já caiu?", "Caiu", { nav.open(Panel.Happened(l)) }, "Ainda não: mudar a data", { nav.open(Panel.ChangeOnce(l)) })
    }
    statements.filter { it.due == today && it.status != StatementStatus.OVERDUE }.forEach { s -> list += Warning("vence-${s.cardId}-${s.month}", "A fatura do ${book.cardName(s.cardId)} vence hoje: ${money(s.outstanding)}.", "Pagar", { nav.open(Panel.Pay(s.cardId, s.month)) }) }
    val asked = o.late.filter { it.planned.kind == PlannedKind.INCOME && it.planned.certain }.take(1)
    val open = engine.occurrences(today).filter { (it.planned.certain || it.date < today) && it !in asked }
    open.singleOrNull()?.let { l -> list += Warning("aconteceu-${l.planned.id}-${l.originalDate}", "${l.planned.name}, ${money(l.amount)}, era para ${if (l.date == today) "hoje" else shortDate(l.date)}. Aconteceu?", "Responder", { nav.open(Panel.Happened(l)) }) }
    if (open.size > 1) list += Warning("aconteceram-${open.size}", "${open.size} previstos chegaram na data. Aconteceram?", "Responder", { nav.go(Tab.COMING) })
    val lastNote = maxOf(book.entries.filter { !it.deleted && it.date <= today }.maxOfOrNull { it.date } ?: today, noteDate(notes["sem_gasto"]) ?: LocalDate.MIN)
    val days = ChronoUnit.DAYS.between(lastNote, today)
    if (days >= 4) list += Warning("parado", "Faz $days dias que você não anota nada.", "Conferir saldo", { engine.mainAccount()?.let { nav.open(Panel.Check(Source(accountId = it.id))) } }, "Não gastei", { actions.note("sem_gasto", today.toString()) })
    val backup = noteDate(notes["ultima_copia"])
    if (book.entries.size > COPY_ENTRIES && (backup == null || backup < today.minusDays(COPY_DAYS))) list += Warning("copia", "Só este celular tem seus dados.", "Salvar cópia", { nav.open(Screen.Settings) })
    return list.filter { it.key == null || notes["dispensado-${it.key}"] != today.toString() }
}

@Composable
private fun WarningCard(w: Warning, today: LocalDate, actions: Actions, leave: () -> Unit) = Block(padding = PaddingValues(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp), alert = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(w.text.glued(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        w.key?.let { key -> IconAction(LedgerIcons.Close, "Dispensar até amanhã", tint = MaterialTheme.colorScheme.onSurfaceVariant) { actions.note("dispensado-$key", today.toString()) } }
    }
    Row { w.action?.let { TextAction(it) { leave(); w.run() } }; w.other?.let { TextAction(it, color = MaterialTheme.colorScheme.onSurfaceVariant) { leave(); w.runOther() } } }
}

internal fun setupItems(engine: Engine, notes: Map<String, String>, actions: Actions, nav: Nav): List<Warning> {
    val book = engine.book
    if (book.accounts.none { !it.archived }) return emptyList()
    fun item(key: String, text: String, done: Boolean, run: () -> Unit) = if (done || notes["nao-$key"].orEmpty().isNotEmpty()) null else Warning(key, text, "Fazer", run, "Não preciso") { actions.note("nao-$key", "1") }
    // Pulada na primeira vez: só some quando for respondida, mesmo que outra resposta pareça cobrir.
    fun skipped(at: Topic) = notes[at.skip].orEmpty().isNotEmpty()
    return listOfNotNull(
        item("receita", "Quando entra dinheiro", book.planned.any { it.kind == PlannedKind.INCOME && !it.archived }) { nav.open(Panel.Fixed(SALARY, income = true)) },
        item("cartao", "Cartão de crédito", book.cards.isNotEmpty()) { nav.open(Panel.AddBank(Panel.AddBank.Part.CARD)) },
        item("fixos", "Contas que vêm todo mês", if (skipped(Topic.FIXED)) book.fixed.isNotEmpty() else book.planned.any { it.kind == PlannedKind.EXPENSE && !it.archived }) { nav.open(Screen.Fixed) },
        item("assinaturas", "Assinaturas", !skipped(Topic.SUBS) || book.planned.any { book.isSubscription(it) }) { nav.open(Screen.Subscriptions) },
        item("guardado", "Dinheiro guardado", book.accounts.any { !it.countsAsFree }) { nav.open(Panel.EditAccount(kind = AccountKind.RESERVE)) },
    ).take(3)
}

// -------------------------------------------------------------------- de onde vem esse número

@Composable
internal fun Sum(label: String, value: Cents, strong: Boolean = false) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    HSpace(8.dp)
    Text(money(value), style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, color = Ledger.colors.money)
}
