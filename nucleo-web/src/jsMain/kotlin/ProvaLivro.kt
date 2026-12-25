@file:OptIn(ExperimentalJsExport::class)
package com.invisia.financeiro.web

import com.invisia.financeiro.engine.*
import java.time.LocalDate
import java.time.YearMonth

/** As provas da gravação. Devolve o que falhou; vazio quer dizer que passou. */
@JsExport
fun provarLivro(): Array<String> {
    val bad = mutableListOf<String>()
    fun same(what: String, want: Any?, got: Any?) { if (want != got) bad += "$what: esperado $want, veio $got" }
    val day = LocalDate.of(2026, 12, 18)
    var saved = ""; var writes = 0
    val l = Livro({ 1000.0 }) { saved = it; writes++ }
    val acc = l.saveAccount(Account(0, l.saveInstitution(Institution(0, "Banco")), "Conta", AccountKind.EVERYDAY, 1_000_00, day))
    val card = l.saveCard(Card(0, null, "Cartão", 500_00, 3, 10, acc))
    same("categorias de partida", 20, l.book.categories.size)

    // Salvar de novo troca, nunca duplica.
    l.saveInstitution(Institution(1, "Banco")); l.saveAccount(l.book.accounts.single()); l.saveCard(l.book.cards.single()); l.saveCategory(l.book.categories[4])
    same("salvar de novo não duplica", listOf(1, 1, 1, 20), l.book.run { listOf(institutions.size, accounts.size, cards.size, categories.size) })

    val id = l.add(Entry(kind = EntryKind.EXPENSE, amount = 6_97, date = day, accountId = acc, categoryId = 1, description = "Pão \"da\" esquina"))
    same("saldo", 993_03L, Engine(l.book, day).balance(acc))
    same("recusa valor zero", "Informe o valor", runCatching { l.add(Entry(kind = EntryKind.EXPENSE, amount = 0, date = day, accountId = acc)) }.exceptionOrNull()?.message)
    same("recusa não deixa rastro", 1, l.book.entries.size)

    l.update(l.entry(id)!!.copy(amount = 10_00)); same("mudou", 990_00L, Engine(l.book, day).balance(acc))
    l.undo(id); same("desfez", 993_03L, Engine(l.book, day).balance(acc)); same("histórico", 2, l.history(id).size)
    l.delete(id); same("excluiu", 1_000_00L, Engine(l.book, day).balance(acc)); same("excluído continua guardado", true, l.entry(id)?.deleted)
    l.restore(id); same("voltou", 993_03L, Engine(l.book, day).balance(acc))

    // Já estava no saldo: o gasto e o acerto andam juntos.
    val e = Engine(l.book, day); l.expand(id, e.alreadyInBalance(l.entry(id)!!)); same("acerto anula", 2, l.book.entries.count { it.groupId == id })
    l.update(l.entry(id)!!.copy(amount = 20_00)); same("acerto acompanha", true, l.book.entries.any { it.kind == EntryKind.ADJUSTMENT && kotlin.math.abs(it.amount) == 20_00L })
    l.undo(id); same("desfaz os dois", true, l.book.entries.any { it.kind == EntryKind.ADJUSTMENT && kotlin.math.abs(it.amount) == 6_97L })

    // O dia do cartão muda de "vence no mês seguinte" para "vence no mesmo mês": a fatura guardada anda.
    val c1 = l.saveCard(Card(0, null, "Outro", 0, 25, 5, acc))
    val open = l.add(Entry(kind = EntryKind.CARD_OPENING, amount = 50_00, date = day, cardId = c1, statement = YearMonth.of(2026, 12)))
    val due = Engine(l.book, day).let { x -> x.dueOf(l.book.cards.first { it.id == c1 }, l.entry(open)!!.statement!!) }
    l.saveCard(l.book.cards.first { it.id == c1 }.copy(closingDay = 1))
    same("cartão trocado", "1/5", l.book.cards.first { it.id == c1 }.let { "${it.closingDay}/${it.dueDay}" }); same("fatura andou", YearMonth.of(2027, 1), l.entry(open)!!.statement)
    same("vencimento não muda", due, Engine(l.book, day).let { x -> x.dueOf(l.book.cards.first { it.id == c1 }, l.entry(open)!!.statement!!) })

    l.savePlanned(Planned(0, PlannedKind.INCOME, "Salário", 3_000_00, LocalDate.of(2027, 1, 5), Repeat.MONTHLY, accountId = acc))
    l.savePlanned(l.book.planned.single()); same("previsto não duplica", 1, l.book.planned.size)
    l.saveOverride(PlannedOverride(1, LocalDate.of(2027, 1, 5), amount = 2_900_00)); l.saveOverride(PlannedOverride(1, LocalDate.of(2027, 1, 5), skipped = true)); same("uma exceção por data", 1, l.book.overrides.size)
    l.note("meta-$acc", "180000|2027-07-10"); l.note("passo_do_mes", "20"); same("meta", Goal(acc, 1_800_00, LocalDate.of(2027, 7, 10)), l.book.settings.goals.single()); same("passo", 20, l.book.settings.stepPercent)
    same("organiza por padrão", true, l.book.settings.organize)

    val copy = Livro(); same("lê a cópia", true, copy.load(saved)); same("livro igual", l.book, copy.book); same("histórico igual", l.revisions, copy.revisions); same("preferências iguais", l.notes, copy.notes)
    for (junk in listOf("", "{}", "oi", "null", "[]", "{\"app\":\"app-financeiro\",\"versao\":2}", saved.replace("\"EXPENSE\"", "\"NADA\""), saved.replace("\"conta\":1", "\"conta\":99"), saved.replace("\"valor\":697", "\"valor\":6.97")))
        { same("recusa ${junk.take(30)}", false, copy.load(junk)) }
    same("recusar não mexe", l.book, copy.book)

    // Compra parcelada que já estava nas faturas informadas: corrigir e apagar não deixam sobra.
    val c2 = l.saveCard(Card(0, null, "Terceiro", 0, 25, 5, acc, addedOn = day)); val c3 = l.saveCard(Card(0, null, "Quarto", 0, 25, 5, acc, addedOn = day))
    for (m in 0L..1L) l.add(Entry(kind = EntryKind.CARD_OPENING, amount = 300_00, date = day, cardId = c2, statement = YearMonth.of(2026, 12).plusMonths(m)))
    fun picture() = Engine(l.book, day).let { x -> "${x.balance(acc)} " + listOf(c2, c3).flatMap { x.statements(it) }.filter { it.total != 0L }.joinToString { "${it.cardId}:${it.month}:${it.total}" } }
    val clean = picture()
    val buy = Entry(kind = EntryKind.CARD_PURCHASE, amount = 90_00, date = day, cardId = c2, installments = 3)
    val plain = l.add(buy); l.update(l.entry(plain)!!.copy(amount = 200_00, installments = 5, cardId = c3)); l.delete(plain); same("apagar parcelado", clean, picture())
    val part = Engine(l.book, day).let { x -> l.addTogether(x.answer(buy, Question.AlreadyInStatement(x.openStatement(c2)), true)).first() }
    same("só a terceira soma", "$clean", picture().replace(", $c2:2027-02:3000", ""))
    l.update(l.entry(part)!!.copy(amount = 150_00)); same("valor novo", clean, picture().replace(", $c2:2027-02:5000", "")); l.undo(part)
    l.update(l.entry(part)!!.copy(installments = 1)); same("virou à vista", clean, picture())
    l.delete(part); l.restore(part); same("voltar não traz acerto velho", clean, picture())
    l.update(l.entry(part)!!.copy(kind = EntryKind.EXPENSE, accountId = acc, cardId = null)); same("virou débito", clean, picture())
    l.update(l.entry(part)!!.copy(kind = EntryKind.CARD_PURCHASE, accountId = null, cardId = c3)); same("outro cartão", clean, picture()); l.delete(part); same("apagou", clean, picture())

    // Parcela antiga corrigida para alcançar uma fatura já informada: o acerto entra na mudança e sai com ela.
    val c4 = l.saveCard(Card(0, null, "Quinto", 0, 25, 5, acc, addedOn = day)); val feb = YearMonth.of(2027, 2); val mar = feb.plusMonths(1)
    l.add(Entry(kind = EntryKind.CARD_OPENING, amount = 300_00, date = day, cardId = c4, statement = mar))
    fun months() = Engine(l.book, day).let { x -> listOf(feb, mar, mar.plusMonths(1)).map { x.statement(c4, it).total } }
    fun live() = l.book.entries.count { !it.deleted && it.cardId == c4 }
    val told = months(); val ancient = l.add(Entry(kind = EntryKind.CARD_PURCHASE, amount = 100_00, date = day, cardId = c4, installments = 10, firstInstallment = 10, statement = feb, outsideDay = true))
    val mate = Entry(kind = EntryKind.ADJUSTMENT, amount = -100_00, date = day, cardId = c4, statement = mar, description = "Já estava na fatura")
    fun longer() = l.update(l.entry(ancient)!!.copy(amount = 300_00, installments = 12), listOf(mate))
    longer(); same("março não dobra", listOf(100_00L, 300_00L, 100_00L), months()); l.undo(ancient); same("desfaz o acerto", listOf(100_00L, 300_00L, 0L) to 2, months() to live())
    l.delete(ancient); l.restore(ancient); same("acerto desfeito não volta", 2, live()); longer(); l.update(l.entry(ancient)!!.copy(amount = 360_00)); same("acerto segue o valor", listOf(120_00L, 300_00L, 120_00L), months())
    l.delete(ancient); same("apagar não deixa sobra", told to 1, months() to live())

    val before = writes; runCatching { l.together { l.note("a", "b"); throw IllegalStateException() } }; same("erro no meio volta tudo", null, l.notes["a"]); same("erro não grava", before, writes)

    // Arquivo de fora com preferência ou ligação estragada não entra; o livro que já é da pessoa abre assim mesmo.
    for ((k, v) in listOf("sem_gasto" to "banana", "sem_gasto" to "", "ultima_copia" to "", "antes_restaurar" to "", "durar_ate" to "banana", "resumo_hora" to "")) {
        val o = JSON.parse<dynamic>(l.toText()); o.preferencias[k] = v; val text = JSON.stringify(o); val mine = Livro()
        same("recusa $k=[$v]", false, copy.load(text)); same("o meu abre com $k=[$v]", true, mine.load(text, keep = false, foreign = false)); same("sem data em $k", null, noteDate(mine.notes[k])); same("durar até", null, mine.book.settings.spreadUntil)
    }
    val lost = JSON.parse<dynamic>(l.toText()); lost.previstos[0].conta = 99; same("recusa previsto sem conta", false, copy.load(JSON.stringify(lost)))
    return bad.toTypedArray()
}

/** Uma cópia feita pela versão publicada, com o mesmo livro que os testes do Android usam. */
@JsExport
fun provarCopia(text: String): Array<String> {
    val l = Livro(); val day = LocalDate.of(2026, 12, 18)
    if (!l.load(text)) return arrayOf("a cópia antiga não abriu")
    val e = Engine(l.book, day); val (a, r) = l.book.accounts.map { it.id }
    val want = listOf(2_369_10L, 1_000_00L, 334_90L, 5, 2, 1, 1, listOf(Goal(r, 1_800_00, LocalDate.of(2027, 7, 10))))
    val got = listOf(e.balance(a), e.balance(r), e.statement(l.book.cards.single().id, YearMonth.of(2027, 1)).total, l.book.entries.size, l.book.planned.size, l.book.overrides.size, l.revisions.count { it.before.id == 2L }, l.book.settings.goals)
    return if (want == got) emptyArray() else arrayOf("cópia antiga: esperado $want, veio $got")
}
