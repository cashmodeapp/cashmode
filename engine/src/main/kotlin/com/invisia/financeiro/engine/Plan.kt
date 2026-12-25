package com.invisia.financeiro.engine

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/*
 * O modo que organiza: sair do aperto aos poucos. A regra inteira, com exemplos, está em docs/EXPERIENCIA.md, seção 10.
 */

enum class Stage { CLOSE_MONTH, DEPEND_LESS, RESERVE, GOALS }

/** O que decidiu o valor do dia. */
enum class PlanReason {
    /** Falta dinheiro antes do próximo salário. */
    SHORT,
    /** O dinheiro que a pessoa tem, com contas e cartão descontados. */
    MONEY,
    /** A renda menos o passo deste mês. */
    STEP,
    /** Tem folga, mas o mês seguinte precisa dela. */
    SPREAD,
    /** O saldo da conta, ou o limite do cartão, aperta antes. */
    CASH,
}

/** Qual conta deu o valor do dia. STEP e CASH têm mais de um caminho, e cada um se explica de um jeito. */
enum class PlanRule(val reason: PlanReason) {
    MONEY(PlanReason.MONEY),
    SPREAD(PlanReason.SPREAD),
    /** Livre mais o limite deste mês. */
    STEP_LIMIT(PlanReason.STEP),
    /** O que a renda de um mês comum aguenta por dia. */
    STEP_INCOME(PlanReason.STEP),
    /** O que o próximo salário ainda consegue cobrir. */
    STEP_NEXT(PlanReason.STEP),
    /** O que cabe na conta até o dia mais apertado. */
    CASH_ACCOUNT(PlanReason.CASH),
    /** O que cabe na conta e no limite dos cartões. */
    CASH_CARD(PlanReason.CASH),
    SHORT(PlanReason.SHORT),
}

/** Uma linha da conta do dia. O sinal vem em [BasisPart.amount]. */
enum class BasisLine(val label: String) {
    BALANCE("Tem nas contas agora"),
    INCOME("Entra, certo"),
    STATEMENTS("Faturas"),
    FIXED("Contas"),
    TRANSFERS("Guardar"),
    SCHEDULED("Já marcado"),
    PURCHASES("Já comprado no cartão"),
    SPENT_TODAY("Já gastou hoje"),
    ALLOWANCE("Limite deste mês"),
    NEXT_INCOME("Entra no período seguinte"),
    NEXT_FIXED("Contas do período seguinte"),
    NEXT_SAVING("Guardar no período seguinte"),
    MONTH_INCOME("Renda que se repete"),
    MONTH_FIXED("Contas fixas do mês"),
    MONTH_SAVING("Guardar por mês"),
    MONTH_INSTALLMENTS("Parcelas do mês"),
    CARD_LIMIT("Limite livre dos cartões"),
}

data class BasisPart(
    val line: BasisLine,
    /** Positivo soma, negativo tira. */
    val amount: Cents,
    /** Até que dia esta linha conta. Nulo no que é de agora ou de um mês comum. */
    val date: LocalDate? = null,
) {
    val label get() = line.label
}

/**
 * De onde saiu o valor do dia, preenchido no ponto em que o motor decide. Só para mostrar: nenhuma tela refaz esta conta.
 * [total] dividido por [days], para baixo e nunca menor que zero, é o valor do dia.
 */
data class PlanBasis(
    val rule: PlanRule,
    val parts: List<BasisPart>,
    /** Por quantos dias se divide. Zero em SHORT: falta dinheiro, não há o que dividir. */
    val days: Int,
    /** Último dia que esta conta cobre. Em SHORT, o pior dia. */
    val until: LocalDate,
    /** O dia que aperta: em CASH_ACCOUNT, aquele até onde as partes vão; em SHORT, o primeiro em que falta. */
    val tight: LocalDate? = null,
    /** O cartão vira antes do dia apertado, e a conta só precisa durar até lá. */
    val cardTurns: LocalDate? = null,
) {
    val total: Cents get() = parts.sumOf { it.amount }
    val perDay: Cents get() = if (days == 0) 0 else maxOf(0, Math.floorDiv(total, days.toLong()))
    /** Os centavos da divisão, que ficam para depois. */
    val leftover: Cents get() = if (days == 0 || total < 0) 0 else total - perDay * days
}

