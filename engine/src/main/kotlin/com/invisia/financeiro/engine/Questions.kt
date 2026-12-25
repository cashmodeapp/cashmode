package com.invisia.financeiro.engine

import java.time.YearMonth
import java.time.LocalDate

/** O que o app pergunta antes de gravar, porque a resposta muda o dinheiro. */
sealed interface Question {
    data class IsStatement(val statement: Statement) : Question
    data class IsPlanned(val occurrence: Occurrence) : Question
    /** A conta foi conferida em [checkedOn], depois da data do lançamento. */
    data class AlreadyInBalance(val checkedOn: LocalDate) : Question
    data class AlreadyInStatement(val statement: Statement) : Question
}

/** A próxima pergunta, ou nulo se pode gravar direto. [asked] são as já respondidas. */
fun Engine.question(entry: Entry, asked: List<Question> = emptyList()): Question? {
    if (asked.none { it is Question.IsStatement }) likelyStatement(entry)?.let { return Question.IsStatement(it) }
    if (asked.none { it is Question.IsPlanned }) likelyPlanned(entry)?.let { return Question.IsPlanned(it) }
    if (asked.none { it is Question.AlreadyInBalance }) {
        checkedAfter(entry).mapNotNull { it.checkedOn }.maxOrNull()?.let { return Question.AlreadyInBalance(it) }
    }
    if (asked.none { it is Question.AlreadyInStatement } && entry.kind == EntryKind.CARD_PURCHASE) {
        val card = book.cards.firstOrNull { it.id == entry.cardId }
        val month = if (card == null) null else firstStatement(entry)
        if (card != null && month != null && (card.addedOn?.let { entry.date < it } == true || card.checkedMonth == month && card.checkedOn?.let { entry.date < it } == true)) {
            return Question.AlreadyInStatement(statement(card.id, month))
        }
    }
    return null
}

private fun Engine.firstStatement(entry: Entry) = with(listOf(entry)).installmentsOf(entry.cardId!!).first { it.entry.id == NEW }.statement

private fun Engine.checkedAfter(entry: Entry): List<Account> = book.accounts.filter {
    (it.id == entry.accountId || it.id == entry.toAccountId) && it.checkedOn?.let { day -> entry.date < day } == true && entry.date >= it.openedOn
}

/** O que gravar depois da resposta. Mais de um lançamento quer dizer que andam juntos. */
fun Engine.answer(entry: Entry, question: Question, yes: Boolean): List<Entry> {
    if (!yes) return listOf(entry)
    return when (question) {
        is Question.IsStatement -> listOf(
            entry.copy(kind = EntryKind.STATEMENT_PAYMENT, cardId = question.statement.cardId, statement = question.statement.month, categoryId = null),
        )
        is Question.IsPlanned -> question.occurrence.let { o ->
            listOf(
                entry.copy(
                    kind = if (entry.kind == EntryKind.INCOME && with(this) { o.planned.isGiveBack() }) EntryKind.ACCOUNT_REFUND else entry.kind,
                    plannedId = o.planned.id, plannedDate = o.originalDate,
                    description = entry.description.ifBlank { o.planned.name }, categoryId = o.planned.categoryId ?: entry.categoryId,
                ),
            )
        }
        is Question.AlreadyInBalance -> listOf(entry) + cancel(entry, checkedAfter(entry))
        is Question.AlreadyInStatement -> {
            // A primeira parcela já estava no total informado; as outras, só nas faturas cujo total também foi informado.
            val informed = book.entries.filter { !it.deleted && it.cardId == entry.cardId && it.kind == EntryKind.CARD_OPENING }.mapNotNull { it.statement }.toSet()
            val parts = with(listOf(entry)).installmentsOf(entry.cardId!!).filter { it.entry.id == NEW }
            listOf(entry) + parts.filterIndexed { i, p -> i == 0 || p.statement in informed }.map {
                Entry(
                    kind = EntryKind.ADJUSTMENT, amount = -it.amount, date = entry.date, cardId = entry.cardId, statement = it.statement,
                    description = "Já estava na fatura",
                )
            }
        }
    }
}

