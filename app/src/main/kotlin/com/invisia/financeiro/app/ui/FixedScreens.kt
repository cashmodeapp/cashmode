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
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private const val OTHER_BILL = "Outra conta"
internal val fixedBills = listOf("Aluguel", "Condomínio", "Luz", "Água", "Internet", "Celular", "Escola", "Plano de saúde", "Academia", "Pensão", "Empréstimo", "Financiamento", "Carnê", OTHER_BILL)
/** As que têm fim: perguntam quantas faltam e param sozinhas. */
internal val loans = setOf("Empréstimo", "Financiamento", "Carnê")

/** As contas que saem todo mês. As assinaturas têm a tela delas. */
internal val Book.fixed get() = planned.filter { !it.archived && it.kind == PlannedKind.EXPENSE && it.repeat == Repeat.MONTHLY && !isSubscription(it) }

/** Quantas ainda faltam de uma conta com fim, contando a próxima. */
internal fun billsLeft(p: Planned, next: LocalDate): Int? = p.until?.let { ChronoUnit.MONTHS.between(YearMonth.from(next), YearMonth.from(it)).toInt() + 1 }

/** A conta fixa pronta para gravar: a primeira em [first], e a última depois de [left] pagamentos. */
internal fun Engine.fixedBill(name: String, value: Cents, first: LocalDate, left: Int?): Planned {
    fun category(start: String) = book.categories.firstOrNull { !it.archived && !it.income && it.name.startsWith(start) }?.id
    return Planned(
        0, PlannedKind.EXPENSE, name.trim().ifEmpty { "Conta" }, value, first, Repeat.MONTHLY, left?.let { first.plusMonths(it - 1L) }, accountId = mainAccount()?.id,
        categoryId = when (name) { "Aluguel", "Condomínio", "Luz", "Água", "Internet", "Celular" -> category("Contas"); "Escola" -> category("Estudo"); "Plano de saúde" -> category("Saúde"); else -> null },
    )
}

/** As contas fixas que ainda têm o que pagar, com a próxima. Um previsto anotado some da lista quando termina. */
internal fun Engine.bills(): List<Pair<Planned, Occurrence>> {
    val next = occurrences(today.plusDays(62)).groupBy { it.planned.id }
    return book.fixed.mapNotNull { p -> next[p.id]?.let { p to it.first() } }.sortedBy { it.second.date }
}

@Composable
internal fun BillLines(engine: Engine, live: List<Pair<Planned, Occurrence>>, nav: Nav) = live.forEach { (p, o) ->
    val left = billsLeft(p, o.originalDate)
    Line(
        p.name, subtitle = listOfNotNull("Dia ${p.date.dayOfMonth}", left?.let { if (it == 1) "falta 1" else "faltam $it" } ?: "todo mês", p.cardId?.let { "no crédito, ${engine.book.cardName(it)}" }).joinToString(", "),
        leading = { BankTile(p.name) }, onClick = { nav.open(Panel.Fixed(existing = p)) },
    ) { Money(o.amount, MaterialTheme.typography.titleMedium) }
}

/** O catálogo do que ainda falta contar. O que já é da pessoa está na lista de cima, onde se corrige. Empréstimo pode ter mais de um. */
@Composable
internal fun BillGrid(live: List<Pair<Planned, Occurrence>>, nav: Nav) = Grid(fixedBills.filter { n -> n in loans || live.none { it.first.name.equals(n, ignoreCase = true) } }, 3) { n, m -> Tile(n, m) { nav.open(Panel.Fixed(n)) } }

