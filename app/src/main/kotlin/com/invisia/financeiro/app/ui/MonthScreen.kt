package com.invisia.financeiro.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import java.time.YearMonth

@Composable
fun MonthScreen(engine: Engine, nav: Nav) {
    val view = nav.monthView
    val current = YearMonth.from(engine.today)
    val month = view.month ?: current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = GUTTER, end = GUTTER, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TopBar("Mês", nav::back) }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconAction(LedgerIcons.Previous, "Mês anterior") { nav.monthView = view.copy(month = month.minusMonths(1)) }
                Text("${monthName(month).replaceFirstChar { it.uppercase() }} ${month.year}", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconAction(LedgerIcons.Next, "Próximo mês") { nav.monthView = view.copy(month = month.plusMonths(1)) }
            }
        }
        item { Segments(listOf(false to "Resumo", true to "Extrato"), view.extract) { nav.monthView = view.copy(extract = it) } }
        if (view.extract) extract(engine, month, view, nav) else summary(engine, month, view, nav)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.summary(engine: Engine, month: YearMonth, view: MonthView, nav: Nav) {
    val book = engine.book
    val m = engine.monthLines(month)
    // O que decide o mês de agora vem antes do que já passou.
    if (month == YearMonth.from(engine.today) && book.accounts.any { !it.archived } && book.accounts.none { !it.archived && it.countsAsFree && it.balancePending }) item {
        val o = remember(engine) { engine.overview() }
        // O cartão do plano é feito de proporções: com o olho fechado, sai inteiro.
        o.plan?.let { if (!Eye.shut) MonthCard(engine, it, nav) } ?: Leftover(o)
    }
    item {
        Block {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val open = { type: ExtractType -> nav.monthView = view.copy(extract = true, type = type) }
                Total("Entrou", m.income, Modifier.weight(1f)) { open(ExtractType.INCOME) }; Total("Gastou", m.spent, Modifier.weight(1f)) { open(ExtractType.SPENDING) }
            }
            // Já estava comprado antes do app: conta no mês, mas não é gasto novo.
            val old = m.lines.filter { it.entry.isOldPart }.sumOf { it.amount }
            if (old != 0L) Hint("${money(old)} são parcelas de compras de antes, nas faturas que vencem neste mês.", Modifier.padding(top = 8.dp))
            if (m.saved != 0L) { VSpace(10.dp); Total(if (Eye.shut) "Guardado" else if (m.saved > 0) "Guardou" else "Tirou do guardado", Math.abs(m.saved)) { nav.monthView = view.copy(extract = true, type = ExtractType.MOVES) } }
            if (m.adjustments != 0L) Hint("Ajustes de saldo: ${money(m.adjustments)}", Modifier.padding(top = 8.dp))
        }
    }
    if (m.lines.isEmpty()) { item { Empty("Nenhum gasto em ${monthName(month)}. Toque em Lançar no próximo.") }; return }
    val last = if (month == YearMonth.from(engine.today)) engine.today.dayOfMonth else month.lengthOfMonth()
    fun curve(of: MonthSummary, until: Int): List<Cents> = (1..minOf(until, of.month.lengthOfMonth())).runningFold(0L) { sum, d -> sum + (of.byDay[of.month.atDay(d)] ?: 0) }.drop(1)
    // O desenho da curva contaria o valor: com o olho fechado, ela sai.
    if (m.byDay.size >= 3 && !Eye.shut) item {
        val before = engine.monthLines(month.minusMonths(1))
        Block {
            SectionTitle("Gasto somado no mês")
            SpendLineChart(curve(m, last), if (before.lines.isEmpty()) emptyList() else curve(before, 31), month.lengthOfMonth())
            if (before.lines.isNotEmpty()) Hint("Linha apagada: ${monthName(month.minusMonths(1))}.", Modifier.padding(top = 6.dp))
        }
    }
    item {
        Block {
            SectionTitle("Por categoria")
            val ids = (m.byCategory.keys + book.categories.filter { !it.archived && it.budget != null }.map { it.id }).let { all -> if (Eye.shut) all.sortedBy { book.category(it)?.name ?: "Sem categoria" } else all.sortedByDescending { m.byCategory[it] ?: 0 } }
            ids.forEach { id ->
                val c = book.category(id)
                val spent = m.byCategory[id] ?: 0
                val budget = c?.budget
                Column(Modifier.fillMaxWidth().clickable { nav.monthView = view.copy(extract = true, categoryId = id, noCategory = id == null, type = ExtractType.SPENDING) }.padding(vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BankTile(c?.name ?: "Sem categoria", 36.dp); HSpace(10.dp)
                        Text(c?.name ?: "Sem categoria", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        if (spent < 0) { Hint(seen("voltou ")); Money(-spent, MaterialTheme.typography.titleMedium) } else Money(spent, MaterialTheme.typography.titleMedium)
                    }
                    VSpace(6.dp)
                    val full = budget ?: maxOf(1, m.byCategory.values.maxOrNull() ?: 1)
                    Meter(if (full > 0) spent.toFloat() / full else 0f, over = budget != null && spent > budget)
                    budget?.let { Hint(if (Eye.shut) "Tem limite no mês" else if (spent > it) "passou ${money(spent - it)} dos ${money(it)}" else "ainda dá ${money(it - spent)} de ${money(it)}", Modifier.padding(top = 4.dp)) }
                }
            }
        }
    }
    val sources = m.byAccount.map { Source(accountId = it.key) to it.value } + m.byCard.map { Source(cardId = it.key) to it.value }
    if (sources.size > 1) item {
        Block {
            SectionTitle("De onde saiu")
            (if (Eye.shut) sources.sortedBy { book.label(it.first) } else sources.sortedByDescending { it.second }).forEach { (s, v) -> Line(book.label(s), onClick = { nav.monthView = view.copy(extract = true, source = s) }) { Money(v, MaterialTheme.typography.titleMedium) } }
        }
    }
    val notes = listOfNotNull(
        if (m.lines.any { it.entry.installments > 1 && !it.entry.isOldPart }) "Compra parcelada aparece um pedaço por mês." else null,
        if (book.entries.any { !it.deleted && it.kind == EntryKind.CARD_OPENING && YearMonth.from(it.date) == month }) "O que já estava nas faturas antes de você começar não aparece aqui." else null,
        if (m.lines.any { it.entry.kind == EntryKind.CARD_REFUND }) "Estorno aparece pelo valor inteiro; as parcelas que ainda vierem se anulam com ele." else null,
    )
    if (notes.isNotEmpty()) item { Hint(notes.joinToString(" ")) }
}