/** Um mês comum: só o que se repete. */
data class TypicalMonth(val income: Cents, val fixed: Cents, val saving: Cents, val installments: Cents) {
    val left get() = income - fixed - saving - installments
}

/** O que já tem dono no salário de [date], até a véspera do seguinte. */
data class NextSalary(
    val date: LocalDate, val income: Cents, val fixed: Cents, val saving: Cents,
    /** Compras já feitas que vão sair deste salário, fora o que a conta de hoje já cobre. */
    val purchases: Cents,
) {
    val fixedShare get() = share(fixed)
    val purchasesShare get() = share(purchases)
    private fun share(value: Cents) = if (income <= 0) 0 else (value * 100 / income).toInt()
}

data class GoalProgress(
    val goal: Goal, val saved: Cents, val missing: Cents,
    /** Salários que caem até a data. */
    val paydays: Int,
    /** Quanto guardar em cada um para chegar lá. Nulo sem data. */
    val perMonth: Cents?,
    /** Quanto já está combinado guardar por mês. */
    val planned: Cents,
) {
    val percent get() = if (goal.target <= 0) 100 else (saved.coerceAtLeast(0) * 100 / goal.target).coerceAtMost(100).toInt()
}

/** O que sobrou para o salário de [payday], visto na véspera dele. */
data class PastMonth(val payday: LocalDate, val purchases: Cents, val share: Int)

data class Plan(
    val stage: Stage,
    val reason: PlanReason,
    /** Próximo salário. Nulo quando não há entrada certa. */
    val payday: LocalDate?,
    /** Último dia que este dinheiro precisa cobrir. */
    val until: LocalDate,
    /** Quando o mês começou: o último salário ou o primeiro dia no app. */
    val start: LocalDate,
    val daysLeft: Int,
    val dayBudget: Cents,
    val remaining: Cents,
    val weighed: Cents,
    /** A conta até a véspera, linha por linha. A soma é [cash]. */
    val parts: FreeParts,
    /** Compras no cartão que vencem depois do próximo salário. */
    val purchases: Cents,
    /** Máximo de compras que pode ficar para o próximo salário. Zero para quem não depende dele. */
    val allowance: Cents,
    /** O passo deste mês, e quanto ficaria para o próximo salário sem ele. */
    val step: Cents,
    val before: Cents,
    val stepPercent: Int,
    /** Quanto de hoje cabe na conta, quando é menos que [remaining]. */
    val cashToday: Cents?,
    /** Folga que fica na véspera se a pessoa seguir o valor do dia. */
    val spare: Cents,
    val next: NextSalary?,
    val typical: TypicalMonth,
    val short: Shortfall?,
    val reserve: Cents,
    val reserveFirst: Cents,
    val reserveTarget: Cents,
    /** Quanto dá para guardar por mês. Zero quando já há algo combinado ou não é hora. */
    val suggestedSaving: Cents,
    val goals: List<GoalProgress>,
    /** A causa de [dayBudget], linha por linha. */
    val basis: PlanBasis,
) {
    val cash get() = parts.total
    val bills get() = parts.fixed + parts.statements
    /** O que ainda dá para gastar sem usar o próximo salário. Negativo: ele já está sendo usado. */
    val slack get() = cash - purchases
    /** Quanto já andou até a marca da reserva que vem agora. */
    val reserveProgress: Int get() = (if (reserve < reserveFirst) reserveFirst else reserveTarget).let { if (it <= 0) 0 else (reserve.coerceAtLeast(0) * 100 / it).coerceAtMost(100).toInt() }
    /** O que se divide pelos dias: a folga do começo de hoje mais o limite do mês. */
    val pot get() = slack + weighed + allowance
    /** Quanto a pessoa segurou: daria mais por dia, mas o app não libera. */
    val heldBack get() = Math.floorDiv(pot, daysLeft.toLong()) > dayBudget
    val slackPerDay get() = Math.floorDiv(maxOf(0, slack), daysLeft.toLong())
    /**
     * Previsão, não teto: onde as compras chegam na véspera do salário se a pessoa gastar o valor do dia em todos os dias que faltam.
     * É o que já ficou para ele, mais o resto de hoje e os outros dias. O teto do plano é [allowance]; isto é só a conta de [dayBudget] para a frente.
     * Quem passou do valor de hoje não chega mais longe por isso: o que gastou a mais sai dos outros dias. Só não volta atrás do que já foi comprado.
     */
    val forecast: Cents get() = (purchases - maxOf(0, cash)).let { already -> maxOf(0, already, already + remaining + dayBudget * (daysLeft - 1)) }
    /** Quanto as contas fixas e parcelas passam da renda por mês. */
    val fixedOver: Cents? get() = (-typical.left).takeIf { typical.income > 0 && it > 0 }
}