/** Toques finais antes de gravar: o que fica para outro dia não é gasto do dia em que cair. */
fun Engine.prepare(entry: Entry): Entry = if (entry.date > today) entry.copy(outsideDay = true) else entry

/** Lançado no mesmo dia em que o saldo foi informado ou conferido: pode já estar dentro dele. */
fun Engine.mayBeInBalance(entry: Entry): Boolean =
    sameDayAccounts(entry).isNotEmpty() || sameDayCard(entry)

private fun Engine.sameDayAccounts(entry: Entry) =
    book.accounts.filter { (it.id == entry.accountId || it.id == entry.toAccountId) && (it.checkedOn == entry.date || it.openedOn == entry.date) }

private fun Engine.sameDayCard(entry: Entry): Boolean = entry.kind == EntryKind.CARD_PURCHASE &&
    book.cards.any { it.id == entry.cardId && (it.addedOn == entry.date || it.checkedOn == entry.date && it.checkedMonth == firstStatement(entry)) }

private fun Engine.cancel(entry: Entry, accounts: List<Account>): List<Entry> = accounts.map { account ->
    val effect = with(listOf(entry)).balanceAt(account.id, entry.date) - balanceAt(account.id, entry.date)
    Entry(kind = EntryKind.ADJUSTMENT, amount = -effect, date = entry.date, accountId = account.id, description = "Já estava no saldo")
}

/** O gasto mais o acerto que o anula no saldo. Não conta no valor do dia. */
fun Engine.alreadyInBalance(entry: Entry): List<Entry> {
    val calm = entry.copy(outsideDay = true)
    return if (entry.kind == EntryKind.CARD_PURCHASE) answer(calm, Question.AlreadyInStatement(statement(entry.cardId!!, firstStatement(entry))), true)
    else listOf(calm) + cancel(calm, sameDayAccounts(entry))
}

/** Ajustes que mantêm o saldo já conferido quando um lançamento antigo muda ([new]) ou some (nulo). */
fun Engine.keepBalances(old: Entry, new: Entry?): List<Entry> {
    if (old.groupId != null) return emptyList()
    val changed = Engine(book.copy(entries = book.entries.mapNotNull { if (it.id == old.id) new else it }), today)
    val oldest = minOf(old.date, new?.date ?: old.date)
    return book.accounts.filter { it.checkedOn != null && it.checkedOn >= oldest }.mapNotNull { account ->
        (balance(account.id) - changed.balance(account.id)).takeIf { it != 0L }?.let {
            Entry(kind = EntryKind.ADJUSTMENT, amount = it, date = today, accountId = account.id, description = "Mantém o saldo conferido")
        }
    }
}

private const val NEW = Long.MAX_VALUE

/** Quanto faltou de um previsto que veio menor. Diferença de até 5% é só o valor que varia. */
fun Engine.missingFrom(entry: Entry): Cents {
    if (entry.plannedId == null || entry.kind != EntryKind.INCOME) return 0
    val o = occurrences(maxOf(entry.plannedDate ?: entry.date, today).plusDays(60)).firstOrNull { it.planned.id == entry.plannedId && it.originalDate == entry.plannedDate } ?: return 0
    return (o.amount - entry.amount).takeIf { it * 20 > o.amount } ?: 0
}

/** O mesmo livro como ficaria com mais estes lançamentos. */
fun Engine.with(extra: List<Entry>): Engine =
    Engine(book.copy(entries = book.entries + extra.mapIndexed { i, e -> if (e.id == 0L) e.copy(id = NEW - i) else e }), today)

private val shortMonths = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")

/** 5/jan, ou 5/jan/2028 quando não dá para adivinhar o ano. */
fun Engine.dateText(date: LocalDate) = shortDate(date) + if (date > today.plusMonths(11) || date.year < today.year) "/${date.year}" else ""

/** 5/jan */
fun shortDate(date: LocalDate) = "${date.dayOfMonth}/${shortMonths[date.monthValue - 1]}"

