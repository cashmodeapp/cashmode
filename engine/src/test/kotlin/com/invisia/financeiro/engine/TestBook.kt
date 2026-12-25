package com.invisia.financeiro.engine

import java.time.LocalDate

/** Atalhos para montar cenários legíveis. Ano curto: d("12-18") é 18/12/2026. */
internal fun d(text: String): LocalDate = LocalDate.parse(if (text.length == 5) "2026-$text" else text)

internal class BookBuilder {
    private var nextId = 1L
    val accounts = mutableListOf<Account>()
    val cards = mutableListOf<Card>()
    val entries = mutableListOf<Entry>()
    val planned = mutableListOf<Planned>()
    val overrides = mutableListOf<PlannedOverride>()
    val categories = mutableListOf<Category>()
    var cut = DayCut.NEXT_INCOME
    var spreadUntil: String? = null
    /** O app liga isto por padrão; aqui fica desligado para cada teste olhar uma regra por vez. */
    var level = false
    /** O modo que organiza (seção 10): o app liga por padrão; aqui, só em PlanTest. */
    var organize = false
    val goals = mutableListOf<Goal>()

    fun account(balance: Cents, kind: AccountKind = AccountKind.EVERYDAY, opened: String = "01-01", free: Boolean = kind.freeByDefault) =
        Account(nextId++, null, kind.name, kind, balance, d(opened), free).also { accounts += it }

    fun card(closing: Int, due: Int, payFrom: Account, limit: Cents = 1_000_000) =
        Card(nextId++, null, "Cartão $nextId", limit, closing, due, payFrom.id).also { cards += it }

    fun entry(kind: EntryKind, amount: Cents, date: String, block: Entry.() -> Entry = { this }) =
        Entry(id = nextId++, kind = kind, amount = amount, date = d(date)).block().also { entries += it }

    fun spend(amount: Cents, date: String, from: Account) = entry(EntryKind.EXPENSE, amount, date) { copy(accountId = from.id) }
    fun buy(amount: Cents, date: String, card: Card, n: Int = 1, from: Int = 1) =
        entry(EntryKind.CARD_PURCHASE, amount, date) { copy(cardId = card.id, installments = n, firstInstallment = from) }
    fun receive(amount: Cents, date: String, to: Account) = entry(EntryKind.INCOME, amount, date) { copy(accountId = to.id) }
    fun move(amount: Cents, date: String, from: Account, to: Account) =
        entry(EntryKind.TRANSFER, amount, date) { copy(accountId = from.id, toAccountId = to.id) }
    fun pay(amount: Cents, date: String, card: Card, statement: String, from: Account) =
        entry(EntryKind.STATEMENT_PAYMENT, amount, date) {
            copy(accountId = from.id, cardId = card.id, statement = java.time.YearMonth.parse(statement))
        }

    fun plan(
        kind: PlannedKind, amount: Cents, date: String, account: Account? = null, card: Card? = null, to: Account? = null,
        repeat: Repeat = Repeat.NONE, certain: Boolean = true, until: String? = null,
    ) = Planned(nextId++, kind, "previsto", amount, d(date), repeat, until?.let(::d), certain, account?.id, card?.id, to?.id)
        .also { planned += it }

    fun at(today: String) = Engine(
        Book(accounts = accounts, cards = cards, categories = categories, entries = entries, planned = planned, overrides = overrides, settings = Settings(cut, spreadUntil = spreadUntil?.let(::d), level = level, organize = organize, goals = goals.toList())),
        d(today),
    )
}

internal fun book(block: BookBuilder.() -> Unit) = BookBuilder().apply(block)
