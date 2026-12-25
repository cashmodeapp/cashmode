package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import kotlinx.coroutines.delay

/*
 * A primeira vez: cinco perguntas e o resumo. Só arruma a ordem: quem pergunta valor e dia, e quem grava, são os painéis de sempre.
 */

/** Dentro de uma pergunta quem volta é o cabeçalho: o painel não mostra a própria seta. */
internal val LocalTriage = staticCompositionLocalOf { false }

/** [skip] marca, nos ajustes, a pergunta que foi pulada. */
internal enum class Topic(val skip: String?) { MONEY(null), INCOME(null), CARDS(null), FIXED("pulou-fixos"), SUBS("pulou-assinaturas"), CHECK(null) }

/**
 * Onde a pessoa está. Fica gravado a cada passo; o que já foi respondido está no livro, e é ele que diz o que falta.
 * [queue] são os bancos marcados que ainda têm pergunta. [asking]: já saiu da escolha. [review]: veio do resumo, e volta para ele.
 */
internal data class Triage(val at: Topic = Topic.MONEY, val asking: Boolean = false, val review: Boolean = false, val queue: List<String> = emptyList()) {
    val text get() = (listOf("${at.name},${if (asking) 1 else 0},${if (review) 1 else 0}") + queue).joinToString("\n")

    /** O que ainda falta perguntar desta fila. */
    fun pending(book: Book): List<String> = when (at) {
        Topic.MONEY -> queue.filter { book.moneyAt(it) == null }
        // O cartão que já existe ainda tem a pergunta das parcelas.
        Topic.CARDS -> queue
        else -> emptyList()
    }
    fun next() = Triage(if (review) Topic.CHECK else Topic.entries[at.ordinal + 1])
    /** Nulo: é a primeira tela, e voltar sai do app. */
    fun back(): Triage? = when {
        asking -> copy(asking = false)
        review -> Triage(Topic.CHECK)
        at == Topic.MONEY -> null
        else -> Triage(Topic.entries[at.ordinal - 1])
    }

    /** A escolha dos bancos é a tela amarela. */
    fun lit(book: Book) = at == Topic.MONEY && !(asking && pending(book).isNotEmpty())

    companion object {
        fun of(text: String): Triage? {
            val lines = text.split("\n")
            val head = lines.first().split(",")
            val at = Topic.entries.firstOrNull { it.name == head[0] } ?: return null
            return Triage(at, head.getOrNull(1) == "1", head.getOrNull(2) == "1", lines.drop(1).filter { it.isNotBlank() })
        }
    }
}

/** Nulo: já passou da primeira vez, ou nunca vai ver. Quem já tem conta cadastrada, como numa cópia restaurada, não passa por aqui. */
internal fun triageOf(notes: Map<String, String>, book: Book): Triage? {
    val step = notes["passo"]?.toIntOrNull()
    if (step != null && step >= 4) return null
    notes["triagem"]?.let(Triage::of)?.let { return it }
    // O começo antigo, parado no meio, continua na pergunta que corresponde.
    if (step != null) return Triage(when (step) { 2 -> Topic.INCOME; 3 -> Topic.CARDS; else -> Topic.MONEY })
    return if (book.accounts.isEmpty()) Triage() else null
}

private fun Book.moneyIn(name: String, a: Account) = if (name == CASH_NAME) a.kind == AccountKind.CASH else a.kind == AccountKind.EVERYDAY && (bankOf(a.institutionId) ?: a.name).equals(name, ignoreCase = true)
internal fun Book.moneyAt(name: String): Account? = accounts.firstOrNull { !it.archived && moneyIn(name, it) }
internal fun Book.cardAt(name: String): Card? = cards.firstOrNull { !it.archived && (bankOf(it.institutionId) ?: it.name).equals(name, ignoreCase = true) }

/** Os bancos já respondidos. */
private fun Book.moneyNames() = accounts.filter { !it.archived && (it.kind == AccountKind.EVERYDAY || it.kind == AccountKind.CASH) }.map { if (it.kind == AccountKind.CASH) CASH_NAME else bankOf(it.institutionId) ?: it.name }.distinct()
private fun Book.cardNames() = cards.filter { !it.archived }.map { bankOf(it.institutionId) ?: it.name }.distinct()