/**
 * O primeiro mês em que as parcelas, somadas às que já existem, passam do que sobra das entradas depois das contas fixas.
 * O valor do dia só enxerga dois períodos; uma compra longa pesa bem depois deles.
 */
fun Engine.tightInstallments(entry: Entry): YearMonth? {
    if (entry.kind != EntryKind.CARD_PURCHASE || entry.installments < 2) return null
    val next = with(listOf(entry.copy(id = 0)))
    fun due(i: Installment) = next.dueOf(book.cards.first { it.id == i.entry.cardId }, i.statement)
    val all = book.cards.filter { !it.archived }.flatMap { next.installmentsOf(it.id) }.filter { it.entry.installments > 1 && !it.entry.deleted }
    val months = next.installmentsOf(entry.cardId!!).filter { it.entry.id == NEW }.map { YearMonth.from(due(it)) }.filter { it > YearMonth.from(today) }.sorted()
    val ahead = occurrences((months.lastOrNull() ?: return null).atEndOfMonth()).filter { it.planned.repeat != Repeat.NONE }.groupBy { YearMonth.from(it.date) }
    return months.firstOrNull { m ->
        val here = ahead[m].orEmpty()
        val income = here.filter { it.planned.kind == PlannedKind.INCOME && it.planned.certain }.sumOf { it.amount }
        income > 0 && all.filter { YearMonth.from(due(it)) == m }.sumOf { it.amount } > income - here.filter { it.planned.kind == PlannedKind.EXPENSE }.sumOf { it.amount }
    }
}

/** A faixa depois de salvar: o que mudou no bolso, em uma frase. */
fun Engine.savedMessage(saved: List<Entry>): String {
    val entry = saved.first()
    if (entry.date > today) return "Agendado para ${shortDate(entry.date)}."
    val next = with(saved)
    val before = overview()
    val after = next.overview()
    val ahead = after.plan?.next
    // No modo que organiza, o crédito mexe no dia e no próximo salário: a faixa diz os dois.
    if (entry.kind == EntryKind.CARD_PURCHASE && after.balancePending.isEmpty() && after.plan != null) return when {
        after.remainingToday == before.remainingToday -> "Salvo. Hoje não muda."
        after.remainingToday < 0 -> "Salvo. Passou ${money(-after.remainingToday)} do valor de hoje."
        else -> "Salvo. Hoje ainda dá ${money(after.remainingToday)}."
    } + when {
        ahead == null -> ""
        ahead.purchases > 0 -> " Do salário de ${shortDate(ahead.date)}, ${money(ahead.purchases)} já ficam em compras."
        else -> " O que você tem ainda cobre."
    }
    return when {
        after.balancePending.isNotEmpty() -> "Salvo."
        entry.kind == EntryKind.INCOME && after.dayBudget != before.dayBudget ->
            "Salvo. O valor do dia vai de ${money(before.dayBudget)} para ${money(after.dayBudget)}."
        after.remainingToday != before.remainingToday && after.remainingToday < 0 -> "Salvo. Passou ${money(-after.remainingToday)} do valor de hoje."
        after.remainingToday != before.remainingToday -> "Salvo. Hoje ainda dá ${money(after.remainingToday)}."
        entry.kind == EntryKind.CARD_PURCHASE -> {
            val due = next.statement(entry.cardId!!, next.installmentsOf(entry.cardId).first { it.entry.id == NEW }.statement).due
            val then = after.after
            "Salvo na fatura que vence ${shortDate(due)}. Hoje não muda" + when {
                then != null && then != before.after && then.missing > 0 -> ". A partir de ${shortDate(then.from)} faltam ${money(then.missing)}."
                then != null && then != before.after -> ". A partir de ${shortDate(then.from)}, ${money(then.perDay)} por dia."
                after.leftover != before.leftover -> "; a sobra foi para ${money(after.leftover)}."
                else -> "."
            }
        }
        else -> "Salvo. Não mexe no valor de hoje."
    }
}
