package com.invisia.financeiro.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/*
 * A compra parcelada que já existia. A pessoa copia da fatura o valor da parcela e "6 de 10"; o app acha de qual fatura é
 * essa 6 e soma só o que nenhuma fatura informada já conta. O motor não muda: sai daqui um lançamento comum, com a fatura fixada.
 */

/** O que está escrito na fatura. [at] 0: ainda não começou. */
internal data class OldPart(val value: Cents = 0, val at: Int = 0, val of: Int = 0, val name: String = "") {
    val ready get() = value > 0 && of >= 2 && at <= of
}

/** A primeira parcela que ainda não está em nenhum total informado: a de número [number], na fatura [month]. [base] é a fatura que a pessoa copiou. */
internal class OldSpot(val base: YearMonth, val month: YearMonth, val number: Int)

private fun between(from: YearMonth, to: YearMonth) = ChronoUnit.MONTHS.between(from, to).toInt()

/** A pessoa disse quanto está esta fatura, no cadastro ou ao corrigir. Sem isso, o app só conhece o que foi lançado nela. */
internal fun Engine.informed(card: Card, month: YearMonth): Boolean = card.checkedMonth == month || book.entries
    .any { !it.deleted && it.cardId == card.id && it.statement == month && (it.kind == EntryKind.CARD_OPENING || it.kind == EntryKind.ADJUSTMENT && it.groupId == null) }

/** A fatura que a pessoa vai pagar primeiro: a que já fechou e ainda vence, se foi informada; senão, a aberta. */
internal fun Engine.oldBase(card: Card): YearMonth {
    val open = statementMonthFor(card, today)
    val closed = open.minusMonths(1)
    return if (informed(card, closed) && dueOf(card, closed) >= today && statement(card.id, closed).outstanding > 0) closed else open
}

internal fun Engine.oldSpot(card: Card, at: Int): OldSpot {
    val base = oldBase(card)
    val month = generateSequence(if (at == 0) base.plusMonths(1) else base) { it.plusMonths(1) }.first { !informed(card, it) }
    return OldSpot(base, month, at + between(base, month))
}

/** O lançamento das parcelas que faltam somar. Nulo quando a última já está em uma fatura informada. */
internal fun Engine.oldEntry(card: Card, part: OldPart): Entry? {
    val spot = oldSpot(card, part.at)
    if (spot.number > part.of) return null
    return Entry(
        kind = EntryKind.CARD_PURCHASE, amount = part.value * (part.of - spot.number + 1), date = today, cardId = card.id, description = part.name.trim().ifEmpty { "Compra parcelada" },
        installments = part.of, firstInstallment = spot.number, statement = spot.month, outsideDay = true,
    )
}

private fun Entry.last() = statement!!.plusMonths(left - 1L)

/**
 * Os acertos das parcelas que caem em faturas que a pessoa já informou mais adiante: já estavam naquele total. Andam com a compra.
 * [was] é a compra antes da correção: os meses dela já têm o acerto, ou foram informados com ela na conta.
 */
internal fun Engine.oldMates(card: Card, e: Entry, was: Entry? = null): List<Entry> = (0L until e.left).map { e.statement!!.plusMonths(it) }
    .filter { m -> informed(card, m) && (was == null || m < was.statement!! || m > was.last()) }
    .map { Entry(kind = EntryKind.ADJUSTMENT, amount = -e.amount / e.left, date = e.date, cardId = card.id, statement = it, description = "Já estava na fatura") }

/** Acerto de compra antiga: não é notícia para ninguém, só impede a conta em dobro. */
internal fun Book.isOldMate(e: Entry) = e.kind == EntryKind.ADJUSTMENT && e.groupId != null && entries.any { it.id == e.groupId && it.isOldPart }

private val Entry.left get() = installments - firstInstallment + 1

/** O mesmo que a pessoa digitaria hoje, com a fatura na mão. */
internal fun Engine.oldPart(card: Card, e: Entry) = OldPart(e.amount / e.left, (e.firstInstallment + between(e.statement!!, oldBase(card))).coerceIn(0, e.installments), e.installments, e.description)

