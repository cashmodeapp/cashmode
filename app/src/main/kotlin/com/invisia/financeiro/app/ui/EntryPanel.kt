package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** O que a pessoa já escolheu no painel +. Vira [Entry] só na hora de conferir ou salvar. */
data class EntryForm(
    val verb: Verb = Verb.SPENT, val amount: Cents = 0, val source: Source? = null, val to: Destination? = null,
    val categoryId: Long? = null, val categoryChosen: Boolean = false, val date: LocalDate, val description: String = "",
    val installments: Int = 1, val amountIsInstallment: Boolean = false, val shift: Int = 0, val refund: Boolean = false, val outside: Boolean = false, val editing: Entry? = null,
) {
    val total: Cents get() = if (amountIsInstallment && installments > 1) amount * installments else amount
}

/** Para onde foi: outra conta ou a fatura de um cartão. */
data class Destination(val accountId: Long? = null, val statement: Statement? = null)

/** Para onde a pessoa costuma mandar dinheiro desta conta, ou a única outra que existe. */
internal fun Engine.usualDestination(from: Long?): Long? {
    val others = book.accounts.filter { !it.archived && it.id != from }
    val last = book.entries.filter { !it.deleted && it.kind == EntryKind.TRANSFER && it.accountId == from }.maxByOrNull { it.id }?.toAccountId
    return others.firstOrNull { it.id == last }?.id ?: others.singleOrNull()?.id
}

internal fun Draft.toForm(engine: Engine): EntryForm {
    val from = editing ?: template
    val fallback = engine.lastSource() ?: engine.mainAccount()?.let { Source(accountId = it.id) }
    if (from == null) {
        // Cobrir uma conta: o dinheiro vem da que tem mais, nunca dela mesma.
        val giver = toAccountId?.let { to -> engine.book.accounts.filter { !it.archived && it.id != to && engine.balance(it.id) > 0 }.maxWithOrNull(compareBy({ it.countsAsFree }, { engine.balance(it.id) })) }
        val source = source ?: giver?.let { Source(accountId = it.id) } ?: if (verb == Verb.SPENT) fallback else (engine.book.accounts.firstOrNull { it.id == fallback?.accountId } ?: engine.mainAccount())?.let { Source(accountId = it.id) }
        return EntryForm(verb, amount, source, (toAccountId ?: if (verb == Verb.MOVED) engine.usualDestination(source?.accountId) else null)?.let { Destination(accountId = it) }, date = date ?: engine.today, refund = refund, shift = statementShift(engine, source))
    }
    val verb = when (from.kind) {
        EntryKind.INCOME, EntryKind.ACCOUNT_REFUND, EntryKind.CARD_REFUND -> Verb.GOT
        EntryKind.TRANSFER, EntryKind.STATEMENT_PAYMENT -> Verb.MOVED
        else -> Verb.SPENT
    }
    return EntryForm(
        verb, from.amount,
        source = if (from.kind == EntryKind.STATEMENT_PAYMENT) Source(accountId = from.accountId) else Source(from.accountId, from.cardId),
        to = when (from.kind) {
            EntryKind.TRANSFER -> Destination(accountId = from.toAccountId)
            EntryKind.STATEMENT_PAYMENT -> Destination(statement = engine.statement(from.cardId!!, from.statement!!))
            else -> null
        },
        // Repetir não escolhe por ninguém: a categoria de antes só fica marcada em quem está sendo corrigido, onde ela aparece.
        categoryId = from.categoryId, categoryChosen = editing != null, date = if (editing != null) from.date else engine.today, description = from.description,
        installments = from.installments, shift = from.statementShift, refund = from.kind == EntryKind.ACCOUNT_REFUND || from.kind == EntryKind.CARD_REFUND, outside = from.outsideDay, editing = editing,
    )
}

/** Quando o + abre para uma fatura certa, quanto empurrar para cair nela. */
private fun Draft.statementShift(engine: Engine, source: Source?): Int {
    val card = engine.book.cards.firstOrNull { it.id == source?.cardId } ?: return 0
    val target = statement ?: return 0
    return java.time.temporal.ChronoUnit.MONTHS.between(engine.statementMonthFor(card, date ?: engine.today), target).toInt()
}

/** Só a que a pessoa tocou. O app nunca escolhe por ela. */
internal val EntryForm.category: Long? get() = categoryId.takeIf { categoryChosen && verb != Verb.MOVED }