/** Quem ficou sem conta, ou com uma que saiu, passa para a que ficou. Nulo: nada a mudar. */
internal fun Engine.reconnect(accounts: List<Account> = book.accounts): Pair<List<Card>, List<Planned>> {
    val after = Engine(book.copy(accounts = accounts), today)
    val live = accounts.filter { !it.archived }.map { it.id }.toSet()
    val main = after.mainAccount()?.id
    return book.cards.filter { !it.archived && it.payFromAccountId !in live }.mapNotNull { c -> c.copy(payFromAccountId = after.payerFor(book.bankOf(c.institutionId) ?: c.name)?.id).takeIf { it != c } } to
        book.planned.filter { !it.archived && it.cardId == null && it.accountId !in live }.mapNotNull { p -> p.copy(accountId = main).takeIf { it != p } }
}

/** Trocar os bancos marcados: o desmarcado sai de vista e, se voltar, volta o mesmo. Nulo: nada mudou. */
internal fun Engine.moneyPicked(names: Set<String>): Change? {
    val gone = book.moneyNames().filter { n -> names.none { it.equals(n, ignoreCase = true) } }.flatMap { n -> book.accounts.filter { !it.archived && book.moneyIn(n, it) } }.map { it.copy(archived = true) }
    val back = names.filter { book.moneyAt(it) == null }.mapNotNull { n -> book.accounts.lastOrNull { it.archived && book.moneyIn(n, it) } }.map { it.copy(archived = false) }
    if (gone.isEmpty() && back.isEmpty()) return null
    val moved = (gone + back).associateBy { it.id }
    val (cards, planned) = reconnect(book.accounts.map { moved[it.id] ?: it })
    return Change(gone + back, cards, planned)
}

/** O mesmo para os cartões. O que cobrava no cartão que saiu passa para a conta: a resposta das assinaturas continua valendo. */
internal fun Engine.cardsPicked(names: Set<String>): Change? {
    val gone = book.cards.filter { c -> !c.archived && names.none { it.equals(book.bankOf(c.institutionId) ?: c.name, ignoreCase = true) } }
    val back = names.filter { book.cardAt(it) == null }.mapNotNull { n -> book.cards.lastOrNull { it.archived && (book.bankOf(it.institutionId) ?: it.name).equals(n, ignoreCase = true) } }
    if (gone.isEmpty() && back.isEmpty()) return null
    val live = book.accounts.filter { !it.archived }.map { it.id }
    return Change(
        cards = gone.map { it.copy(archived = true) } + back.map { c -> c.copy(archived = false, payFromAccountId = c.payFromAccountId.takeIf { it in live } ?: payerFor(book.bankOf(c.institutionId) ?: c.name)?.id) },
        planned = book.planned.filter { p -> !p.archived && gone.any { it.id == p.cardId } }.map { it.copy(cardId = null, accountId = mainAccount()?.id) },
    )
}

/** O valor de hoje em poucas palavras: o que é, quanto, e se é boa notícia. */
internal class Live(val label: String, val value: String?, val lit: Boolean) { override fun toString() = value ?: label }
internal fun liveOf(engine: Engine): Live? {
    if (engine.book.accounts.none { !it.archived }) return null
    val o = engine.overview()
    o.balancePending.firstOrNull()?.let { return Live("Falta o saldo de ${it.name}", null, false) }
    // Escondido, não conta nem se dá nem se falta.
    if (Eye.shut) return Live("Valor de hoje", money(0), true)
    missingOf(o)?.let { return Live("Até ${shortDate(o.plan?.until ?: it.date)}", "Faltam ${money(it.missing)}", false) }
    return Live(if (o.plan?.cashToday != null) "Hoje dá, com o cartão" else "Hoje dá", money(maxOf(0, o.remainingToday)), o.remainingToday > 0)
}

/** Só some o aviso que oferece apenas "Desfazer": aqui, basta voltar e mudar. Todo o resto aparece, como o do arquivo que não abriu. */
internal fun saysInTriage(labels: List<String>) = labels.isEmpty() || labels.any { it != "Desfazer" }

