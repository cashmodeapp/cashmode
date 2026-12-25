package com.invisia.financeiro.export

import com.invisia.financeiro.engine.*
import java.io.OutputStream
import java.io.Writer
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** A planilha do mês e do ano: fixos, gastos à vista, cartão, entradas, categorias e o panorama. */
object Spreadsheet {
    private val ptBr = Locale.forLanguageTag("pt-BR")
    private fun label(month: YearMonth) = month.month.getDisplayName(TextStyle.FULL_STANDALONE, ptBr).replaceFirstChar { it.uppercase(ptBr) }
    private fun short(month: YearMonth) = "%02d/%d".format(month.monthValue, month.year)

    fun writeMonth(engine: Engine, month: YearMonth, out: OutputStream) = writeXlsx(listOf(monthSheet(MonthData.of(engine, month)), balanceSheet(engine, month, month)), out)

    fun writeYear(engine: Engine, year: Int, out: OutputStream) {
        val months = (1..12).map { MonthData.of(engine, YearMonth.of(year, it)) }
        writeXlsx(listOf(yearSheet(year, months), balanceSheet(engine, YearMonth.of(year, 1), YearMonth.of(year, 12))) + months.map(::monthSheet), out)
    }

    /** Para bater com o banco: o saldo de cada conta e o total de cada fatura. */
    private fun balanceSheet(engine: Engine, from: YearMonth, to: YearMonth) = Sheet("Contas e faturas").apply {
        val start = from.atDay(1)
        val end = minOf(to.atEndOfMonth(), maxOf(engine.today, start))
        text(1, 1, "Contas até ${end.format(day)}", Style.TITLE)
        listOf("Conta", "Saldo inicial", "Entrou", "Saiu", "Saldo final").forEachIndexed { i, t -> text(2, i + 1, t, Style.HEADER); widths[i + 1] = if (i == 0) 26 else 16 }
        engine.book.accounts.filter { it.openedOn <= end }.forEachIndexed { i, a ->
            val r = 3 + i
            val f = engine.flowOf(a.id, start, end)
            text(r, 1, a.name); money(r, 2, f.start); money(r, 3, f.entered); money(r, 4, f.left); money(r, 5, f.end, formula = "B$r+C$r-D$r")
        }
        // Se o período chega até hoje, entra também o que já se deve e só vence depois.
        val owed = engine.today in start..to.atEndOfMonth()
        text(1, 7, "Faturas", Style.TITLE)
        listOf("Cartão", "Vence", "Total", "Pago", "Falta").forEachIndexed { i, t -> text(2, i + 7, t, Style.HEADER); widths[i + 7] = if (i == 0) 22 else 14 }
        engine.book.cards.flatMap { c -> engine.statements(c.id).filter { it.due >= start && (it.due <= to.atEndOfMonth() || owed && it.outstanding > 0 && it.status != StatementStatus.FUTURE) && (it.total != 0L || it.paid != 0L) }.map { c.name to it } }
            .forEachIndexed { i, (name, s) -> val r = 3 + i; text(r, 7, name); date(r, 8, s.due); money(r, 9, s.total + s.carried); money(r, 10, s.paid); money(r, 11, s.outstanding) }
    }

    private fun yearSheet(year: Int, months: List<MonthData>) = Sheet("Panorama $year").apply {
        text(1, 1, "Panorama anual de $year", Style.TITLE)
        listOf("Mês", "Entradas", "Gastos", "Entradas − gastos", "Guardado", "Ajustes").forEachIndexed { i, t -> text(3, i + 1, t, Style.HEADER); widths[i + 1] = if (i == 0) 14 else 18 }
        months.forEachIndexed { i, m ->
            val r = 4 + i
            text(r, 1, label(m.month)); money(r, 2, m.income); money(r, 3, m.spent)
            money(r, 4, m.income - m.spent, formula = "B$r-C$r"); money(r, 5, m.saved); money(r, 6, m.adjustments)
        }
        text(16, 1, "Total", Style.TOTAL)
        listOf(months.sumOf { it.income }, months.sumOf { it.spent }, months.sumOf { it.income - it.spent }, months.sumOf { it.saved }, months.sumOf { it.adjustments })
            .forEachIndexed { i, v -> Sheet.column(i + 2).let { c -> money(16, i + 2, v, Style.TOTAL_MONEY, "SUM(${c}4:${c}15)") } }
    }

