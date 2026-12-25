package com.invisia.financeiro.app.ui

import com.invisia.financeiro.engine.*

/** O que acontece com a conta se um gasto sair dela. [falls]: vai faltar dinheiro. Sem isso, ainda dá, mas passa do que cabe hoje. */
internal class Lack(private val words: () -> String, val falls: Boolean) {
    /** Escrita na hora de mostrar, e não quando a conta foi feita: se o olho fechar com o aviso na tela, o valor some dele também. */
    val text: String get() = words()
}

/**
 * Avisa antes de salvar. Não faz conta: pergunta ao motor como ficaria o livro com o lançamento e compara com o de agora.
 * Nulo quando cabe, quando o lançamento não piora nada e quando ainda não se sabe o saldo.
 */
internal fun lackOf(engine: Engine, entry: Entry): Lack? {
    if (entry.kind != EntryKind.EXPENSE && entry.kind != EntryKind.STATEMENT_PAYMENT && entry.kind != EntryKind.TRANSFER || entry.problem() != null) return null
    val book = engine.book
    val account = book.accounts.firstOrNull { it.id == entry.accountId && !it.balancePending } ?: return null
    // Corrigindo, o de antes sai do livro: contar os dois inventaria uma falta.
    val after = if (entry.id == 0L) engine.with(listOf(engine.prepare(entry))) else Engine(book.copy(entries = book.entries.map { if (it.id == entry.id) entry else it }), engine.today)
    val now = engine.overview()
    val then = after.overview()
    val left = after.balance(account.id)
    val below = if (left < 0 && left < engine.balance(account.id)) -left else 0
    val short = then.shortfall?.takeIf { then.balancePending.isEmpty() && it.missing > (now.shortfall?.missing ?: 0) }
    val name = book.accountName(account.id)
    val later = short?.let { { "${if (it.date <= engine.today) "Hoje" else "A partir de ${shortDate(it.date)},"} vão faltar ${money(it.missing)} para o que já está marcado." } }
    if (below > 0) return Lack({ listOfNotNull("$name fica ${money(below)} no negativo hoje.", later?.takeIf { short.missing > below }?.invoke()).joinToString(" ") }, true)
    if (later != null) return Lack(later, true)
    // Quem já depende do cartão tem dois limites: o do dia, que inclui o cartão, e o que cabe na conta.
    val cash = now.plan?.cashToday
    if (cash == null || cash >= entry.amount || entry.kind != EntryKind.EXPENSE || entry.id != 0L || entry.date != engine.today || !account.countsAsFree) return null
    return Lack({ if (cash > 0) "Na conta só cabem ${money(cash)} hoje. O resto, melhor no cartão." else "Hoje não cabe mais gasto na conta. Melhor no cartão." }, false)
}