/** Quem acabou de instalar vê as boas-vindas antes da primeira pergunta. Quem já tinha começado, não. */
internal fun greets(t: Triage, notes: Map<String, String>, book: Book) = notes["entrou"].isNullOrEmpty() && t == Triage() && book.accounts.isEmpty() && notes["passo"] == null && notes["triagem"] == null

/** Ainda dá para voltar ao nome: é a primeira pergunta, de quem passou pelas boas-vindas e não cadastrou nada. */
internal fun renames(t: Triage, notes: Map<String, String>, book: Book) = t == Triage() && book.accounts.isEmpty() && !notes["entrou"].isNullOrEmpty()

/** Boas-vindas, "Como te chamamos?" e trazer a cópia. Não pede e-mail, telefone nem nascimento: sem conta, esses dados não servem para nada. */
@Composable
internal fun Welcome(notes: Map<String, String>, actions: Actions, files: FileActions, start: Int = 0, entered: () -> Unit = {}) = DarkFrame {
    var step by remember { mutableStateOf(start) }
    var name by remember { mutableStateOf(notes["nome"].orEmpty()) }
    // Quem voltou para corrigir o nome pode também apagá-lo.
    fun enter() { name.trim().let { if (it.isNotEmpty() || !notes["nome"].isNullOrEmpty()) actions.note("nome", it) }; actions.note("entrou", "1"); entered() }
    BackHandler(step != 0) { step = 0 }
    Column(Modifier.fillMaxSize()) {
        if (step != 0) Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) { TextAction("‹ Voltar", color = PAPER) { step = 0 } }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (step) {
                0 -> {
                    VSpace(96.dp)
                    BrandMark(112.dp)
                    Text("Saiba quanto dá para gastar hoje.", style = MaterialTheme.typography.displaySmall, color = PAPER)
                    Text("Seus dados ficam só neste celular. Sem cadastro, sem anúncio.", style = MaterialTheme.typography.bodyLarge, color = PAPER)
                }
                1 -> {
                    Text("Como te chamamos?", style = MaterialTheme.typography.displaySmall, color = PAPER)
                    Field(name, { name = it.take(24) }, "Seu nome", hint = "Aparece no alto da tela inicial. Fica só neste celular.")
                }
                else -> {
                    Text("Trazer minha cópia.", style = MaterialTheme.typography.displaySmall, color = PAPER)
                    Text("Escolha o arquivo que você salvou no outro celular. Tudo volta como estava: contas, cartões, lançamentos e ajustes.", style = MaterialTheme.typography.bodyLarge, color = PAPER)
                    Text("Não tem o arquivo? No celular antigo, abra Ajustes e toque em Salvar uma cópia.", style = MaterialTheme.typography.bodyLarge, color = Color(0xFFBDBDBD))
                    Text("Por enquanto, a cópia de um $PHONE só abre em outro $PHONE.", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFBDBDBD))
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (step) {
                0 -> {
                    ButtonShape("Começar", YELLOW, INK, Modifier.fillMaxWidth(), 56.dp) { step = 1 }
                    ButtonShape("Trazer minha cópia", Color(0xFF2A2A2A), PAPER, Modifier.fillMaxWidth(), 56.dp) { step = 2 }
                }
                1 -> {
                    ButtonShape("Continuar", YELLOW, INK, Modifier.fillMaxWidth(), 56.dp) { enter() }
                    if (name.isBlank()) TextAction("Pular", color = PAPER) { enter() }
                }
                else -> ButtonShape("Escolher o arquivo", YELLOW, INK, Modifier.fillMaxWidth(), 56.dp) { files.restore() }
            }
        }
    }
}

