package com.invisia.financeiro.app.ui

import com.invisia.financeiro.engine.*
import java.time.LocalDate
import java.time.YearMonth

/** Uma linha da linha do tempo. [amount] tem sinal; nulo não mostra valor. [neutral]: o dinheiro só mudou de lugar. */
internal class LineRow(
    val key: String, val kind: Kind, val title: String, val meta: String? = null, val amount: Cents? = null, val neutral: Boolean = false, val open: ((Nav) -> Unit)? = null,
) {
    enum class Kind { AFTER, COMING, INCOME, TODAY, DAY, ENTRY, NOTE }
    val money: String? get() = amount?.let { seen(if (neutral) "" else if (it > 0) "+ " else if (it < 0) "− " else "") + plainMoney(kotlin.math.abs(it)) }
}

/** "domingo, 28/dez" */
internal fun lineDay(date: LocalDate, today: LocalDate): String = when (date) {
    today.plusDays(1) -> "amanhã"
    today.minusDays(1) -> "Ontem"
    else -> longDay(date).substringBefore(",").removeSuffix("-feira").let { if (date > today) it.lowercase() else it } + ", " + shortDate(date) + if (date.year != today.year && date < today) "/${date.year}" else ""
}

/** "Sexta, 18/dez" */
internal fun homeDay(date: LocalDate) = longDay(date).substringBefore(",").removeSuffix("-feira") + ", " + shortDate(date)

/**
 * De cima para baixo: o que vem até o salário, do mais longe ao mais perto; Hoje; e o extrato, do mais novo ao mais velho.
 * O extrato é o mesmo de Mês, lido um mês por vez, só quando a lista chega perto: anos de lançamentos não pesam para abrir.
 */
internal class LinePages(private val engine: Engine, o: Overview) {
    private val book = engine.book
    private val today = engine.today
    /** Quanto cada compra parcelada de hoje pesa no dia, quando não é o valor de uma parcela só: mais de uma fatura vence antes do próximo dinheiro. */
    private val weighs: Map<Long, Cents> = engine.todayItems(o).let { items ->
        val bought = items.filter { (it.entry?.installments ?: 1) > 1 }
        // Sem "me organizar", o motor não reparte o peso por compra: só dá para dizer quando a compra é o único gasto do dia.
        if (o.plan != null) bought.groupBy { it.entry!!.id }.mapValues { (_, l) -> -l.sumOf { it.amount } }
        else if (bought.size == 1 && items.count { it.entry != null } == 1) mapOf(bought.single().entry!!.id to o.weighedToday) else emptyMap()
    }
    val rows = mutableListOf<LineRow>()
    val todayIndex: Int
    private var month: YearMonth? = YearMonth.from(today)
    private val first: YearMonth = book.entries.filter { !it.deleted }.minOfOrNull { it.date }?.let { YearMonth.from(it) } ?: YearMonth.from(today)
    val ended get() = month == null