private fun days(from: LocalDate, to: LocalDate) = ChronoUnit.DAYS.between(from, to)

/** O mês da pessoa: começa em um salário e vai até a véspera do próximo. */
internal class Cycle(val start: LocalDate, val payday: LocalDate?, val end: LocalDate, val after: LocalDate, val length: Long)

internal fun Engine.cycle(): Cycle {
    val firstDay = book.accounts.filter { isFree(it.id) }.minOfOrNull { it.openedOn } ?: today
    val ahead = occurrences(today.plusDays(Engine.LOOKAHEAD_DAYS)).filter { it.planned.kind == PlannedKind.INCOME && it.planned.certain && isFree(it.planned.accountId) && it.date > today }
    val main = ahead.map { it.planned }.filter { it.repeat == Repeat.MONTHLY || it.repeat == Repeat.WEEKLY }.distinct()
        .minWithOrNull(compareBy({ -it.monthly() }, { it.date.dayOfMonth }, { it.id }))
    if (main == null) {
        val next = incomeAfter(today)
        val end = next ?: spread()
        return Cycle(minOf(firstDay, today), next, end, end.plusMonths(1), days(end.minusMonths(1), end))
    }
    val next: LocalDate
    val before: LocalDate
    if (main.repeat == Repeat.WEEKLY) {
        // Semana é curta para ser mês: conta do primeiro pagamento do mês até o primeiro do seguinte.
        fun first(month: YearMonth) = datesOf(main, month.atEndOfMonth()).firstOrNull { it >= month.atDay(1) } ?: month.atDay(1)
        val month = YearMonth.from(today)
        val here = first(month)
        next = if (here > today) here else first(month.plusMonths(1))
        before = if (here > today) first(month.minusMonths(1)) else here
        return Cycle(maxOf(before, firstDay), next, next, first(YearMonth.from(next).plusMonths(1)), days(before, next))
    }
    val paydays = ahead.filter { it.planned.id == main.id }
    next = paydays.first().date
    val previous = paydays.first().originalDate.minusMonths(1)
    val received = entries.firstOrNull { it.plannedId == main.id && it.plannedDate == previous && it.date <= today }?.date
    before = received ?: minOf(previous, today)
    val after = paydays.getOrNull(1)?.date?.takeIf { it > next } ?: next.plusMonths(1)
    return Cycle(minOf(maxOf(before, firstDay), today), next, next, after, days(before, next))
}

/** Semana conta 4 vezes na renda, para não prometer o que só vem em mês de cinco. */
internal fun Planned.monthly(): Cents = if (repeat == Repeat.WEEKLY) amount * 4 else amount
internal fun Planned.monthlyCost(): Cents = if (repeat == Repeat.WEEKLY) (amount * 52 + 11) / 12 else amount
internal fun Planned.regularIn(c: Cycle) = !archived && (repeat == Repeat.WEEKLY || repeat == Repeat.MONTHLY) && date < c.after && (until == null || until >= c.end)