@Composable
fun FixedScreen(engine: Engine, actions: Actions, nav: Nav) = Page {
    val live = engine.bills()
    item { TopBar("Contas fixas", nav::back) }
    item {
        if (live.isEmpty()) Hint("O que você paga todo mês? Conte uma vez e eu separo o dinheiro antes.")
        else Column {
            Text("${money(live.sumOf { it.first.amount })} por mês".glued(), style = MaterialTheme.typography.titleMedium)
            Hint("Já descontado do valor de hoje. Pagou antes do dia? Toque em Paguei.")
        }
    }
    if (live.isNotEmpty()) item {
        Group {
            live.forEach { (p, o) ->
                val left = billsLeft(p, o.originalDate)
                Go(
                    p.name, value = seen("− ") + plainMoney(o.amount),
                    subtitle = listOfNotNull(if (o.date < engine.today) "Era ${engine.dateText(o.date)}" else "Próxima em ${engine.dateText(o.date)}", left?.let { if (it == 1) "falta 1" else "faltam $it" }, p.cardId?.let { "no crédito ${engine.book.cardName(it)}" }).joinToString(", "),
                    action = if (p.cardId != null) "Caiu" else "Paguei",
                    onAction = { val entry = engine.realize(o); if (engine.question(entry) == null) actions.add(listOf(entry)) else nav.open(Panel.Happened(o)) },
                ) { nav.open(Panel.Fixed(existing = p)) }
            }
        }
    }
    item {
        Column {
            SectionTitle("Adicionar")
            Grid(fixedBills.filter { n -> n in loans || live.none { it.first.name.equals(n, ignoreCase = true) } }, if (bigLetters() || narrow()) 1 else 2) { n, m -> Line(n, m, leading = { BankTile(n, letters = 2) }, onClick = { nav.open(Panel.Fixed(n)) }) }
        }
    }
    item { Column { TextAction("Assinaturas") { nav.open(Screen.Subscriptions) }; TextAction("Tudo o que se repete") { nav.open(Screen.Repeats) }; TextAction("Ver o que vem aí") { nav.go(Tab.COMING) } } }
}

/** A nota de quem disse, na entrada ou em Renda, que não tem renda certa. */
internal const val NO_INCOME = "nao-receita"

/** O que entra e se repete. */
internal val Book.incomes get() = planned.filter { !it.archived && it.kind == PlannedKind.INCOME && it.repeat != Repeat.NONE }

/** A renda principal: a que se chama salário; sem ela, a maior das que caem todo mês. */
internal fun List<Planned>.mainIncome() = filter { it.repeat == Repeat.MONTHLY }.let { m -> m.firstOrNull { it.name.equals(SALARY, ignoreCase = true) } ?: m.maxByOrNull { it.amount } }

@Composable
fun IncomeScreen(engine: Engine, notes: Map<String, String>, actions: Actions, nav: Nav) = Page {
    val today = engine.today
    val all = engine.book.incomes
    val main = all.mainIncome()
    val next = engine.occurrences(today.plusDays(400)).filter { it.planned.kind == PlannedKind.INCOME && it.date >= today }.groupBy { it.planned.id }
    fun whenWords(p: Planned) = if (p.repeat == Repeat.MONTHLY) "todo mês, dia ${p.date.dayOfMonth}" else p.repeat.label.replaceFirstChar { it.lowercase() }
    item { TopBar("Renda", nav::back) }
    if (main == null) item {
        val none = notes[NO_INCOME].orEmpty().isNotEmpty()
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (none) "Você disse que não tem renda certa. O app faz o dinheiro que você tem durar ${dayCount(engine.book.settings.spreadDays.coerceAtLeast(1))}." else "Conte quanto entra todo mês e em que dia. Assim o app acerta o valor do dia.", style = MaterialTheme.typography.bodyLarge)
            PrimaryButton("Contar minha renda") { nav.open(Panel.Fixed(SALARY, income = true)) }
            if (!none) SoftButton("Não tenho renda certa", Modifier.fillMaxWidth()) { actions.note(NO_INCOME, "1") }
        }
    } else {
        item {
            Column {
                Money(main.amount, MaterialTheme.typography.displayMedium)
                Hint("${main.name}, ${whenWords(main)}." + (next[main.id]?.firstOrNull()?.let { " A próxima é em ${engine.dateText(it.date)}." } ?: ""))
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                GroupLabel("Mudar")
                Group {
                    Go("Nome", value = main.name) { nav.open(Panel.Fixed(existing = main)) }
                    Go("Valor", value = money(main.amount)) { nav.open(Panel.Fixed(existing = main)) }
                    Go("Dia", value = "Dia ${main.date.dayOfMonth}") { nav.open(Panel.Fixed(existing = main, day = true)) }
                }
            }
        }
    }
    val others = all.filter { it.id != main?.id }
    if (others.isNotEmpty()) item {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            GroupLabel(if (main == null) "O que entra de vez em quando" else "Outras rendas")
            Group { others.forEach { p -> Go(p.name, subtitle = whenWords(p).replaceFirstChar { it.uppercase() }, value = seen("+ ") + plainMoney(p.amount)) { nav.open(Panel.Fixed(existing = p)) } } }
        }
    }
    // Sem renda nenhuma, "outra renda" não faz sentido: o botão de cima já é o caminho.
    if (main != null) item {
        Column {
            TextAction("Adicionar outra renda") { nav.open(Panel.Fixed(income = true)) }
            TextAction("Tirar ${main.name.lowercase()}") { actions.replacePlanned(main, main.copy(archived = true)) }
        }
    }
}

