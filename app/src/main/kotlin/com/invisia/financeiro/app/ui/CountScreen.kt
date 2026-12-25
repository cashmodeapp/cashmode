package com.invisia.financeiro.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import kotlinx.coroutines.delay

/* A conta do dia: o número de Hoje vira o visor de uma calculadora, e as linhas entram uma a uma. A ordem e os valores vêm de Overview.tape(). */

/** Uma linha por vez: tempo de ler o rótulo e ver o visor mudar. */
private const val BEAT = 420L

private fun TapeKind.result() = this == TapeKind.DAY || this == TapeKind.LEFT || this == TapeKind.MISSING

internal fun dayCount(days: Int) = if (days == 1) "1 dia" else "$days dias"

/** O que a linha é. */
internal fun stepWords(engine: Engine, o: Overview, tape: Tape, step: TapeStep, names: Map<BasisPart, String> = emptyMap()): String = when (step.kind) {
    TapeKind.FREE -> when {
        tape.rule == PlanRule.CASH_CARD -> "Livre na conta até ${engine.dateText(freeUntil(o, tape))}"
        o.weighedToday != 0L -> "Livre até ${engine.dateText(freeUntil(o, tape))}, antes dos gastos de hoje"
        else -> "Livre até ${engine.dateText(freeUntil(o, tape))}"
    }
    TapeKind.LINE -> partWords(engine, step.parts.single(), names)
    TapeKind.MISSING -> "Faltam"
    TapeKind.DIVIDE -> if (tape.rule == PlanRule.STEP_INCOME) "Dividido pelos dias do mês" else "Dividido por ${dayCount(tape.days)}, até ${engine.dateText(tape.until)}"
    TapeKind.DAY -> "Valor do dia"
    TapeKind.TODAY -> if (step.amount < 0) "Já gastou hoje" else "Voltou hoje"
    TapeKind.LEFT -> if (step.amount < 0) "Passou" else "Ainda dá hoje"
}

/** O livre vai até a véspera do salário, mesmo quando a conta divide por mais dias. */
private fun freeUntil(o: Overview, tape: Tape) = o.plan?.until ?: tape.until

internal fun partWords(engine: Engine, p: BasisPart, names: Map<BasisPart, String> = emptyMap()) = names[p] ?: (p.label + (p.date?.let { " até ${engine.dateText(it)}" } ?: ""))

/** Linhas que, com um item só, levam o nome dele: "Salário de 5/jan" diz mais que "Entra no período seguinte". */
private val NAMED = setOf(BasisLine.INCOME, BasisLine.STATEMENTS, BasisLine.FIXED, BasisLine.TRANSFERS, BasisLine.SCHEDULED, BasisLine.NEXT_INCOME, BasisLine.NEXT_FIXED, BasisLine.NEXT_SAVING)

/** O único item da linha, quando ele tem nome. Com vários, ou com um acerto sem nome, a linha fica com o nome do grupo. */
internal fun soleItem(engine: Engine, o: Overview, part: BasisPart): TapeItem? =
    if (part.line !in NAMED) null else engine.items(part, o).singleOrNull()?.takeIf { it.entry != null || it.occurrence != null || it.planned != null || it.month != null }

/** "Salário de 5/jan", "Netflix, 28/dez". */
internal fun soleWords(engine: Engine, x: TapeItem, part: BasisPart): String {
    val name = itemTitle(engine.book, x, part)
    val date = x.date?.let(::shortDate) ?: return name
    return if (part.line == BasisLine.INCOME || part.line == BasisLine.NEXT_INCOME) "$name de $date" else "$name, $date"
}

/** As linhas que trocam o nome do grupo pelo do único item. */
internal fun soleItems(engine: Engine, o: Overview, tape: Tape): Map<BasisPart, TapeItem> =
    tape.steps.filter { it.kind == TapeKind.FREE || it.kind == TapeKind.LINE }.flatMap { it.parts }.mapNotNull { p -> soleItem(engine, o, p)?.let { p to it } }.toMap()

/** O limite do mês não vem de lançamento: aberto, diz de onde sai. */
internal const val ALLOWANCE_WORDS = "O app chega a este valor pela sua renda, pelas contas fixas e pelo que já estava no cartão. Em Meu plano você vê o caminho."

