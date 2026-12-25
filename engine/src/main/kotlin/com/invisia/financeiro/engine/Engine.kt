package com.invisia.financeiro.engine

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Todas as contas do app, vistas de um dia. Não guarda estado nem conhece Android:
 * o mesmo livro e o mesmo dia dão sempre os mesmos números.
 */
class Engine(val book: Book, val today: LocalDate) {

    internal val entries = book.entries.filter { !it.deleted }
    private val accounts = book.accounts.associateBy { it.id }
    private val cards = book.cards.associateBy { it.id }

    // ---------------------------------------------------------------- contas

    fun balance(accountId: Long): Cents = balanceAt(accountId, today)

    fun balanceAt(accountId: Long, date: LocalDate): Cents {
        val account = accounts[accountId] ?: return 0
        return account.openingBalance + entries.filter { it.date <= date && it.date >= account.openedOn }.sumOf { it.effectOn(accountId) }
    }

    internal fun Entry.effectOn(id: Long): Cents = when (kind) {
        EntryKind.EXPENSE, EntryKind.STATEMENT_PAYMENT -> if (accountId == id) -amount else 0
        EntryKind.INCOME, EntryKind.ACCOUNT_REFUND, EntryKind.ADJUSTMENT -> if (accountId == id) amount else 0
        EntryKind.TRANSFER -> (if (toAccountId == id) amount else 0) - (if (accountId == id) amount else 0)
        EntryKind.CARD_PURCHASE, EntryKind.CARD_REFUND, EntryKind.CARD_OPENING -> 0
    }

    /** Conta que entra no livre. Sem conta informada, supõe que sim: é dinheiro do dia a dia. */
    internal fun isFree(accountId: Long?) = accountId == null || accounts[accountId]?.let { it.countsAsFree && !it.archived } ?: true

    private fun Card.weighsOnFree() = isFree(payFromAccountId)

    /** O ajuste que faz o saldo do app bater com o do banco, ou nulo se já bate. */
    fun reconcileAccount(accountId: Long, realBalance: Cents): Entry? =
        (realBalance - balance(accountId)).takeIf { it != 0L }?.let {
            Entry(kind = EntryKind.ADJUSTMENT, amount = it, date = today, accountId = accountId, description = "Ajuste de saldo")
        }

    /** Primeiro saldo informado depois: corrige o ponto de partida, sem ajuste. */
    fun informBalance(accountId: Long, realBalance: Cents): Account = accounts.getValue(accountId).let {
        it.copy(openingBalance = it.openingBalance + realBalance - balance(accountId), balancePending = false, checkedOn = today)
    }

    // ---------------------------------------------------------------- faturas

    fun closingOf(card: Card, month: YearMonth): LocalDate = month.atDay(minOf(card.closingDay, month.lengthOfMonth()))

    fun dueOf(card: Card, month: YearMonth): LocalDate {
        val dueMonth = if (card.dueDay > card.closingDay) month else month.plusMonths(1)
        return dueMonth.atDay(minOf(card.dueDay, dueMonth.lengthOfMonth()))
    }

    /** Compra no dia do fechamento já entra na fatura seguinte. */
    fun statementMonthFor(card: Card, date: LocalDate): YearMonth =
        YearMonth.from(date).let { if (date < closingOf(card, it)) it else it.plusMonths(1) }

    private val installmentsByCard: Map<Long, List<Installment>> =
        entries.filter { it.cardId != null && it.kind == EntryKind.CARD_PURCHASE }.flatMap(::split).groupBy { it.entry.cardId!! }

    fun installmentsOf(cardId: Long): List<Installment> = installmentsByCard[cardId].orEmpty()

    private fun split(entry: Entry): List<Installment> {
        val card = cards[entry.cardId] ?: return emptyList()
        val count = (entry.installments - entry.firstInstallment + 1).coerceAtLeast(1)
        val first = statementOf(entry, card)
        val each = entry.amount / count
        return List(count) { i ->
            Installment(
                entry = entry,
                number = entry.firstInstallment + i,
                amount = if (i == 0) entry.amount - each * (count - 1) else each,
                date = entry.date.plusMonths(i.toLong()),
                statement = first.plusMonths(i.toLong()),
            )
        }
    }

    private fun statementOf(entry: Entry, card: Card): YearMonth =
        entry.statement ?: statementMonthFor(card, entry.date).plusMonths(entry.statementShift.toLong())

    private val statementsByCard: Map<Long, List<Statement>> = book.cards.associate { it.id to buildStatements(it) }

    fun statements(cardId: Long): List<Statement> = statementsByCard[cardId].orEmpty()

