package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import java.time.LocalDate
import java.time.YearMonth

private enum class PlanStep { KIND, TO, NAME, OTHER, REPEAT, VALUE, DAY, SURE, TODAY, MORE, UNTIL, SOURCE, CATEGORY }

/** O que se pergunta para anotar um previsto. O que não está aqui fica em "Mais". */
private fun path(kind: PlannedKind, asks: Boolean) = listOfNotNull(
    if (asks) PlanStep.KIND else null, if (kind == PlannedKind.TRANSFER) PlanStep.TO else PlanStep.NAME, PlanStep.REPEAT, PlanStep.VALUE, PlanStep.DAY, if (kind == PlannedKind.INCOME) PlanStep.SURE else null,
)

private val someIncome = listOf("Trabalho extra", "Venda", "Comissão", "Presente", "Férias", "13º salário")
private val someBills = listOf("IPVA", "IPTU", "Seguro", "Matrícula", "Viagem", "Presente")

/** O que vai entrar, sair ou ser guardado: uma pergunta por vez, e a última salva. O que já existe abre na lista do que dá para mudar. */
@Composable
fun PlannedPanel(engine: Engine, panel: Panel.EditPlanned, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val old = panel.existing
    val book = engine.book
    val today = engine.today
    var kind by remember { mutableStateOf(old?.kind ?: panel.kind ?: PlannedKind.EXPENSE) }
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var amount by remember { mutableStateOf(old?.amount ?: 0) }
    var date by remember { mutableStateOf(old?.let { p -> panel.from?.date?.let { maxOf(it, today) } ?: p.date }) }
    var repeat by remember { mutableStateOf(old?.repeat ?: Repeat.NONE) }
    var until by remember { mutableStateOf(old?.until) }
    var certain by remember { mutableStateOf(old?.certain ?: true) }
    var source by remember { mutableStateOf(Source(old?.accountId ?: if (old?.cardId == null) engine.mainAccount()?.id else null, old?.cardId)) }
    var to by remember { mutableStateOf(old?.toAccountId) }
    var category by remember { mutableStateOf(old?.categoryId) }
    var step by remember { mutableStateOf(if (old != null) PlanStep.MORE else path(kind, panel.kind == null).first()) }
    /** Veio de "Mais" para mudar uma resposta só: responde e volta para lá. */
    var single by remember { mutableStateOf(false) }
    var back by remember { mutableStateOf(emptyList<PlanStep>()) }
    var fresh by remember { mutableStateOf(old != null) }
    var refund by remember { mutableStateOf(false) }
    var calendar by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var shakes by remember { mutableIntStateOf(0) }

    fun store(first: LocalDate) {
        val value = Planned(
            old?.id ?: 0, kind, name.trim().ifEmpty { if (kind == PlannedKind.INCOME) "Entrada" else if (kind == PlannedKind.TRANSFER) "Guardar" else "Conta" },
            amount, first, repeat, if (repeat == Repeat.NONE) null else until, certain || kind != PlannedKind.INCOME, source.accountId,
            if (kind == PlannedKind.EXPENSE) source.cardId else null, if (kind == PlannedKind.TRANSFER) to else null, if (kind == PlannedKind.TRANSFER) null else category,
        )
        val from = panel.from
        if (old == null) { actions.change("${value.name}: ${money(value.amount)}, em ${shortDate(value.date)}.", Change(planned = listOf(value))); onClose(); return }
        val sameDays = value.repeat == old.repeat && (from == null || first == maxOf(from.date, today))
        // Mudou o dia ou a repetição: começa outro previsto, senão datas antigas voltariam como atrasadas.
        if (sameDays) {
            val late = engine.occurrences(today.minusDays(1)).filter { it.planned.id == old.id }.map { PlannedOverride(old.id, it.originalDate, it.amount, it.date) }
            actions.replacePlanned(old, value.copy(date = old.date), late)
        } else actions.replacePlanned(old, value.copy(id = 0))
        onClose()
    }
    fun open(next: PlanStep, one: Boolean = single) { back = back + step; single = one; error = null; step = next }
    fun goBack() { error = null; step = back.last(); back = back.dropLast(1); if (step == PlanStep.MORE) single = false }
    /** Salva, ou leva à pergunta que falta. */
    fun finish() {
        val day = date
        when {
            kind == PlannedKind.TRANSFER && to == null -> open(PlanStep.TO, true)
            amount <= 0 -> open(PlanStep.VALUE, true)
            day == null -> open(PlanStep.DAY, true)
            repeat != Repeat.NONE && until?.let { it < day } == true -> { if (step != PlanStep.MORE) open(PlanStep.MORE, false); error = "O fim precisa ser depois do começo" }
            old == null && source.cardId == null && certain && day == today -> open(PlanStep.TODAY)
            else -> store(day)
        }
    }
    /** Depois de responder: a próxima pergunta, ou salvar se era a última. */
    fun answered() {
        if (single) { error = null; single = false; back = back.takeWhile { it != PlanStep.MORE }; step = PlanStep.MORE; return }
        val at = if (step == PlanStep.OTHER) PlanStep.NAME else step
        val all = path(kind, panel.kind == null)
        all.getOrNull(all.indexOf(at) + 1)?.let { open(it) } ?: finish()
    }
    BackHandler(back.isNotEmpty()) { goBack() }
    val before: (() -> Unit)? = if (back.isEmpty()) null else ::goBack
    val last = !single && step == path(kind, panel.kind == null).last()
    val income = kind == PlannedKind.INCOME

    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (step) {
            PlanStep.KIND -> {
                StepTitle("O que vem aí?", before)
                listOf(PlannedKind.INCOME to "Vai entrar", PlannedKind.EXPENSE to "Vai sair", PlannedKind.TRANSFER to "Vou guardar").forEach { (k, words) ->
                    Tile(words, Modifier.fillMaxWidth()) { if (k != kind) { category = null; name = ""; if (k != PlannedKind.EXPENSE && source.cardId != null) source = Source(engine.mainAccount()?.id) }; kind = k; answered() }
                }
            }
            PlanStep.TO -> {
                StepTitle("Guardar onde?", before)
                Column { book.accounts.filter { !it.archived && it.id != source.accountId }.forEach { a -> AccountPick(engine, a, a.id == to) { to = a.id; answered() } } }
                SoftButton("Nova conta de guardar", Modifier.fillMaxWidth()) { nav.open(Panel.EditAccount(kind = AccountKind.LOCKED) { to = it; answered() }) }
            }
            PlanStep.NAME -> {
                StepTitle(if (income) "O que vai entrar?" else "O que vai sair?", before)
                Grid(if (income) someIncome else someBills, 2) { n, m -> Tile(n, m, n == name) { name = n; answered() } }
                SoftButton("Outro nome", Modifier.fillMaxWidth()) { open(PlanStep.OTHER) }
            }
            PlanStep.OTHER -> {
                StepTitle("Como quer chamar?", before)
                Field(name, { name = it }, "Nome")
                PrimaryButton("Continuar") { answered() }
            }
            PlanStep.REPEAT -> {
                StepTitle(if (income) "Entra quantas vezes?" else if (kind == PlannedKind.EXPENSE) "Sai quantas vezes?" else "Guardar quantas vezes?", before)
                Repeat.entries.filter { panel.monthly || it != Repeat.MONTHLY }.forEach { r ->
                    Tile(if (r == Repeat.NONE) "Só uma vez" else r.label, Modifier.fillMaxWidth(), single && r == repeat) { if (r != repeat && old == null) date = null; repeat = r; answered() }
                }
            }
            PlanStep.VALUE -> {
                StepTitle("Quanto?", before)
                BigValue(amount, shakes = shakes)
                if (repeat != Repeat.NONE) Hint("Se o valor muda, ponha a média.")
                ErrorText(error)
                Keypad({ key -> error = null; amount = typeKey(if (fresh && key != "⌫") 0 else amount, key); fresh = false }, { amount = 0 })
                PrimaryButton("Próximo") { if (amount > 0) answered() else { error = "Informe o valor"; shakes++ } }
            }
            PlanStep.DAY -> {
                val put = { d: LocalDate -> date = d; answered() }
                StepTitle(if (repeat == Repeat.WEEKLY) "Qual é a próxima vez?" else if (income) "Cai que dia?" else if (kind == PlannedKind.EXPENSE) "Sai que dia?" else "Guardar que dia?", before)
                if (last) Hint("Tocar no dia já salva.")
                when (repeat) {
                    // Quem já adiantou a deste mês continua do mês seguinte.
                    Repeat.MONTHLY -> DayGrid(date?.dayOfMonth) { put(nextDay(it, maxOf(today, date?.takeIf { old != null }?.let { d -> YearMonth.from(d).atDay(1) } ?: today))) }
                    Repeat.WEEKLY -> Grid((0L..6L).map(today::plusDays), 2) { d, m -> Tile(dayLabel(d, today).substringBefore(","), m, d == date) { put(d) } }
                    else -> Grid(listOf(today, today.plusDays(1)), 2) { d, m -> Tile(if (d == today) "Hoje" else "Amanhã", m, d == date) { put(d) } }
                }
                SoftButton(if (repeat == Repeat.MONTHLY) "Começa em outro mês" else "Outro dia", Modifier.fillMaxWidth()) { calendar = true }
                if (last) TextAction("Mais: conta, categoria e fim") { open(PlanStep.MORE) }
            }
            PlanStep.SURE -> {
                StepTitle("É certo que vai cair?", before)
                Hint("Se for “talvez”, só entra no valor do dia quando cair.")
                Tile("É certo", Modifier.fillMaxWidth(), single && certain) { certain = true; answered() }
                Tile("Talvez", Modifier.fillMaxWidth(), single && !certain) { certain = false; answered() }
                if (last) TextAction("Mais: conta, categoria e fim") { open(PlanStep.MORE) }
            }
            PlanStep.TODAY -> {
                StepTitle(if (income) "Já está no saldo que você informou?" else "Já saiu do saldo que você informou?", before)
                PrimaryButton(if (income) "Já está" else "Já saiu") {
                    val day = date!!
                    val next = when (repeat) { Repeat.NONE -> null; Repeat.WEEKLY -> day.plusWeeks(1); Repeat.MONTHLY -> day.plusMonths(1); Repeat.YEARLY -> day.plusYears(1) }
                    if (next == null) onClose() else store(next)
                }
                SoftButton(if (income) "Ainda vai cair" else "Ainda vai sair", Modifier.fillMaxWidth()) { store(date!!) }
            }
            PlanStep.MORE -> {
                StepTitle(if (old == null) "Tudo certo?" else "Mudar daqui para a frente", before)
                Column {
                    if (kind == PlannedKind.TRANSFER) Answer("Guardar em", to?.let { book.label(Source(accountId = it)) } ?: "Escolher") { open(PlanStep.TO, true) }
                    Answer("Nome", name.ifBlank { "Sem nome" }) { open(PlanStep.OTHER, true) }
                    Answer("Valor", money(amount)) { fresh = true; open(PlanStep.VALUE, true) }
                    Answer(if (repeat == Repeat.NONE) "Dia" else "Próxima vez", date?.let { dayLabel(it, today) } ?: "Escolher") { open(PlanStep.DAY, true) }
                    Answer("Repete", if (repeat == Repeat.NONE) "Só uma vez" else repeat.label) { open(PlanStep.REPEAT, true) }
                    if (repeat != Repeat.NONE) Answer("Até quando", until?.let { "${shortDate(it)}/${it.year}" } ?: "Sempre") { open(PlanStep.UNTIL, true) }
                    if (income) Answer("Certeza", if (certain) "É certo" else "Talvez") { open(PlanStep.SURE, true) }
                    Answer(if (income) "Cai em" else "Sai de", book.label(source)) { open(PlanStep.SOURCE, true) }
                    if (kind != PlannedKind.TRANSFER) Answer("Categoria", book.category(category)?.name ?: "Sem categoria") { refund = income && book.category(category)?.income == false; open(PlanStep.CATEGORY, true) }
                }
                ErrorText(error)
                PrimaryButton(if (old == null) "Salvar" else "Salvar mudanças") { finish() }
            }
            PlanStep.UNTIL -> {
                StepTitle("Até quando?", before)
                Tile("Sempre", Modifier.fillMaxWidth(), until == null) { until = null; answered() }
                Tile(until?.let { "Até ${shortDate(it)}/${it.year}" } ?: "Até uma data", Modifier.fillMaxWidth(), until != null) { calendar = true }
            }
            PlanStep.SOURCE -> {
                StepTitle(if (income) "Cai em qual conta?" else "Sai de onde?", before)
                Column {
                    engine.sources().filter { kind == PlannedKind.EXPENSE || it.cardId == null }.forEach { s ->
                        val pick = { source = s; if (s.accountId != null && s.accountId == to) to = null; answered() }
                        val a = book.accounts.firstOrNull { it.id == s.accountId }
                        if (a != null) AccountPick(engine, a, s == source, pick) else Line(book.label(s), subtitle = if (s == source) "escolhido" else null, leading = { BankTile(book.cardName(s.cardId)) }, onClick = pick)
                    }
                }
                SoftButton("Adicionar conta", Modifier.fillMaxWidth()) { nav.open(Panel.AddBank(Panel.AddBank.Part.ACCOUNT) { source = it; answered() }) }
            }
            PlanStep.CATEGORY -> {
                val gains = income && !refund
                StepTitle(if (refund) "Devolução de qual gasto?" else "Qual categoria?", before)
                Grid(book.categories.filter { !it.archived && it.income == gains }, 3) { c, m -> Tile(c.name, m, c.id == category) { category = c.id; answered() } }
                SoftButton("Nova categoria", Modifier.fillMaxWidth()) { nav.open(Panel.EditCategory(income = gains) { category = it; answered() }) }
                if (category != null) TextAction("Sem categoria") { category = null; answered() }
                if (income) TextAction(if (refund) "Não é devolução" else "É alguém devolvendo um gasto meu") { refund = !refund }
            }
        }
    }
    if (calendar) {
        if (step == PlanStep.UNTIL) PickDate(until ?: (date ?: today).plusYears(1), onClose = { calendar = false }, first = date ?: today) { calendar = false; until = it; answered() }
        else PickDate(date ?: today.plusDays(1), onClose = { calendar = false }, first = today) { calendar = false; date = it; answered() }
    }
}
