package com.invisia.financeiro.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import java.time.YearMonth

@Composable
internal fun Page(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) = LazyColumn(
    Modifier.fillMaxSize(), contentPadding = PaddingValues(start = GUTTER, end = GUTTER, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
)

/** Compras parceladas com parcela ainda por vir, da que acaba antes à que acaba depois. */
internal fun Engine.running(cardId: Long): List<Pair<Entry, List<Installment>>> {
    val open = oldBase(book.cards.first { it.id == cardId })
    return installmentsOf(cardId).filter { it.entry.installments > 1 && it.statement >= open }.groupBy { it.entry }.toList().sortedBy { (_, l) -> l.maxOf { it.statement } }
}

/** O que já está comprado em parcelas depois da fatura principal, somado pelo mês em que se paga. */
internal fun Engine.ahead(cards: List<Card>): List<Pair<YearMonth, Cents>> = cards.flatMap { c ->
    val main = mainStatement(c.id).month
    installmentsOf(c.id).filter { it.entry.installments > 1 && it.statement > main }.map { YearMonth.from(dueOf(c, it.statement)) to it.amount }
}.groupBy({ it.first }, { it.second }).toList().sortedBy { it.first }.map { (m, l) -> m to l.sum() }

@Composable
internal fun AheadBlock(ahead: List<Pair<YearMonth, Cents>>) = Block {
    SectionTitle("Já tem dono nos próximos meses")
    val top = ahead.maxOf { it.second }
    ahead.take(8).forEach { (m, v) ->
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(monthYear(m.atDay(1)), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Money(v, MaterialTheme.typography.titleSmall) }
            VSpace(4.dp)
            Meter(v.toFloat() / top, over = false)
        }
    }
    if (ahead.size > 8) Hint(if (ahead.size == 9) "E mais 1 mês." else "E mais ${ahead.size - 8} meses.")
}

/** As compras parceladas deste cartão que ainda têm parcela por vir. */
@Composable
internal fun RunningLines(engine: Engine, card: Card, nav: Nav) {
    engine.running(card.id).forEach { (e, left) ->
        val last = left.maxBy { it.statement }
        val title = engine.book.title(e)
        Line(title, subtitle = "${if (left.size == 1) "Falta 1" else "Faltam ${left.size}"} de ${e.installments}, até ${monthYear(engine.dueOf(card, last.statement))}", leading = { BankTile(title) }, onClick = { nav.openEntry(e) }) { Money(last.amount, MaterialTheme.typography.titleMedium) }
    }
    engine.oldExcess(card)?.let { ErrorText("As parcelas somam ${money(it.parts)}, mais que a fatura de ${money(it.total)}. Confira um dos dois.".glued()) }
}

/** "Guardado" quando tudo ali é reserva; se a pessoa só tirou uma conta do valor do dia, o nome diz isso. */
private fun apartName(list: List<Account>) = if (list.all { it.kind == AccountKind.RESERVE || it.kind == AccountKind.LOCKED }) "Guardado" else "Fora do valor do dia"