private fun itemTitle(book: Book, x: TapeItem, part: BasisPart?): String {
    val e = x.entry; val p = x.occurrence?.planned ?: x.planned
    val card = x.cardId?.let(book::cardName)
    return when {
        e != null -> book.title(e)
        p != null -> p.name
        x.month != null -> if (part?.line == BasisLine.PURCHASES) "Pago ou acertado na fatura $card" else "Fatura $card"
        x.accountId != null -> book.accountName(x.accountId!!)
        card != null -> card
        else -> if (part == null) "Vence mais tarde" else "Acerto"
    }
}

/** Para onde o toque no item leva. */
private fun itemClick(x: TapeItem, nav: Nav): (() -> Unit)? {
    val e = x.entry; val p = x.occurrence?.planned ?: x.planned
    return when {
        e != null && (e.kind == EntryKind.ADJUSTMENT || e.kind == EntryKind.CARD_OPENING) -> e.cardId?.let { id -> { nav.open(Screen.CardDetail(id)) } }
        e != null -> { { nav.openEntry(e) } }
        x.occurrence != null -> { { nav.open(Panel.Happened(x.occurrence!!)) } }
        p != null -> { { nav.open(Panel.EditPlanned(p, p.kind)) } }
        x.accountId != null -> { { nav.open(Screen.AccountDetail(x.accountId!!)) } }
        x.cardId != null -> { { nav.open(Screen.CardDetail(x.cardId!!)) } }
        else -> null
    }
}

/** O sinal vai junto do valor, como numa fita. */
internal fun stepValue(first: Boolean, step: TapeStep): String = when (step.kind) {
    TapeKind.DIVIDE -> "÷ ${step.amount}"
    TapeKind.DAY, TapeKind.LEFT, TapeKind.MISSING -> "= ${plainMoney(Math.abs(step.amount))}"
    else -> if (first) plainMoney(step.amount) else signed(step.amount)
}
private fun signed(amount: Cents) = (if (amount < 0) "− " else "+ ") + plainMoney(Math.abs(amount))

/** A conta inteira em uma fala, para quem usa leitor de tela não esperar as linhas. */
internal fun spokenTape(engine: Engine, o: Overview, tape: Tape, names: Map<BasisPart, String> = emptyMap()): String = "A conta do dia. " + tape.steps.mapIndexed { i, s ->
    val words = stepWords(engine, o, tape, s, names)
    when (s.kind) {
        TapeKind.DIVIDE -> if (tape.rule == PlanRule.STEP_INCOME) "$words, ${tape.days}" else words
        TapeKind.LINE, TapeKind.TODAY -> (if (i == 0) "" else if (s.amount < 0) "Menos: " else "Mais: ") + "$words, ${money(Math.abs(s.amount))}"
        TapeKind.FREE -> "$words: ${money(s.amount)}"
        else -> "$words: ${money(Math.abs(s.amount))}"
    }
}.joinToString(". ") + ". " + tapeWords(engine, o)

/** Por que se dividiu assim. */
internal fun tapeWords(engine: Engine, o: Overview): String = o.plan?.let { basisWords(engine, it) } ?: o.basis.let { b ->
    when {
        o.dayBudget == 0L -> o.shortfall?.let { "Não sobra para dividir: faltam ${money(it.missing)} no pior dia." } ?: o.laterShortfall?.let { "Mesmo sem gastar, faltam ${money(it.missing)} a partir de ${shortDate(it.date)}." } ?: "Não sobra para dividir."
        o.levelUntil != null -> "O período depois de ${shortDate(o.cutoff)} é mais apertado. Por isso junto os dois: este valor dá para manter por ${dayCount(b.days)}, até ${engine.dateText(b.date)}."
        b.date < o.cutoff.minusDays(1) -> "O dia mais apertado é ${shortDate(b.date)}. A conta é para chegar lá sem faltar."
        b.date >= o.cutoff -> "Precisa durar ${dayCount(b.days)}. Conto também o que vence até ${shortDate(b.date)}, porque a próxima entrada não cobre tudo."
        o.needsIncome -> "Sem entrada certa, faço durar ${dayCount(b.days)}."
        else -> "Precisa durar ${dayCount(b.days)}, de hoje a ${shortDate(b.date)}."
    }
}