/** Corrige sem mexer nos meses que já passaram. Sem mudança, devolve o mesmo lançamento. Nulo: com esses números, nada sobraria. */
internal fun Engine.oldEdit(card: Card, e: Entry, part: OldPart): Entry? {
    val was = oldPart(card, e)
    val named = e.copy(description = part.name.trim().ifEmpty { e.description })
    if (part.copy(name = was.name) == was) return named
    val number = e.firstInstallment + part.at - was.at
    val late = maxOf(0, 1 - number)
    val first = number + late
    if (first > part.of) return null
    return named.copy(amount = part.value * (part.of - first + 1), installments = part.of, firstInstallment = first, statement = e.statement!!.plusMonths(late.toLong()))
}

/** Uma fatura informada menor que as parcelas que estão nela: um dos dois foi copiado errado. */
internal class OldExcess(val parts: Cents, val total: Cents)

/** [extra] é a que está sendo digitada; [except], a que está sendo corrigida. */
internal fun Engine.oldExcess(card: Card, extra: OldPart? = null, except: Long? = null): OldExcess? {
    val base = oldBase(card)
    val saved = book.entries.filter { !it.deleted && it.cardId == card.id && it.isOldPart && it.id != except }
    val until = maxOf(1, (extra?.of ?: 0) - (extra?.at ?: 0)).toLong()
    return (0L..until).map(base::plusMonths).filter { informed(card, it) }.firstNotNullOfOrNull { month ->
        val total = statement(card.id, month).total
        val inside = book.entries.filter { !it.deleted && it.kind == EntryKind.ADJUSTMENT && it.cardId == card.id && it.statement == month }.mapNotNull { it.groupId }.toSet()
        val parts = saved.filter { (it.statement!! > month || it.groupId in inside) && it.firstInstallment - between(month, it.statement!!) in 1..it.installments }.sumOf { it.amount / it.left } +
            (extra?.takeIf { it.ready && it.at + between(base, month) in 1..it.of }?.value ?: 0)
        if (parts > total) OldExcess(parts, total) else null
    }
}

/** O que os números digitados querem dizer, antes de salvar. */
internal fun Engine.oldWords(card: Card, part: OldPart): String {
    if (part.value == 0L || part.of == 0) return "Copie da fatura: “6/10” é a 6 de 10. Se ainda não começou, deixe 0."
    if (!part.ready) return "Confira: a fatura mostra algo como 6/10."
    val spot = oldSpot(card, part.at)
    val rest = part.of - spot.number + 1
    if (rest <= 0) return if (part.at == part.of) "É a última. Já está na fatura." else "A última já está na fatura aberta que você informou."
    val end = "Termina em ${monthYear(dueOf(card, spot.month.plusMonths(rest - 1L)))}."
    val also = oldEntry(card, part)?.let { oldMates(card, it) }.orEmpty().map { monthYear(dueOf(card, it.statement!!)) }.let { if (it.isEmpty()) "" else if (it.size == 1) " A fatura de ${it.single()} você já informou: não somo de novo." else " As faturas de ${it.dropLast(1).joinToString()} e ${it.last()} você já informou: não somo de novo." }
    val next = "vence ${dateText(dueOf(card, spot.month))}"
    return when {
        part.at == 0 && spot.number == 1 -> "Começa na fatura que $next. $end"
        spot.number == part.at -> "A $next ainda não tem valor informado: a ${part.at} entra nela. ${if (rest == 1) "É a última." else "Com ela, faltam $rest. $end"}".replaceFirst("A vence", "A fatura que vence")
        spot.number - part.at > 1 -> "A ${spot.number - 1} já está na fatura aberta que você informou. ${if (rest == 1) "Falta 1" else "Faltam $rest"} depois dela. $end"
        else -> "${if (rest == 1) "Falta 1" else "Faltam $rest"} depois desta fatura. $end"
    } + also
}