internal fun Engine.paysFromFree(p: Planned) = if (p.cardId != null) payingCards.any { it.id == p.cardId } else isFree(p.accountId)
/** Quanto o previsto de guardar tira do dinheiro do dia a dia. */
internal fun Engine.setAside(p: Planned): Cents = (if (isFree(p.accountId)) p.monthlyCost() else 0) - (if (isFree(p.toAccountId)) p.monthlyCost() else 0)

private fun Engine.dueOf(i: Installment): LocalDate = dueOf(payingCards.first { it.id == i.entry.cardId }, i.statement)

/** As compras de dia a dia em um cartão que sai do dinheiro livre, parcela por parcela. */
private fun Engine.parcels(): List<Installment> = payingCards.flatMap { installmentsOf(it.id) }.filter { it.entry.plannedId == null }

/** Comprado neste mês, mas em fatura tão à frente que ainda não aparece: pesa agora do mesmo jeito. */
internal fun Engine.farParcels(card: Card, c: Cycle) = installmentsOf(card.id).filter { it.entry.plannedId == null && it.entry.date >= c.start && it.number == it.entry.firstInstallment && it.number == 1 && dueOf(it) >= c.after }
internal fun Engine.farRefunds(card: Card, c: Cycle) = entries.filter { it.kind == EntryKind.CARD_REFUND && it.cardId == card.id && it.date >= c.start && statementMonthOf(it)?.let { m -> dueOf(card, m) >= c.after } == true }

/** Parcelas de compras de outros meses que vencem no período seguinte, e as faturas informadas adiantado. */
internal fun Engine.runningParcels(c: Cycle) = parcels().filter { it.number > 1 && (it.entry.date < c.start || it.entry.outsideDay) && dueOf(it) >= c.end && dueOf(it) < c.after }
internal fun Engine.openedAhead(c: Cycle) = book.entries.filter { e -> !e.deleted && e.kind == EntryKind.CARD_OPENING && payingCards.any { it.id == e.cardId && statementMonthOf(e)!! > statementMonthFor(it, e.date) } }
    .filter { e -> dueOf(payingCards.first { it.id == e.cardId }, statementMonthOf(e)!!).let { it >= c.end && it < c.after } }

/** O que um lançamento tira da folga: no crédito, a primeira parcela e as que vencem antes de [after]. */
internal fun Engine.weight(e: Entry, after: LocalDate): Cents {
    val card = payingCards.firstOrNull { it.id == e.cardId }
    return when (e.kind) {
        EntryKind.EXPENSE -> if (isFree(e.accountId)) e.amount else 0
        EntryKind.ACCOUNT_REFUND -> if (isFree(e.accountId)) -e.amount else 0
        EntryKind.CARD_PURCHASE -> if (card == null) 0 else installmentsOf(card.id).filter { it.entry.id == e.id }.filterIndexed { i, p -> i == 0 || dueOf(p) < after }.sumOf { it.amount }
        EntryKind.CARD_REFUND -> if (card == null) 0 else -e.amount
        EntryKind.ADJUSTMENT -> if (card != null) e.amount else if (e.cardId == null && isFree(e.accountId)) -e.amount else 0
        else -> 0
    }
}

/** O que foi gasto no dia a dia desde o começo do mês, até onde dá para saber. Ajuste de saldo é gasto esquecido; guardar por conta própria também conta. */
private fun Engine.spentSince(c: Cycle): List<Entry> {
    val since = entries.filter { it.date in c.start..today && it.plannedId == null && !it.outsideDay }
    val calm = entries.filter { it.outsideDay && it.groupId != null }.map { it.groupId }.toSet()
    return since.filter { it.kind != EntryKind.TRANSFER && it.kind != EntryKind.CARD_OPENING && (it.kind != EntryKind.ADJUSTMENT || it.groupId == null || it.groupId !in calm) }
}

private fun Engine.movedAway(c: Cycle): Cents = maxOf(0, entries.filter { it.date in c.start..today && it.plannedId == null && it.kind == EntryKind.TRANSFER }
    .sumOf { (if (isFree(it.accountId)) it.amount else 0L) - (if (isFree(it.toAccountId)) it.amount else 0L) })

