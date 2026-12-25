package com.invisia.financeiro.engine

import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

/** Livros sorteados, sempre os mesmos para a mesma semente: contas, cartões, previstos e gastos de hoje, inclusive estorno e atraso. */
internal fun randomEngine(seed: Int): Engine {
    val r = Random(seed)
    val today = LocalDate.of(2026, 1, 1).plusDays(r.nextLong(0, 700))
    fun money(max: Int) = r.nextLong(1, max * 100L)
    fun near(back: Long, ahead: Long) = today.plusDays(r.nextLong(-back, ahead + 1))
    fun chance(percent: Int) = r.nextInt(100) < percent
    var id = 1L
    val opened = near(60, 0)
    val accounts = mutableListOf(Account(id++, null, "Conta", AccountKind.EVERYDAY, if (chance(10)) -money(500) else money(if (chance(30)) 300 else 6000), opened))
    if (chance(30)) accounts += Account(id++, null, "Outra", AccountKind.EVERYDAY, money(1500), opened)
    val safe = if (chance(40)) Account(id++, null, "Reserva", AccountKind.RESERVE, money(3000), opened).also { accounts += it } else null
    fun account() = accounts.filter { it.countsAsFree }.random(r).id
    val cards = List(listOf(0, 1, 1, 1, 2).random(r)) {
        Card(id++, null, "Cartão", if (chance(35)) 0 else money(if (chance(40)) 600 else 8000), r.nextInt(1, 32), r.nextInt(1, 32), if (chance(8) && safe != null) safe.id else account())
    }
    val planned = mutableListOf<Planned>()
    if (chance(80)) planned += Planned(id++, PlannedKind.INCOME, "Salário", 1_000_00 + money(5000), near(20, 30), if (chance(85)) Repeat.MONTHLY else Repeat.WEEKLY, accountId = account())
    if (chance(20)) planned += Planned(id++, PlannedKind.INCOME, "Extra", money(1500), near(5, 40), if (chance(50)) Repeat.NONE else Repeat.MONTHLY, certain = chance(70), accountId = account())
    repeat(r.nextInt(0, 5)) {
        val card = if (chance(35)) cards.randomOrNull(r) else null
        planned += Planned(id++, PlannedKind.EXPENSE, "Conta fixa", money(1200), near(10, 45), listOf(Repeat.MONTHLY, Repeat.MONTHLY, Repeat.NONE, Repeat.WEEKLY, Repeat.YEARLY).random(r), accountId = if (card == null) account() else null, cardId = card?.id)
    }
    if (safe != null && chance(60)) planned += Planned(id++, PlannedKind.TRANSFER, "Guardar", money(600), near(5, 30), Repeat.MONTHLY, accountId = if (chance(85)) account() else safe.id).let { if (it.accountId == safe.id) it.copy(toAccountId = account()) else it.copy(toAccountId = safe.id) }
    val entries = mutableListOf<Entry>()
    cards.forEach { c ->
        if (chance(50)) entries += Entry(id++, EntryKind.CARD_OPENING, money(2500), opened, cardId = c.id)
        repeat(r.nextInt(0, 5)) { entries += Entry(id++, EntryKind.CARD_PURCHASE, money(900), if (chance(35)) today else near(40, 0), cardId = c.id, installments = if (chance(30)) r.nextInt(2, 13) else 1, outsideDay = chance(10)) }
        if (chance(12)) entries += Entry(id++, EntryKind.CARD_REFUND, money(300), near(10, 0), cardId = c.id)
        if (chance(12)) entries += Entry(id++, EntryKind.STATEMENT_PAYMENT, money(1500), near(10, 0), accountId = account(), cardId = c.id, statement = YearMonth.from(today))
    }
    repeat(r.nextInt(0, 5)) { entries += Entry(id++, EntryKind.EXPENSE, money(250), if (chance(45)) today else near(25, 6), accountId = account(), outsideDay = chance(10)) }
    if (chance(12)) entries += Entry(id++, EntryKind.ACCOUNT_REFUND, money(200), near(3, 0), accountId = account())
    if (chance(12)) entries += Entry(id++, EntryKind.ADJUSTMENT, if (chance(50)) money(200) else -money(200), near(10, 0), accountId = account())
    if (safe != null && chance(20)) entries += Entry(id++, EntryKind.TRANSFER, money(300), near(10, 5), accountId = account(), toAccountId = safe.id)
    return Engine(Book(accounts = accounts, cards = cards, entries = entries, planned = planned, settings = Settings(organize = true, stepPercent = listOf(5, 10, 20).random(r))), today)
}
