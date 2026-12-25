package com.invisia.financeiro.engine

import java.time.LocalDate
import java.time.YearMonth

/*
 * A conta do dia em fita, como numa calculadora. Nenhum valor nasce aqui: a fita põe em ordem o que o motor já decidiu
 * em Plan.basis (ou em Overview.basis, com "me organizar" desligado), e [items] diz de quais lançamentos cada linha é feita.
 */

enum class TapeKind {
    /** O que sobra livre, com as partes dentro. */
    FREE,
    /** Uma linha que soma ou tira. */
    LINE,
    /** SHORT: a soma deu negativa, e é isso que falta. */
    MISSING,
    DIVIDE,
    /** O valor do dia. */
    DAY,
    /** O que já gastou, ou voltou, hoje. */
    TODAY,
    /** O que ainda dá, ou quanto passou. */
    LEFT,
}

class TapeStep(
    val kind: TapeKind,
    /** O que a linha mostra. Positivo soma, negativo tira. */
    val amount: Cents,
    /** O visor depois desta linha. */
    val total: Cents,
    /** Quem forma a linha. Em FREE são várias. */
    val parts: List<BasisPart> = emptyList(),
)

class Tape(
    /** Nulo com "me organizar" desligado. */
    val rule: PlanRule?,
    val steps: List<TapeStep>, val days: Int, val until: LocalDate,
    /** Os centavos da divisão, que ficam para depois. */
    val leftover: Cents,
    /** A soma deu negativa sem ser falta: o valor do dia é zero, e não há divisão. */
    val below: Boolean,
)

private val IN_FREE = setOf(BasisLine.BALANCE, BasisLine.INCOME, BasisLine.STATEMENTS, BasisLine.FIXED, BasisLine.TRANSFERS, BasisLine.SCHEDULED, BasisLine.PURCHASES, BasisLine.SPENT_TODAY)
/** Regras que se explicam linha a linha, sem um "livre" no começo. */
private val FLAT = setOf(PlanRule.STEP_INCOME, PlanRule.CASH_ACCOUNT, PlanRule.SHORT)

fun Overview.tape(): Tape {
    val b = plan?.basis
    val parts = b?.parts ?: basis.lines()
    val days = b?.days ?: basis.days
    val sum = parts.sumOf { it.amount }
    val steps = mutableListOf<TapeStep>()
    var total: Cents = 0
    // O limite do cartão já está sem o que se gastou nele hoje: esse gasto volta depois do limite, não no livre.
    val free = if (b?.rule in FLAT) emptyList() else parts.filter { it.line in IN_FREE && (b?.rule != PlanRule.CASH_CARD || it.line != BasisLine.SPENT_TODAY) }
    if (free.isNotEmpty()) { total = free.sumOf { it.amount }; steps += TapeStep(TapeKind.FREE, total, total, free) }
    (parts - free.toSet()).sortedBy { if (it.line == BasisLine.BALANCE) 0 else if (it.line == BasisLine.SPENT_TODAY && b?.rule != PlanRule.CASH_CARD) 1 else 2 }
        .forEach { total += it.amount; steps += TapeStep(TapeKind.LINE, it.amount, total, listOf(it)) }
    if (b?.rule == PlanRule.SHORT) steps += TapeStep(TapeKind.MISSING, sum, sum)
    else if (sum >= 0) steps += TapeStep(TapeKind.DIVIDE, days.toLong(), dayBudget)
    steps += TapeStep(TapeKind.DAY, dayBudget, dayBudget)
    if (weighedToday != 0L) {
        steps += TapeStep(TapeKind.TODAY, -weighedToday, remainingToday)
        steps += TapeStep(TapeKind.LEFT, remainingToday, remainingToday)
    }
    return Tape(b?.rule, steps, days, b?.until ?: basis.date, if (days == 0 || sum < 0) 0 else sum - dayBudget * days, sum < 0 && b?.rule != PlanRule.SHORT)
}

private fun DayBasis.lines() = listOf(
    BasisPart(BasisLine.BALANCE, parts.balance), BasisPart(BasisLine.INCOME, parts.income, date), BasisPart(BasisLine.STATEMENTS, -parts.statements, date), BasisPart(BasisLine.FIXED, -parts.fixed, date),
    BasisPart(BasisLine.TRANSFERS, parts.transfers, date), BasisPart(BasisLine.SCHEDULED, parts.scheduled, date),
).filter { it.amount != 0L || it.line == BasisLine.BALANCE }

