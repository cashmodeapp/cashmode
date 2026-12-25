package com.invisia.financeiro.engine

data class Digest(val title: String, val text: String)

/** O texto da única notificação do app: como foi o dia e quanto dá para gastar amanhã. */
fun Engine.dailyDigest(): Digest? {
    if (book.accounts.none { !it.archived }) return null
    val o = overview()
    if (o.balancePending.isNotEmpty()) return Digest("Falta seu saldo", "Informe quanto tem em ${o.balancePending.first().name} para eu calcular o seu dia.")
    val later = if (o.laterToday > 0) " Mais ${money(o.laterToday)} no crédito, para depois." else ""
    val day = when {
        o.spentToday <= 0 -> "Nada anotado hoje. Gastou algo? Toque para lançar."
        o.weighedToday <= 0 -> "Hoje foram ${money(o.spentToday)} no crédito, que pesam depois."
        o.remainingToday < 0 -> "Hoje foram ${money(o.weighedToday)}, ${money(-o.remainingToday)} acima do dia.$later"
        else -> "Hoje foram ${money(o.weighedToday)}, dentro dos ${money(o.dayBudget)} do dia.$later"
    }
    val short = o.shortfall
    val ahead = o.laterShortfall?.takeIf { o.tomorrow == 0L }
    val title = if (ahead != null) "Segure o dinheiro: em ${shortDate(ahead.date)} faltam ${money(ahead.missing)}"
    else if (short != null) "Falta dinheiro a partir de ${shortDate(short.date)}: ${money(short.missing)}"
    else "Amanhã você pode gastar ${money(o.tomorrow)}"
    return Digest(title, day)
}
