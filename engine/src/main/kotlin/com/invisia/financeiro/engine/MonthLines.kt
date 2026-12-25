package com.invisia.financeiro.engine

import java.time.YearMonth

/** Compra que entrou no app já começada, ou que entrou só pelas parcelas que faltavam. */
val Entry.isOldPart get() = kind == EntryKind.CARD_PURCHASE && installments > 1 && statement != null && outsideDay && plannedId == null

/**
 * O mês como a pessoa lê, na tela Mês e na planilha. A parcela de compra que já existia aparece no mês em que a fatura dela vence:
 * a data gravada nela é a do dia em que foi contada ao app, e jogaria a 7 de 10 de fevereiro em dezembro. Vale também para o que já estava gravado.
 * O resto é [Engine.month], sem mudar nada.
 */
fun Engine.monthLines(month: YearMonth): MonthSummary {
    val old = book.cards.flatMap { card -> installmentsOf(card.id).filter { it.entry.isOldPart }.map { SpendLine(it.entry, dueOf(card, it.statement), it.amount, it.number) } }
    if (old.isEmpty()) return month(month)
    return month(month).let { m -> m.copy(lines = (m.lines.filter { !it.entry.isOldPart } + old.filter { YearMonth.from(it.date) == month }).sortedBy { it.date }) }
}