@Composable
fun CountScreen(engine: Engine, nav: Nav) {
    if (Eye.shut) { HiddenPage("A conta do dia", "A conta está escondida", "Ela é feita", nav::back); return }
    val o = remember(engine) { engine.overview() }
    val tape = remember(engine) { o.tape() }
    val sole = remember(engine) { soleItems(engine, o, tape) }
    val names = remember(engine) { sole.mapValues { (p, x) -> soleWords(engine, x, p) } }
    val moving = motionOn()
    var shown by remember { mutableIntStateOf(0) }
    val back = remember { nav.counted }
    var done by remember { mutableStateOf(!moving || back) }
    val count = if (done) tape.steps.size else minOf(shown, tape.steps.size)
    if (done) nav.counted = true
    if (!done) LaunchedEffect(Unit) {
        delay(BEAT)
        while (shown < tape.steps.size) { shown++; delay(BEAT) }
        done = true
    }
    /** A linha aberta. As partes do livre têm chave própria, para abrir dentro dele. */
    val open = nav.countOpen
    fun tap(key: String) { if (!done) done = true else nav.countOpen = if (key in open) open - key else open + key }

    Page {
        item { TopBar("A conta do dia", nav::back) }
        item {
            val now = tape.steps.getOrNull(count - 1)
            // Antes da primeira linha e no fim, o número é o mesmo da tela inicial: o que dá, o que passou ou, na falta, quanto falta.
            val lack = missingOf(o).takeIf { count == 0 || done }
            val value = lack?.missing ?: now?.total ?: o.remainingToday
            val lit = o.remainingToday > 0
            val ink = if (lit) INK else MaterialTheme.colorScheme.onSurface
            Column(
                Modifier.fillMaxWidth().heightIn(min = 112.dp).lands(!back).clip(MaterialTheme.shapes.small).background(if (lit) YELLOW else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable { done = true }.padding(horizontal = 18.dp, vertical = 14.dp).clearAndSetSemantics { contentDescription = spokenTape(engine, o, tape, names).glued() },
            ) {
                Text(if (lack != null) "Faltam" else if (now == null) "Hoje" else if (now.kind == TapeKind.DIVIDE) "Por dia" else stepWords(engine, o, tape, now, names).substringBefore(","), style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 1)
                Money(if (now == null || now.kind == TapeKind.MISSING || now.kind == TapeKind.LEFT) Math.abs(value) else value, MaterialTheme.typography.displayLarge, Modifier.fillMaxWidth().pop(value), ink)
            }
        }
        item {
            Column(Modifier.fillMaxWidth()) {
                tape.steps.forEachIndexed { i, step ->
                    // Com um item só, a linha já é o item: o toque leva direto a ele, sem lista para abrir.
                    val one = step.parts.singleOrNull()?.takeIf { step.kind == TapeKind.LINE }?.let(sole::get)
                    val opens = one == null && (step.kind == TapeKind.FREE || step.kind == TapeKind.LINE || step.kind == TapeKind.TODAY)
                    Column(Modifier.fillMaxWidth().emerge(i < count)) {
                        if (one != null) TapeRow(stepWords(engine, o, tape, step, names), stepValue(i == 0, step), false, null, go = itemClick(one, nav)?.let { go -> { if (!done) done = true else go() } }) {}
                        else TapeRow(stepWords(engine, o, tape, step, names), stepValue(i == 0, step), step.kind.result(), if (opens) "$i" in open else null) { tap("$i") }
                        if (opens && "$i" in open && done) Column(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 8.dp)) {
                            if (step.kind == TapeKind.FREE) step.parts.forEachIndexed { j, p ->
                                val key = "$i/${p.line}"
                                val only = sole[p]
                                if (only != null) TapeRow(names.getValue(p), if (j == 0) plainMoney(p.amount) else signed(p.amount), false, null, small = true, go = itemClick(only, nav)) {}
                                else {
                                    TapeRow(partWords(engine, p), if (j == 0) plainMoney(p.amount) else signed(p.amount), false, key in open, small = true) { tap(key) }
                                    if (key in open) Items(engine, o, p, nav)
                                }
                            } else if (step.parts.singleOrNull()?.line == BasisLine.ALLOWANCE) Hint(ALLOWANCE_WORDS, Modifier.padding(start = 12.dp))
                            else Items(engine, o, step.parts.singleOrNull(), nav)
                        }
                        Divider()
                    }
                }
            }
        }
        if (done) item { Notes(engine, o, tape, nav) }
    }
}