@Composable
fun AccountsScreen(engine: Engine, notes: Map<String, String>, nav: Nav) = Page {
    val book = engine.book
    val accounts = book.accounts.filter { !it.archived }
    val cards = book.cards.filter { !it.archived }
    val free = accounts.filter { it.countsAsFree }
    val apart = accounts.filter { !it.countsAsFree }
    // Sem o saldo, a soma dos lançamentos não é quanto a pessoa tem.
    val known = free.filter { !it.balancePending }
    val debt = cards.sumOf { engine.mainStatement(it.id).outstanding }
    val add = { nav.open(Panel.AddBank { made -> made.cardId?.let { nav.open(Screen.CardDetail(it)) } }) }
    @Composable fun row(a: Account, inside: Boolean) {
        val bank = book.bankOf(a.institutionId)
        val label = book.label(Source(accountId = a.id)).removeSuffix(" · conta")
        Go(
            label,
            subtitle = if (a.balancePending) "Falta o saldo" else listOfNotNull(bank?.takeIf { !label.contains(it, ignoreCase = true) }?.let { if (inside) it else "no $it" }, a.kind.label.takeIf { a.kind != AccountKind.EVERYDAY && !label.contains(it, ignoreCase = true) }).joinToString(", ").ifEmpty { null },
            tile = bank ?: a.name, value = if (a.balancePending) "?" else plainMoney(engine.balance(a.id)),
        ) { nav.open(Screen.AccountDetail(a.id)) }
    }
    item { TopBar("Contas", nav::back) }
    item {
        Column {
            // "Nas contas", e não "para gastar": a fatura ainda sai daqui, e ela vem logo embaixo.
            Summary(
                "Dinheiro nas contas", if (free.isNotEmpty() && known.isEmpty()) null else known.sumOf { engine.balance(it.id) }, "Falta o saldo",
                listOfNotNull(
                    if (cards.isEmpty()) null else (if (cards.size > 1) "Cartões" else "Cartão") to (if (debt > 0) seen("− ") else "") + plainMoney(debt),
                    apart.filter { !it.balancePending }.takeIf { it.isNotEmpty() }?.let { l -> apartName(l) to plainMoney(l.sumOf { engine.balance(it.id) }) },
                ),
            )
            if (accounts.isEmpty()) Hint("Diga onde está seu dinheiro para eu calcular o seu dia.", Modifier.padding(top = 8.dp))
            else if (free.any { it.balancePending }) Hint(if (known.isEmpty()) "Diga quanto tem na conta para eu calcular o seu dia." else "Sem contar as contas em que falta o saldo.", Modifier.padding(top = 8.dp))
        }
    }
    if (free.isNotEmpty()) item { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) { GroupLabel("Dinheiro"); Group { free.forEach { row(it, true) } } } }
    if (cards.isNotEmpty()) item {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            GroupLabel(if (cards.size > 1) "Cartões" else "Cartão")
            Group {
                cards.forEach { c ->
                    val s = engine.mainStatement(c.id)
                    val parts = engine.running(c.id).size
                    Go(
                        c.name, subtitle = listOfNotNull(if (s.status == StatementStatus.OVERDUE) "Venceu ${shortDate(s.due)}" else "Vence dia ${c.dueDay}", if (parts == 0) null else if (parts == 1) "1 compra parcelada" else "$parts compras parceladas").joinToString(", "),
                        tile = book.bankOf(c.institutionId) ?: c.name, value = (if (s.outstanding > 0) seen("− ") else "") + plainMoney(s.outstanding),
                        // Conta e cartão do mesmo banco têm o mesmo nome na tela: para quem ouve, o cartão diz que é cartão.
                        spoken = "Cartão ${c.name}",
                    ) { nav.open(Screen.CardDetail(c.id)) }
                }
            }
        }
    }
    if (apart.isNotEmpty()) item { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) { GroupLabel(apartName(apart), "Não entra no valor do dia"); Group { apart.forEach { row(it, false) } } } }
    item {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            GroupLabel("Todo mês")
            Group {
                val incomes = book.incomes
                val monthly = incomes.filter { it.repeat == Repeat.MONTHLY }
                val comes: Cents = monthly.sumOf { it.amount }
                Go(
                    "Renda", icon = LedgerIcons.Coin, value = if (comes > 0) seen("+ ") + plainMoney(comes) else null,
                    subtitle = incomes.mainIncome()?.let { "${it.name}, dia ${it.date.dayOfMonth}" + if (incomes.size > 1) " e mais ${incomes.size - 1}" else "" } ?: if (notes[NO_INCOME].orEmpty().isNotEmpty()) "Sem renda certa" else "Conte quanto entra",
                ) { nav.open(Screen.Income) }
                // Vazia, diz que está vazia: exemplos aqui pareciam contas que a pessoa já tem.
                val fixed = book.fixed
                val goes: Cents = fixed.sumOf { it.amount }
                Go(
                    "Contas fixas", icon = LedgerIcons.Calendar, value = if (goes > 0) seen("− ") + plainMoney(goes) else null,
                    subtitle = if (fixed.isEmpty()) "Nenhuma ainda" else fixed.take(3).joinToString { it.name } + if (fixed.size > 3) " e mais ${fixed.size - 3}" else "",
                ) { nav.open(Screen.Fixed) }
            }
        }
    }
    item { Group { Go("Adicionar conta ou cartão", icon = LedgerIcons.Plus, onClick = add) } }
    val archived = book.accounts.count { it.archived } + book.cards.count { it.archived }
    if (archived > 0) item { TextAction("Tirados do app ($archived)") { nav.open(Screen.Trash) } }
}

