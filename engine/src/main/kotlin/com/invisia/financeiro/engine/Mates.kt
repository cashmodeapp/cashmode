package com.invisia.financeiro.engine

/**
 * O gasto que já estava no saldo ou na fatura anda com acertos que o anulam. Quando ele muda de [old] para [new],
 * cada acerto [mate] passa a anular a mesma parte dele: outro valor, outro mês, outro lugar. Nulo: a parte deixou de existir.
 */
fun Engine.follow(old: Entry, new: Entry, mate: Entry): Entry? {
    if (mate.kind != EntryKind.ADJUSTMENT) return mate
    val was = partsOf(old)
    val i = was.indexOfFirst { it.accountId == mate.accountId && it.cardId == mate.cardId && it.amount == mate.amount && it.statement == mate.statement }
    if (i < 0) return mate
    // Compra com a fatura fixada: o acerto é de um mês que a pessoa informou, e continua nesse mês mesmo que a compra ande.
    val fixed = old.statement != null && new.statement != null && old.cardId == new.cardId
    val now = partsOf(new).let { parts -> if (fixed) parts.firstOrNull { it.statement == mate.statement } else parts.getOrNull(i) } ?: return null
    return mate.copy(amount = now.amount, accountId = now.accountId, cardId = now.cardId, statement = now.statement, date = if (mate.date == old.date) new.date else mate.date)
}

/** O que anularia cada parte do lançamento: uma por parcela, ou uma por conta. */
private fun Engine.partsOf(e: Entry): List<Entry> {
    fun on(account: Long?, effect: Cents) = Entry(kind = EntryKind.ADJUSTMENT, amount = -effect, date = e.date, accountId = account)
    return when (e.kind) {
        EntryKind.CARD_PURCHASE -> Engine(Book(cards = book.cards), today).with(listOf(e.copy(id = 0, deleted = false))).installmentsOf(e.cardId!!).filter { it.entry.id == Long.MAX_VALUE }
            .map { Entry(kind = EntryKind.ADJUSTMENT, amount = -it.amount, date = e.date, cardId = e.cardId, statement = it.statement) }
        EntryKind.EXPENSE, EntryKind.STATEMENT_PAYMENT -> listOf(on(e.accountId, -e.amount))
        EntryKind.INCOME, EntryKind.ACCOUNT_REFUND -> listOf(on(e.accountId, e.amount))
        EntryKind.TRANSFER -> listOf(on(e.accountId, -e.amount), on(e.toAccountId, e.amount))
        else -> emptyList()
    }
}
