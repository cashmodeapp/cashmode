package com.invisia.financeiro.engine

import java.time.LocalDate
import java.time.YearMonth

// Bem mais largos que as telas: param o absurdo de um arquivo de fora, nunca o que alguém lançou no app.
private val years = 1800..2300
private const val HUGE: Cents = 1_000_000_000_000_000 // dez trilhões de reais

private fun LocalDate?.sane() = this == null || year in years
private fun YearMonth?.sane() = this == null || year in years
private fun Entry.sane() = date.sane() && plannedDate.sane() && statement.sane() && amount in -HUGE..HUGE && installments in 1..10_000 && firstInstallment in 1..10_000 && statementShift in -5_000..5_000

/**
 * O livro abre? Faz as contas que as telas fazem ao abrir. É só isto que se pergunta de um livro que já é da pessoa:
 * recusar por um valor estranho, mas que funciona, pareceria perda de tudo.
 */
fun Book.computes(today: LocalDate): Boolean = runCatching {
    Engine(this, today).run {
        overview(); plan(); planHistory(); dailyDigest(); month(YearMonth.from(today)); shortcuts(); lastSource(); mainCard(); mainAccount()
        occurrences(today.plusDays(60))
        this@computes.accounts.forEach { balance(it.id) }
        this@computes.cards.forEach { statements(it.id); openStatement(it.id); availableLimit(it.id) }
        true
    }
}.getOrDefault(false)

/** Os valores de um arquivo de fora são possíveis? Vem antes das contas: uma data no ano 1 faria a conta não acabar. */
fun Book.plausible(revisions: List<Entry> = emptyList()): Boolean =
    accounts.all { it.openedOn.sane() && it.checkedOn.sane() && it.openingBalance in -HUGE..HUGE } &&
        cards.all { it.closingDay in 1..31 && it.dueDay in 1..31 && it.limit in -HUGE..HUGE && it.addedOn.sane() && it.checkedOn.sane() && it.checkedMonth.sane() } &&
        entries.all { it.sane() } && revisions.all { it.sane() } &&
        planned.all { it.date.sane() && it.until.sane() && it.amount in -HUGE..HUGE } &&
        overrides.all { it.date.sane() && it.newDate.sane() && (it.amount ?: 0) in -HUGE..HUGE } &&
        settings.spreadUntil.sane() && settings.stepPercent in 0..100 && settings.goals.all { it.until.sane() && it.target in -HUGE..HUGE }

/** Pergunte antes de trocar o livro de agora por uma cópia. */
fun Book.opens(today: LocalDate, revisions: List<Entry> = emptyList()): Boolean = plausible(revisions) && computes(today)

/**
 * Uma data guardada nas preferências. O que não é data vale como não haver: um livro que já entrou com uma preferência estragada
 * abre do mesmo jeito. Recusar é trabalho de [opens], só com arquivo de fora.
 */
fun noteDate(text: String?): LocalDate? = text?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.takeIf { it.sane() }

/** As preferências que as telas leem como data ou hora. Só a data do "durar até" pode estar vazia: é como o app a desliga. */
fun Map<String, String>.opens(): Boolean =
    listOf("ultima_copia", "sem_gasto", "antes_restaurar", "durar_ate").all { k -> this[k].let { it == null || it.isEmpty() && k == "durar_ate" || noteDate(it) != null } } &&
        this["resumo_hora"].let { it == null || Regex("([01]\\d|2[0-3]):[0-5]\\d(:[0-5]\\d(\\.\\d{1,9})?)?").matches(it) }

/** Todo lançamento e todo previsto apontam para conta e cartão que existem? Com a ligação quebrada, o dinheiro some das contas sem aviso. */
fun Book.linked(): Boolean {
    val a = accounts.map { it.id }.toSet(); val c = cards.map { it.id }.toSet()
    fun ok(id: Long?, all: Set<Long>) = id == null || id in all
    return entries.all { ok(it.accountId, a) && ok(it.toAccountId, a) && ok(it.cardId, c) } && planned.all { ok(it.accountId, a) && ok(it.toAccountId, a) && ok(it.cardId, c) }
}

/**
 * Para arquivo de fora, depois de [linked]: confere também a categoria, a conta que paga cada cartão, a conta de cada meta dos ajustes
 * e o histórico ([revisions]). O app nunca grava uma ligação assim; num arquivo mexido, ela mostraria dinheiro em lugar que não existe.
 * Não muda conta nenhuma: só diz se a cópia entra.
 */
fun Book.linkedAll(revisions: List<Entry> = emptyList()): Boolean {
    val a = accounts.map { it.id }.toSet(); val c = cards.map { it.id }.toSet(); val g = categories.map { it.id }.toSet()
    fun ok(id: Long?, all: Set<Long>) = id == null || id in all
    return linked() && entries.all { ok(it.categoryId, g) } && planned.all { ok(it.categoryId, g) } &&
        cards.all { ok(it.payFromAccountId, a) } && settings.goals.all { it.accountId in a } &&
        revisions.all { ok(it.accountId, a) && ok(it.toAccountId, a) && ok(it.cardId, c) && ok(it.categoryId, g) }
}
