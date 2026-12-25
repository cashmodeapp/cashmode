package com.invisia.financeiro.export

import com.invisia.financeiro.engine.*
import java.time.LocalDate
import java.time.YearMonth

data class FixedLine(val name: String, val paid: Boolean, val source: String, val category: String, val amount: Cents)

data class MoneyLine(
    val date: LocalDate, val name: String, val category: String, val amount: Cents, val source: String,
    val installment: String = "", val statement: YearMonth? = null,
)

data class CategoryLine(val name: String, val budget: Cents?, val spent: Cents)

/** Um mês pronto para virar planilha. Os números vêm do motor; aqui só se dá nome às coisas. */
data class MonthData(
    val month: YearMonth, val fixed: List<FixedLine>, val debit: List<MoneyLine>, val credit: List<MoneyLine>,
    val incomes: List<MoneyLine>, val categories: List<CategoryLine>, val spent: Cents, val income: Cents, val saved: Cents, val adjustments: Cents,
) {
    companion object {
        fun of(engine: Engine, month: YearMonth): MonthData {
            val book = engine.book
            val summary = engine.monthLines(month)
            val categories = book.categories.associateBy { it.id }
            val accounts = book.accounts.associate { it.id to it.name }
            val cards = book.cards.associate { it.id to it.name }
            fun category(id: Long?) = categories[id]?.name ?: "Sem categoria"
            fun source(accountId: Long?, cardId: Long?) = cards[cardId] ?: accounts[accountId] ?: ""
            fun name(e: Entry) = e.description.ifBlank { category(e.categoryId) }

            val statements = book.cards.flatMap { engine.installmentsOf(it.id) }.associate { (it.entry.id to it.number) to it.statement }
            fun line(l: SpendLine) = MoneyLine(
                l.date, name(l.entry), category(l.entry.categoryId), l.amount, source(l.entry.accountId, l.entry.cardId),
                installment = if (l.entry.installments > 1) "${l.number}/${l.entry.installments}" else "",
                statement = statements[l.entry.id to l.number] ?: engine.statementMonthOf(l.entry),
            )

            val (planned, daily) = summary.lines.partition { it.entry.plannedId != null }
            val pending = engine.occurrences(month.atEndOfMonth()).filter { YearMonth.from(it.date) == month && it.planned.kind == PlannedKind.EXPENSE }
            return MonthData(
                month = month,
                fixed = planned.map { FixedLine(name(it.entry), true, source(it.entry.accountId, it.entry.cardId), category(it.entry.categoryId), it.amount) } +
                    pending.map { FixedLine(it.planned.name, false, source(it.planned.accountId, it.planned.cardId), category(it.planned.categoryId), it.amount) },
                debit = daily.filter { it.entry.cardId == null }.map(::line),
                credit = daily.filter { it.entry.cardId != null }.map(::line),
                incomes = summary.incomes.map { MoneyLine(it.date, name(it), category(it.categoryId), it.amount, source(it.accountId, null)) },
                categories = (book.categories.filter { !it.income && (it.budget != null || it.id in summary.byCategory) }
                    .map { CategoryLine(it.name, it.budget, summary.byCategory[it.id] ?: 0) } +
                    listOfNotNull(summary.byCategory[null]?.let { CategoryLine("Sem categoria", null, it) })).sortedByDescending { it.spent },
                spent = summary.spent, income = summary.income, saved = summary.saved, adjustments = summary.adjustments,
            )
        }
    }
}