@Composable
private fun Total(label: String, value: Cents, modifier: Modifier = Modifier, onClick: () -> Unit = {}) = Column(modifier.clickable(onClickLabel = "Ver os lançamentos", onClick = onClick)) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Money(value, MaterialTheme.typography.headlineMedium)
}

/** As linhas do extrato: gastos e parcelas do mês mais o que entrou e mudou de lugar. */
internal fun extractLines(engine: Engine, month: YearMonth, view: MonthView): List<SpendLine> {
    val book = engine.book
    val spending = engine.monthLines(month).lines
    val others = book.entries.filter { !it.deleted && YearMonth.from(it.date) == month && it.kind in setOf(EntryKind.INCOME, EntryKind.TRANSFER, EntryKind.STATEMENT_PAYMENT, EntryKind.ADJUSTMENT, EntryKind.CARD_OPENING) }
        .map { SpendLine(it, it.date, it.amount) }
    val base = when (view.type) {
        ExtractType.ALL -> spending + others
        ExtractType.SPENDING -> spending
        ExtractType.INCOME -> others.filter { it.entry.kind == EntryKind.INCOME }
        ExtractType.MOVES -> others.filter { it.entry.kind != EntryKind.INCOME }
    }
    val query = view.query.trim()
    val value = parseMoney(query)
    return base.filter { l ->
        val e = l.entry
        (query.isEmpty() || book.title(e).contains(query, ignoreCase = true) || book.category(e.categoryId)?.name?.contains(query, ignoreCase = true) == true || value != null && (Math.abs(l.amount) == value || e.amount == value)) &&
            (view.source == null || (view.source.cardId != null && e.cardId == view.source.cardId) || (view.source.accountId != null && (e.accountId == view.source.accountId || e.toAccountId == view.source.accountId))) &&
            (view.categoryId == null || e.categoryId == view.categoryId) && (!view.noCategory || e.categoryId == null)
    }.filter { !book.isOldMate(it.entry) }.sortedWith(compareByDescending<SpendLine> { it.date }.thenByDescending { it.entry.id })
}