@Composable
internal fun TriageScreen(engine: Engine, t: Triage, notes: Map<String, String>, actions: Actions, files: FileActions, nav: Nav) {
    val book = engine.book
    if (greets(t, notes, book)) { Welcome(notes, actions, files); return }
    // Na primeira pergunta, "Voltar" leva ao nome: é o único jeito de corrigir antes de chegar aos Ajustes.
    val first = renames(t, notes, book)
    if (nav.naming && first) { Welcome(notes, actions, files, start = 1) { nav.naming = false }; return }
    fun go(to: Triage) = actions.note("triagem", to.text)
    fun finish() { actions.note("nao-guardado", "1"); actions.note("passo", "4") }
    /** [none]: a resposta foi "não tenho", e a pergunta não volta a aparecer. */
    fun answered(key: String? = null, none: Boolean = false) {
        if (key != null && (none || notes["nao-$key"].orEmpty().isNotEmpty())) actions.note("nao-$key", if (none) "1" else "")
        t.at.skip?.let { if (notes[it].orEmpty().isNotEmpty()) actions.note(it, "") }
        go(t.next())
    }
    val seen = remember { Seen() }
    val pending = t.pending(book)
    val asking = t.asking && pending.isNotEmpty()
    // Fechado entre a última resposta e o passo seguinte: segue daqui.
    LaunchedEffect(t, pending.isEmpty()) {
        if (!t.asking || pending.isNotEmpty()) return@LaunchedEffect
        val (cards, planned) = if (t.at == Topic.MONEY) engine.reconnect() else emptyList<Card>() to emptyList()
        if (cards.isNotEmpty() || planned.isNotEmpty()) actions.change("Conta trocada.", Change(cards = cards, planned = planned))
        go(t.next())
    }
    BackHandler(nav.panels.isEmpty() && (t.back() != null || first)) { t.back()?.let(::go) ?: run { nav.naming = true } }

    val skip = t.at in listOf(Topic.INCOME, Topic.CARDS, Topic.FIXED, Topic.SUBS) && !t.review
    val head = @Composable {
        TriageHead(engine, seen, if (t.at == Topic.CHECK) "Resumo" else "${t.at.ordinal + 1} de 5", t.back() != null || first, skip) { t.at.skip?.let { actions.note(it, "1") }; go(t.next()) }
    }
    if (t.lit(book)) {
        TriageFrame(yellow = true) { MoneyPick(engine, t, actions, files, nav, head, ::go) }
        return
    }
    TriageFrame(yellow = false) { Column(Modifier.fillMaxSize()) {
        head()
        when (t.at) {
            Topic.MONEY -> Inline { key(pending.first()) { AddBankPanel(engine, Panel.AddBank(Panel.AddBank.Part.ACCOUNT, bank = pending.first()), actions, nav) {} } }
            Topic.INCOME -> {
                val mine = book.planned.filter { it.kind == PlannedKind.INCOME && !it.archived }
                if (mine.isEmpty()) Column(Modifier.weight(1f)) {
                    Box(Modifier.weight(1f)) { Inline { FixedPanel(engine, Panel.Fixed(SALARY, income = true), actions, nav) {} } }
                    TextAction("Não tenho renda certa", Modifier.align(Alignment.CenterHorizontally)) { answered("receita", none = true) }
                }
                else Question("Entra mais alguma coisa?", foot = { PrimaryButton("Só isso") { answered("receita") } }) {
                    item { Column { mine.forEach { p -> Line(p.name, subtitle = if (p.repeat == Repeat.MONTHLY) "Todo dia ${p.date.dayOfMonth}" else "${p.repeat.label}, ${engine.dateText(p.date)}", leading = { BankTile(p.name) }, onClick = { nav.open(if (p.repeat == Repeat.MONTHLY) Panel.Fixed(existing = p) else Panel.EditPlanned(p, p.kind)) }) { Money(p.amount, MaterialTheme.typography.titleMedium) } } } }
                    item { SoftButton("Adicionar outra renda", Modifier.fillMaxWidth()) { nav.open(Panel.Fixed(income = true)) } }
                }
            }
            Topic.CARDS -> {
                val bank = pending.firstOrNull()
                val card = bank?.let(book::cardAt)
                if (!asking) CardPick(engine, t, actions, nav, ::go) { answered("cartao", none = true) }
                else if (card == null) Inline { key(bank) { AddBankPanel(engine, Panel.AddBank(Panel.AddBank.Part.CARD, bank = bank!!), actions, nav) {} } }
                else CardParts(engine, card, nav) { go(t.copy(queue = t.queue.drop(1))) }
            }
            Topic.FIXED -> {
                val live = engine.bills()
                Question("O que você paga todo mês?", foot = { PrimaryButton(if (live.isEmpty()) "Nada fixo" else "Só isso") { answered("fixos", none = live.isEmpty()) } }) {
                    if (live.isNotEmpty()) item { Block { BillLines(engine, live, nav) } }
                    item { BillGrid(live, nav) }
                }
            }
            Topic.SUBS -> {
                val mine = remember(engine) { engine.subscriptions() }
                var query by remember { mutableStateOf("") }
                Question("O que você assina?", foot = { PrimaryButton(if (mine.isEmpty()) "Nenhuma" else "Só isso") { answered("assinaturas", none = mine.isEmpty()) } }) {
                    item { Field(query, { query = it }, "Buscar assinatura") }
                    item { ServiceGrid(engine, mine, query, nav) }
                    item { Hint("Nomes usados só para identificação. Sem vínculo.") }
                }
            }
            Topic.CHECK -> Summary(engine, notes, { go(Triage(it, review = true)) }, ::finish)
        }
    } }
}

