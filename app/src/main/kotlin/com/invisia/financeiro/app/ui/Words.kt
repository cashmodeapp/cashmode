package com.invisia.financeiro.app.ui

import com.invisia.financeiro.engine.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

val PtBr: Locale = Locale.forLanguageTag("pt-BR")

/** O cifrão nunca fica em uma linha e o número em outra. */
fun String.glued() = replace("R$ ", "R$\u00A0")
/** Nem o cifrão nem a data partem no fim da linha. */
internal fun String.whole() = glued().replace(Regex("(\\d)/(?=[a-z])"), "$1/\u2060")

/** O que cada tecla faz com o valor em centavos. Teto de R$ 9.999.999,99. */
internal fun typeKey(current: Cents, key: String): Cents = when (key) {
    "⌫" -> current / 10
    else -> (current.toString() + key).toLong().let { if (it > 999_999_999_999) current else it }
}

private val weekday = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", PtBr)

fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Hoje"
    today.minusDays(1) -> "Ontem"
    today.plusDays(1) -> "Amanhã"
    else -> weekday.format(date).replaceFirstChar { it.uppercase() } + if (date.year != today.year) " de ${date.year}" else ""
}

private val shortDay = DateTimeFormatter.ofPattern("EEE", PtBr)
fun shortWeekday(date: LocalDate): String = shortDay.format(date).removeSuffix(".")
fun longDay(date: LocalDate): String = weekday.format(date).replaceFirstChar { it.uppercase() }
fun monthName(month: YearMonth): String = month.month.getDisplayName(TextStyle.FULL_STANDALONE, PtBr)

fun Book.bankOf(id: Long?): String? = institutions.firstOrNull { it.id == id }?.name
fun Book.accountName(id: Long?): String = accounts.firstOrNull { it.id == id }?.name ?: "Conta"
fun Book.cardName(id: Long?): String = cards.firstOrNull { it.id == id }?.name ?: "Cartão"
fun Book.category(id: Long?): Category? = categories.firstOrNull { it.id == id }

/** Como a origem aparece nas fileiras: "Banco · conta", "Banco · crédito". */
fun Book.label(source: Source): String {
    cards.firstOrNull { it.id == source.cardId }?.let { card -> return bankOf(card.institutionId)?.let { if (it == card.name) "$it · crédito" else "${card.name} · crédito" } ?: "${card.name} · crédito" }
    val account = accounts.firstOrNull { it.id == source.accountId } ?: return "Conta"
    val bank = bankOf(account.institutionId)
    val twins = accounts.count { !it.archived && it.institutionId == account.institutionId } > 1
    return when {
        account.kind == AccountKind.CASH || bank == null || bank == account.name && !twins -> account.name
        twins -> if (account.name == bank) "$bank · conta" else "$bank · ${account.name}"
        else -> account.name
    }
}

fun Book.title(entry: Entry): String = entry.description.ifBlank {
    when (entry.kind) {
        EntryKind.TRANSFER -> "${accountName(entry.accountId)} → ${accountName(entry.toAccountId)}"
        EntryKind.STATEMENT_PAYMENT -> "Fatura ${cardName(entry.cardId)}"
        EntryKind.CARD_OPENING -> "Fatura que já existia"
        else -> category(entry.categoryId)?.name ?: "Sem categoria"
    }
}

/** "Netflix" vira "N", ou "Ne" com duas. */
internal fun initials(name: String, letters: Int = 1): String = name.trim().take(letters).replaceFirstChar { if (letters == 1) it.uppercase() else if (name.trim().getOrNull(1)?.isUpperCase() == true) it.toString() else it.uppercase() }.ifEmpty { "?" }

val AccountKind.label: String get() = when (this) {
    AccountKind.EVERYDAY -> "Do dia a dia"
    AccountKind.POCKET -> "Caixinha de gastar"
    AccountKind.RESERVE -> "Reserva"
    AccountKind.LOCKED -> "Guardado"
    AccountKind.CASH -> "Dinheiro vivo"
}

val AccountKind.hint: String get() = when (this) {
    AccountKind.EVERYDAY -> "onde cai e de onde sai"
    AccountKind.POCKET -> "rende, mas é para usar"
    AccountKind.RESERVE -> "só emergência"
    AccountKind.LOCKED -> "investimento, tem destino"
    AccountKind.CASH -> "o que está na carteira"
}

val StatementStatus.label: String get() = when (this) {
    StatementStatus.OPEN -> "Aberta"
    StatementStatus.CLOSED -> "Fechada"
    StatementStatus.OVERDUE -> "Atrasada"
    StatementStatus.PAID -> "Paga"
    StatementStatus.FUTURE -> "Futura"
}

val Repeat.label: String get() = when (this) {
    Repeat.NONE -> "Uma vez"
    Repeat.WEEKLY -> "Toda semana"
    Repeat.MONTHLY -> "Todo mês"
    Repeat.YEARLY -> "Todo ano"
}

/** A fatura que interessa mostrar: a mais antiga ainda devida, senão a aberta. */
fun Engine.mainStatement(cardId: Long): Statement =
    statements(cardId).firstOrNull { it.outstanding > 0 && (it.status == StatementStatus.OVERDUE || it.status == StatementStatus.CLOSED) } ?: openStatement(cardId)