/** A parte que não depende da divisão pelos dias. */
private class Measure(
    val cycle: Cycle, val parts: FreeParts, val purchases: Cents, val purchasesInWindow: Cents, val here: List<Engine.Move>, val ahead: List<Engine.Move>, val balances: List<Pair<LocalDate, Cents>>,
) {
    val slack get() = parts.total - purchases
    private fun sum(flow: Engine.Flow) = ahead.filter { it.flow == flow }.sumOf { it.amount }
    val incomeNext = sum(Engine.Flow.INCOME)
    val savingNext = -sum(Engine.Flow.TRANSFER)
    /** Contas fixas de conta e de cartão: o que sobra das faturas depois de tirar as compras. */
    val fixedNext = -sum(Engine.Flow.FIXED) - sum(Engine.Flow.SCHEDULED) - sum(Engine.Flow.STATEMENT) - purchasesInWindow
    val leftNext get() = incomeNext - fixedNext - savingNext
    val short: Shortfall? = balances.firstOrNull { it.second < 0 }?.let { (date, _) -> Shortfall(date, -balances.minOf { it.second }) }

    /** O dia em que o saldo fica mais baixo. */
    val worst: LocalDate get() = balances.minBy { it.second }.first

    private fun daysTo(date: LocalDate, today: LocalDate, turn: LocalDate) = minOf(days(today, date) + 1, days(today, turn)).coerceAtLeast(1)

    /** O dia que limita quanto tirar da conta sem ficar negativo, e por quantos dias se divide. Com [turn], a conta só precisa durar até esse dia. */
    fun tightest(today: LocalDate, turn: LocalDate): Pair<LocalDate, Long> =
        balances.minBy { (date, value) -> Math.floorDiv(value, daysTo(date, today, turn)) }.first.let { it to daysTo(it, today, turn) }

    fun cashPerDay(today: LocalDate, turn: LocalDate = cycle.end): Cents = tightest(today, turn).let { (date, days) -> maxOf(0, Math.floorDiv(balances.first { it.first == date }.second, days)) }

    /** O que forma o saldo de [date]. [now] é o saldo de agora: a diferença é o que já saiu da conta hoje. */
    fun accountParts(date: LocalDate, now: Cents): List<BasisPart> {
        fun line(line: BasisLine, flow: Engine.Flow) = BasisPart(line, here.filter { it.flow == flow && it.date <= date }.sumOf { it.amount }, date)
        return listOf(
            BasisPart(BasisLine.BALANCE, now), line(BasisLine.INCOME, Engine.Flow.INCOME), line(BasisLine.STATEMENTS, Engine.Flow.STATEMENT), line(BasisLine.FIXED, Engine.Flow.FIXED),
            line(BasisLine.TRANSFERS, Engine.Flow.TRANSFER), line(BasisLine.SCHEDULED, Engine.Flow.SCHEDULED), BasisPart(BasisLine.SPENT_TODAY, parts.balance - now),
        )
    }
}

/** Fora o saldo, linha zerada não conta nada a ninguém. */
private fun basis(rule: PlanRule, parts: List<BasisPart>, days: Long, until: LocalDate, tight: LocalDate? = null, cardTurns: LocalDate? = null) =
    PlanBasis(rule, parts.filter { it.amount != 0L || it.line == BasisLine.BALANCE }, days.toInt(), until, tight, cardTurns)