@Composable
fun AccountScreen(engine: Engine, id: Long, nav: Nav) {
    val book = engine.book
    val a = book.accounts.firstOrNull { it.id == id } ?: return
    val source = Source(accountId = id)
    val list = book.entries.filter { !it.deleted && (it.accountId == id || it.toAccountId == id) }.sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.id })
    Page {
        item { TopBar(a.name, nav::back) }
        item {
            Block {
                if (a.balancePending) Text("Falta o saldo", style = MaterialTheme.typography.displaySmall) else Money(engine.balance(id), MaterialTheme.typography.displayMedium)
                Hint(listOfNotNull(book.bankOf(a.institutionId)?.takeIf { it != a.name }, a.kind.label.takeIf { a.kind != AccountKind.EVERYDAY }, if (a.countsAsFree) "entra no valor do dia" else "fora do valor do dia").joinToString(" · ").replaceFirstChar { it.uppercase() })
                a.checkedOn?.let { Hint("Conferida em ${shortDate(it)}.") }
                VSpace(12.dp)
                PrimaryButton(if (a.balancePending) "Dizer o saldo" else "Corrigir saldo") { nav.open(Panel.Check(source)) }
                VSpace(8.dp)
                SoftButton("Guardar ou mover", Modifier.fillMaxWidth()) { nav.open(Panel.Add(Draft(Verb.MOVED, source = source))) }
            }
        }
        item {
            Block {
                ChangeLine("Trocar nome") { nav.open(Panel.Tweak(source, Panel.Tweak.What.NAME)) }
                ChangeLine("Banco, tipo e valor do dia") { nav.open(Panel.EditAccount(a)) }
                TextAction("Tirar do app") { nav.open(Panel.Archive(source)) }
            }
        }
        val later = list.filter { it.date > engine.today }
        if (later.isNotEmpty()) item { Block { SectionTitle("Marcado para depois"); later.forEach { EntryLine(engine, it, showDate = true) { nav.openEntry(it) } } } }
        val past = list - later.toSet()
        if (past.isNotEmpty()) item { Block { SectionTitle("Extrato"); past.take(60).forEach { EntryLine(engine, it, showDate = true) { nav.openEntry(it) } } } }
    }
}