    private fun buildStatements(card: Card): List<Statement> {
        val totals = sortedMapOf<YearMonth, Cents>()
        val paid = mutableMapOf<YearMonth, Cents>()
        fun add(month: YearMonth, amount: Cents) { totals.merge(month, amount, Long::plus) }

        installmentsOf(card.id).forEach { add(it.statement, it.amount) }
        entries.filter { it.cardId == card.id }.forEach {
            when (it.kind) {
                EntryKind.CARD_OPENING, EntryKind.ADJUSTMENT -> add(statementOf(it, card), it.amount)
                EntryKind.CARD_REFUND -> add(statementOf(it, card), -it.amount)
                EntryKind.STATEMENT_PAYMENT -> statementOf(it, card).let { m -> add(m, 0); paid.merge(m, it.amount, Long::plus) }
                else -> Unit
            }
        }
        val open = statementMonthFor(card, today)
        val first = minOf(totals.keys.firstOrNull() ?: open, open)
        val last = maxOf(totals.keys.lastOrNull() ?: open, open.plusMonths(1))
        var credit: Cents = 0
        return generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= last }.map { month ->
            val total = totals[month] ?: 0
            val settled = paid[month] ?: 0
            val carried = credit
            val rest = total + carried - settled
            credit = minOf(0, rest)
            val outstanding = maxOf(0, rest)
            val closing = closingOf(card, month)
            val due = dueOf(card, month)
            Statement(
                card.id, month, closing, due, total, settled, carried, outstanding,
                status = when {
                    month > open -> StatementStatus.FUTURE
                    month == open -> StatementStatus.OPEN
                    outstanding == 0L -> StatementStatus.PAID
                    today > due -> StatementStatus.OVERDUE
                    else -> StatementStatus.CLOSED
                },
            )
        }.toList()
    }

    fun statement(cardId: Long, month: YearMonth): Statement =
        statements(cardId).firstOrNull { it.month == month } ?: cards.getValue(cardId).let { card ->
            val open = statementMonthFor(card, today)
            Statement(
                cardId, month, closingOf(card, month), dueOf(card, month), 0, 0, 0, 0,
                if (month > open) StatementStatus.FUTURE else if (month == open) StatementStatus.OPEN else StatementStatus.PAID,
            )
        }

    fun openStatement(cardId: Long): Statement = statement(cardId, statementMonthFor(cards.getValue(cardId), today))

    fun availableLimit(cardId: Long): Cents = (cards[cardId]?.limit ?: 0) - statements(cardId).sumOf { it.outstanding }

    /** O ajuste que faz a fatura do app bater com a do banco, ou nulo se já bate. */
    fun reconcileStatement(cardId: Long, realOutstanding: Cents, month: YearMonth = openStatement(cardId).month): Entry? {
        val current = statement(cardId, month).let { it.total + it.carried - it.paid }
        return (realOutstanding - current).takeIf { it != 0L }?.let {
            Entry(kind = EntryKind.ADJUSTMENT, amount = it, date = today, cardId = cardId, statement = month, description = "Ajuste de fatura")
        }
    }

    /** Passa para a fatura aberta o que faltou pagar em uma antiga. */
    fun rollOver(cardId: Long, month: YearMonth): List<Entry> {
        val rest = statement(cardId, month).outstanding
        val open = openStatement(cardId).month
        if (rest == 0L || month >= open) return emptyList()
        fun adjust(amount: Cents, to: YearMonth) =
            Entry(kind = EntryKind.ADJUSTMENT, amount = amount, date = today, cardId = cardId, statement = to, description = "Resto da fatura anterior")
        return listOf(adjust(-rest, month), adjust(rest, open))
    }

    // ---------------------------------------------------------------- previstos

    /** Previstos ainda não realizados até [until], inclusive os atrasados, em ordem de data. */
    fun occurrences(until: LocalDate): List<Occurrence> {
        val done = entries.filter { it.plannedId != null }.mapTo(HashSet()) { it.plannedId to (it.plannedDate ?: it.date) }
        val changes = book.overrides.associateBy { it.plannedId to it.date }
        val moved = book.overrides.filter { it.newDate != null }.groupBy({ it.plannedId }, { it.date })
        return book.planned.filter { !it.archived }.flatMap { planned ->
            (datesOf(planned, until) + moved[planned.id].orEmpty().filter { it > until }).mapNotNull { date ->
                val key = planned.id to date
                val change = changes[key]
                if (key in done || change?.skipped == true) null
                else Occurrence(planned, date, change?.newDate ?: date, change?.amount ?: planned.amount)
            }
        }.filter { it.date <= until }.sortedWith(compareBy({ it.date }, { it.planned.id }))
    }

    /** O mesmo previsto começando na próxima data que ainda não passou. Nulo se já acabou. */
    fun fromNow(planned: Planned): Planned? = Engine(book.copy(planned = listOf(planned.copy(archived = false)), overrides = emptyList(), entries = emptyList()), today)
        .occurrences(today.plusDays(LOOKAHEAD_DAYS)).firstOrNull { it.date >= today }?.let { planned.copy(archived = false, date = it.date) }

    internal fun datesOf(planned: Planned, until: LocalDate): List<LocalDate> {
        val last = minOf(planned.until ?: until, until)
        fun nth(i: Long) = when (planned.repeat) {
            Repeat.NONE -> planned.date
            Repeat.WEEKLY -> planned.date.plusWeeks(i)
            Repeat.MONTHLY -> planned.date.plusMonths(i)
            Repeat.YEARLY -> planned.date.plusYears(i)
        }
        if (planned.repeat == Repeat.NONE) return listOf(planned.date).filter { it <= last }
        return generateSequence(0L) { it + 1 }.map(::nth).takeWhile { it <= last }.toList()
    }

    // ---------------------------------------------------------------- livre e número do dia

    internal enum class Flow { INCOME, STATEMENT, FIXED, TRANSFER, SCHEDULED }

    /** Dinheiro do livre que entra (positivo) ou sai (negativo) em um dia, e de onde ele vem: um previsto, um lançamento ou a fatura [month] do cartão. */
    internal data class Move(val date: LocalDate, val amount: Cents, val flow: Flow, val occurrence: Occurrence? = null, val entry: Entry? = null, val cardId: Long? = null, val month: YearMonth? = null)

    private val nextIncome: LocalDate? by lazy { incomeAfter(today) }

    /** Próxima receita certa que muda o ciclo. Mesada ou Pix avulso entram na conta, mas não encerram o mês de quem tem salário. */
    internal fun incomeAfter(day: LocalDate): LocalDate? {
        val incomes = occurrences(day.plusDays(LOOKAHEAD_DAYS))
            .filter { it.planned.kind == PlannedKind.INCOME && it.planned.certain && isFree(it.planned.accountId) && it.date > day }
        val regular = incomes.filter { it.planned.repeat == Repeat.WEEKLY || it.planned.repeat == Repeat.MONTHLY }
        val biggest = regular.maxOfOrNull { it.planned.amount } ?: return incomes.firstOrNull()?.date
        return regular.first { it.planned.amount * 2 >= biggest }.date
    }

    internal val payingCards = book.cards.filter { !it.archived && it.weighsOnFree() }

    /** O cartão do dia a dia: o mais usado nos últimos 60 dias ou, sem uso, o que fecha antes. */
    fun mainCard(): Card? {
        val uses = entries.filter { it.kind == EntryKind.CARD_PURCHASE && it.plannedId == null && !it.outsideDay && it.date in today.minusDays(60)..today }.groupingBy { it.cardId }.eachCount()
        return payingCards.minWithOrNull(compareBy({ -(uses[it.id] ?: 0) }, { closingOf(it, statementMonthFor(it, today)) }))
    }

    private fun cutoffAfter(day: LocalDate): LocalDate? = when (book.settings.cut) {
        DayCut.STATEMENT_CLOSING -> mainCard()?.let { closingOf(it, statementMonthFor(it, day)) } ?: incomeAfter(day)
        else -> incomeAfter(day)
    }

    private fun cutoff(): LocalDate {
        return when (book.settings.cut) {
            DayCut.NEXT_INCOME -> nextIncome ?: spread()
            DayCut.MONTH_END -> YearMonth.from(today).plusMonths(1).atDay(1)
            DayCut.STATEMENT_CLOSING ->
                mainCard()?.let { closingOf(it, statementMonthFor(it, today)) } ?: nextIncome ?: spread()
        }
    }

    internal fun spread(): LocalDate =
        book.settings.spreadUntil?.takeIf { it > today } ?: today.plusDays(book.settings.spreadDays.coerceAtLeast(1).toLong())

    internal fun moves(until: LocalDate): List<Move> {
        val pending = occurrences(until)
        val result = mutableListOf<Move>()

        pending.forEach { o ->
            val p = o.planned
            when (p.kind) {
                PlannedKind.INCOME ->
                    if (p.certain && o.date >= today && isFree(p.accountId)) result += Move(o.date, o.amount, Flow.INCOME, o)
                PlannedKind.EXPENSE ->
                    if (p.cardId == null && isFree(p.accountId)) result += Move(maxOf(o.date, today), -o.amount, Flow.FIXED, o)
                PlannedKind.TRANSFER -> {
                    val delta = (if (isFree(p.toAccountId)) o.amount else 0) - (if (isFree(p.accountId)) o.amount else 0)
                    // Dinheiro que vem da reserva e atrasou não conta; guardar atrasado continua combinado.
                    if (delta != 0L && (o.date >= today || delta < 0)) result += Move(maxOf(o.date, today), delta, Flow.TRANSFER, o)
                }
            }
        }

        val onCard = pending.filter { it.planned.kind == PlannedKind.EXPENSE && it.planned.cardId != null }.groupBy { it.planned.cardId }
        payingCards.forEach { card ->
            val expected = onCard[card.id].orEmpty().groupBy { statementMonthFor(card, maxOf(it.date, today)) }
                .mapValues { (_, l) -> l.sumOf { it.amount } }
            val known = statements(card.id).associateBy { it.month }
            // O crédito de um estorno ou pagamento a mais cobre também o previsto do mesmo cartão.
            var credit: Cents = 0
            (known.keys + expected.keys).sorted().forEach { month ->
                val s = known[month]
                val rest = (s?.let { it.total - it.paid } ?: 0) + (expected[month] ?: 0) + credit
                credit = minOf(0, rest)
                val amount = maxOf(0, rest)
                val due = maxOf(dueOf(card, month), today)
                if (amount != 0L && due <= until) result += Move(due, -amount, Flow.STATEMENT, cardId = card.id, month = month)
            }
        }

        entries.filter { it.date > today && it.date <= until }.forEach { e ->
            val delta = book.accounts.filter { isFree(it.id) && it.openedOn <= e.date }.sumOf { e.effectOn(it.id) }
            if (delta != 0L) result += Move(e.date, delta, Flow.SCHEDULED, entry = e)
        }
        return result
    }

    private data class Daily(val amount: Cents, val date: LocalDate, val days: Int)

    /** O núcleo do cálculo, sem a parte de "hoje já gastei". */
    private inner class Projection(val cutoff: LocalDate = cutoff()) {
        val daysLeft = ChronoUnit.DAYS.between(today, cutoff).toInt().coerceAtLeast(1)
        val lastFree: LocalDate = cutoff.minusDays(1)
        val horizon: LocalDate = maxOf(lastFree, payingCards.maxOfOrNull { dueOf(it, statementMonthFor(it, minOf(today, lastFree))) } ?: lastFree)
        val start = book.accounts.filter { isFree(it.id) }.sumOf { balance(it.id) }
        val moves = moves(horizon)

        /** O mesmo livro, com outro fim. */
        fun withCutoff(other: LocalDate) = Projection(other)

        fun at(date: LocalDate) = start + moves.filter { it.date <= date }.sumOf { it.amount }

        // O saldo só muda nos dias de movimento; entre eles, o aperto é na véspera do próximo.
        val checkpoints: List<LocalDate> =
            (moves.flatMap { listOf(it.date, it.date.minusDays(1)) } + lastFree + horizon).filter { it in today..horizon }.distinct().sorted()

        val balances = checkpoints.associateWith(::at)
        val freeDate = checkpoints.filter { it >= lastFree }.minBy { balances.getValue(it) }
        val free = balances.getValue(freeDate)
        val shortfall = balances.entries.firstOrNull { it.value < 0 }?.let { (date, _) ->
            Shortfall(date, -balances.values.min())
        }

        /** Maior gasto diário que não deixa nenhum dia negativo, contando a partir de [from]. */
        fun dailyFrom(from: LocalDate, days: Int): Daily = checkpoints.filter { it >= from }.map { date ->
            val elapsed = minOf(ChronoUnit.DAYS.between(from, date) + 1, days.toLong())
            Daily(Math.floorDiv(balances.getValue(date), elapsed), date, elapsed.toInt())
        }.minBy { it.amount }.let { it.copy(amount = maxOf(0, it.amount)) }

        fun parts(date: LocalDate = freeDate): FreeParts {
            fun sum(flow: Flow) = moves.filter { it.flow == flow && it.date <= date }.sumOf { it.amount }
            return FreeParts(start, sum(Flow.INCOME), -sum(Flow.STATEMENT), -sum(Flow.FIXED), sum(Flow.TRANSFER), sum(Flow.SCHEDULED))
        }
    }

    /** Gasto do dia a dia: não estava previsto e sai do dinheiro livre. */
    internal fun Entry.isDiscretionary() = plannedId == null && !outsideDay && when (kind) {
        EntryKind.EXPENSE, EntryKind.ACCOUNT_REFUND -> isFree(accountId)
        EntryKind.CARD_PURCHASE, EntryKind.CARD_REFUND -> cards[cardId]?.weighsOnFree() == true
        else -> false
    }

    internal fun Entry.signed() = if (kind == EntryKind.CARD_REFUND || kind == EntryKind.ACCOUNT_REFUND) -amount else amount

    fun overview(): Overview = if (book.settings.organize) organized(byPeriod()) else byPeriod()

    /** O número pela regra da seção 9: a conta dividida até a próxima entrada. */
    private fun byPeriod(): Overview {
        val now = Projection()
        val todays = todaysSpending()
        val morning = if (todays.isEmpty()) now else
            Engine(book.copy(entries = entries - todays.toSet()), today).Projection()
        val plain = morning.dailyFrom(today, morning.daysLeft)
        val nowLong = now.longer()
        val long = if (todays.isEmpty()) nowLong else nowLong?.let { morning.withCutoff(it.cutoff) }
        val level = long?.dailyFrom(today, long.daysLeft)
        val leveled = level != null && level.amount < plain.amount
        val daily = if (leveled) level!! else plain
        val budget = daily.amount
        // O gasto de hoje pesa no primeiro período pelo que vence nele; no segundo, até a fatura que está aberta hoje. Vale o limite mais curto.
        val remaining = minOf(plain.amount - (morning.free - now.free), if (level == null) Long.MAX_VALUE else level.amount - (long.at(long.horizon) - nowLong!!.at(long.horizon)))
        val weighed = budget - remaining
        val spentToday = todays.sumOf { it.signed() }
        val pace = pace()
        val restOfToday = maxOf(0, pace - spentToday)
        val optimistic = occurrences(now.horizon)
            .filter { it.planned.kind == PlannedKind.INCOME && !it.planned.certain && it.date >= today && isFree(it.planned.accountId) }
            .sumOf { it.amount }
        val leftover = now.at(now.horizon)
        val outside = book.accounts.filter { !it.archived && !it.countsAsFree }

        return Overview(
            free = now.free,
            parts = now.parts(),
            freeDate = now.freeDate,
            tightest = now.dailyFrom(today, now.daysLeft).date,
            cutoff = now.cutoff,
            daysLeft = now.daysLeft,
            dayBudget = budget,
            spentToday = spentToday,
            remainingToday = remaining,
            weighedToday = weighed,
            laterToday = maxOf(0, spentToday - weighed),
            after = nextPeriod(now),
            basis = DayBasis((if (leveled) long!! else morning).parts(daily.date), daily.date, daily.days),
            tomorrow = tomorrow(),
            leftover = leftover,
            leftoverOptimistic = leftover + optimistic,
            leftoverDate = now.horizon,
            setAside = outside.sumOf { balance(it.id) },
            guarded = outside.filter { it.kind in GUARDED }.sumOf { balance(it.id) },
            outOfDay = outside.filter { it.kind !in GUARDED }.sumOf { balance(it.id) },
            balancePending = book.accounts.filter { isFree(it.id) && it.balancePending },
            pace = pace,
            projectedAtCutoff = now.free - restOfToday - pace * (now.daysLeft - 1),
            shortfall = now.shortfall,
            laterShortfall = nowLong?.shortfall?.takeIf { now.shortfall == null },
            levelUntil = if (leveled) long!!.cutoff else null,
            leftoverIncome = now.moves.filter { it.flow == Flow.INCOME }.sumOf { it.amount },
            late = occurrences(today.minusDays(1)),
            needsIncome = nextIncome == null,
        )
    }

    /** Os gastos que contam contra o valor de hoje. */
    internal fun todaysSpending(): List<Entry> {
        val all = entries.filter { it.date == today && it.isDiscretionary() }
        // Devolução maior que o gasto do dia não vira licença para gastar tudo hoje: se espalha pelo período.
        return if (all.sumOf { it.signed() } >= 0) all else all.filter { it.signed() > 0 }
    }

    /** A mesma projeção esticada até o fim do período seguinte, se a pessoa não desligou isso. */
    private fun Projection.longer(): Projection? =
        if (!book.settings.level || nextIncome == null) null else cutoffAfter(cutoff)?.let { Projection(it) }

    /** O valor que a tela vai mostrar amanhã se nada mais for gasto hoje e o que estava certo para hoje cair. */
    private fun tomorrow(): Cents {
        val arriving = occurrences(today).filter { it.planned.kind == PlannedKind.INCOME && it.planned.certain && it.date == today }.map { realize(it) }
        return with(arriving).let { Engine(it.book, today.plusDays(1)).dayAmount() }
    }

    private fun dayAmount(): Cents = Projection().let { p ->
        minOf(p.dailyFrom(today, p.daysLeft).amount, p.longer()?.let { it.dailyFrom(today, it.daysLeft).amount } ?: Long.MAX_VALUE)
    }

    private fun nextPeriod(now: Projection): NextPeriod? {
        if (nextIncome == null) return null
        val end = cutoffAfter(now.cutoff) ?: return null
        val later = Projection(end)
        val spent = maxOf(0, now.free)
        val days = ChronoUnit.DAYS.between(now.cutoff, end)
        val points = later.checkpoints.filter { it >= now.cutoff }.map { date ->
            val left = later.balances.getValue(date) - spent
            left to Math.floorDiv(left, minOf(ChronoUnit.DAYS.between(now.cutoff, date) + 1, days))
        }
        return NextPeriod(now.cutoff, perDay = maxOf(0, points.minOf { it.second }), missing = maxOf(0, -points.minOf { it.first }))
    }

    /** Gasto médio por dia nos 7 dias antes de hoje. Compra parcelada pesa uma parcela. */
    private fun pace(): Cents {
        val first = entries.filter { it.isDiscretionary() && it.date < today }.minOfOrNull { it.date } ?: return 0
        val days = ChronoUnit.DAYS.between(first, today).coerceIn(1, PACE_DAYS)
        return entries.filter { it.isDiscretionary() && it.date < today && it.date >= today.minusDays(days) }
            .sumOf { it.signed() / (it.installments - it.firstInstallment + 1).coerceAtLeast(1) }.coerceAtLeast(0) / days
    }

    /** O que entrou e saiu da conta no período, fechando com o saldo. */
    fun flowOf(accountId: Long, from: LocalDate, to: LocalDate): AccountFlow {
        val account = accounts.getValue(accountId)
        val start = if (from <= account.openedOn) account.openingBalance else balanceAt(accountId, from.minusDays(1))
        val moves = entries.filter { it.date in maxOf(from, account.openedOn)..to }.map { it.effectOn(accountId) }
        return AccountFlow(start, moves.filter { it > 0 }.sum(), -moves.filter { it < 0 }.sum(), start + moves.sum())
    }

    /** A fatura em que o lançamento cai, ou a primeira de uma compra parcelada. */
    fun statementMonthOf(entry: Entry): YearMonth? = cards[entry.cardId]?.let { statementOf(entry, it) }

    private fun setsAside(accountId: Long?) = accounts[accountId]?.countsAsFree == false

    // ---------------------------------------------------------------- mês

    fun month(month: YearMonth): MonthSummary {
        val lines = entries.flatMap { e ->
            when (e.kind) {
                EntryKind.EXPENSE -> listOf(SpendLine(e, e.date, e.amount))
                EntryKind.CARD_REFUND, EntryKind.ACCOUNT_REFUND -> listOf(SpendLine(e, e.date, -e.amount))
                EntryKind.CARD_PURCHASE -> split(e).map { SpendLine(e, it.date, it.amount, it.number) }
                else -> emptyList()
            }
        }.filter { YearMonth.from(it.date) == month }.sortedBy { it.date }
        val inMonth = entries.filter { YearMonth.from(it.date) == month }
        return MonthSummary(
            month = month,
            lines = lines,
            incomes = inMonth.filter { it.kind == EntryKind.INCOME }.sortedBy { it.date },
            saved = inMonth.filter { it.kind == EntryKind.TRANSFER }.sumOf {
                (if (setsAside(it.toAccountId)) it.amount else 0) - (if (setsAside(it.accountId)) it.amount else 0)
            },
            adjustments = inMonth.filter { it.kind == EntryKind.ADJUSTMENT && (it.groupId == null || it.offsetsCheck()) }.sumOf { if (it.cardId != null) -it.amount else it.amount },
        )
    }

    /** O previsto "(resto)" criado quando [entry] veio a menos, se ainda não aconteceu. */
    fun restOf(entry: Entry): Planned? {
        val origin = book.planned.firstOrNull { it.id == entry.plannedId } ?: return null
        return book.planned.firstOrNull { p -> !p.archived && p.repeat == Repeat.NONE && p.kind == origin.kind && p.name == "${origin.name} (resto)" && entries.none { it.plannedId == p.id } }
    }

    /** O par de um gasto lembrado depois do acerto anula o ajuste do acerto. No dia do começo não houve acerto para anular. */
    private fun Entry.offsetsCheck(): Boolean =
        if (cardId != null) cards[cardId]?.let { it.checkedOn != null && it.addedOn?.let { day -> date > day } != false } == true
        else accounts[accountId]?.let { it.checkedOn != null && date > it.openedOn } == true

    // ---------------------------------------------------------------- lançar rápido

    private val recentSpending = entries.filter { it.kind == EntryKind.EXPENSE || it.kind == EntryKind.CARD_PURCHASE }.sortedByDescending { it.id }

    private fun Entry.sourceInUse() = if (cardId != null) cards[cardId]?.archived == false else accounts[accountId]?.archived == false
    private fun categoryInUse(id: Long?) = book.categories.none { it.id == id && it.archived }

    fun lastSource(): Source? = recentSpending.firstOrNull { it.plannedId == null && !it.outsideDay && it.sourceInUse() }?.let { Source(it.accountId, it.cardId) }

    /** Gastos que se repetem, do mais usado ao menos usado: pelo nome, ou por valor, categoria e origem. */
    fun shortcuts(limit: Int = 8): List<Shortcut> = recentSpending
        .filter { it.plannedId == null && !it.outsideDay && it.installments == 1 && it.date >= today.minusDays(90) && it.sourceInUse() }
        .groupBy {
            val name = it.description.trim().lowercase()
            if (name.isNotEmpty()) name else if (it.categoryId != null) listOf(it.amount, it.categoryId, it.accountId, it.cardId) else null
        }
        .filter { (key, uses) -> key != null && uses.size >= if (key is String) 2 else 3 }.values
        .sortedByDescending { it.size }.take(limit)
        .map { uses ->
            val last = uses.first()
            Shortcut(
                last.description.trim().replaceFirstChar { it.uppercase() }, last.amount, last.categoryId?.takeIf(::categoryInUse),
                last.accountId, last.cardId, uses.size,
            )
        }

    /** A categoria mais provável para um valor: o hábito recente, com peso para valores parecidos. */
    fun suggestCategory(amount: Cents): Long? = recentSpending
        .filter { it.categoryId != null && it.plannedId == null && categoryInUse(it.categoryId) }.take(60)
        .groupBy { it.categoryId }
        .mapValues { (_, l) -> l.sumOf { if (amount > 0 && Math.abs(it.amount - amount) * 4 <= maxOf(it.amount, amount)) 4L else 1L } }
        .maxByOrNull { it.value }?.key

    // ---------------------------------------------------------------- perguntas contra contar duas vezes

    /**
     * Previsto pendente que parece ser este lançamento, até 7 dias de distância. Receita muda de valor; gasto precisa de mais um sinal.
     * Sem nada tão perto, vale a próxima data de cada previsto: salário que adiantou e aluguel pago antes contariam duas vezes.
     * De longe, o gasto só é o previsto se tiver o nome dele ou a mesma categoria com valor parecido.
     */
    fun likelyPlanned(entry: Entry): Occurrence? {
        val kind = when (entry.kind) {
            EntryKind.INCOME, EntryKind.ACCOUNT_REFUND -> PlannedKind.INCOME
            EntryKind.EXPENSE, EntryKind.CARD_PURCHASE -> PlannedKind.EXPENSE
            else -> return null
        }
        if (entry.plannedId != null || entry.installments > 1) return null
        fun near(until: LocalDate) = occurrences(until)
            .filter { entry.kind != EntryKind.ACCOUNT_REFUND || it.planned.isGiveBack() }
            .filter { it.planned.kind == kind && it.date >= entry.date.minusDays(7) }
        near(entry.date.plusDays(7)).filter { it.resembles(entry) }.minByOrNull { Math.abs(it.amount - entry.amount) }?.let { return it }
        if (entry.kind == EntryKind.ACCOUNT_REFUND) return null
        return near(entry.date.plusDays(EARLY_DAYS)).distinctBy { it.planned.id }.filter { !it.planned.isGiveBack() && it.resembles(entry) }
            .filter { kind == PlannedKind.INCOME || it.named(entry) || it.planned.categoryId != null && it.planned.categoryId == entry.categoryId && Math.abs(it.amount - entry.amount) * 10 <= it.amount }
            .minByOrNull { Math.abs(it.amount - entry.amount) }
    }

    /** Entrada prevista em categoria de gasto é alguém devolvendo a parte dele. */
    internal fun Planned.isGiveBack() = kind == PlannedKind.INCOME && book.categories.firstOrNull { it.id == categoryId }?.income == false

    /** "Luz" não é "Luzia". */
    private fun Occurrence.named(entry: Entry) = planned.name.length >= 3 &&
        Regex("(?<!\\p{L})" + Regex.escape(planned.name) + "(?!\\p{L})", RegexOption.IGNORE_CASE).containsMatchIn(entry.description)

    private fun Occurrence.resembles(entry: Entry): Boolean {
        if (named(entry)) return true
        val sameSource = if (planned.cardId != null) planned.cardId == entry.cardId else entry.cardId == null && (planned.accountId == null || planned.accountId == entry.accountId)
        // Lanche de R$ 27,80 não é o streaming de R$ 27,90.
        if (planned.categoryId != null && entry.categoryId != null && planned.categoryId != entry.categoryId && planned.kind == PlannedKind.EXPENSE) return false
        val close = Math.abs(amount - entry.amount) * 10
        if (planned.kind == PlannedKind.INCOME) return close <= amount || sameSource && entry.amount * 4 >= amount
        return sameSource && (close <= amount || planned.categoryId != null && planned.categoryId == entry.categoryId && close <= amount * (if (entry.amount > amount) 4 else 2))
    }

    /** Previstos até hoje que o banco pode já ter movimentado nesta conta ou cartão. */
    fun pendingOn(source: Source): List<Occurrence> = occurrences(today).filter {
        if (source.cardId != null) it.planned.cardId == source.cardId
        else it.planned.cardId == null && ((it.planned.accountId ?: mainAccount()?.id) == source.accountId || it.planned.toAccountId == source.accountId)
    }

    /** Faturas fechadas que saem desta conta e ainda não foram dadas como pagas. */
    fun unpaidFrom(accountId: Long): List<Statement> = book.cards.filter { !it.archived && it.payFromAccountId == accountId }
        .flatMap { statements(it.id) }.filter { it.outstanding > 0 && (it.status == StatementStatus.CLOSED || it.status == StatementStatus.OVERDUE) }

    /** A conta do dia a dia que o app supõe quando ninguém disse qual. */
    fun mainAccount(): Account? = book.accounts.filter { !it.archived }.let { all -> all.firstOrNull { it.countsAsFree } ?: all.firstOrNull() }

    /** O lançamento de verdade de um previsto que aconteceu. Atrasado fica na data prevista; adiantado, em hoje. */
    fun realize(o: Occurrence, amount: Cents = o.amount, date: LocalDate = minOf(o.date, today)): Entry {
        val p = o.planned
        val account = p.accountId ?: mainAccount()?.id
        val opened = accounts[account]?.openedOn
        return Entry(
            kind = when (p.kind) {
                PlannedKind.INCOME -> if (p.isGiveBack()) EntryKind.ACCOUNT_REFUND else EntryKind.INCOME
                PlannedKind.EXPENSE -> if (p.cardId != null) EntryKind.CARD_PURCHASE else EntryKind.EXPENSE
                PlannedKind.TRANSFER -> EntryKind.TRANSFER
            },
            amount = amount, date = if (p.cardId == null && opened != null && date < opened) opened else date,
            accountId = if (p.cardId != null) null else account, cardId = p.cardId, toAccountId = p.toAccountId,
            categoryId = p.categoryId, description = p.name, plannedId = p.id, plannedDate = o.originalDate,
        )
    }

    /** Categoria do maior gasto dos últimos 3 dias: é dele que costuma vir a devolução. */
    fun suggestRefundCategory(): Long? =
        recentSpending.filter { it.date >= today.minusDays(3) && it.date <= today && it.categoryId != null }.maxByOrNull { it.amount }?.categoryId

    /** Fatura fechada que este gasto na conta parece estar pagando. */
    fun likelyStatement(entry: Entry): Statement? {
        if (entry.kind != EntryKind.EXPENSE || entry.plannedId != null) return null
        val due = book.cards.filter { !it.archived }.flatMap { statements(it.id) }
            .filter { it.outstanding > 0 && (it.status == StatementStatus.CLOSED || it.status == StatementStatus.OVERDUE) }
        return due.firstOrNull { it.outstanding == entry.amount } ?: due.firstOrNull { entry.description.contains("fatura", ignoreCase = true) }
    }

    internal companion object {
        const val LOOKAHEAD_DAYS = 400L
        /** Até quanto antes do dia um lançamento ainda pode ser o previsto. Cobre um mês inteiro, com folga. */
        private const val EARLY_DAYS = 45L
        private const val PACE_DAYS = 7L
        private val GUARDED = setOf(AccountKind.RESERVE, AccountKind.LOCKED)
    }
}
