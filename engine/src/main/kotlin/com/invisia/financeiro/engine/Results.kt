package com.invisia.financeiro.engine

import java.time.LocalDate
import java.time.YearMonth

enum class StatementStatus { OPEN, CLOSED, OVERDUE, PAID, FUTURE }

data class Statement(
    val cardId: Long,
    /** Mês em que a fatura fecha. */
    val month: YearMonth,
    val closing: LocalDate,
    val due: LocalDate,
    val total: Cents,
    val paid: Cents,
    /** Crédito que veio da fatura anterior, zero ou negativo. */
    val carried: Cents,
    val outstanding: Cents,
    val status: StatementStatus,
)

data class Installment(val entry: Entry, val number: Int, val amount: Cents, val date: LocalDate, val statement: YearMonth)

data class Occurrence(val planned: Planned, val originalDate: LocalDate, val date: LocalDate, val amount: Cents)

data class Shortfall(val date: LocalDate, val missing: Cents)

/** As parcelas da conta do livre. A soma dá exatamente o livre. */
data class FreeParts(
    val balance: Cents, val income: Cents, val statements: Cents, val fixed: Cents,
    val transfers: Cents, val scheduled: Cents,
) {
    val total get() = balance + income - statements - fixed + transfers + scheduled
}

/** A conta por trás do número do dia, contada do começo de hoje: o total das partes dividido pelos dias. */
data class DayBasis(val parts: FreeParts, val date: LocalDate, val days: Int)

/** O período seguinte, se a pessoa gastar até o corte tudo o que está livre. */
data class NextPeriod(val from: LocalDate, val perDay: Cents, val missing: Cents)

data class Overview(
    val free: Cents,
    val parts: FreeParts,
    /** Data em que o livre foi calculado: o corte ou a fatura que aperta depois dele. */
    val freeDate: LocalDate,
    /** O dia que limita o gasto diário. */
    val tightest: LocalDate,
    /** Primeiro dia que já não depende deste dinheiro. */
    val cutoff: LocalDate,
    val daysLeft: Int,
    val dayBudget: Cents,
    val spentToday: Cents,
    val remainingToday: Cents,
    /** Quanto os gastos de hoje tiraram do período. O crédito que só vence depois não pesa. */
    val weighedToday: Cents,
    /** Gasto de hoje que só pesa depois do corte, como o crédito da próxima fatura. */
    val laterToday: Cents,
    /** Nulo quando não há receita certa de onde contar. */
    val after: NextPeriod?,
    val basis: DayBasis,
    val tomorrow: Cents,
    /** O que sobra depois de pagar tudo até [leftoverDate]. */
    val leftover: Cents,
    val leftoverOptimistic: Cents,
    val leftoverDate: LocalDate,
    val setAside: Cents,
    /** Reserva e travado. */
    val guarded: Cents,
    /** Conta de uso que a pessoa tirou do valor do dia, como vale-refeição. */
    val outOfDay: Cents,
    val balancePending: List<Account>,
    val pace: Cents,
    val projectedAtCutoff: Cents,
    val shortfall: Shortfall?,
    /** Falta que só aparece no período seguinte, mesmo sem gastar nada. */
    val laterShortfall: Shortfall?,
    /** Começo do segundo período, quando é ele que limita o valor de hoje. */
    val levelUntil: LocalDate?,
    /** Entradas certas já contadas em [leftover]. */
    val leftoverIncome: Cents,
    val late: List<Occurrence>,
    val needsIncome: Boolean,
    /** Só no modo que organiza. O valor do dia, o corte e o "amanhã" passam a vir dele. */
    val plan: Plan? = null,
)

/** Uma linha do mês: gasto à vista, parcela ou estorno (negativo). */
data class SpendLine(val entry: Entry, val date: LocalDate, val amount: Cents, val number: Int = 1)

data class MonthSummary(
    val month: YearMonth,
    val lines: List<SpendLine>,
    val incomes: List<Entry>,
    /** Entrou menos saiu das contas fora do livre, só por transferência. */
    val saved: Cents,
    val adjustments: Cents,
) {
    val spent: Cents = lines.sumOf { it.amount }
    val income: Cents = incomes.sumOf { it.amount }
    val byCategory: Map<Long?, Cents> = lines.sumBy { it.entry.categoryId }
    val byAccount: Map<Long?, Cents> = lines.filter { it.entry.cardId == null }.sumBy { it.entry.accountId }
    val byCard: Map<Long?, Cents> = lines.filter { it.entry.cardId != null }.sumBy { it.entry.cardId }
    val byDay: Map<LocalDate, Cents> = lines.groupBy { it.date }.mapValues { (_, l) -> l.sumOf { it.amount } }

    private fun <K> List<SpendLine>.sumBy(key: (SpendLine) -> K) = groupBy(key).mapValues { (_, l) -> l.sumOf { it.amount } }
}

data class AccountFlow(val start: Cents, val entered: Cents, val left: Cents, val end: Cents)

data class Source(val accountId: Long? = null, val cardId: Long? = null)

data class Shortcut(
    val description: String, val amount: Cents, val categoryId: Long?, val accountId: Long?, val cardId: Long?, val uses: Int,
)