@Composable
fun CardScreen(engine: Engine, id: Long, nav: Nav) {
    val book = engine.book
    val card = book.cards.firstOrNull { it.id == id } ?: return
    val source = Source(cardId = id)
    val main = engine.mainStatement(id).month
    var month by remember(id) { mutableStateOf(main) }
    val s = engine.statement(id, month)
    Page {
        item { TopBar("Cartão ${card.name}", nav::back) }
        item {
            Block {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconAction(LedgerIcons.Previous, "Fatura anterior") { month = month.minusMonths(1) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text("Fatura de ${engine.dateText(s.due)}", style = MaterialTheme.typography.titleLarge); StatementTag(s.status) }
                    IconAction(LedgerIcons.Next, "Próxima fatura") { month = month.plusMonths(1) }
                }
                VSpace(8.dp)
                Money(s.outstanding, MaterialTheme.typography.displayMedium)
                listOfNotNull(if (s.paid > 0) "Já pago ${money(s.paid)}" else null, if (s.carried < 0) "Crédito da anterior ${money(-s.carried)}" else null).takeIf { it.isNotEmpty() }?.let { Hint(it.joinToString(" · ")) }
                card.checkedOn?.let { day -> if (card.checkedMonth == month) Hint("Conferida em ${shortDate(day)}.") }
                VSpace(12.dp)
                if (s.outstanding > 0) { PrimaryButton("Paguei") { nav.open(Panel.Pay(id, month)) }; VSpace(8.dp) }
                SoftButton("Corrigir valor", Modifier.fillMaxWidth()) { nav.open(Panel.Check(source, month)) }
            }
        }
        item {
            Block {
                val tweak = { what: Panel.Tweak.What -> nav.open(Panel.Tweak(source, what)) }
                ChangeLine("Vence dia ${card.dueDay}") { tweak(Panel.Tweak.What.DUE) }
                ChangeLine("Fecha dia ${card.closingDay}") { tweak(Panel.Tweak.What.CLOSING) }
                ChangeLine(card.payFromAccountId?.let { "Pago por ${book.accountName(it)}" } ?: "Pago por nenhuma conta") { tweak(Panel.Tweak.What.PAYER) }
                ChangeLine(if (card.limit <= 0) "Sem limite anotado" else engine.availableLimit(id).let { if (it < 0) "Passou do limite em ${money(-it)}" else "Limite livre ${money(it)}" }.glued()) { tweak(Panel.Tweak.What.LIMIT) }
                ChangeLine("Trocar nome") { tweak(Panel.Tweak.What.NAME) }
                TextAction("Tirar do app") { nav.open(Panel.Archive(source)) }
            }
        }
        item {
            Block {
                SectionTitle("Parcelas")
                if (engine.running(id).isEmpty()) Hint("As que já estão na fatura não precisam entrar. Some as que ainda vêm, para o mês que vem não te pegar de surpresa.")
                RunningLines(engine, card, nav)
                VSpace(8.dp)
                SoftButton("Adicionar compra que já existia", Modifier.fillMaxWidth()) { nav.open(Panel.OldInstallments(card)) }
            }
        }
        val ahead = engine.ahead(listOf(card))
        if (ahead.isNotEmpty()) item { AheadBlock(ahead) }
        val parts = engine.installmentsOf(id).filter { it.statement == month }.map { SpendLine(it.entry, it.entry.date, it.amount, it.number) }
        val others = book.entries.filter { !it.deleted && it.cardId == id && it.kind != EntryKind.CARD_PURCHASE && (it.statement ?: engine.statementMonthFor(card, it.date).plusMonths(it.statementShift.toLong())) == month }.map { SpendLine(it, it.date, it.amount) }
        val lines = (parts + others).sortedByDescending { it.date }
        if (lines.isNotEmpty()) item { Block { SectionTitle("Nesta fatura"); lines.forEach { l -> EntryLine(engine, l.entry, showDate = true, line = l) { nav.openEntry(l.entry) } } } }
    }
}

@Composable
internal fun BankPicker(book: Book, bank: String, onChange: (String) -> Unit) {
    val mine = book.institutions.map { it.name }
    val names = (mine + commonBanks).distinctBy { it.lowercase() }
    var typing by remember { mutableStateOf(bank.isNotEmpty() && bank !in names) }
    ChipRow { names.forEach { n -> Chip(n, n == bank && !typing) { typing = false; onChange(if (bank == n) "" else n) } }; Chip("Outro", typing) { typing = true; onChange("") } }
    if (typing) Field(bank, onChange, "Nome do banco", Modifier.padding(horizontal = GUTTER))
}

// -------------------------------------------------------------------- conferir

