package com.invisia.financeiro.engine

/** O que impede o lançamento de ser gravado, em palavras para a tela, ou nulo se está certo. */
fun Entry.problem(): String? = when {
    kind == EntryKind.ADJUSTMENT && amount == 0L -> "Não há diferença para ajustar"
    kind != EntryKind.ADJUSTMENT && amount <= 0 -> "Informe o valor"
    kind == EntryKind.ADJUSTMENT && (accountId == null) == (cardId == null) -> "Escolha a conta ou o cartão"
    kind in needAccount && accountId == null -> "Escolha a conta"
    kind in needCard && cardId == null -> "Escolha o cartão"
    kind == EntryKind.TRANSFER && toAccountId == null -> "Escolha a conta de destino"
    kind == EntryKind.TRANSFER && toAccountId == accountId -> "Escolha duas contas diferentes"
    kind == EntryKind.STATEMENT_PAYMENT && statement == null -> "Escolha a fatura"
    installments !in 1..120 || firstInstallment !in 1..installments -> "Confira o número de parcelas"
    kind == EntryKind.CARD_PURCHASE && amount < installments - firstInstallment + 1 -> "Valor pequeno demais para tantas parcelas"
    else -> null
}

private val needAccount = setOf(EntryKind.EXPENSE, EntryKind.INCOME, EntryKind.ACCOUNT_REFUND, EntryKind.TRANSFER, EntryKind.STATEMENT_PAYMENT)
private val needCard = setOf(EntryKind.CARD_PURCHASE, EntryKind.CARD_REFUND, EntryKind.CARD_OPENING, EntryKind.STATEMENT_PAYMENT)