/** As origens, com as usadas há menos tempo na frente. */
fun Engine.sources(): List<Source> {
    val recent = book.entries.filter { !it.deleted && it.date <= today }.sortedByDescending { it.id }.take(40).map { Source(it.accountId.takeIf { _ -> it.cardId == null }, it.cardId) }.distinct().withIndex().associate { it.value to it.index }
    val all: List<Source> = book.accounts.filter { !it.archived }.map { Source(accountId = it.id) } + book.cards.filter { !it.archived }.map { Source(cardId = it.id) }
    return all.sortedBy { recent[it] ?: Int.MAX_VALUE }
}

/** Guardar, ou tirar do guardado para usar. */
fun Book.takesOut(p: Planned): Boolean = p.kind == PlannedKind.TRANSFER && accounts.firstOrNull { it.id == p.accountId }?.countsAsFree == false

/** O herói da tela Hoje em um estado por vez. */
data class Hero(val title: String, val value: Cents?, val line: String, val warn: Boolean)

fun heroOf(engine: Engine, o: Overview): Hero {
    val pending = o.balancePending.firstOrNull()
    val last = shortDate(o.cutoff.minusDays(1))
    val until = if (o.levelUntil != null) "Dá para manter até ${engine.dateText(o.levelUntil!!.minusDays(1))}, contando o que entra em ${shortDate(o.cutoff)}."
    else if (o.needsIncome) "Dinheiro para durar ${o.daysLeft} dias." else "O dinheiro precisa durar até $last."
    return when {
        engine.book.accounts.none { !it.archived } -> Hero("Falta seu saldo", null, "Conte quanto você tem e eu mostro quanto dá para gastar.", false)
        engine.book.accounts.none { !it.archived && it.countsAsFree } -> Hero("Nenhuma conta entra no valor do dia", null, "Abra uma conta, toque em \u201cBanco, tipo e valor do dia\u201d e ligue \u201cEntra no valor do dia\u201d.", false)
        pending != null -> Hero("Falta seu saldo", null, "Informe quanto tem em ${pending.name}.", false)
        o.plan != null -> planHero(engine, o, o.plan!!)
        o.shortfall != null && o.dayBudget == 0L -> o.shortfall!!.let {
            Hero("Hoje, melhor não gastar", 0, "A partir de ${shortDate(it.date)} falta dinheiro. No pior dia, ${money(it.missing)}.", true)
        }
        o.laterShortfall != null && o.dayBudget == 0L -> o.laterShortfall!!.let {
            Hero("Hoje, melhor guardar", 0, "Mesmo sem gastar, faltam ${money(it.missing)} a partir de ${shortDate(it.date)}.", true)
        }
        o.remainingToday < 0 -> Hero("Você passou do valor de hoje", -o.remainingToday, "Amanhã dá para gastar ${money(o.tomorrow)}.", true)
        o.remainingToday == 0L -> Hero("Por hoje, deu", 0, "Amanhã dá para gastar ${money(o.tomorrow)}.", false)
        else -> Hero("Hoje você pode gastar", o.remainingToday, until, false)
    }
}

/** O que a faixa diz depois de salvar: a frase do motor e, quando cabe, o que só a tela sabe. Nenhuma conta nova: só o que o motor já devolve. */
/** Até que dia o valor do dia de agora se divide. É a mesma data que a conta do dia mostra na linha "Dividido por". */
internal fun lastsUntil(o: Overview): LocalDate = o.plan?.basis?.takeIf { it.rule != PlanRule.SHORT && it.days > 0 }?.until ?: o.cutoff.minusDays(1)

internal fun savedWords(engine: Engine, ready: List<Entry>): String {
    val entry = ready.first()
    val after = engine.with(ready)
    val more = listOfNotNull(
        // O gasto de antes do saldo informado não mexe nele: ou a data é anterior ao saldo, ou entrou junto o acerto que o anula.
        if (engine.book.accounts.any { it.id == entry.accountId && entry.date < it.openedOn } || ready.any { it !== entry && it.kind == EntryKind.ADJUSTMENT && it.description == "Já estava no saldo" }) "Já estava no saldo que você informou."
        else if (ready.any { it !== entry && it.description == "Já estava na fatura" }) "Já estava na fatura que você informou." else null,
        // O salário adiantou: o valor do dia pode cair, porque o mesmo dinheiro passa a durar até a renda seguinte.
        entry.plannedDate?.takeIf { entry.kind == EntryKind.INCOME && it > entry.date }?.let { after.overview().takeIf { o -> !o.needsIncome }?.let { o -> "Agora o dinheiro precisa durar até ${shortDate(lastsUntil(o))}." } },
        limitWords(after, entry),
    )
    return (listOf(engine.savedMessage(ready)) + more).joinToString(" ")
}

/** "Mercado passou R$ 12,00 do limite de R$ 800,00 no mês.", quando o gasto de agora fez a categoria passar do que a pessoa disse que queria gastar. */
internal fun limitWords(after: Engine, entry: Entry): String? {
    if (entry.kind != EntryKind.EXPENSE && entry.kind != EntryKind.CARD_PURCHASE) return null
    val category = after.book.category(entry.categoryId) ?: return null
    val limit = category.budget ?: return null
    val spent = after.monthLines(java.time.YearMonth.from(entry.date)).byCategory[category.id] ?: return null
    return if (spent > limit) "${category.name} passou ${money(spent - limit)} do limite de ${money(limit)} no mês." else null
}