@Composable
fun CheckPanel(engine: Engine, panel: Panel.Check, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val book = engine.book
    val source = panel.source
    val account = book.accounts.firstOrNull { it.id == source.accountId }
    val card = book.cards.firstOrNull { it.id == source.cardId }
    var typed by remember { mutableStateOf<Cents?>(null) }
    val month = panel.month ?: card?.let { engine.openStatement(it.id).month }
    val pending = remember(engine) { engine.pendingOn(source).filter { o -> card == null || engine.statementMonthFor(card, o.date) == month } }
    // Só a pessoa sabe o que já saiu: nada vem marcado, nem o que passou da data.
    val marks = remember { mutableStateMapOf<Pair<Long, java.time.LocalDate>, Boolean>() }
    fun marked(o: Occurrence) = marks[o.planned.id to o.originalDate] ?: false
    // Fatura já paga no banco e não lançada aqui seria descontada duas vezes.
    val unpaid = remember(engine) { account?.let { engine.unpaidFrom(it.id) }.orEmpty() }
    val paidMarks = remember { mutableStateMapOf<Pair<Long, YearMonth>, Boolean>() }
    fun paid(s: Statement) = paidMarks[s.cardId to s.month] ?: false
    val settled = pending.filter(::marked).map { engine.realize(it) } + unpaid.filter(::paid).map {
        Entry(kind = EntryKind.STATEMENT_PAYMENT, amount = it.outstanding, date = minOf(it.due, engine.today), accountId = account!!.id, cardId = it.cardId, statement = it.month)
    }
    val after = engine.with(settled)
    val inApp = if (account != null) after.balance(account.id) else after.statement(card!!.id, month!!).let { it.total + it.carried - it.paid }
    val diff = typed?.let { it - inApp }

    var error by remember { mutableStateOf<String?>(null) }
    var shakes by remember { mutableIntStateOf(0) }
    var negative by remember { mutableStateOf(false) }
    val type = { key: String -> error = null; typed = typeKey(Math.abs(typed ?: 0), key).let { if (it == 0L && key == "⌫") null else if (negative) -it else it } }
    val pad = @Composable {
        BigValue(typed ?: if (account?.balancePending == true) 0 else inApp, typed != null, shakes)
        ErrorText(error)
        Keypad(type, { typed = null })
        if (account != null && account.kind != AccountKind.CASH) TextAction(if (negative) "Está no positivo" else "Está no negativo") { negative = !negative; typed = typed?.let { -it } }
    }
    val missing = { error = "Digite o valor"; shakes++ }

    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (account?.balancePending == true) {
            StepTitle("Quanto tem em ${account.name} agora?", null)
            Hint("O que o banco mostra, sem o cheque especial.")
            pad()
            val put = { v: Cents -> actions.change("${account.name}: ${money(v)}.", Change(accounts = listOf(engine.informBalance(account.id, v)))); onClose() }
            PrimaryButton("Pronto") { typed?.let(put) ?: missing() }
            if (typed == null) TextAction("Está zerada") { put(0) }
            return@Column
        }
        StepTitle(if (account?.kind == AccountKind.CASH) "Quanto tem na carteira agora?" else if (account != null) "Quanto o banco mostra agora?" else "Quanto o banco mostra na fatura?", null)
        if (card != null) Hint("A que vence ${engine.dateText(engine.dueOf(card, month!!))}. Só o que falta pagar.")
        if (pending.isNotEmpty() || unpaid.isNotEmpty()) {
            Text(if (account?.kind == AccountKind.CASH) "Isto já aconteceu?" else "O banco já movimentou?", style = MaterialTheme.typography.titleMedium)
            pending.forEach { o ->
                val flip = { marks[o.planned.id to o.originalDate] = !marked(o) }
                Line(o.planned.name, subtitle = "${money(o.amount)} · ${shortDate(o.date)}", onClick = flip) { Checkbox(marked(o), { flip() }) }
            }
            unpaid.forEach { s ->
                val flip = { paidMarks[s.cardId to s.month] = !paid(s) }
                Line("Fatura ${book.cardName(s.cardId)}", subtitle = "${money(s.outstanding)} · vence ${shortDate(s.due)}", onClick = flip) { Checkbox(paid(s), { flip() }) }
            }
        }
        pad()
        Hint(if (Eye.shut) "O saldo que está no app continua escondido." else if (diff == null) "No app: ${money(inApp)}" else if (diff == 0L) "Bateu. Tudo certo." else "No app: ${money(inApp)}. ${if (account?.kind == AccountKind.CASH) "Tem" else "O banco tem"} ${money(Math.abs(diff))} a ${if (diff < 0) "menos" else "mais"}.")

        /** Grava o acerto e o dia da conferência juntos: um Desfazer volta os dois. */
        fun adjust(entry: Entry?, message: String, drop: List<Entry> = emptyList()) {
            actions.change(message, if (account != null) Change(accounts = listOf(account.copy(checkedOn = engine.today)), add = settled + listOfNotNull(entry))
            else Change(cards = listOf(card!!.copy(checkedOn = engine.today, checkedMonth = month)), add = settled + listOfNotNull(entry), drop = drop))
            onClose()
        }
        PrimaryButton(if (diff == 0L) "Pronto" else if (account != null) "Corrigir saldo" else "Corrigir fatura") {
            if (diff == null) { missing(); return@PrimaryButton }
            if (diff == 0L) { adjust(null, "Conferido hoje."); return@PrimaryButton }
            if (account != null) {
                // Nada lançado ainda: foi o saldo inicial que saiu errado, não precisa de ajuste.
                val untouched = settled.isEmpty() && book.entries.none { !it.deleted && (it.accountId == account.id || it.toAccountId == account.id) }
                if (untouched) { actions.change("Saldo corrigido.", Change(accounts = listOf(engine.informBalance(account.id, typed!!)))); onClose() }
                else adjust(after.reconcileAccount(account.id, typed!!), "Saldo corrigido.")
            } else {
                // O mesmo vale para a fatura que só tem o que foi informado: troca o valor, sem ajuste.
                val old = book.entries.filter { !it.deleted && it.cardId == card!!.id && it.kind == EntryKind.CARD_OPENING && it.statement == month }
                val s = engine.statement(card!!.id, month!!)
                val untouched = settled.isEmpty() && s.paid == 0L && s.carried == 0L && s.total == old.sumOf { it.amount } && old.none { it.groupId != null }
                if (untouched) adjust(if (typed!! > 0) opening(engine, typed!!, month, card.id) else null, "Fatura corrigida.", old)
                else adjust(after.reconcileStatement(card.id, typed!!, month), "Fatura corrigida.")
            }
        }
        if (diff == null || diff == 0L) return@Column
        val spentMore = if (account != null) diff < 0 else diff > 0
        SoftButton(if (spentMore) "Lançar o que faltou" else "Lançar o que entrou", Modifier.fillMaxWidth()) {
            nav.open(Panel.Add(Draft(if (spentMore) Verb.SPENT else Verb.GOT, Math.abs(diff), source, refund = card != null && !spentMore, statement = month)))
        }
        if (account != null && diff > 0 && account.kind != AccountKind.EVERYDAY && account.kind != AccountKind.CASH)
            SoftButton("Foi rendimento", Modifier.fillMaxWidth()) { adjust(after.reconcileAccount(account.id, typed!!)?.copy(description = "Rendimento"), "Rendimento somado.") }
        if (card != null && diff > 0) SoftButton("Foram juros ou tarifa", Modifier.fillMaxWidth()) {
            adjust(Entry(kind = EntryKind.CARD_PURCHASE, amount = diff, date = engine.today, cardId = card.id, statement = month, description = "Juros do cartão", outsideDay = true, categoryId = book.categories.firstOrNull { it.name.startsWith("Contas") && !it.archived }?.id), "Juros lançados.")
        }
    }
}