private fun Engine.measure(c: Cycle): Measure {
    val start = book.accounts.filter { isFree(it.id) }.sumOf { balance(it.id) }
    val all = moves(c.after.minusDays(1))
    val (here, ahead) = all.partition { it.date < c.end }
    fun sum(flow: Engine.Flow) = here.filter { it.flow == flow }.sumOf { it.amount }
    val parts = FreeParts(start, sum(Engine.Flow.INCOME), -sum(Engine.Flow.STATEMENT), -sum(Engine.Flow.FIXED), sum(Engine.Flow.TRANSFER), sum(Engine.Flow.SCHEDULED))

    var inWindow: Cents = 0
    var later: Cents = 0
    payingCards.forEach { card ->
        val subscriptions = installmentsOf(card.id).filter { it.entry.plannedId != null }.groupBy { it.statement }.mapValues { (_, l) -> l.sumOf { it.amount } }
        statements(card.id).filter { it.due >= c.end && it.due < c.after }.forEach { s ->
            inWindow += maxOf(0, s.outstanding - (subscriptions[s.month] ?: 0))
        }
        later += maxOf(0, farParcels(card, c).sumOf { it.amount } - farRefunds(card, c).sumOf { it.amount })
    }
    val points = (here.flatMap { listOf(it.date, it.date.minusDays(1)) } + c.end.minusDays(1)).filter { it >= today && it < c.end }.distinct().sorted()
    return Measure(c, parts, inWindow + later, inWindow, here, ahead, points.map { day -> day to start + here.filter { it.date <= day }.sumOf { it.amount } })
}

private fun Engine.typical(c: Cycle): TypicalMonth {
    val regular = book.planned.filter { it.regularIn(c) }
    return TypicalMonth(
        income = regular.filter { it.kind == PlannedKind.INCOME && it.certain && isFree(it.accountId) }.sumOf { it.monthly() },
        fixed = regular.filter { it.kind == PlannedKind.EXPENSE && paysFromFree(it) }.sumOf { it.monthlyCost() },
        saving = regular.filter { it.kind == PlannedKind.TRANSFER }.sumOf { setAside(it) },
        installments = runningParcels(c).sumOf { it.amount } + openedAhead(c).sumOf { it.amount },
    )
}

/** A mesma linha duas vezes vira uma: gasto de hoje no débito e no crédito. */
private fun PlanBasis.merged() = copy(parts = parts.groupBy { it.line }.map { (_, l) -> l.first().copy(amount = l.sumOf { it.amount }) }.filter { it.amount != 0L || it.line == BasisLine.BALANCE })