/** Um pedaço de uma linha: um lançamento, um previsto, uma fatura, uma conta ou um cartão. Sem nenhum deles, é o acerto que falta para fechar. */
class TapeItem(
    val amount: Cents, val date: LocalDate? = null, val entry: Entry? = null, /** Qual parcela. */ val number: Int? = null,
    val occurrence: Occurrence? = null, val planned: Planned? = null, val accountId: Long? = null, val cardId: Long? = null, /** A fatura de [cardId]. */ val month: YearMonth? = null,
)

/** Do que [part] é feita. A soma dos itens é sempre o valor da linha. Vazio quando ela não vem de lançamento, como o limite do mês. */
fun Engine.items(part: BasisPart, o: Overview): List<TapeItem> {
    val rule = o.plan?.basis?.rule
    val c = cycle()
    val spent = todaysSpending()
    val early = if (spent.isEmpty()) this else Engine(book.copy(entries = book.entries - spent.toSet()), today)
    fun List<TapeItem>.closed() = filter { it.amount != 0L }.let { l -> (part.amount - l.sumOf { it.amount }).let { rest -> if (rest == 0L) l else l + TapeItem(rest) } }
    fun of(m: Engine.Move) = TapeItem(m.amount, m.date, m.entry, occurrence = m.occurrence, cardId = m.cardId, month = m.month)
    /** O motor usa ora o dia como está, ora o dia antes dos gastos de hoje: vale o que deu o valor da linha. */
    fun flow(flow: Engine.Flow): List<TapeItem> = listOf(this, early).map { e ->
        e.moves(if (rule == null) part.date!! else c.after.minusDays(1)).filter { it.flow == flow && it.date <= part.date!! && (rule == null || it.date < c.end) }.map(::of)
    }.let { all -> all.firstOrNull { l -> l.sumOf { it.amount } == part.amount } ?: all.first() }
    val ahead by lazy { moves(c.after.minusDays(1)).filter { it.date >= c.end } }
    fun fromFree(e: Entry) = -book.accounts.filter { isFree(it.id) }.sumOf { e.effectOn(it.id) }

    return when (part.line) {
        BasisLine.BALANCE -> (if (rule == null) early else this).let { e -> book.accounts.filter { isFree(it.id) }.map { TapeItem(e.balance(it.id), accountId = it.id) } }
        BasisLine.INCOME -> flow(Engine.Flow.INCOME)
        BasisLine.STATEMENTS -> flow(Engine.Flow.STATEMENT)
        BasisLine.FIXED -> flow(Engine.Flow.FIXED)
        BasisLine.TRANSFERS -> flow(Engine.Flow.TRANSFER)
        BasisLine.SCHEDULED -> flow(Engine.Flow.SCHEDULED)
        BasisLine.PURCHASES -> purchaseItems(c)
        BasisLine.SPENT_TODAY -> spent.map { e ->
            TapeItem(when (rule) {
                PlanRule.CASH_ACCOUNT, PlanRule.SHORT -> fromFree(e)
                PlanRule.CASH_CARD -> fromFree(e) + if (e.cardId != null) e.signed() else 0
                else -> weight(e, c.after)
            }, e.date, e)
        }
        BasisLine.ALLOWANCE -> return emptyList()
        BasisLine.NEXT_INCOME -> ahead.filter { it.flow == Engine.Flow.INCOME }.map(::of)
        BasisLine.NEXT_SAVING -> ahead.filter { it.flow == Engine.Flow.TRANSFER }.map(::of)
        BasisLine.NEXT_FIXED -> ahead.filter { it.flow == Engine.Flow.FIXED || it.flow == Engine.Flow.SCHEDULED }.map(::of) + cardBills(c, ahead)
        BasisLine.MONTH_INCOME -> book.planned.filter { it.regularIn(c) && it.kind == PlannedKind.INCOME && it.certain && isFree(it.accountId) }.map { TapeItem(it.monthly(), planned = it) }
        BasisLine.MONTH_FIXED -> book.planned.filter { it.regularIn(c) && it.kind == PlannedKind.EXPENSE && paysFromFree(it) }.map { TapeItem(-it.monthlyCost(), planned = it) }
        BasisLine.MONTH_SAVING -> book.planned.filter { it.regularIn(c) && it.kind == PlannedKind.TRANSFER }.map { TapeItem(-setAside(it), planned = it) }
        BasisLine.MONTH_INSTALLMENTS -> runningParcels(c).map { TapeItem(-it.amount, it.entry.date, it.entry, it.number) } + openedAhead(c).map { TapeItem(-it.amount, it.date, it, cardId = it.cardId) }
        BasisLine.CARD_LIMIT -> payingCards.map { TapeItem(maxOf(0, availableLimit(it.id)), cardId = it.id) }
    }.closed()
}