    private fun monthSheet(m: MonthData) = Sheet(label(m.month) + " " + m.month.year).apply {
        text(1, 1, "${label(m.month)} de ${m.month.year}", Style.TITLE)
        listOf("Entradas" to m.income, "Gastos" to m.spent, "Entradas − gastos" to m.income - m.spent, "Guardado" to m.saved, "Ajustes" to m.adjustments)
            .forEachIndexed { i, (t, v) -> text(2, 1 + i * 2, t, Style.MUTED); money(2, 2 + i * 2, v, Style.TOTAL_MONEY) }

        var col = 1
        fun block(title: String, headers: List<String>, sizes: List<Int>, moneyAt: Int, values: List<Long>, fill: (row: Int, index: Int, first: Int) -> Unit) {
            val first = col
            text(4, first, title, Style.TITLE)
            headers.forEachIndexed { i, h -> text(5, first + i, h, Style.HEADER); widths[first + i] = sizes[i] }
            values.indices.forEach { i -> fill(6 + i, i, first); money(6 + i, first + moneyAt, values[i]) }
            val end = 6 + values.size
            val c = Sheet.column(first + moneyAt)
            text(end, first, "Total", Style.TOTAL)
            (1 until headers.size).filter { it != moneyAt }.forEach { text(end, first + it, "", Style.TOTAL) }
            money(end, first + moneyAt, values.sum(), Style.TOTAL_MONEY, if (values.isEmpty()) null else "SUM(${c}6:$c${end - 1})")
            col += headers.size + 1
            widths[col - 1] = 3
        }

        block("Fixos", listOf("Nome", "Pago?", "De onde sai", "Categoria", "Valor"), listOf(24, 8, 18, 18, 14), 4, m.fixed.map { it.amount }) { r, i, c ->
            val f = m.fixed[i]; text(r, c, f.name); text(r, c + 1, if (f.paid) "Sim" else "Não"); text(r, c + 2, f.source); text(r, c + 3, f.category)
        }
        block("Gastos do mês (débito, Pix e dinheiro)", listOf("Nome", "Data", "Categoria", "Conta", "Valor"), listOf(26, 12, 18, 18, 14), 4, m.debit.map { it.amount }) { r, i, c ->
            val l = m.debit[i]; text(r, c, l.name); date(r, c + 1, l.date); text(r, c + 2, l.category); text(r, c + 3, l.source)
        }
        block("Cartão de crédito", listOf("Nome", "Parcela", "Data", "Categoria", "Cartão", "Fatura", "Valor"), listOf(26, 10, 12, 18, 18, 11, 14), 6, m.credit.map { it.amount }) { r, i, c ->
            val l = m.credit[i]
            text(r, c, l.name); text(r, c + 1, l.installment); date(r, c + 2, l.date); text(r, c + 3, l.category); text(r, c + 4, l.source); text(r, c + 5, l.statement?.let(::short).orEmpty())
        }
        block("Entradas", listOf("Nome", "Data", "Categoria", "Conta", "Valor"), listOf(26, 12, 18, 18, 14), 4, m.incomes.map { it.amount }) { r, i, c ->
            val l = m.incomes[i]; text(r, c, l.name); date(r, c + 1, l.date); text(r, c + 2, l.category); text(r, c + 3, l.source)
        }

        val first = col
        text(4, first, "Orçado × gasto", Style.TITLE)
        listOf("Categoria", "Orçado", "Gasto", "Usado").forEachIndexed { i, h -> text(5, first + i, h, Style.HEADER); widths[first + i] = if (i == 0) 22 else 14 }
        m.categories.forEachIndexed { i, l ->
            val r = 6 + i
            text(r, first, l.name); l.budget?.let { money(r, first + 1, it) }; money(r, first + 2, l.spent)
            l.budget?.takeIf { it > 0 }?.let { number(r, first + 3, (l.spent.toDouble() / it).toString(), Style.PERCENT, "${Sheet.ref(r, first + 2)}/${Sheet.ref(r, first + 1)}") }
        }
    }