/** O plano de hoje, ou nulo se ainda falta saber o saldo. */
fun Engine.plan(): Plan? {
    if (book.accounts.none { !it.archived && it.countsAsFree }) return null
    val c = cycle()
    val now = measure(c)
    val typical = typical(c)
    val left = maxOf(0, if (typical.income == 0L) 0 else typical.left)
    val today = today
    val daysLeft = days(today, c.end).coerceAtLeast(1)

    val todays = todaysSpending()
    val weighed = todays.sumOf { weight(it, c.after) }
    val morning = now.slack + weighed
    val spent = spentSince(c)
    val atStart = now.slack + spent.sumOf { weight(it, c.after) } + movedAway(c)

    // O limite do mês: o que pode ficar para o próximo salário, já com um passo a menos.
    val percent = book.settings.stepPercent.coerceIn(0, 100)
    val share = minOf(days(c.start, c.end), c.length)
    val floor = left * share * (100 - percent) / (c.length * 100)
    val daily = spent.map { it.id }.toSet()
    val old = payingCards.sumOf { card ->
        val before = installmentsOf(card.id).filter { it.entry.plannedId == null && it.entry.id !in daily }.sumOf { p -> p.amount.takeIf { dueOf(p) >= c.start && dueOf(p) < c.after } ?: 0 }
        before + entries.filter { it.cardId == card.id && (it.kind == EntryKind.CARD_OPENING || it.kind == EntryKind.CARD_REFUND) && it.id !in daily }
            .filter { e -> dueOf(card, statementMonthOf(e)!!).let { it >= c.start && it < c.after } }.sumOf { if (it.kind == EntryKind.CARD_REFUND) -it.amount else it.amount }
    }.coerceAtLeast(0)
    val allowance = minOf(maxOf(0, floor - atStart), old * 2)

    val both = morning + now.leftNext
    val reachable = Math.floorDiv(both, daysLeft)
    val eve = c.end.minusDays(1)
    // Cada regra que vence deixa aqui a conta que fez. O valor e a explicação nascem na mesma linha.
    val free = now.accountParts(eve, now.parts.balance) + BasisPart(BasisLine.PURCHASES, -now.purchases) + BasisPart(BasisLine.SPENT_TODAY, weighed)
    val following = c.after.minusDays(1).let { listOf(BasisPart(BasisLine.NEXT_INCOME, now.incomeNext, it), BasisPart(BasisLine.NEXT_FIXED, -now.fixedNext, it), BasisPart(BasisLine.NEXT_SAVING, -now.savingNext, it)) }
    var budget: Cents
    var basis: PlanBasis
    if (allowance > 0) {
        budget = Math.floorDiv(morning + allowance, daysLeft)
        basis = basis(PlanRule.STEP_LIMIT, free + BasisPart(BasisLine.ALLOWANCE, allowance), daysLeft, eve)
        if (left / c.length < budget) {
            budget = left / c.length
            basis = basis(
                PlanRule.STEP_INCOME,
                listOf(BasisPart(BasisLine.MONTH_INCOME, typical.income), BasisPart(BasisLine.MONTH_FIXED, -typical.fixed), BasisPart(BasisLine.MONTH_SAVING, -typical.saving), BasisPart(BasisLine.MONTH_INSTALLMENTS, -typical.installments)),
                c.length, eve,
            )
        }
        if (reachable < budget) { budget = reachable; basis = basis(PlanRule.STEP_NEXT, free + following, daysLeft, eve) }
    } else {
        budget = Math.floorDiv(morning, daysLeft)
        basis = basis(PlanRule.MONEY, free, daysLeft, eve)
        if (c.payday != null) Math.floorDiv(both, days(today, c.after)).let { if (it < budget) { budget = it; basis = basis(PlanRule.SPREAD, free + following, days(today, c.after), c.after.minusDays(1)) } }
    }

    // Compra de hoje em fatura que vence antes do salário é dinheiro da conta.
    val early = if (todays.isEmpty()) now else Engine(book.copy(entries = entries - todays.toSet()), today).let { e -> e.measure(c) }
    fun turns(day: LocalDate) = c.payday != null && payingCards.any { dueOf(it, statementMonthFor(it, day)) >= c.end }
    val turn = generateSequence(today) { it.plusDays(1) }.takeWhile { it < c.end }.firstOrNull(::turns) ?: c.end
    val usesCard = old > 0 && turn == today
    val inAccount = early.cashPerDay(today)
    if (!usesCard) {
        val stop = if (old > 0) maxOf(turn, today.plusDays(1)) else c.end
        val limit = early.cashPerDay(today, stop)
        if (limit < budget) {
            budget = limit
            val (day, days) = early.tightest(today, stop)
            basis = basis(PlanRule.CASH_ACCOUNT, early.accountParts(day, now.parts.balance), days, today.plusDays(days - 1), day, stop.takeIf { it <= day && it < c.end })
        }
    }
    if (payingCards.isNotEmpty() && payingCards.all { it.limit > 0 }) {
        val onCard = todays.filter { it.cardId != null }.sumOf { it.signed() }
        val limits = payingCards.sumOf { maxOf(0, availableLimit(it.id)) }
        val reach = Math.floorDiv(maxOf(0, early.parts.total) + limits + onCard, daysLeft)
        if (reach < budget) {
            budget = reach
            // Conta no vermelho na véspera é SHORT, logo abaixo: aqui o total da conta nunca é negativo.
            basis = basis(PlanRule.CASH_CARD, early.accountParts(eve, now.parts.balance) + BasisPart(BasisLine.CARD_LIMIT, limits) + BasisPart(BasisLine.SPENT_TODAY, onCard), daysLeft, eve)
        }
    }
    val short = now.short
    if (early.short != null) {
        budget = 0
        // O mesmo aperto que a tela mostra: o de agora ou, se um estorno de hoje já cobriu, o do começo do dia.
        val tight = if (short != null) now else early
        basis = basis(PlanRule.SHORT, tight.accountParts(tight.worst, now.parts.balance), 0, tight.worst, tight.short!!.date)
    }
    budget = maxOf(0, budget)
    val remaining = budget - weighed
    val cashToday = maxOf(0, inAccount - (early.parts.total - now.parts.total)).takeIf { usesCard && it < remaining }

    val step = if (allowance > 0) left * percent * share / (c.length * 100) else 0
    val reserve = book.accounts.filter { !it.archived && it.kind == AccountKind.RESERVE && !it.countsAsFree }.sumOf { balance(it.id) }
    val firstMark = (left + maxOf(0, typical.saving)) / 4 / TENS * TENS
    val target = maxOf(typical.fixed, firstMark)
    val over = typical.income > 0 && typical.left < 0
    val stage = when {
        early.short != null || over -> Stage.CLOSE_MONTH
        allowance > 0 -> Stage.DEPEND_LESS
        reserve < target || target == 0L && reserve <= 0 -> Stage.RESERVE
        else -> Stage.GOALS
    }
    return Plan(
        stage, basis.rule.reason, c.payday, eve, c.start, daysLeft.toInt(), budget, remaining, weighed, now.parts, now.purchases, allowance,
        step = step, before = allowance + step, stepPercent = percent,
        cashToday = cashToday, spare = maxOf(0, morning - budget * daysLeft),
        next = c.payday?.let { NextSalary(it, now.incomeNext, now.fixedNext, now.savingNext, maxOf(0, now.purchases - maxOf(0, now.parts.total))) },
        typical = typical, short = short ?: early.short, reserve = reserve, reserveFirst = minOf(firstMark, target), reserveTarget = target,
        suggestedSaving = if ((stage == Stage.RESERVE || stage == Stage.GOALS) && typical.saving <= 0) left * percent / 100 / TENS * TENS else 0,
        goals = book.settings.goals.mapNotNull { progress(it, c) },
        basis = basis.merged(),
    )
}