    init {
        val until = o.cutoff
        rows += LineRow("depois", LineRow.Kind.AFTER, if (o.needsIncome || o.plan != null && o.plan!!.payday == null) "Mais para a frente" else "Depois do salário", open = { it.go(Tab.COMING) })
        val statements = book.cards.filter { !it.archived }.flatMap { engine.statements(it.id) }.filter { it.outstanding > 0 && it.due <= until }
        val planned = engine.occurrences(until)
        fun of(p: Occurrence): LineRow {
            val income = p.planned.kind == PlannedKind.INCOME
            return LineRow(
                "p${p.planned.id}-${p.originalDate}", if (income) LineRow.Kind.INCOME else LineRow.Kind.COMING, p.planned.name,
                listOfNotNull(if (p.date > today) lineDay(p.date, today) else if (p.date == today) "Previsto para hoje" else "Era ${shortDate(p.date)}", if (p.planned.certain) null else "talvez", if (p.date <= today) "aconteceu?" else null).joinToString(" · "),
                if (income) p.amount else -p.amount, p.planned.kind == PlannedKind.TRANSFER,
            ) { it.open(Panel.Happened(p)) }
        }
        fun of(s: Statement) = LineRow(
            "f${s.cardId}-${s.month}", LineRow.Kind.COMING, "Fatura ${book.cardName(s.cardId)}",
            (if (s.due > today) lineDay(s.due, today) else if (s.due == today) "Vence hoje" else "Venceu ${shortDate(s.due)}") + " · " + s.status.label.lowercase(), -s.outstanding,
        ) { it.open(Screen.CardDetail(s.cardId)) }
        val marked = book.entries.filter { !it.deleted && it.date > today && it.date <= until }
        val ahead = planned.filter { it.date > today }.map { it.date to of(it) } + statements.filter { it.due > today }.map { it.due to of(it) } + marked.map { it.date to entry(SpendLine(it, it.date, it.amount), ahead = true) }
        rows += ahead.sortedByDescending { it.first }.map { it.second }
        todayIndex = rows.size
        val now = lines(YearMonth.from(today)).filter { it.date == today }
        rows += LineRow("hoje", LineRow.Kind.TODAY, "Hoje", amount = spent(now).takeIf { it != 0L }?.let { -it })
        val waiting = statements.filter { it.due <= today }.map { it.due to of(it) } + planned.filter { it.date <= today }.map { it.date to of(it) }
        rows += waiting.sortedBy { it.first }.map { (_, r) -> LineRow(r.key, LineRow.Kind.ENTRY, r.title, r.meta, r.amount, r.neutral, r.open) }
        if (now.isEmpty()) rows += LineRow("nada", LineRow.Kind.NOTE, "Nenhum gasto ainda")
        rows += now.map { entry(it) }
        more(40)
    }

    /** Traz pelo menos [count] linhas a mais, se ainda houver. */
    fun more(count: Int) {
        val target = rows.size + count
        while (rows.size < target) {
            val m = month ?: return
            lines(m).filter { it.date < today }.groupBy { it.date }.forEach { (date, list) ->
                rows += LineRow("d$date", LineRow.Kind.DAY, lineDay(date, today), amount = spent(list).takeIf { it != 0L && list.size > 1 }?.let { -it })
                rows += list.map { entry(it) }
            }
            month = m.minusMonths(1).takeIf { it >= first }
        }
    }

    /** Fatura e parcelas que já existiam antes do app não são gasto do dia em que foram contadas: moram no cartão. */
    private fun lines(m: YearMonth) = extractLines(engine, m, MonthView(m, extract = true)).filter { it.entry.kind != EntryKind.CARD_OPENING && !it.entry.isOldPart }
    private fun spent(list: List<SpendLine>) = list.filter { it.entry.kind in SPENDING }.sumOf { it.amount }

    private fun entry(l: SpendLine, ahead: Boolean = false): LineRow {
        val e = l.entry
        val where = when (e.kind) {
            EntryKind.TRANSFER -> if (e.description.isBlank()) "Entre contas" else "${book.accountName(e.accountId)} → ${book.accountName(e.toAccountId)}"
            EntryKind.STATEMENT_PAYMENT -> "Pago com ${book.accountName(e.accountId)}"
            else -> book.label(Source(e.accountId, e.cardId))
        }
        val signed = if (e.kind == EntryKind.INCOME || e.kind == EntryKind.ADJUSTMENT && e.cardId == null) l.amount else -l.amount
        return LineRow(
            "e${e.id}-${l.number}", if (ahead) LineRow.Kind.COMING else LineRow.Kind.ENTRY, book.title(e),
            listOfNotNull(if (ahead) lineDay(e.date, today) else null, book.category(e.categoryId)?.name?.takeIf { e.description.isNotBlank() && !it.equals(e.description.trim(), ignoreCase = true) && e.kind in SPENDING }, where, if (e.installments > 1) "${l.number} de ${e.installments}" else null,
                // A linha mostra uma parcela, e o dia pode perder mais do que ela: a linha diz quanto.
                weighs[e.id]?.takeIf { !ahead && e.date == today && it != l.amount && it > 0 }?.let { "hoje conta ${money(it)}" }, if (ahead) "agendado" else null).joinToString(" · "),
            signed, e.kind == EntryKind.TRANSFER || e.kind == EntryKind.STATEMENT_PAYMENT,
        ) { it.openEntry(e) }
    }

    private companion object { val SPENDING = setOf(EntryKind.EXPENSE, EntryKind.CARD_PURCHASE, EntryKind.CARD_REFUND, EntryKind.ACCOUNT_REFUND) }
}