    private val day = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    /** Uma linha por movimento do mês, para abrir em qualquer programa. */
    fun writeMonthCsv(engine: Engine, month: YearMonth, out: Writer) = writeCsv(engine, listOf(month), out)
    fun writeYearCsv(engine: Engine, year: Int, out: Writer) = writeCsv(engine, (1..12).map { YearMonth.of(year, it) }, out)

    private fun writeCsv(engine: Engine, months: List<YearMonth>, out: Writer) {
        val csv = CsvWriter(out)
        val book = engine.book
        val accounts = book.accounts.associate { it.id to it.name }
        val cards = book.cards.associate { it.id to it.name }
        val categories = book.categories.associate { it.id to it.name }
        csv.row(listOf("tipo", "data", "nome", "categoria", "valor", "conta ou cartão", "destino", "parcela", "fatura"))
        months.forEach { month ->
            val data = MonthData.of(engine, month)
            val rows = mutableListOf<Pair<java.time.LocalDate, List<String?>>>()
            fun add(type: String, l: MoneyLine, to: String = "") {
                rows += l.date to listOf(type, l.date.format(day), l.name, l.category, Sheet.decimal(l.amount).replace('.', ','), l.source, to, l.installment.replace("/", " de "), l.statement?.let(::short))
            }
            engine.monthLines(month).lines.forEach { s ->
                val statement = engine.installmentsOf(s.entry.cardId ?: -1).firstOrNull { it.entry.id == s.entry.id && it.number == s.number }?.statement ?: engine.statementMonthOf(s.entry)
                val type = when (s.entry.kind) { EntryKind.CARD_PURCHASE -> "Crédito"; EntryKind.CARD_REFUND -> "Estorno"; EntryKind.ACCOUNT_REFUND -> "Devolução"; else -> "Débito ou Pix" }
                add(type, MoneyLine(s.date, s.entry.description.ifBlank { categories[s.entry.categoryId] ?: "" }, categories[s.entry.categoryId] ?: "Sem categoria", s.amount,
                    cards[s.entry.cardId] ?: accounts[s.entry.accountId] ?: "", if (s.entry.installments > 1) "${s.number}/${s.entry.installments}" else "", statement))
            }
            data.incomes.forEach { add("Entrada", it) }
            book.entries.filter { !it.deleted && YearMonth.from(it.date) == month }.forEach { e ->
                val source = cards[e.cardId] ?: accounts[e.accountId] ?: ""
                when (e.kind) {
                    EntryKind.TRANSFER -> add("Transferência", MoneyLine(e.date, e.description, "", e.amount, source), accounts[e.toAccountId].orEmpty())
                    EntryKind.STATEMENT_PAYMENT -> add("Pagamento de fatura", MoneyLine(e.date, e.description, "", e.amount, accounts[e.accountId].orEmpty(), statement = e.statement), cards[e.cardId].orEmpty())
                    EntryKind.ADJUSTMENT -> add("Ajuste", MoneyLine(e.date, e.description, "", e.amount, source, statement = engine.statementMonthOf(e)))
                    EntryKind.CARD_OPENING -> add("Fatura inicial", MoneyLine(e.date, e.description, "", e.amount, source, statement = engine.statementMonthOf(e)))
                    else -> Unit
                }
            }
            rows.sortedBy { it.first }.forEach { csv.row(it.second) }
        }
    }
}