/** O valor em que o alto parou, e o de antes dele. Vive fora das perguntas para atravessar de uma para outra. */
private class Seen { var settled by mutableStateOf<String?>(null); var was by mutableStateOf("") }

/** Voltar, onde está e pular; embaixo, o valor de hoje e quanto era antes desta resposta. */
@Composable
private fun TriageHead(engine: Engine, seen: Seen, place: String, back: Boolean, skip: Boolean, onSkip: () -> Unit) = Column(Modifier.fillMaxWidth()) {
    val goBack = systemBack()
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { if (back) TextAction("‹ Voltar", onClick = goBack) else VSpace(48.dp) }
        Text(place, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { if (skip) TextAction("Pular", onClick = onSkip) }
    }
    val shut = Eye.shut
    val live = remember(engine, shut) { liveOf(engine) }
    val now = live?.toString().orEmpty()
    // Uma resposta pode gravar em mais de uma vez: só vira "era" o valor em que a tela parou.
    // Com o olho fechado não se guarda nem se mostra o de antes: o que estava guardado sai, e ao abrir a comparação recomeça.
    LaunchedEffect(now, shut) {
        if (shut) { seen.settled = null; seen.was = ""; return@LaunchedEffect }
        delay(350); if (now != seen.settled) { seen.was = seen.settled.orEmpty(); seen.settled = now }
    }
    if (live != null) {
        val era = if (shut) "" else (if (seen.settled != null && now != seen.settled) seen.settled else seen.was).orEmpty()
        val on = if (live.lit) INK else PAPER
        Row(Modifier.fillMaxWidth().background(if (live.lit) YELLOW else INK).heightIn(min = 48.dp).padding(horizontal = GUTTER, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(live.label, style = MaterialTheme.typography.titleSmall, color = on)
                if (era.isNotEmpty() && live.value != null) Text("era $era", style = MaterialTheme.typography.bodySmall, color = on)
            }
            live.value?.let { HSpace(8.dp); Text(it, style = MaterialTheme.typography.titleLarge, color = on) }
        }
    }
}

/** Um painel de sempre, desenhado na página da pergunta. */
@Composable
private fun Inline(content: @Composable () -> Unit) = CompositionLocalProvider(LocalTriage provides true) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 14.dp)) { content() } }

/** A pergunta em cima, as respostas rolando no meio, e o botão que segue sempre à vista. */
@Composable
private fun Question(title: String, hint: String? = null, foot: @Composable () -> Unit, content: LazyListScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxWidth().weight(1f)) {
        Page {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                    hint?.let { Hint(it, Modifier.padding(top = 4.dp)) }
                }
            }
            content()
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = GUTTER, vertical = 10.dp)) { foot() }
}