/** Os gastos da linha "já gastou hoje", com o que cada um pesa no dia. O que vence mais tarde aparece como acerto. */
fun Engine.todayItems(o: Overview): List<TapeItem> {
    val c = cycle()
    val list = todaysSpending().map { TapeItem(if (o.plan != null) -weight(it, c.after) else -it.signed(), it.date, it) }
    val rest = -o.weighedToday - list.sumOf { it.amount }
    return if (rest == 0L) list else list + TapeItem(rest)
}

private fun Engine.subscriptionsOf(card: Card, month: YearMonth) = installmentsOf(card.id).filter { it.entry.plannedId != null && it.statement == month }.sumOf { it.amount }

/** O que já foi comprado e vence depois do próximo salário, compra por compra; pagamento e acerto da fatura fecham a conta dela. */
private fun Engine.purchaseItems(c: Cycle): List<TapeItem> = payingCards.flatMap { card ->
    val due = statements(card.id).filter { it.due >= c.end && it.due < c.after }.flatMap { s ->
        val value = maxOf(0, s.outstanding - subscriptionsOf(card, s.month))
        val list = installmentsOf(card.id).filter { it.entry.plannedId == null && it.statement == s.month }.map { TapeItem(-it.amount, it.entry.date, it.entry, it.number, cardId = card.id) } +
            entries.filter { it.cardId == card.id && (it.kind == EntryKind.CARD_OPENING || it.kind == EntryKind.ADJUSTMENT || it.kind == EntryKind.CARD_REFUND) && statementMonthOf(it) == s.month }
                .map { TapeItem(if (it.kind == EntryKind.CARD_REFUND) it.amount else -it.amount, it.date, it, cardId = card.id) }
        val rest = -value - list.sumOf { it.amount }
        if (value == 0L) emptyList() else if (rest == 0L) list else list + TapeItem(rest, cardId = card.id, month = s.month)
    }
    val fresh = farParcels(card, c).map { TapeItem(-it.amount, it.entry.date, it.entry, it.number, cardId = card.id) }
    val refunds = farRefunds(card, c).map { TapeItem(it.amount, it.date, it, cardId = card.id) }
    due + if (fresh.sumOf { it.amount } + refunds.sumOf { it.amount } < 0) fresh + refunds else emptyList()
}

/** As contas que caem no cartão no período seguinte: a fatura sem as compras. Pelo nome quando dá, senão pela fatura. */
private fun Engine.cardBills(c: Cycle, ahead: List<Engine.Move>): List<TapeItem> {
    val pending = occurrences(c.after.minusDays(1)).filter { it.planned.kind == PlannedKind.EXPENSE && it.planned.cardId != null }
    return payingCards.flatMap { card ->
        val known = statements(card.id).filter { it.due >= c.end && it.due < c.after }.associate { it.month to maxOf(0, it.outstanding - subscriptionsOf(card, it.month)) }
        val moved = ahead.filter { it.cardId == card.id }.associate { it.month!! to it.amount }
        (known.keys + moved.keys).flatMap { month ->
            val net = (moved[month] ?: 0) + (known[month] ?: 0)
            val named = pending.filter { it.planned.cardId == card.id && statementMonthFor(card, maxOf(it.date, today)) == month }.map { TapeItem(-it.amount, it.date, occurrence = it, cardId = card.id) }
            if (named.sumOf { it.amount } == net) named else listOf(TapeItem(net, dueOf(card, month), cardId = card.id, month = month))
        }
    }
}