internal fun EntryForm.toEntry(engine: Engine): Entry {
    val base = editing ?: Entry(kind = EntryKind.EXPENSE, amount = 0, date = date)
    val card = source?.cardId
    val entry = base.copy(amount = total, date = date, description = description.trim(), categoryId = category, outsideDay = outside, accountId = source?.accountId, cardId = card, toAccountId = null)
    return when (verb) {
        Verb.SPENT -> if (card != null) entry.copy(
            kind = EntryKind.CARD_PURCHASE, accountId = null, installments = installments, statementShift = shift,
            firstInstallment = if (installments == base.installments) base.firstInstallment else 1,
            // Mudou a data ou o cartão: a fatura fixada antes já não vale. Na compra que já existia, a data não diz a fatura.
            statement = base.statement?.takeIf { base.cardId == card && (base.date == date || base.isOldPart) },
        ) else entry.copy(kind = EntryKind.EXPENSE, installments = 1, firstInstallment = 1, statement = null, statementShift = 0)
        Verb.GOT -> when {
            refund && card != null -> entry.copy(kind = EntryKind.CARD_REFUND, accountId = null, statementShift = shift)
            refund -> entry.copy(kind = EntryKind.ACCOUNT_REFUND)
            else -> entry.copy(kind = EntryKind.INCOME, cardId = null)
        }
        Verb.MOVED -> to?.statement?.let { entry.copy(kind = EntryKind.STATEMENT_PAYMENT, cardId = it.cardId, statement = it.month) }
            ?: entry.copy(kind = EntryKind.TRANSFER, cardId = null, toAccountId = to?.accountId)
    }
}

/** O que o painel mostra: o valor com as respostas, ou uma lista para trocar uma delas. */
private enum class EntryStep { MAIN, SOURCE, TO, TIMES, CATEGORY, WHEN, NOTE, MORE }

/** O nome da categoria de entrada que quer dizer "salário" e a que quer dizer "extra", se a pessoa não as tirou. */
private fun Book.salary() = categories.firstOrNull { it.income && !it.archived && it.name.startsWith("Sal", ignoreCase = true) }
private fun Book.extra() = categories.firstOrNull { it.income && !it.archived && (it.name.startsWith("Extra", ignoreCase = true) || it.name.startsWith("Outra", ignoreCase = true)) }