private enum class OldField { VALUE, AT, OF }
private val oldNames = listOf("Celular", "Roupa", "Móveis", "Eletro", "Viagem", "Curso")

@Composable
fun OldInstallmentsPanel(engine: Engine, card: Card, existing: Entry?, actions: Actions, onClose: () -> Unit) {
    val start = remember { existing?.let { engine.oldPart(card, it) } ?: OldPart() }
    var part by remember { mutableStateOf(start) }
    var field by remember { mutableStateOf(OldField.VALUE) }
    // Número que já veio preenchido: o primeiro dígito troca, não emenda.
    var fresh by remember { mutableStateOf(existing != null) }
    var typing by remember { mutableStateOf(existing != null && start.name !in oldNames) }
    var error by remember { mutableStateOf<String?>(null) }
    fun go(to: OldField) { field = to; fresh = existing != null; error = null }

    fun save() {
        error = if (part.value == 0L) "Diga o valor da parcela" else if (!part.ready) "Confira: a fatura mostra algo como 6/10" else null
        if (error != null) return
        if (existing != null) {
            val next = engine.oldEdit(card, existing, part)
            if (next == null) error = "Com esses números não sobra parcela. Se ela acabou, apague." else { actions.updateLinked(next, engine.oldMates(card, next, existing)); onClose() }
            return
        }
        val entry = engine.oldEntry(card, part)
        if (entry == null) actions.say("A última já está na fatura. Nada a somar.")
        else actions.addLinked(listOf(entry) + engine.oldMates(card, entry), "${entry.description}: ${if (entry.left == 1) "falta 1 parcela" else "faltam ${entry.left} parcelas"} de ${money(part.value)}.")
        onClose()
    }

    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (existing == null) "Compra que já existia" else "Corrigir ${existing.description}", Modifier.weight(1f).padding(end = 32.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        }
        if (typing) Field(part.name, { part = part.copy(name = it) }, "O que foi?")
        else Column(Modifier.fillMaxWidth().bleed(GUTTER)) { ChipRow { oldNames.forEach { n -> Chip(n, part.name == n) { part = part.copy(name = if (part.name == n) "" else n) } }; Chip("Outra", false) { typing = true; part = part.copy(name = "") } } }
        Slot("Valor da parcela", money(part.value), Modifier.fillMaxWidth(), field == OldField.VALUE) { go(OldField.VALUE) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Slot("Está na", "${part.at}", Modifier.weight(1f), field == OldField.AT) { go(OldField.AT) }
            Slot("De", if (part.of == 0) "quantas?" else "${part.of}", Modifier.weight(1f), field == OldField.OF) { go(OldField.OF) }
        }
        Hint(engine.oldWords(card, part))
        engine.oldExcess(card, part, existing?.id)?.let { ErrorText("As parcelas somam ${money(it.parts)}, mais que a fatura de ${money(it.total)}. Confira um dos dois.".glued()) }
        ErrorText(error)
        Keypad({ key ->
            error = null
            part = when (field) {
                OldField.VALUE -> part.copy(value = typeKey(if (fresh && key != "⌫") 0 else part.value, key))
                OldField.AT -> part.copy(at = typeCount(if (fresh && key != "⌫") 0 else part.at, key))
                OldField.OF -> part.copy(of = typeCount(if (fresh && key != "⌫") 0 else part.of, key))
            }
            fresh = false
        }, { part = when (field) { OldField.VALUE -> part.copy(value = 0); OldField.AT -> part.copy(at = 0); OldField.OF -> part.copy(of = 0) } })
        val last = field == OldField.OF || part.ready && existing != null
        PrimaryButton(if (!last) "Próximo" else if (existing != null) "Salvar mudanças" else "Somar parcela") { if (last) save() else go(if (field == OldField.VALUE) OldField.AT else OldField.OF) }
        if (existing != null) TextAction("Apagar", color = MaterialTheme.colorScheme.error) { actions.delete(existing); onClose() }
    }
}