internal const val SALARY = "Salário"
private const val OTHER_INCOME = "Outra renda"

/** O que entra todo mês, a primeira vez em [first]. Só o que a pessoa chamou de salário vai para a categoria dele. */
internal fun Engine.fixedIncome(name: String, value: Cents, first: LocalDate): Planned {
    val clean = name.trim().ifEmpty { OTHER_INCOME }
    val kinds = book.categories.filter { it.income && !it.archived }
    return Planned(0, PlannedKind.INCOME, clean, value, first, Repeat.MONTHLY, accountId = mainAccount()?.id, categoryId = kinds.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.id ?: kinds.firstOrNull { it.name.startsWith("Outra") }?.id)
}

/** Valor, quantas faltam se tiver fim, e o dia. O dia salva. */
@Composable
fun FixedPanel(engine: Engine, panel: Panel.Fixed, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val old = panel.existing
    val income = panel.income || old?.kind == PlannedKind.INCOME
    val today = engine.today
    val upcoming = remember { old?.let { p -> engine.occurrences(today.plusDays(400)).firstOrNull { it.planned.id == p.id && it.date >= today } ?: engine.occurrences(today.plusDays(400)).firstOrNull { it.planned.id == p.id } } }
    var name by remember { mutableStateOf(old?.name ?: panel.name.takeIf { it != OTHER_BILL }.orEmpty()) }
    val naming = old != null || panel.name == OTHER_BILL || income && panel.name.isEmpty()
    val loan = if (old != null) old.until != null else name in loans
    var value by remember { mutableStateOf(old?.amount ?: 0) }
    var left by remember { mutableIntStateOf(old?.let { p -> upcoming?.let { billsLeft(p, it.originalDate) } } ?: 0) }
    var onLeft by remember { mutableStateOf(false) }
    var fresh by remember { mutableStateOf(old != null) }
    var days by remember { mutableStateOf(panel.day && old != null) }
    var askToday by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun store(first: LocalDate) {
        val bill = if (income) engine.fixedIncome(name, value, first) else engine.fixedBill(name, value, first, if (loan) left else null)
        if (old == null) actions.change("${bill.name}: ${money(value)}, todo dia ${first.dayOfMonth}.", Change(planned = listOf(bill)))
        else {
            // As que passaram do dia ficam com o valor antigo.
            val late = engine.occurrences(today.minusDays(1)).filter { it.planned.id == old.id }.map { PlannedOverride(old.id, it.originalDate, it.amount, it.date) }
            val next = old.copy(name = bill.name, amount = value, until = bill.until)
            if (first.dayOfMonth == old.date.dayOfMonth) actions.replacePlanned(old, next, late) else actions.replacePlanned(old, next.copy(id = 0, date = first))
        }
        onClose()
    }
    fun check(): Boolean {
        error = if (value == 0L) "Informe o valor" else if (loan && left == 0) "Conte quantas ainda vai pagar" else null
        if (error != null) { onLeft = value != 0L; fresh = false }
        return error == null
    }
    BackHandler(days || askToday) { if (askToday) askToday = false else days = false }

    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (askToday) {
            StepTitle(if (income) "Já está no saldo que você informou?" else "Já pagou a de hoje?") { askToday = false }
            PrimaryButton(if (income) "Já está" else "Já paguei") { store(nextDay(today.dayOfMonth, today.plusDays(1))) }
            SoftButton(if (income) "Ainda vai cair" else "Ainda vai sair", Modifier.fillMaxWidth()) { store(today) }
            return@Column
        }
        if (days) {
            StepTitle(if (income) "Cai que dia?" else "Vence que dia?") { days = false }
            Hint(if (income) "Tocar no dia já salva. Se cai em dia útil, use o mais tarde em que costuma cair." else "Tocar no dia já salva.")
            DayGrid(old?.date?.dayOfMonth) { day -> val first = nextDay(day, today); if (first == today && old == null) askToday = true else store(first) }
            return@Column
        }
        if (old != null) Row(Modifier.fillMaxWidth().padding(end = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BankTile(old.name, 44.dp, 2)
            Text(old.name, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 2)
        } else StepTitle(if (!income) panel.name else if (panel.name == SALARY) "Quando entra dinheiro?" else OTHER_INCOME, null)
        if (naming) Field(name, { name = it }, "Nome", hint = if (income && old == null) "Pensão, aluguel, trabalho extra" else null)
        Slot(if (income) "Quanto entra por mês" else "Valor por mês", money(value), Modifier.fillMaxWidth(), !onLeft) { onLeft = false; fresh = old != null }
        if (loan) Slot("Faltam quantas?", if (left == 0) "conte as que ainda vai pagar" else "$left", Modifier.fillMaxWidth(), onLeft) { onLeft = true; fresh = old != null }
        Hint(if (loan && left > 0) "Conte as que ainda vai pagar. Depois da última, ela sai sozinha." else if (income && panel.name == SALARY) "Seu salário ou renda certa. Se não tem dia certo, pule." else "Se o valor muda, ponha a média.")
        ErrorText(error)
        Keypad({ key ->
            error = null
            if (onLeft) left = typeCount(if (fresh && key != "⌫") 0 else left, key, 480) else value = typeKey(if (fresh && key != "⌫") 0 else value, key)
            fresh = false
        }, { if (onLeft) left = 0 else value = 0 })
        if (old == null) {
            PrimaryButton("Próximo") { if (loan && !onLeft && value > 0 && left == 0) { onLeft = true; fresh = false } else if (check()) days = true }
            if (income) TextAction("Não é todo mês") { onClose(); nav.open(Panel.EditPlanned(kind = PlannedKind.INCOME, monthly = false)) }
        } else {
            PrimaryButton("Salvar mudanças") { if (check()) store(nextDay(old.date.dayOfMonth, upcoming?.originalDate?.takeIf { it >= today } ?: today)) }
            SoftButton("Dia ${old.date.dayOfMonth} · mudar", Modifier.fillMaxWidth()) { if (check()) days = true }
            TextAction(if (income) "Conta, categoria e repetição" else "Conta, cartão, categoria e repetição") { onClose(); nav.open(Panel.EditPlanned(old, old.kind, upcoming)) }
            if (upcoming != null) TextAction(if (income) "Caiu, pular ou mudar só desta vez" else "Paguei, pular ou mudar só desta vez") { onClose(); nav.open(Panel.Happened(upcoming)) }
            TextAction("Tirar", color = MaterialTheme.colorScheme.error) { actions.replacePlanned(old, old.copy(archived = true)); onClose() }
        }
    }
}