@Composable
fun PayPanel(engine: Engine, panel: Panel.Pay, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val book = engine.book
    val s = engine.statement(panel.cardId, panel.month)
    val card = book.cards.first { it.id == panel.cardId }
    var more by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf<Cents?>(s.outstanding) }
    var payer by remember { mutableStateOf(card.payFromAccountId ?: engine.mainAccount()?.id) }
    var date by remember { mutableStateOf(engine.today) }
    var pick by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var asked by remember { mutableStateOf<Asked?>(null) }
    asked?.let { a ->
        QuestionView(engine, a, { asked = null }) { yes -> actions.add(engine.answer(a.entry, a.question!!, yes)); onClose() }
        return
    }
    fun payment(from: Long?) = Entry(kind = EntryKind.STATEMENT_PAYMENT, amount = amount ?: 0, date = date, accountId = from, cardId = card.id, statement = panel.month)
    fun pay(from: Long?) {
        val entry = payment(from)
        error = entry.problem()
        if (error != null) return
        val q = engine.question(entry)
        if (q != null) asked = Asked(entry, q, listOf(q), false) else { actions.add(listOf(entry)); onClose() }
    }
    val accounts = book.accounts.filter { !it.archived }.sortedByDescending { it.id == payer }
    if (!more) {
        Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StepTitle("Pagou com qual conta?", null)
            Hint("${money(s.outstanding)}, a fatura inteira, hoje. Tocar na conta já salva.")
            Column(Modifier.fillMaxWidth()) { accounts.forEach { a -> AccountPick(engine, a) { pay(a.id) }; ErrorText(remember(engine, a.id) { lackOf(engine, payment(a.id)) }?.text) } }
            ErrorText(error)
            if (accounts.isEmpty()) SoftButton("Adicionar conta") { nav.open(Panel.AddBank(Panel.AddBank.Part.ACCOUNT)) }
            SoftButton("Outro valor ou outro dia", Modifier.fillMaxWidth()) { more = true }
        }
        return
    }
    Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Pagar ${card.name}, vence ${shortDate(s.due)}", Modifier.padding(horizontal = GUTTER), style = MaterialTheme.typography.headlineSmall)
        if (!partial) Money(s.outstanding, MaterialTheme.typography.displaySmall, Modifier.padding(horizontal = GUTTER))
        ChipRow { Chip("Tudo", !partial) { partial = false; amount = s.outstanding }; Chip("Outro valor", partial) { partial = true; amount = null } }
        if (partial) MoneyField(amount, { amount = it }, "Quanto pagou?", Modifier.padding(horizontal = GUTTER))
        Label("Com qual conta?")
        ChipRow { book.accounts.filter { !it.archived }.forEach { a -> Chip(book.label(Source(accountId = a.id)), payer == a.id) { payer = a.id } } }
        Column(Modifier.padding(horizontal = GUTTER), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BorderedRow(onClick = { pick = true }) { Text("Data", Modifier.weight(1f)); Text(dayLabel(date, engine.today), color = MaterialTheme.colorScheme.primary) }
            if (s.status == StatementStatus.OPEN) Hint("Esta fatura ainda está aberta. O que você pagar agora já abate, e compras novas continuam entrando.")
            val extra = (amount ?: 0) - s.outstanding
            if (extra > 0) Hint("Passou ${money(extra)}. Vira crédito na próxima fatura.")
            ErrorText(error ?: remember(engine, amount, date, payer) { lackOf(engine, payment(payer)) }?.text)
            PrimaryButton("Paguei") { pay(payer) }
        }
    }
    if (pick) PickDate(date, onClose = { pick = false }) { date = it; pick = false }
}