private const val TENS = 10_00L

private fun Engine.progress(goal: Goal, c: Cycle): GoalProgress? {
    val account = book.accounts.firstOrNull { it.id == goal.accountId && !it.archived } ?: return null
    val saved = balance(account.id)
    val missing = maxOf(0, goal.target - saved)
    val paydays = if (goal.until == null) 0 else generateSequence(0L) { it + 1 }.map { c.end.plusMonths(it) }.takeWhile { it <= goal.until }.count()
    val planned = book.planned.filter { it.regularIn(c) && it.kind == PlannedKind.TRANSFER && it.toAccountId == account.id }.sumOf { it.monthly() }
    return GoalProgress(goal, saved, missing, paydays, if (goal.until == null) null else (missing + maxOf(1, paydays) - 1) / maxOf(1, paydays), planned)
}

/** Só o valor do dia, para o "amanhã" não chamar o amanhã do amanhã. */
internal fun Engine.organized(o: Overview): Overview {
    val plan = plan() ?: return o
    val arriving = occurrences(today).filter { it.planned.kind == PlannedKind.INCOME && it.planned.certain && it.date == today }.map { realize(it) }
    return o.copy(
        dayBudget = plan.dayBudget, remainingToday = plan.remaining, weighedToday = plan.weighed, laterToday = maxOf(0, o.spentToday - plan.weighed),
        cutoff = plan.until.plusDays(1), daysLeft = plan.daysLeft, shortfall = plan.short, laterShortfall = null, after = null, levelUntil = null,
        tomorrow = Engine(with(arriving).book, today.plusDays(1)).plan()?.dayBudget ?: 0, plan = plan,
    )
}

/** O que ficou para cada salário, visto na véspera, do mais antigo ao mais novo. Sai dos próprios lançamentos. */
fun Engine.planHistory(limit: Int = 6): List<PastMonth> {
    val first = book.accounts.filter { isFree(it.id) }.minOfOrNull { it.openedOn } ?: return emptyList()
    val found = mutableListOf<PastMonth>()
    var day = today
    while (found.size < limit) {
        val start = Engine(book.copy(entries = entries.filter { it.date <= day }), day).cycle().start
        if (start <= first) break
        val eve = start.minusDays(1)
        val next = Engine(book.copy(entries = entries.filter { it.date <= eve }), eve).plan()?.next ?: break
        found += PastMonth(start, next.purchases, next.purchasesShare)
        day = eve
    }
    return found.reversed()
}