/** Marcar vários de uma vez. Um banco fora da lista entra pelo nome. */
@Composable
private fun PickGrid(options: List<String>, picked: Set<String>, onPick: (Set<String>) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    var other by remember { mutableStateOf("") }
    val extra = picked.filter { p -> options.none { it.equals(p, ignoreCase = true) } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Grid(options + extra + "Outro banco", 3) { name, m ->
            if (name == "Outro banco") Tile(name, m, typing) { typing = !typing }
            else { val on = picked.firstOrNull { it.equals(name, ignoreCase = true) }; Tile(name, m, on != null) { onPick(if (on != null) picked - on else picked + name) } }
        }
        if (typing) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(other, { other = it }, "Nome do banco", Modifier.weight(1f))
            SoftButton("Somar") { val clean = other.trim(); if (clean.isNotEmpty() && picked.none { it.equals(clean, ignoreCase = true) }) onPick(picked + clean); other = ""; typing = clean.isEmpty() }
        }
    }
}

@Composable
private fun MoneyPick(engine: Engine, t: Triage, actions: Actions, files: FileActions, nav: Nav, head: @Composable () -> Unit, go: (Triage) -> Unit) = Column(Modifier.fillMaxSize()) {
    val book = engine.book
    var picked by remember { mutableStateOf((book.moneyNames() + t.queue).toSet()) }
    var error by remember { mutableStateOf(false) }
    head()
    val mine = book.accounts.filter { !it.archived }
    Question("Onde está seu dinheiro?", "Toque em todos. Tudo fica só neste celular.", {
        if (error) Text("Toque em pelo menos um.", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
        PrimaryButton("Continuar") {
            if (picked.isEmpty()) { error = true; return@PrimaryButton }
            // A fila vai para o disco antes do primeiro saldo: fechar no meio não perde os que faltam.
            engine.moneyPicked(picked)?.let { actions.change("Contas trocadas.", it) }
            go(Triage(Topic.MONEY, asking = true, review = t.review, queue = picked.toList()))
        }
        if (mine.isEmpty() && !t.review) TextAction("Tenho uma cópia para restaurar", onClick = files::restore)
    }) {
        item { PickGrid(commonBanks + CASH_NAME, picked) { picked = it; error = false } }
        if (mine.isNotEmpty()) item { Column { mine.forEach { a -> AccountPick(engine, a) { nav.open(Panel.Check(Source(accountId = a.id))) } }; Hint("Errou o valor? Toque na conta.") } }
    }
}

@Composable
private fun CardPick(engine: Engine, t: Triage, actions: Actions, nav: Nav, go: (Triage) -> Unit, none: () -> Unit) {
    val book = engine.book
    val mine = book.cards.filter { !it.archived }
    var picked by remember { mutableStateOf((book.cardNames() + t.queue).toSet()) }
    // Os bancos que a pessoa já marcou vêm na frente.
    val banks = (book.moneyNames().filter { it != CASH_NAME } + commonBanks).distinctBy { it.lowercase() }
    fun leave(to: Triage) { engine.cardsPicked(picked)?.let { actions.change("Cartões trocados.", it) }; go(to) }
    Question("Usa cartão de crédito?", "Toque nos que você usa.", {
        PrimaryButton(if (picked.isEmpty()) "Não uso cartão" else "Continuar") {
            if (picked.isEmpty()) { engine.cardsPicked(picked)?.let { actions.change("Cartões trocados.", it) }; none() }
            // Quem já respondeu tudo não ouve a pergunta de novo.
            else leave(Triage(Topic.CARDS, asking = true, review = t.review, queue = picked.filter { book.cardAt(it) == null || it in t.queue }))
        }
    }) {
        item { PickGrid(banks, picked) { picked = it } }
        if (mine.isNotEmpty()) item {
            Column {
                mine.forEach { c -> Line(c.name, subtitle = "Vence dia ${c.dueDay}", leading = { BankTile(c.name) }, onClick = { go(Triage(Topic.CARDS, asking = true, review = t.review, queue = listOf(book.bankOf(c.institutionId) ?: c.name))) }) { Money(engine.mainStatement(c.id).outstanding, MaterialTheme.typography.titleMedium) } }
                Hint("Errou a fatura, o dia ou uma parcela? Toque no cartão.")
            }
        }
    }
}

@Composable
private fun CardParts(engine: Engine, card: Card, nav: Nav, next: () -> Unit) {
    val some = engine.running(card.id).isNotEmpty()
    val due = engine.mainStatement(card.id)
    val source = Source(cardId = card.id)
    val change = { what: Panel.Tweak.What -> nav.open(Panel.Tweak(source, what)) }
    Question(if (some) "Tem mais compra parcelada?" else "Tem compra parcelada no ${card.name}?", foot = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (some) { PrimaryButton("Só isso", onClick = next); SoftButton("Mais uma", Modifier.fillMaxWidth()) { nav.open(Panel.OldInstallments(card)) } }
            else { PrimaryButton("Não tenho", onClick = next); SoftButton("Tenho", Modifier.fillMaxWidth()) { nav.open(Panel.OldInstallments(card)) } }
        }
    }) {
        item {
            Column {
                ChangeLine("Fatura de ${money(due.outstanding)}") { nav.open(Panel.Check(source, due.month)) }
                ChangeLine("Vence dia ${card.dueDay}") { change(Panel.Tweak.What.DUE) }
                ChangeLine("Fecha dia ${card.closingDay}") { change(Panel.Tweak.What.CLOSING) }
            }
        }
        if (some) item { Column { RunningLines(engine, card, nav) } }
        if (some) engine.ahead(listOf(card)).takeIf { it.isNotEmpty() }?.let { item { AheadBlock(it) } }
    }
}