// -------------------------------------------------------------------- arquivar e excluir

private fun Book.plannedOn(card: Card) = planned.filter { !it.archived && it.cardId == card.id }
private fun Book.plannedOn(account: Account) = planned.filter { !it.archived && (it.accountId == account.id || it.toAccountId == account.id) }

/** Tira o cartão, e o que cobrava nele para junto. */
internal fun Book.without(card: Card) = Change(cards = listOf(card.copy(archived = true)), planned = plannedOn(card).map { it.copy(archived = true) })

/** Tira a conta. Quem apontava para ela passa para [to]; sem outra, fica sem conta e segue contando no valor do dia. */
internal fun Book.without(account: Account, to: Long?) = Change(
    listOf(account.copy(archived = true)), cards.filter { !it.archived && it.payFromAccountId == account.id }.map { it.copy(payFromAccountId = to) },
    plannedOn(account).map { p -> if (p.kind == PlannedKind.TRANSFER) p.copy(archived = true) else p.copy(accountId = to) },
)

/** Tirar é arquivar: some das contas e do valor do dia, e o histórico fica. */
@Composable
fun ArchivePanel(engine: Engine, source: Source, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val book = engine.book
    val card = book.cards.firstOrNull { it.id == source.cardId }
    val account = book.accounts.firstOrNull { it.id == source.accountId }
    val name = card?.name ?: account?.name ?: return
    val planned = if (card != null) book.plannedOn(card) else book.plannedOn(account!!)
    fun out(change: Change) { actions.change("$name saiu do app.", change); nav.back(); onClose() }
    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StepTitle("Tirar $name?", null)
        if (card != null) {
            val owed = engine.statements(card.id).sumOf { it.outstanding }
            Hint("O valor de hoje passa a ignorar este cartão${if (owed > 0) ", até os ${money(owed)} que faltam pagar nele" else ""}. O histórico continua.")
            if (planned.isNotEmpty()) Hint("Param junto: ${planned.joinToString { it.name }}.")
            PrimaryButton("Tirar do app") { out(book.without(card)) }
            return@Column
        }
        val balance = engine.balance(account!!.id)
        val others = book.accounts.filter { !it.archived && it.id != account.id }
        val paid = book.cards.filter { !it.archived && it.payFromAccountId == account.id }
        fun moved(to: Long?) = book.without(account, to)
        if (book.entries.any { !it.deleted && it.date > engine.today && (it.accountId == account.id || it.toAccountId == account.id) }) {
            Hint("Tem lançamento marcado para depois nesta conta. Apague ou troque a conta dele antes.")
            return@Column
        }
        Hint("O valor de hoje passa a ignorar ${if (balance != 0L) "os ${money(balance)} desta conta" else "esta conta"}. O histórico continua.")
        if (balance > 0 && others.isNotEmpty()) SoftButton("Mover o dinheiro antes", Modifier.fillMaxWidth()) { nav.open(Panel.Add(Draft(Verb.MOVED, balance, source))) }
        val stops = planned.filter { it.kind == PlannedKind.TRANSFER }
        if (stops.isNotEmpty()) Hint("Para junto: ${stops.joinToString { it.name }}.")
        val uses = paid.map { "Cartão ${it.name}" } + planned.filter { it !in stops }.map { it.name }
        if (uses.isEmpty() || others.isEmpty()) PrimaryButton("Tirar do app") { out(moved(null)) }
        else {
            Text("${uses.joinToString()} ${if (uses.size == 1) "usa" else "usam"} esta conta. Qual fica no lugar? Tocar já tira.".glued(), style = MaterialTheme.typography.titleMedium)
            Column(Modifier.fillMaxWidth()) { others.forEach { o -> AccountPick(engine, o) { out(moved(o.id)) } } }
        }
    }
}