/** Soma do filtro, com devolução e estorno descontados. Misturar entrada com saída não dá um total que sirva. */
internal fun extractTotal(lines: List<SpendLine>): Cents? {
    val spending = setOf(EntryKind.EXPENSE, EntryKind.CARD_PURCHASE, EntryKind.CARD_REFUND, EntryKind.ACCOUNT_REFUND)
    val kinds = lines.map { it.entry.kind }.toSet()
    return if (kinds.isNotEmpty() && (spending.containsAll(kinds) || kinds.size == 1)) lines.sumOf { it.amount } else null
}

private fun androidx.compose.foundation.lazy.LazyListScope.extract(engine: Engine, month: YearMonth, view: MonthView, nav: Nav) {
    val book = engine.book
    val lines = extractLines(engine, month, view)
    item {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Field(view.query, { nav.monthView = view.copy(query = it) }, "Buscar por nome ou valor")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                var which by remember { mutableStateOf<String?>(null) }
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(if (view.type == ExtractType.ALL) "Tipo" else view.type.label, view.type != ExtractType.ALL) { which = if (which == "t") null else "t" }
                        Chip(view.source?.let { book.label(it) } ?: "Conta", view.source != null) { which = if (which == "s") null else "s" }
                        Chip(if (view.noCategory) "Sem categoria" else book.category(view.categoryId)?.name ?: "Categoria", view.categoryId != null || view.noCategory) { which = if (which == "c") null else "c" }
                    }
                    if (which != null) ChipRow {
                        when (which) {
                            "t" -> ExtractType.entries.forEach { t -> Chip(t.label, view.type == t) { nav.monthView = view.copy(type = t); which = null } }
                            "s" -> { Chip("Todas", view.source == null) { nav.monthView = view.copy(source = null); which = null }; engine.sources().forEach { s -> Chip(book.label(s), view.source == s) { nav.monthView = view.copy(source = s); which = null } } }
                            else -> {
                                Chip("Todas", view.categoryId == null) { nav.monthView = view.copy(categoryId = null, noCategory = false); which = null }
                                book.categories.filter { !it.archived }.forEach { c -> Chip(c.name, view.categoryId == c.id) { nav.monthView = view.copy(categoryId = c.id, noCategory = false); which = null } }
                            }
                        }
                    }
                }
            }
            if (view.filtered) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listOfNotNull("${lines.size} ${if (lines.size == 1) "item" else "itens"}", extractTotal(lines)?.let(::money)).joinToString(" · "), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextAction("Limpar") { nav.monthView = MonthView(view.month, extract = true) }
            }
        }
    }
    if (lines.isEmpty()) {
        item { if (view.filtered) Empty("Nada com esses filtros.", "Limpar") { nav.monthView = MonthView(view.month, extract = true) } else Empty("Nada em ${monthName(month)} ainda.") }
        return
    }
    val (old, days) = lines.partition { it.entry.isOldPart }
    days.groupBy { it.date }.forEach { (date, list) ->
        item(key = date.toString()) {
            Block {
                val spent = list.filter { it.entry.kind in setOf(EntryKind.EXPENSE, EntryKind.CARD_PURCHASE, EntryKind.CARD_REFUND, EntryKind.ACCOUNT_REFUND) }.sumOf { it.amount }
                Row(verticalAlignment = Alignment.CenterVertically) { Text(dayLabel(date, engine.today), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); if (spent != 0L) Hint("gastou ${money(spent)}") }
                list.forEach { l -> EntryLine(engine, l.entry, line = l) { nav.openEntry(l.entry) } }
            }
        }
    }
    // Não são gasto de um dia: ficam à parte, no fim.
    if (old.isNotEmpty()) item(key = "antes") {
        Block {
            Text("Compras de antes", style = MaterialTheme.typography.titleMedium)
            Hint("${money(old.sumOf { it.amount })} em parcelas do que você já tinha comprado, nas faturas que vencem neste mês.")
            old.forEach { l -> EntryLine(engine, l.entry, line = l) { nav.openEntry(l.entry) } }
        }
    }
}