/** Quanto vale cada parcela, e até quando vão as outras. */
internal fun Engine.timesWords(entry: Entry): String? {
    if (entry.kind != EntryKind.CARD_PURCHASE || entry.installments < 2 || entry.problem() != null) return null
    val card = book.cards.firstOrNull { it.id == entry.cardId } ?: return null
    val last = with(listOf(entry.copy(id = 0))).installmentsOf(card.id).filter { it.entry.id == Long.MAX_VALUE }.maxBy { it.statement }
    val others = entry.installments - entry.firstInstallment
    return "${if (others == 1) "A outra vai" else "As outras $others vão"} até ${monthYear(dueOf(card, last.statement))}."
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryPanel(engine: Engine, draft: Draft, actions: Actions, nav: Nav, initial: EntryForm = remember { draft.toForm(engine) }, resumed: Boolean = false, remembered: (EntryForm?) -> Unit = {}, onClose: () -> Unit) {
    val book = engine.book
    var form by remember { mutableStateOf(initial) }
    val editing = form.editing
    var view by remember { mutableStateOf(when (draft.step) { "quando" -> EntryStep.WHEN; "descricao" -> EntryStep.NOTE; "mais" -> EntryStep.MORE; "categoria" -> EntryStep.CATEGORY; else -> EntryStep.MAIN }) }
    var error by remember { mutableStateOf<String?>(null) }
    var shakes by remember { mutableIntStateOf(0) }
    // Valor que já veio preenchido: o primeiro número troca, não emenda.
    var fresh by remember { mutableStateOf(form.amount > 0) }
    var rest by remember { mutableStateOf<Entry?>(null) }
    // Lançando vários de uma vez: o que já entrou e a resposta que vale para os próximos.
    var many by remember { mutableStateOf(false) }
    var batch by remember { mutableStateOf(emptyList<Entry>()) }
    val inBalance = remember { mutableStateMapOf<Source, Boolean>() }
    val sameDay = remember { mutableStateMapOf<Source, Boolean>() }
    var resuming by remember { mutableStateOf(resumed) }
    val notice = LocalNotice.current
    val openedAt = remember { System.nanoTime() }
    var day by remember { mutableStateOf(engine.today) }
    LaunchedEffect(engine.today) { if (form.editing == null && form.date == day) form = form.copy(date = engine.today); day = engine.today }
    var pickDate by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf<Asked?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(form) { if (form.editing == null) remembered(form.takeIf { it.amount > 0 }?.copy(categoryId = null, categoryChosen = false)) }
    val entry = form.toEntry(engine)
    // Corrigindo, fechar com mudança não joga nada fora em silêncio: pergunta antes.
    var leaving by remember { mutableStateOf(false) }
    val changed = editing != null && entry.problem() == null && entry != editing
    val dirty by rememberUpdatedState(changed && !saving && !leaving && question == null)
    DisposableEffect(Unit) {
        // Com a pergunta na tela, outro toque no X volta ao formulário. Só "Sair sem salvar" joga fora.
        val mine = { if (dirty) { leaving = true; true } else if (leaving) { leaving = false; true } else false }
        nav.guard = mine
        onDispose { if (nav.guard === mine) nav.guard = null }
    }
    // O olho entra na chave: se ele fecha com o painel aberto, a frase com o valor do dia não pode ficar guardada.
    val shut = Eye.shut
    val made by produceState<String?>(null, entry, engine, shut) {
        if (entry.problem() != null || form.editing != null) value = null
        // Com o olho fechado, o que a pessoa digita aparece; como fica o dia, não.
        else if (shut) value = HUSHED_REST
        else {
            delay(120)
            value = withContext(Dispatchers.Default) {
                val said = engine.savedMessage(listOf(engine.prepare(entry))).takeIf { it != "Salvo." }?.let { if (entry.installments > 1) it.substringBefore(" Do salário").substringBefore(" O que você tem") else it }
                listOfNotNull(said?.let { "Se salvar, " + it.removePrefix("Salvo. ").replace("Salvo na", "entra na").replace("Passou", "passa").replaceFirstChar { c -> c.lowercase() } }, engine.timesWords(entry)).joinToString(" ").ifEmpty { null }
            }
        }
    }

    // A frase guardada só sai se foi feita com o olho como está agora: fechado, nem por um quadro aparece a de antes.
    val preview = if (shut && made != null) HUSHED_REST else made

    // Antes de salvar, e não depois: a conta aguenta este gasto?
    val lack by produceState(remember { lackOf(engine, entry) }, entry, engine) {
        delay(120)
        value = withContext(Dispatchers.Default) { lackOf(engine, entry) }
    }

    fun finish(entries: List<Entry>, another: Boolean) {
        if (saving) return
        saving = true
        actions.add(entries) {
            saving = false
            remembered(null)
            if (another) {
                batch = listOf(entries.first()) + batch
                form = EntryForm(form.verb, source = form.source, to = form.to?.takeIf { it.accountId != null }, date = form.date)
                question = null; fresh = false; view = EntryStep.MAIN
            } else onClose()
        }
    }

    fun proceed(entry: Entry, asked: List<Question>, another: Boolean) {
        val next = engine.question(entry, asked)
        val known = inBalance[Source(entry.accountId, entry.cardId)]
        if (next is Question.AlreadyInBalance && known != null) {
            val answer = engine.answer(entry, next, known)
            if (answer.size > 1) finish(answer, another) else proceed(entry, asked + next, another)
        } else if (next == null) { if (engine.missingFrom(entry) > 0) { question = null; rest = entry }
            // A conta nasceu no meio deste gasto, e o saldo informado já o descontava.
            else if (entry.accountId != null && nav.settledAccount == entry.accountId && engine.mayBeInBalance(entry)) finish(engine.alreadyInBalance(entry), another)
            // Em lote, a faixa com "Já estava no saldo" ficaria atrás do painel: pergunta aqui, uma vez só.
            else if ((another || batch.isNotEmpty()) && entry.plannedId == null && engine.mayBeInBalance(entry)) when (sameDay[Source(entry.accountId, entry.cardId)]) {
                null -> question = Asked(entry, null, asked, another, sameDay = true)
                true -> finish(engine.alreadyInBalance(entry), another)
                false -> finish(listOf(entry), another)
            } else finish(listOf(entry), another) } else question = Asked(entry, next, asked + next, another)
    }

    fun save(f: EntryForm = form) {
        val value = f.toEntry(engine)
        val problem = value.problem()
        if (problem != null) { error = if (value.amount == 0L) (if (f.verb == Verb.GOT) "Quanto entrou?" else "Quanto foi?") else problem; shakes++; view = EntryStep.MAIN; return }
        error = null
        if (f.editing == null) { proceed(value, emptyList(), many); return }
        val keep = engine.keepBalances(f.editing, value)
        if (keep.isEmpty()) { if (!saving) { saving = true; if (value == f.editing) onClose() else actions.update(value, then = onClose) } } else question = Asked(value, null, emptyList(), false, keep)
    }
    fun erase(e: Entry) {
        val keep = engine.keepBalances(e, null)
        if (keep.isEmpty()) { actions.delete(e); onClose() } else question = Asked(e, null, emptyList(), false, keep, remove = true)
    }
    /** Categoria tocada: no lançamento novo ela é a última resposta; na correção, só troca. */
    fun choose(id: Long?, refund: Boolean = form.refund) {
        val next = form.copy(categoryId = id, categoryChosen = true, refund = refund)
        if (editing != null) { form = next; view = EntryStep.MAIN } else save(next)
    }

    Column(Modifier.fillMaxWidth()) {
        rest?.let { e ->
            Column(Modifier.padding(GUTTER), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RestView(engine, book.planned.first { it.id == e.plannedId }, e, actions) { remembered(null); onClose() }
            }
            return@Column
        }
        val asked = question
        if (asked != null) {
            BackHandler { question = null }
            QuestionView(engine, asked, onBack = { question = null }) { yes ->
                if (asked.sameDay) { sameDay[Source(asked.entry.accountId, asked.entry.cardId)] = yes; finish(if (yes) engine.alreadyInBalance(asked.entry) else listOf(asked.entry), asked.another); if (asked.another) question = null }
                else if (asked.remove) { actions.delete(asked.entry, if (yes) asked.keep else emptyList()); onClose() }
                else if (asked.question == null) actions.update(asked.entry, if (yes) asked.keep else emptyList(), onClose)
                else {
                    if (asked.question is Question.AlreadyInBalance && asked.another) inBalance[Source(asked.entry.accountId, asked.entry.cardId)] = yes
                    val answer = engine.answer(asked.entry, asked.question, yes)
                    if (answer.size > 1) finish(answer, asked.another) else proceed(answer.single(), asked.asked, asked.another)
                }
            }
            return@Column
        }
        LaunchedEffect(saving) { if (saving) { delay(2_000); saving = false } }
        if (leaving) {
            BackHandler { leaving = false }
            Column(Modifier.padding(GUTTER), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Salvar as mudanças?", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                Hint("Você mudou ${book.title(editing!!)} e ainda não salvou.")
                VSpace(4.dp)
                PrimaryButton("Salvar mudanças") { leaving = false; save() }
                SoftButton("Sair sem salvar", Modifier.fillMaxWidth()) { onClose() }
                TextAction("Voltar", Modifier.align(Alignment.CenterHorizontally)) { leaving = false }
            }
            return@Column
        }

        val card = book.cards.firstOrNull { it.id == form.source?.cardId }
        if (view != EntryStep.MAIN) {
            BackHandler { view = EntryStep.MAIN }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = GUTTER).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val back = { view = EntryStep.MAIN }
                when (view) {
                    EntryStep.SOURCE -> SourceView(engine, form, back, nav) { s -> form = form.copy(source = s, installments = if (s.cardId == null) 1 else form.installments, shift = 0, refund = if (form.verb == Verb.GOT && s.cardId != null) true else form.refund, to = form.to?.takeIf { it.accountId != s.accountId || s.accountId == null }); view = EntryStep.MAIN }
                    EntryStep.TO -> ToView(engine, form, back, nav) { to -> form = form.copy(to = to, amount = if (form.amount == 0L && to.statement != null) to.statement.outstanding else form.amount); view = EntryStep.MAIN }
                    EntryStep.TIMES -> {
                        var other by remember { mutableStateOf(form.installments > 24) }
                        var count by remember { mutableIntStateOf(form.installments) }
                        StepTitle("Em quantas vezes?", back)
                        if (!other) {
                            Grid((1..24).toList(), 4) { n, m -> Tile(if (n == 1) "À vista" else "${n}x", m, form.installments == n) { form = form.copy(installments = n); view = EntryStep.MAIN } }
                            SoftButton("Outro número", Modifier.fillMaxWidth()) { other = true; count = 0 }
                        } else {
                            BigCount(count)
                            Keypad({ key -> count = typeCount(count, key) }, { count = 0 })
                            PrimaryButton("Pronto") { form = form.copy(installments = maxOf(1, count)); view = EntryStep.MAIN }
                        }
                    }
                    EntryStep.CATEGORY -> CategoryView(engine, form, back, nav) { id, refund -> choose(id, refund) }
                    EntryStep.WHEN -> {
                        StepTitle("Quando foi?", back)
                        // Os dias ficam todos à vista, sem rolar de lado; com letra grande, descem para a linha de baixo.
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val today = engine.today
                            @Composable fun day(text: String, on: Boolean, pick: () -> Unit) = Box(Modifier.padding(bottom = 8.dp)) { Chip(text, on, onClick = pick) }
                            day("Hoje", form.date == today) { form = form.copy(date = today) }
                            day("Ontem", form.date == today.minusDays(1)) { form = form.copy(date = today.minusDays(1)) }
                            (2L..10L).map(today::minusDays).forEach { d -> day("${shortWeekday(d)} ${d.dayOfMonth}", form.date == d) { form = form.copy(date = d) } }
                            val other = form.date > today || form.date < today.minusDays(10)
                            day(if (other) shortDate(form.date) else "Outra data", other) { pickDate = true }
                        }
                        Field(form.description, { form = form.copy(description = it) }, "Descrição", hint = "Opcional")
                        PrimaryButton("Pronto") { view = EntryStep.MAIN }
                    }
                    EntryStep.NOTE -> {
                        StepTitle("O que foi?", back)
                        Field(form.description, { form = form.copy(description = it) }, "Descrição", hint = "Exemplo: presente")
                        Hint("Aparece na linha e no extrato, no lugar do nome da categoria.")
                        PrimaryButton("Pronto") { view = EntryStep.MAIN }
                    }
                    else -> {
                        StepTitle("Mais", back)
                        if (card != null && form.verb != Verb.MOVED) {
                            val month = entry.statement ?: engine.statementMonthFor(card, form.date).plusMonths(form.shift.toLong())
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("${if (form.verb == Verb.SPENT) "Entra na" else "Abate da"} fatura que vence ${engine.dateText(engine.dueOf(card, month))}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                if (entry.statement == null) {
                                    IconAction(LedgerIcons.Previous, "Fatura anterior") { form = form.copy(shift = (form.shift - 1).coerceAtLeast(-2)) }
                                    IconAction(LedgerIcons.Next, "Próxima fatura") { form = form.copy(shift = (form.shift + 1).coerceAtMost(3)) }
                                }
                            }
                        }
                        if (form.verb == Verb.SPENT && form.installments > 1) SwitchLine("Digitei o valor da parcela", "${form.installments}x de ${money(form.amount)}", form.amountIsInstallment) { form = form.copy(amountIsInstallment = it) }
                        if (form.verb == Verb.SPENT) SwitchLine("Fora do comum", "Não sai do valor de hoje: o peso se divide pelos dias.", form.outside) { form = form.copy(outside = it) }
                        if (form.verb == Verb.GOT && card == null) SwitchLine("É devolução", "Não conta como renda: diminui o gasto da categoria.", form.refund) { form = form.copy(refund = it, categoryChosen = editing != null && form.categoryChosen, categoryId = null) }
                        if (editing == null) SwitchLine("Lançar vários seguidos", "Este painel fica aberto depois de cada um.", many) { many = it }
                        PrimaryButton("Pronto") { view = EntryStep.MAIN }
                        if (editing != null && (editing.kind == EntryKind.EXPENSE || editing.kind == EntryKind.CARD_PURCHASE)) SoftButton("Repetir hoje", Modifier.fillMaxWidth()) {
                            onClose(); nav.open(Panel.Add(Draft(template = editing.copy(id = 0, plannedId = null, plannedDate = null, groupId = null, outsideDay = false, statement = null, firstInstallment = 1))))
                        }
                    }
                }
            }
            return@Column
        }

        if (editing == null) Tabs(Verb.entries.map { it to it.label }, form.verb, Modifier.padding(start = GUTTER, end = 44.dp)) { verb -> form = Draft(verb, form.amount, date = form.date).toForm(engine); error = null }
        else Row(Modifier.padding(start = GUTTER, end = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Corrigir ${book.title(editing)}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
            TextAction("Apagar") { erase(editing) }
        }
        val income = form.verb == Verb.GOT
        // O que falta de uma compra que entrou já começada: o total mostrado é só o das que faltam.
        val started = editing?.takeIf { it.isOldPart || it.firstInstallment > 1 }
        // O valor não rola: em tela baixa, deitada ou com letra grande, é o resto que passa por baixo dele.
        Column(Modifier.fillMaxWidth().padding(horizontal = GUTTER)) { BigValue(form.amount, shakes = shakes, start = true) }
        val snug = snug(); val pins = pinsAnswers()
        // A frase do dia, a conta e a data. No celular baixo ficam presas no alto, como o valor.
        val answers = @Composable {
            val left = form.installments - (editing?.takeIf { it.installments == form.installments }?.firstInstallment ?: 1) + 1
            val times = if (form.installments > 1 && form.total > 0) (if (left < form.installments) "Faltam $left de ${form.installments}, ${money(form.total / left)} cada." else "${form.installments}x de ${money(form.total / left)}${if (form.amountIsInstallment) ", ${money(form.total)} no total" else ""}.") else null
            val warn = lack
            if (error != null) ErrorText(error)
            else if (warn?.falls == true) ErrorText(warn.text)
            else if (warn != null) Text(warn.text.glued(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            else Hint(
                listOfNotNull(
                    if (batch.isNotEmpty() && form.amount == 0L) "${batch.size} ${if (batch.size == 1) "salvo" else "salvos"}, ${money(batch.sumOf { it.amount })}." else notice?.takeIf { it.id > openedAt && batch.isEmpty() }?.text?.let { hush(it) },
                    times, preview ?: if (form.amount == 0L) (if (income) "Quanto entrou?" else "Quanto foi?") else if (editing != null && form.installments > 1) "A mudança vale para a compra toda." else null,
                ).joinToString(" "),
            )
            val from = form.source?.let { book.label(it) } ?: "Escolher"
            // De onde sai vem primeiro e em negrito: é a resposta que o app herda do último lançamento, e a pessoa precisa ver.
            // No celular baixo, um vão menor deixa conta, data, descrição e "Mais" na mesma linha.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(if (snug) 12.dp else 18.dp)) {
                Pick(if (income) "Cai em" else "De", from) { view = EntryStep.SOURCE }
                if (form.verb == Verb.SPENT && card != null) Pick("Parcelas", if (form.installments == 1) "À vista" else "${form.installments}x") { if (started != null) { onClose(); nav.open(Panel.OldInstallments(card, started)) } else view = EntryStep.TIMES }
                if (form.verb == Verb.MOVED) Pick("Para", form.to?.let { it.statement?.let { s -> "Fatura ${book.cardName(s.cardId)}" } ?: book.label(Source(accountId = it.accountId)) } ?: "Escolher") { view = EntryStep.TO }
                Pick("Quando", if (form.date == engine.today) "Hoje" else if (form.date == engine.today.minusDays(1)) "Ontem" else shortDate(form.date), strong = form.date != engine.today) { view = EntryStep.WHEN }
                if (form.verb != Verb.MOVED) Pick("Descrição", form.description.trim().ifEmpty { "Descrição" }, strong = form.description.isNotBlank()) { view = EntryStep.NOTE }
                if (editing != null && form.verb != Verb.MOVED) Pick(if (income && form.refund) "Devolução de" else "Categoria", book.category(form.categoryId)?.name ?: "Sem categoria") { view = EntryStep.CATEGORY }
                Pick("Mais", "Mais", strong = false) { view = EntryStep.MORE }
            }
        }
        if (pins) Column(Modifier.fillMaxWidth().padding(horizontal = GUTTER), verticalArrangement = Arrangement.spacedBy(2.dp)) { answers() }
        Column(Modifier.weight(1f, fill = false).verticalScroll(formScroll(error ?: lack?.takeIf { it.falls }?.text))) {
        Column(Modifier.fillMaxWidth().padding(horizontal = GUTTER), verticalArrangement = Arrangement.spacedBy(if (snug) 4.dp else 6.dp)) {
            if (!pins) answers()
            // Fechou sem salvar da outra vez: o valor de cima é o de antes.
            if (resuming) TextAction("Apagar e começar do zero", Modifier.align(Alignment.CenterHorizontally)) { resuming = false; nav.settledAccount = null; remembered(null); form = draft.toForm(engine); fresh = false }
            if (form.verb == Verb.SPENT && card != null && form.total > 0 && editing == null) {
                val tight = remember(form.total, form.installments, form.source, form.date, engine) { if (form.installments > 1) engine.tightInstallments(form.toEntry(engine)) else null }
                tight?.let { Text("Em ${monthName(it).lowercase()} de ${it.year}, as parcelas passam do que sobra das suas entradas depois das contas fixas.".glued(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface) }
                if (card.limit > 0) (engine.availableLimit(card.id) - form.total).let { if (it < 0) Text("Passa ${money(-it)} do limite.".glued(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface) }
            }
            // Com o valor vazio, o que se repete entra com um toque, inteiro à vista.
            val shortcuts = remember(engine) { engine.shortcuts(3) }
            if (form.verb == Verb.SPENT && editing == null && form.amount == 0L && draft.source == null && shortcuts.isNotEmpty()) Column(Modifier.fillMaxWidth().bleed(GUTTER)) {
                ChipRow {
                    shortcuts.forEach { s ->
                        Chip("${s.description.ifBlank { book.category(s.categoryId)?.name ?: "Gasto" }}, ${plainMoney(s.amount)}, ${book.label(Source(s.accountId, s.cardId))}", false) {
                            save(form.copy(amount = s.amount, description = s.description, categoryId = s.categoryId, categoryChosen = true, source = Source(s.accountId, s.cardId), installments = 1))
                        }
                    }
                }
            }
            // A última resposta é a categoria: tocar nela salva. Fica em cima do teclado e rola com o resto quando a tela é baixa.
            Column(Modifier.fillMaxWidth().padding(top = if (snug) 0.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(if (snug) 4.dp else 8.dp)) {
                val faint = form.amount == 0L
                val button = editing != null || form.verb == Verb.MOVED || income && card != null
                if (!button && !faint) Hint("Toque na categoria para salvar.")
                when {
                    button -> {}
                    income -> Grid(listOf("Salário", "Extra", "Me devolveram", "Outra"), 2) { n, m ->
                        Tile(n, m, faint = faint, bright = true) {
                            if (faint) save()
                            else when (n) {
                                "Salário" -> choose(book.salary()?.id, false)
                                "Extra" -> choose(book.extra()?.id, false)
                                else -> { form = form.copy(refund = n == "Me devolveram"); view = EntryStep.CATEGORY }
                            }
                        }
                    }
                    else -> {
                        val five = remember(engine) { engine.usualCategories(draft.template?.categoryId).take(5) }
                        Grid(five + null, 3) { c, m -> Tile(c?.name ?: "Outra", m, faint = faint, bright = true) { if (faint) save() else if (c != null) choose(c.id) else view = EntryStep.CATEGORY } }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = GUTTER).padding(top = if (snug) 4.dp else 8.dp, bottom = if (snug) 6.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Keypad({ key ->
                error = null
                form = form.copy(amount = typeKey(if (fresh && key != "⌫") 0 else form.amount, key)); fresh = false
            }, { form = form.copy(amount = 0) })
            when {
                editing != null -> PrimaryButton("Salvar mudanças") { save() }
                form.verb == Verb.MOVED -> PrimaryButton(if (form.to?.statement != null) "Pagar fatura" else "Transferir") { save() }
                income && card != null -> PrimaryButton("Salvar estorno") { save(form.copy(refund = true)) }
            }
        }
        }
    }
    if (pickDate) PickDate(form.date, onClose = { pickDate = false }) { form = form.copy(date = it); pickDate = false }
}

/** As categorias de gasto, das mais usadas às menos. Sem uso ainda, a ordem de quem está começando. */
internal fun Engine.usualCategories(first: Long? = null): List<Category> {
    val uses = book.entries.filter { !it.deleted }.groupingBy { it.categoryId }.eachCount()
    val start = listOf("Mercado", "Lanche", "Transporte", "Contas da casa", "Saúde")
    return book.categories.filter { !it.archived && !it.income }
        .sortedWith(compareByDescending<Category> { it.id == first }.thenByDescending { uses[it.id] ?: 0 }.thenBy { c -> start.indexOf(c.name).let { if (it < 0) start.size else it } })
}

@Composable
private fun BigCount(count: Int) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Text(if (count == 0) "0x" else "${count}x", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onSurface) }

@Composable
private fun SourceView(engine: Engine, form: EntryForm, back: () -> Unit, nav: Nav, onPick: (Source) -> Unit) {
    val book = engine.book
    StepTitle(when (form.verb) { Verb.SPENT -> "De onde sai?"; Verb.GOT -> "Onde caiu?"; Verb.MOVED -> "Sai de qual conta?" }, back)
    Column(Modifier.fillMaxWidth()) {
        engine.sources().filter { form.verb != Verb.MOVED || it.cardId == null }.forEach { s ->
            val home = book.cards.firstOrNull { it.id == s.cardId }?.let { book.bankOf(it.institutionId) ?: it.name } ?: book.accounts.firstOrNull { it.id == s.accountId }?.let { book.bankOf(it.institutionId) ?: it.name } ?: ""
            Line(book.label(s), subtitle = if (form.verb == Verb.GOT && s.cardId != null) "estorno na fatura" else null, leading = { BankTile(home) }, onClick = { onPick(s) }) { if (s == form.source) Text("✓", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface) }
        }
    }
    val money = form.total.takeIf { form.verb == Verb.SPENT } ?: 0
    SoftButton(if (form.verb == Verb.MOVED) "Adicionar conta" else "Adicionar banco ou cartão", Modifier.fillMaxWidth()) {
        nav.open(Panel.AddBank(if (form.verb == Verb.MOVED) Panel.AddBank.Part.ACCOUNT else null, money) { made -> onPick(if (made.cardId != null) Source(cardId = made.cardId) else made) })
    }
}

@Composable
private fun ToView(engine: Engine, form: EntryForm, back: () -> Unit, nav: Nav, onPick: (Destination) -> Unit) {
    val book = engine.book
    StepTitle("Para onde vai?", back)
    val apart = book.accounts.firstOrNull { it.id == form.source?.accountId }?.countsAsFree == false
    Hint(if (apart) "Vai pagar algo agora? Lance o gasto direto desta conta." else "Trocar de lugar não é gasto.")
    Column(Modifier.fillMaxWidth()) {
        book.accounts.filter { !it.archived && it.id != form.source?.accountId }.forEach { a -> AccountPick(engine, a, form.to?.accountId == a.id) { onPick(Destination(accountId = a.id)) } }
        book.cards.filter { !it.archived }.map { engine.mainStatement(it.id) }.forEach { s ->
            Line("Fatura ${book.cardName(s.cardId)}", subtitle = "vence ${shortDate(s.due)}", leading = { BankTile(book.cardName(s.cardId)) }, onClick = { onPick(Destination(statement = s)) }) { Money(s.outstanding, MaterialTheme.typography.titleMedium) }
        }
    }
    SoftButton("Adicionar conta de guardar", Modifier.fillMaxWidth()) { nav.open(Panel.EditAccount(kind = AccountKind.RESERVE) { id -> onPick(Destination(accountId = id)) }) }
}

@Composable
private fun CategoryView(engine: Engine, form: EntryForm, back: () -> Unit, nav: Nav, onPick: (Long?, Boolean) -> Unit) {
    val income = form.verb == Verb.GOT && !form.refund
    StepTitle(if (form.verb == Verb.GOT && form.refund) "Devolveram de qual gasto?" else if (income) "O que é esse dinheiro?" else "Qual categoria?", back)
    val list = if (income) engine.book.categories.filter { !it.archived && it.income } else engine.usualCategories(form.category)
    val chosen = form.editing != null
    Grid(list, 3) { c, m -> Tile(c.name, m, chosen && c.id == form.category) { onPick(c.id, form.refund) } }
    Grid(listOf("Sem categoria", "Nova"), 2) { n, m -> Tile(n, m, n != "Nova" && chosen && form.category == null) { if (n == "Nova") nav.open(Panel.EditCategory(income = income) { id -> onPick(id, form.refund) }) else onPick(null, form.refund) } }
}

@Composable
internal fun Label(text: String) = Text(
    text, Modifier.padding(start = GUTTER, top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Uma pergunta em aberto. Sem [question], é a de manter o saldo conferido, com [keep]. */
/** O que o Lançar diz no lugar de "Se salvar, hoje ainda dá…", com o olho fechado. */
internal const val HUSHED_REST = "O resto continua escondido."

internal data class Asked(val entry: Entry, val question: Question?, val asked: List<Question>, val another: Boolean, val keep: List<Entry> = emptyList(), val remove: Boolean = false, val sameDay: Boolean = false)

@Composable
internal fun QuestionView(engine: Engine, asked: Asked, onBack: () -> Unit, onAnswer: (Boolean) -> Unit) {
    val book = engine.book
    val view = when (val q = asked.question) {
        is Question.IsStatement -> Ask("É o pagamento da fatura do ${book.cardName(q.statement.cardId)}?", "Ela vence ${shortDate(q.statement.due)} e faltam ${money(q.statement.outstanding)}.", "É, pagar a fatura", "É outro gasto", false)
        is Question.IsPlanned -> {
            val o = q.occurrence
            val p = o.planned
            // A data prevista ainda não chegou: o dinheiro adiantou, ou a conta foi paga antes do dia.
            val early = o.date > maxOf(asked.entry.date, engine.today)
            val after = if (early) engine.occurrences(o.date.plusDays(400)).firstOrNull { it.planned.id == p.id && it.originalDate > o.originalDate }?.date?.let(::shortDate) else null
            when {
                early && p.kind == PlannedKind.INCOME -> Ask(named(p.name, shortDate(o.date), " que adiantou"), "Se for, o app não conta esse dinheiro duas vezes." + (after?.let { " O próximo passa a ser o de $it." } ?: ""), "Sim, adiantou", "Não, é outro dinheiro", true)
                early && p.kind == PlannedKind.EXPENSE -> Ask(named(p.name, shortDate(o.date), ""), "Se for, o app não desconta essa conta de novo." + (after?.let { " A próxima conta passa a ser a de $it." } ?: ""), "Sim, já paguei", "Não, é outro gasto", true)
                else -> Ask("É ${p.name}, previsto para ${shortDate(o.date)}?", "O previsto era ${money(o.amount)}. Ligar os dois evita contar duas vezes.", "É esse", "É outro", Math.abs(o.amount - asked.entry.amount) * 10 <= o.amount)
            }
        }
        is Question.AlreadyInBalance -> Ask("Isto já estava no saldo do banco?", "Você acertou o saldo em ${shortDate(q.checkedOn)}, depois desta data." + if (asked.another) " A resposta vale para os próximos deste lote que saírem do mesmo lugar." else "", "Já estava", "Não estava", true)
        is Question.AlreadyInStatement -> Ask("Esta compra já estava na fatura que você informou?", "A fatura que vence ${shortDate(q.statement.due)}.", "Já estava", "Não estava", true)
        null -> if (asked.sameDay) Ask("O que você está lançando já estava no saldo?", "Você informou ou conferiu hoje. A resposta vale para os próximos deste lote que saírem do mesmo lugar.", "Já estava", "Foi depois", true) else {
            val fix = asked.keep.first()
            val now = engine.balance(fix.accountId!!)
            val account = book.accounts.first { it.id == fix.accountId }
            // No mesmo dia, o normal é ter errado o lançamento; depois de um acerto antigo, o banco já está certo.
            val sameDay = book.entries.firstOrNull { it.id == asked.entry.id }?.date == account.checkedOn
            Ask("Quanto ${account.name} tem de verdade?", "Você conferiu este saldo em ${shortDate(account.checkedOn!!)}.", "${money(now)}, não muda", "${money(now - fix.amount)}, corrigir", !sameDay)
        }
    }
    Column(Modifier.padding(GUTTER), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(view.title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        Hint(view.detail)
        VSpace(4.dp)
        val yes = @Composable { if (view.yesFirst) PrimaryButton(view.yes) { onAnswer(true) } else SoftButton(view.yes, Modifier.fillMaxWidth()) { onAnswer(true) } }
        val no = @Composable { if (view.yesFirst) SoftButton(view.no, Modifier.fillMaxWidth()) { onAnswer(false) } else PrimaryButton(view.no) { onAnswer(false) } }
        yes(); no()
        TextAction("Voltar", Modifier.align(Alignment.CenterHorizontally), onClick = onBack)
    }
}

private class Ask(val title: String, val detail: String, val yes: String, val no: String, val yesFirst: Boolean)

/** Nomes que o app oferece e de que ele sabe o artigo. Para os outros, a pergunta não arrisca o gênero. */
private val ARTICLES = mapOf(
    "salário" to "o", "aluguel" to "o", "condomínio" to "o", "celular" to "o", "plano de saúde" to "o", "empréstimo" to "o", "financiamento" to "o", "carnê" to "o", "benefício" to "o",
    "luz" to "a", "água" to "a", "internet" to "a", "escola" to "a", "academia" to "a", "pensão" to "a", "aposentadoria" to "a",
)

/** "É o aluguel de 10/jan?" quando o app sabe o artigo; "É Netflix, de 28/dez?" quando não sabe. */
internal fun named(name: String, day: String, tail: String): String {
    val clean = name.trim()
    val article = ARTICLES[clean.lowercase()]
    return if (article != null) "É $article ${clean.lowercase()} de $day$tail?" else if (tail.isEmpty()) "É $clean, de $day?" else "É $clean, de $day,$tail?"
}