/** "É isso?": o que foi contado. Cada linha volta para a pergunta dela. */
@Composable
private fun Summary(engine: Engine, notes: Map<String, String>, open: (Topic) -> Unit, done: () -> Unit) {
    val book = engine.book
    val accounts = book.accounts.filter { !it.archived }
    val cards = book.cards.filter { !it.archived }
    val income = book.planned.filter { !it.archived && it.kind == PlannedKind.INCOME }
    val bills = remember(engine) { engine.bills() }
    val subs = remember(engine) { engine.subscriptions() }
    val parts = remember(engine) { cards.flatMap { c -> engine.running(c.id).map { book.title(it.first) } } }
    val ahead = remember(engine) { engine.ahead(cards) }
    fun names(all: List<String>) = all.joinToString(", ")
    fun nothing(key: String, skipped: String?, no: String) = if (notes["nao-$key"].orEmpty().isNotEmpty() && (skipped == null || notes[skipped].isNullOrEmpty())) no else "Não contado"
    Question("É isso?", foot = { ButtonShape("Ver quanto dá hoje", YELLOW, INK, Modifier.fillMaxWidth(), 56.dp, done) }) {
        item {
            Column {
                val row = @Composable { ask: Topic, title: String, words: String, value: Cents? -> Line(title, subtitle = words, onClick = { open(ask) }) { if (value != null) Money(value, MaterialTheme.typography.titleMedium) else Text("mudar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) } }
                row(Topic.MONEY, "Dinheiro", names(accounts.map { it.name }), if (accounts.any { it.balancePending }) null else accounts.sumOf { engine.balance(it.id) })
                row(Topic.INCOME, "Renda", if (income.isEmpty()) nothing("receita", null, "Sem renda certa") else names(income.map { it.name }), income.sumOf { it.amount }.takeIf { it > 0 })
                row(Topic.CARDS, "Faturas", if (cards.isEmpty()) nothing("cartao", null, "Não uso cartão") else names(cards.map { it.name }), if (cards.isEmpty()) null else cards.sumOf { engine.mainStatement(it.id).outstanding })
                if (parts.isNotEmpty()) Line("Parcelas que ainda vêm", subtitle = names(parts), onClick = { open(Topic.CARDS) }) { Text("${parts.size}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface) }
                row(Topic.FIXED, "Contas fixas", if (bills.isEmpty()) nothing("fixos", Topic.FIXED.skip, "Nada fixo") else names(bills.map { it.first.name }), bills.sumOf { it.second.amount }.takeIf { it > 0 })
                row(Topic.SUBS, "Assinaturas", if (subs.isEmpty()) nothing("assinaturas", Topic.SUBS.skip, "Nenhuma") else names(subs.map { it.planned.name }), subs.sumOf { it.next.amount }.takeIf { it > 0 })
            }
        }
        if (ahead.isNotEmpty()) item { AheadBlock(ahead) }
    }
}