/** Ajustes e faturas iniciais: só dá para ver e excluir. */
@Composable
fun RemovePanel(engine: Engine, entry: Entry, actions: Actions, onClose: () -> Unit) = Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(engine.book.title(entry), style = MaterialTheme.typography.headlineSmall)
    Money(entry.amount, MaterialTheme.typography.displaySmall)
    Hint(dayLabel(entry.date, engine.today))
    val mates = engine.book.entries.filter { !it.deleted && entry.groupId != null && it.groupId == entry.groupId && it.id != entry.id && it.kind != EntryKind.ADJUSTMENT }
    if (mates.isNotEmpty()) Hint("Sai junto: ${mates.joinToString { "${engine.book.title(it)}, ${money(it.amount)}" }}.")
    SoftButton("Excluir", Modifier.fillMaxWidth()) { actions.delete(entry); onClose() }
}

/** Trazer do lixo um gasto de conta já conferida: o saldo pode já estar certo sem ele. */
@Composable
fun RestorePanel(engine: Engine, entry: Entry, actions: Actions, onClose: () -> Unit) {
    val keep = remember { engine.keepBalances(entry, entry.copy(deleted = false)) }
    if (keep.isEmpty()) { LaunchedEffect(Unit) { actions.restore(entry.id); onClose() }; return }
    QuestionView(engine, Asked(entry, null, emptyList(), false, keep), onClose) { yes -> actions.restore(entry.id, if (yes) keep else emptyList()); onClose() }
}