/** Uma linha da fita. [open] nulo é linha que não abre. [go]: a linha é um item só, e o toque leva a ele. */
@Composable
private fun TapeRow(label: String, value: String, result: Boolean, open: Boolean?, small: Boolean = false, go: (() -> Unit)? = null, onClick: () -> Unit) {
    val type = MaterialTheme.typography
    val m = Modifier.fillMaxWidth().let { if (go != null) it.clickable(onClick = go) else if (open != null) it.clickable(onClick = onClick) else it }.heightIn(min = 48.dp).padding(vertical = 8.dp)
    @Composable fun words(w: Modifier) = Column(w) {
        Text(label.whole(), style = if (result) type.titleMedium else if (small) type.bodyMedium else type.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        if (open != null || go != null) Text(if (go != null) "ver" else if (open == true) "fechar" else "abrir", style = type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    @Composable fun number() = Text(value.replace(' ', '\u00A0'), style = if (result) type.headlineMedium else if (small) type.titleSmall else type.titleMedium, color = Ledger.colors.money)
    if (bigLetters()) Column(m) { words(Modifier.fillMaxWidth()); number() }
    else Row(m, verticalAlignment = Alignment.CenterVertically) { words(Modifier.weight(1f)); HSpace(12.dp); number() }
}

/** Do que a linha é feita. Sem [part], é a de hoje. */
@Composable
private fun Items(engine: Engine, o: Overview, part: BasisPart?, nav: Nav) {
    val items = remember(engine, part) { if (part == null) engine.todayItems(o) else engine.items(part, o) }
    var all by remember { mutableStateOf(false) }
    val book = engine.book
    Column(Modifier.fillMaxWidth().padding(start = 12.dp)) {
        (if (all) items else items.take(FIRST)).forEach { x ->
            val e = x.entry; val p = x.occurrence?.planned ?: x.planned
            val card = x.cardId?.let(book::cardName)
            val title = itemTitle(book, x, part)
            val whole = when {
                e != null -> listOfNotNull(dayLabel(e.date, engine.today), card, x.number?.takeIf { e.installments > 1 }?.let { "$it/${e.installments}" }).joinToString(" · ")
                p != null -> if (x.occurrence != null) engine.dateText(x.date!!) else if (p.repeat == Repeat.WEEKLY) "Toda semana, contado por mês" else null
                x.date != null -> "Vence ${engine.dateText(x.date!!)}"
                else -> null
            }
            Line(title, subtitle = whole, onClick = itemClick(x, nav)) { Text(signed(x.amount).replace(' ', '\u00A0'), style = MaterialTheme.typography.titleSmall, color = Ledger.colors.money) }
        }
        if (!all && items.size > FIRST) TextAction("Ver mais ${items.size - FIRST}") { all = true }
    }
}
private const val FIRST = 8

/** O "livre" da fita e o que sobra na conta são da mesma data: a diferença é o que já se comprou no cartão e só vence depois dela. */
internal fun boughtWords(o: Overview, plan: Plan): String = when {
    // Com datas diferentes não há o que comparar, e parte do cartão já pode estar descontada.
    plan.purchases <= 0 || plan.until != o.leftoverDate -> ""
    o.leftover >= plan.purchases && plan.slack == o.leftover - plan.purchases -> " Desse dinheiro, ${money(plan.purchases)} já são do cartão, que vence depois. Tirando isso, ficam ${money(plan.slack)} livres."
    else -> " Ainda falta pagar ${money(plan.purchases)} do cartão, que vence depois."
}

/** O que a conta não mostra em número: por que é assim, o que fica de fora e o que vem depois. */
@Composable
private fun Notes(engine: Engine, o: Overview, tape: Tape, nav: Nav) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val plan = o.plan
    Text(tapeWords(engine, o).glued(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    if (tape.leftover > 0) Hint(if (tape.leftover == 1L) "O centavo que sobra da divisão fica para depois." else if (tape.leftover >= 100) "Os ${money(tape.leftover)} que sobram da divisão ficam para depois." else "Os ${tape.leftover} centavos que sobram da divisão ficam para depois.")
    if (plan != null) {
        if (tape.rule in ALONE) plan.payday?.let { Hint("O salário de ${shortDate(it)} não entra nesta conta.") }
        if (plan.short != null && tape.rule != PlanRule.SHORT) Hint("Com os gastos de hoje, passam a faltar ${money(plan.short!!.missing)} no pior dia, a partir de ${shortDate(plan.short!!.date)}.")
        plan.cashToday?.let { Hint(if (it > 0) "Na conta cabem ${money(it)} hoje. O resto sairia do próximo salário." else "A conta já está toda separada. O que gastar hoje sai do próximo salário.") }
    }
    if (o.laterToday > 0) Hint(if (plan != null) "Outros ${money(o.laterToday)} de hoje são parcelas dos próximos meses. Elas diminuem o valor do dia quando chegarem." else "Outros ${money(o.laterToday)} foram no crédito e vencem mais tarde. Pesam lá, não hoje.")
    if (plan != null) {
        // Nestas regras a fita não passa pelo que sobra no mês.
        if (tape.rule in OUTSIDE_MONTH) Block { SectionTitle("Este mês, até ${engine.dateText(plan.until)}"); MonthLines(plan) }
        Hint("Depois de pagar tudo até ${engine.dateText(o.leftoverDate)}, ${if (o.leftover < 0) "faltam" else "sobram"} ${money(Math.abs(o.leftover))}${if (o.leftoverIncome > 0) ", já contando ${money(o.leftoverIncome)} que entram até lá" else ""}.${boughtWords(o, plan)}")
        if (o.setAside != 0L) Hint("Fora desta conta: guardado, ${money(o.setAside)}.")
        if (o.leftoverOptimistic > o.leftover) Hint("Se vier o incerto, sobram ${money(o.leftoverOptimistic)}.")
        Row { TextAction("Meu plano") { nav.open(Screen.Plan) }; TextAction("Ver o que vem aí") { nav.go(Tab.COMING) } }
    } else {
        o.after?.takeIf { o.levelUntil == null }?.let {
            Hint("A partir de ${shortDate(it.from)}, ${if (it.missing > 0) "faltam ${money(it.missing)}" else "sobram ${money(it.perDay)} por dia"} no período seguinte, se até lá você gastar tudo o que o app libera.")
        }
        val maybe = o.leftoverOptimistic - o.leftover
        if (o.setAside != 0L || maybe > 0) Hint("Fora desta conta: ${listOfNotNull(if (o.setAside != 0L) "guardado ${money(o.setAside)}" else null, if (maybe > 0) "“talvez” ${money(maybe)}" else null).joinToString("; ")}.")
        if (o.pace > 0) Hint("No seu ritmo de ${money(o.pace)} por dia, você chega a ${shortDate(o.cutoff.minusDays(1))} ${if (o.projectedAtCutoff < 0) "faltando" else "com"} ${money(Math.abs(o.projectedAtCutoff))}.")
        Row { TextAction("Ver o que vem aí") { nav.go(Tab.COMING) }; TextAction("Mudar o período") { nav.open(Screen.Settings) } }
    }
}

/** Regras em que o próximo salário fica de fora. */
private val ALONE = setOf(PlanRule.MONEY, PlanRule.STEP_LIMIT, PlanRule.CASH_ACCOUNT, PlanRule.CASH_CARD, PlanRule.SHORT)
private val OUTSIDE_MONTH = setOf(PlanRule.STEP_INCOME, PlanRule.CASH_ACCOUNT, PlanRule.CASH_CARD, PlanRule.SHORT)
