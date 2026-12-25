package com.invisia.financeiro.app

import com.invisia.financeiro.app.ui.*
import com.invisia.financeiro.engine.*
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class RegrasDaTelaTest {
    private val today = LocalDate.of(2026, 12, 18)
    private val bank = Account(1, null, "Banco", AccountKind.EVERYDAY, 1_000_00, today)
    private val safe = Account(2, null, "Cofre", AccountKind.RESERVE, 0, today)
    private val card = Card(3, null, "Roxo", 500_00, 3, 10, 1)
    private val salary = Planned(4, PlannedKind.INCOME, "Salário", 3_000_00, LocalDate.of(2027, 1, 5), Repeat.MONTHLY, accountId = 1)
    private val base = Book(accounts = listOf(bank, safe), cards = listOf(card), planned = listOf(salary))
    private fun engine(book: Book = base) = Engine(book, today)
    private val actions = object : Actions {}

    @Test fun `teclado digita os centavos primeiro`() {
        assertEquals(697, "697".fold(0L) { v, k -> typeKey(v, k.toString()) }); assertEquals(1_000_00, typeKey(1_000, "00")); assertEquals(69, typeKey(697, "⌫"))
        assertEquals(999_999_999_999, typeKey(999_999_999_999, "9"))
    }

    @Test fun `a copia do outro tipo de aparelho e reconhecida pelo nome certo`() {
        assertEquals("cash-mode-copia-2026-12-18", copyName(today))
        val other = "Esta cópia é de um iPhone. Por enquanto, ela só abre em outro iPhone. Nada foi mudado."; val broken = "Este arquivo não é uma cópia do app, ou está estragado. Nada foi mudado."
        assertEquals(other, refusedCopy("{\"app\":\"app-financeiro\",\"versao\":1,\"bancos\":[")); assertEquals(other, refusedCopy("\uFEFF {\n \"app\" : \"app-financeiro\""))
        for (bad in listOf("", "oi", "{\"a\":1}", "SQLite format 3\u0000")) assertEquals(broken, refusedCopy(bad))
    }

    @Test fun `palpite do fechamento e uma semana antes`() { assertEquals(3, guessClosing(10)); assertEquals(28, guessClosing(5)) }

    @Test fun `resumo do dia espera ate a proxima vez do horario`() {
        val at = LocalTime.of(21, 0)
        assertEquals(Duration.ofHours(1), delayUntil(at, LocalDateTime.of(2026, 12, 18, 20, 0))); assertEquals(Duration.ofHours(23), delayUntil(at, LocalDateTime.of(2026, 12, 18, 22, 0)))
    }

    @Test fun `o heroi conta cada situacao`() {
        fun hero(b: Book) = engine(b).let { heroOf(it, it.overview()) }
        assertEquals("Falta seu saldo", hero(Book()).title)
        assertEquals("Hoje você pode gastar" to 55_55L, hero(base).let { it.title to it.value })
        fun spend(v: Cents) = base.copy(entries = listOf(Entry(9, EntryKind.EXPENSE, v, today, 1)))
        assertEquals("Por hoje, deu", hero(spend(55_55)).title); assertEquals("Você passou do valor de hoje" to 4_45L, hero(spend(60_00)).let { it.title to it.value })
        val spentBefore = Entry(9, EntryKind.EXPENSE, 1_200_00, today, 1, outsideDay = true)
        assertEquals("Hoje, melhor não gastar", hero(base.copy(entries = listOf(spentBefore))).title)
        val rent = Planned(5, PlannedKind.EXPENSE, "Aluguel", 5_000_00, LocalDate.of(2027, 1, 6), accountId = 1)
        assertEquals("Hoje, melhor guardar", hero(base.copy(cards = emptyList(), planned = listOf(salary, rent))).title)
    }

    // ---- o gesto. Tela de 1000 dp: ir de uma ponta a outra custa 620.
    private fun drag(from: Float, by: Float, steps: Int = 20, ms: Long = 16) = Drag(from, 1000f, 800f, 0).also { d -> for (i in 1..steps) d.move(800f - by * i / steps, i * ms) } to steps * ms

    @Test fun `solto devagar, quem decide e a posicao`() {
        for ((part, opens) in listOf(0.2f to false, 0.41f to false, 0.43f to true, 0.8f to true)) { val (d, end) = drag(0f, 620 * part, 200); assertEquals(part, d.t, .001f); assertTrue(d.speed < Gesture.FLICK); assertEquals("$part", opens, d.release(end)) }
    }

    @Test fun `curto e rapido decide sozinho, nos dois sentidos`() {
        drag(0f, 80f, 4).let { (d, end) -> assertTrue(d.t < .2f); assertTrue(d.release(end)) }
        drag(1f, -80f, 4).let { (d, end) -> assertTrue(d.t > .8f); assertFalse(d.release(end)) }
        assertTrue(Gesture.settle(.1f, .36f)); assertFalse(Gesture.settle(.9f, -.36f)); assertFalse(Gesture.settle(.42f, .35f))
    }

    @Test fun `dedo parado perde a pressa`() {
        drag(0f, 80f, 4).let { (d, end) -> assertTrue(d.release(end + 90)) }
        drag(0f, 80f, 4).let { (d, end) -> assertFalse(d.release(end + 91)); assertEquals(0f, d.rate, 0f) }
    }

    @Test fun `fora do curso o dedo pesa, e puxar a lista acende`() {
        assertEquals(-.05f, drag(0f, -124f).first.t, .001f); assertEquals(1.04f, drag(1f, 124f).first.t, .001f)
        assertEquals(.9f, Gesture.pulled(62f, 1000f), .001f); assertEquals(1f, Gesture.pulled(-50f, 1000f), 0f); assertTrue(Gesture.settlePull(.8f)); assertFalse(Gesture.settlePull(.79f))
    }

    @Test fun `a mola chega e para, em qualquer ritmo de quadro`() {
        for (frame in listOf(1 / 120f, 1 / 60f, 1 / 15f)) for (speed in listOf(-3f, 0f, 6f)) { val s = Spring(.4f, speed, 1f); var n = 0; while (!s.step(frame)) { n++; assertTrue(n < 400); assertTrue(s.x in -.5f..1.5f) }; assertEquals(1f, s.x, 0f) }
        assertEquals(0f, rowIn(0f, 0), 0f); (0..50).forEach { assertEquals(1f, rowIn(1f, it), 0f) }; assertEquals(1f, dropAt(1f), 0f)
    }

    // ---- a linha
    @Test fun `a linha vai do salario ate o passado, com hoje no meio`() {
        val rent = Planned(5, PlannedKind.EXPENSE, "Aluguel", 100_00, today.plusDays(3), accountId = 1)
        val late = Planned(6, PlannedKind.EXPENSE, "Luz", 50_00, today.minusDays(1), accountId = 1)
        val far = Planned(7, PlannedKind.EXPENSE, "IPVA", 50_00, LocalDate.of(2027, 3, 1), accountId = 1)
        val old = bank.copy(openedOn = today.minusDays(60))
        val e = engine(base.copy(accounts = listOf(old, safe), planned = listOf(salary, rent, late, far), entries = listOf(
            Entry(20, EntryKind.EXPENSE, 10_00, today, 1, description = "Pão"), Entry(21, EntryKind.EXPENSE, 20_00, today.minusDays(1), 1, description = "Táxi"),
            Entry(22, EntryKind.INCOME, 30_00, today.minusDays(1), 1, description = "Pix"), Entry(23, EntryKind.EXPENSE, 40_00, today.minusDays(40), 1, description = "Livro"), Entry(24, EntryKind.EXPENSE, 9_00, today, 1, description = "Apagado", deleted = true))))
        val p = LinePages(e, e.overview())
        val names = p.rows.map { it.title }
        assertEquals("Depois do salário", names.first()); assertEquals("Hoje", names[p.todayIndex]); assertFalse("IPVA" in names); assertFalse("Apagado" in names)
        assertTrue(names.indexOf("Aluguel") < p.todayIndex); assertTrue(names.indexOf("Luz") > p.todayIndex)
        assertTrue(names.indexOf("Salário").let { it < 0 || it < names.indexOf("Aluguel") })
        assertEquals(listOf("Pão", "Ontem"), names.dropWhile { it != "Pão" }.take(2)); assertTrue(names.indexOf("Livro") > names.indexOf("Táxi"))
        assertEquals("+ 30,00", p.rows.single { it.title == "Pix" }.money); assertEquals("− 10,00", p.rows[p.todayIndex].money); assertTrue(p.ended)
        assertEquals(p.rows.size, p.rows.map { it.key }.toSet().size)
        // Tocar em um lançamento abre a edição de sempre; no previsto, a pergunta.
        val nav = Nav(); p.rows.single { it.title == "Pão" }.open!!(nav); assertTrue(nav.panels.last() is Panel.Add); p.rows.single { it.title == "Luz" }.open!!(nav); assertTrue(nav.panels.last() is Panel.Happened)
        p.rows.first().open!!(nav); assertEquals(Tab.COMING, nav.tab)
    }

    @Test fun `anos de lancamentos nao pesam para abrir, e nenhum se perde`() {
        val start = today.minusDays(1500)
        val book = base.copy(accounts = listOf(bank.copy(openedOn = start), safe), entries = (0 until 6000).map { Entry(100L + it, EntryKind.EXPENSE, 1_00, today.minusDays(it / 4L), 1) })
        val e = engine(book); val p = LinePages(e, e.overview())
        assertFalse(p.ended); assertTrue("${p.rows.size}", p.rows.size < 400)
        while (!p.ended) p.more(80)
        assertEquals(6000, p.rows.count { it.kind == LineRow.Kind.ENTRY }); assertEquals(p.rows.size, p.rows.map { it.key }.toSet().size)
    }

    // ---- o que a tela diz, e os avisos
    @Test fun `a tela inicial tem uma luz e uma fala por situacao`() {
        fun head(b: Book) = engine(b).let { headlineOf(it, it.overview()) }
        fun spend(v: Cents) = base.copy(entries = listOf(Entry(9, EntryKind.EXPENSE, v, today, 1)))
        assertEquals(Triple(Light.ON, "55,55", "pra gastar hoje"), head(base).let { Triple(it.light, it.big, it.label) })
        assertEquals(Light.OFF to "Acabou", head(spend(55_55)).let { it.light to it.big }); head(spend(60_00)).let { assertEquals(Light.OFF to "Passou", it.light to it.big); assertTrue("4,45" in it.label) }
        assertEquals(Light.WAITING to "Dizer o saldo", head(Book()).let { it.light to it.ask })
        val bill = Planned(6, PlannedKind.EXPENSE, "Luz", 90_00, today.plusDays(2), accountId = 1)
        head(base.copy(accounts = listOf(bank.copy(openingBalance = 60_00)), planned = listOf(salary, bill))).let { assertEquals(Light.SHORT to "30,00", it.light to it.big) }
    }

    @Test fun `os avisos entram em fila, o que muda o dia primeiro, e saem por hoje`() {
        val bill = Planned(6, PlannedKind.EXPENSE, "Luz", 90_00, today, accountId = 1)
        val e = engine(base.copy(accounts = listOf(bank), planned = listOf(salary, bill), entries = listOf(Entry(9, EntryKind.EXPENSE, 200_00, today, 1, description = "Sofá")))); val nav = Nav()
        fun all(notes: Map<String, String>) = noticesOf(e, e.overview(), notes, actions, nav)
        val first = all(emptyMap()); assertTrue(first[0].text, "fora do comum" in first[0].text && "Sofá" in first[0].text); assertTrue(first.any { "Luz" in it.text && "Aconteceu" in it.text }); assertTrue(first.any { it.action == "Completar" })
        assertTrue(secondOf(first, e, actions, nav)!!.first.startsWith("Ver os ")); secondOf(first, e, actions, nav)!!.second(); assertEquals(Panel.Notices, nav.panels.last())
        val gone = first.mapNotNull { it.key }.associate { "dispensado-$it" to today.toString() }
        assertTrue(all(gone + ("tutorial" to "visto")).isEmpty())
        // Amanhã, volta.
        assertEquals(first.size, all(gone.mapValues { today.minusDays(1).toString() }).size)
    }

    @Test fun `a explicacao do dia segue a regra que o motor usou`() {
        fun words(b: Book) = engine(b.copy(settings = Settings(organize = true))).let { e -> e.plan()!!.let { it.basis.rule to basisWords(e, it) } }
        val old = Entry(9, EntryKind.CARD_OPENING, 1_200_00, today, cardId = 3)
        val rent = Planned(5, PlannedKind.EXPENSE, "Aluguel", 900_00, LocalDate.of(2027, 1, 10), Repeat.MONTHLY, accountId = 1)
        // Depende do salário e o que segura é a renda: antes, a tela dizia "Você gastou menos que o combinado".
        words(base.copy(accounts = listOf(bank.copy(openedOn = LocalDate.of(2026, 12, 5))), cards = listOf(card.copy(limit = 5_000_00)), planned = listOf(salary, rent), entries = listOf(old.copy(date = LocalDate.of(2026, 12, 5))))).let { (rule, text) -> assertEquals(PlanRule.STEP_INCOME, rule); assertEquals("É o que a sua renda aguenta por dia, em um mês comum.", text) }
        // O gasto de hoje cria a falta, mas o dia tinha valor: antes, a tela dizia "Não sobra para dividir".
        val bill = Planned(6, PlannedKind.EXPENSE, "Luz", 90_00, today.plusDays(2), accountId = 1)
        words(base.copy(planned = listOf(salary, bill), entries = listOf(Entry(9, EntryKind.EXPENSE, 950_00, today, 1)))).let { (rule, text) -> assertNotEquals(PlanRule.SHORT, rule); assertFalse(text, "Não sobra" in text) }
        words(base.copy(accounts = listOf(bank.copy(openingBalance = 60_00)), planned = listOf(salary, bill))).let { (rule, text) -> assertEquals(PlanRule.SHORT, rule); assertTrue(text, "faltam R$" in text && "30,00" in text) }
    }

    @Test fun `a linha da conta com um item so leva o nome dele`() {
        fun fixed(id: Long, name: String, v: Cents, date: LocalDate, repeat: Repeat = Repeat.MONTHLY) = Planned(id, PlannedKind.EXPENSE, name, v, date, repeat, accountId = 1)
        val b = Book(
            accounts = listOf(bank.copy(openingBalance = 990_00)), cards = listOf(card.copy(limit = 0)), settings = Settings(organize = true),
            planned = listOf(salary, fixed(5, "Aluguel", 900_00, LocalDate.of(2027, 1, 10)), fixed(6, "Luz", 90_00, LocalDate.of(2026, 12, 20)), fixed(7, "IPTU", 1_200_00, LocalDate.of(2027, 1, 12), Repeat.NONE)),
            entries = listOf(Entry(9, EntryKind.CARD_OPENING, 1_200_00, today, cardId = 3)),
        )
        val e = engine(b); val o = e.overview(); val tape = o.tape()
        assertEquals(PlanRule.STEP_NEXT, tape.rule)
        val sole = soleItems(e, o, tape); val names = sole.mapValues { (p, x) -> soleWords(e, x, p) }.mapKeys { it.key.line }
        // Uma renda só e uma conta só: a linha diz qual é. Várias contas: fica o nome do grupo, que abre.
        assertEquals("Salário de 5/jan", names[BasisLine.NEXT_INCOME]); assertEquals("Luz, 20/dez", names[BasisLine.FIXED]); assertFalse(BasisLine.NEXT_FIXED in names)
        // O nome troca, o valor não: o item único vale a linha inteira.
        sole.forEach { (p, x) -> assertEquals(p.label, p.amount, x.amount) }
        val spoken = spokenTape(e, o, tape, sole.mapValues { (p, x) -> soleWords(e, x, p) })
        assertTrue(spoken, "Mais: Salário de 5/jan, R$ 3.000,00" in spoken && "Contas do período seguinte até" in spoken)
        // Saldo, compras do cartão e limite do mês nunca trocam de nome.
        assertTrue(sole.keys.none { it.line in setOf(BasisLine.BALANCE, BasisLine.PURCHASES, BasisLine.ALLOWANCE, BasisLine.SPENT_TODAY) })
    }

    @Test fun `as frases da conta servem a quem esta apertado e a quem so teve o salario atrasado`() {
        fun words(b: Book) = engine(b.copy(settings = Settings(organize = true))).let { e -> e.plan()!!.let { it to basisWords(e, it) } }
        val old = Entry(9, EntryKind.CARD_OPENING, 1_200_00, today, cardId = 3)
        val rent = Planned(5, PlannedKind.EXPENSE, "Aluguel", 900_00, LocalDate.of(2027, 1, 10), Repeat.MONTHLY, accountId = 1)
        words(base.copy(accounts = listOf(bank.copy(openingBalance = 990_00)), cards = listOf(card.copy(limit = 0)), planned = listOf(salary, rent, Planned(6, PlannedKind.EXPENSE, "Luz", 90_00, LocalDate.of(2026, 12, 20), Repeat.MONTHLY, accountId = 1)), entries = listOf(old))).let { (plan, text) ->
            assertEquals(PlanRule.STEP_LIMIT, plan.basis.rule)
            assertTrue(text, text.startsWith("O limite deste mês é quanto das compras pode ficar para o próximo salário pagar.") && com.invisia.financeiro.app.ui.money(plan.step) in text); assertFalse(text, "aperto" in text)
        }
        // Só com o dinheiro que já tem: a frase não promete que o salário "fica inteiro", porque aluguel e fatura saem dele.
        words(base.copy(accounts = listOf(bank.copy(openingBalance = 1_800_00)), cards = listOf(card.copy(limit = 0)), planned = listOf(salary, rent, Planned(6, PlannedKind.EXPENSE, "Luz", 90_00, LocalDate.of(2026, 12, 20), Repeat.MONTHLY, accountId = 1)), entries = listOf(old.copy(amount = 630_00)))).let { (plan, text) ->
            assertEquals(PlanRule.MONEY, plan.basis.rule); assertFalse(text, "inteiro" in text); assertTrue(text, text.endsWith("só com o dinheiro que você já tem."))
        }
        assertFalse("fica de fora" in ORGANIZE_WORDS); assertFalse("aperto" in ALLOWANCE_WORDS)
    }

    @Test fun `a fala da inicial diz a palavra que esta na tela`() {
        fun spoken(v: Cents) = engine(base.copy(entries = listOf(Entry(9, EntryKind.EXPENSE, v, today, 1)))).let { headlineOf(it, it.overview()).spoken }
        assertTrue(spoken(55_55), spoken(55_55).startsWith("Por hoje, deu. Acabou o valor de hoje. Amanhã, R$"))
        assertTrue(spoken(60_00), spoken(60_00).startsWith("Você passou do valor de hoje. Passou R$ 4,45 do valor de hoje."))
    }

    @Test fun `texto e fundo do tema tem contraste de pelo menos 4,5`() {
        fun light(c: androidx.compose.ui.graphics.Color) = listOf(c.red to .2126, c.green to .7152, c.blue to .0722).sumOf { (v, w) -> w * if (v <= .04045f) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4) }
        val paper = listOf(0xFFFFFFFF, 0xFFF3F3F3, 0xFFEBEBEB, 0xFFE0E0E0); val night = listOf(0xFF0D0D0D, 0xFF141414, 0xFF1B1B1B, 0xFF262626, 0xFF303030)
        val pairs = paper.flatMap { listOf(0xFF0D0D0D to it, 0xFF5E5E5E to it) } + night.flatMap { listOf(0xFFFFFFFF to it, 0xFFB2B2B2 to it, 0xFFFFC400 to it) } + listOf(0xFF0D0D0D to 0xFFFFC400, 0xFF333333 to 0xFFFFC400)
        pairs.forEach { (a, b) -> val x = light(androidx.compose.ui.graphics.Color(a)); val y = light(androidx.compose.ui.graphics.Color(b)); val r = (maxOf(x, y) + .05) / (minOf(x, y) + .05); assertTrue("%x sobre %x: %.1f".format(a, b, r), r >= 4.5) }
    }

    // ---- parcela que já existia
    /** Fecha dia 15 e vence dia 22: hoje, dia 18, há uma fatura fechada para pagar e outra aberta. */
    private val both = card.copy(closingDay = 15, dueDay = 22, limit = 0)
    private val dec = YearMonth.of(2026, 12); private val jan = YearMonth.of(2027, 1); private val feb = YearMonth.of(2027, 2)
    private fun billed(c: Card, vararg totals: Pair<YearMonth, Cents>) = engine(base.copy(cards = listOf(c), entries = totals.mapIndexed { i, (m, v) -> Entry(50L + i, EntryKind.CARD_OPENING, v, today, cardId = c.id, statement = m) }))
    private fun Engine.plus(e: Entry?) = Engine(book.copy(entries = book.entries + listOfNotNull(e?.copy(id = 90))), today)
    private val sixOfTen = OldPart(100_00, 6, 10)

    @Test fun `parcela antiga, so a fatura aberta informada, comeca na seguinte`() {
        val e = billed(card, jan to 500_00); val old = e.oldEntry(card, sixOfTen)!!
        assertEquals(listOf(7, 10, 400_00L, feb), listOf(old.firstInstallment, old.installments, old.amount, old.statement)); assertTrue(old.outsideDay)
        val after = e.plus(old)
        assertEquals(500_00, after.statement(3, jan).total); assertEquals(100_00, after.statement(3, feb).total); assertEquals(100_00, after.statement(3, YearMonth.of(2027, 5)).total); assertEquals(0, after.statement(3, YearMonth.of(2027, 6)).total)
        assertEquals("Faltam 4 depois desta fatura. Termina em mai/2027.", e.oldWords(card, sixOfTen))
        assertEquals(0, after.overview().spentToday)
    }

    @Test fun `parcela antiga, so a fechada informada, entra na aberta`() {
        val e = billed(both, dec to 500_00); val old = e.oldEntry(both, sixOfTen)!!
        assertEquals(listOf(7, 400_00L, jan), listOf(old.firstInstallment, old.amount, old.statement)); assertEquals(500_00, e.plus(old).statement(3, dec).total)
    }

    @Test fun `parcela antiga, as duas informadas, pula as duas`() {
        val e = billed(both, dec to 500_00, jan to 300_00); val old = e.oldEntry(both, sixOfTen)!!
        assertEquals(listOf(8, 300_00L, feb), listOf(old.firstInstallment, old.amount, old.statement))
        e.plus(old).let { assertEquals(500_00, it.statement(3, dec).total); assertEquals(300_00, it.statement(3, jan).total); assertEquals(100_00, it.statement(3, feb).total) }
        assertEquals("A 7 já está na fatura aberta que você informou. Faltam 3 depois dela. Termina em abr/2027.", e.oldWords(both, sixOfTen))
        assertNull(e.oldEntry(both, OldPart(100_00, 9, 10))); assertEquals("A última já está na fatura aberta que você informou.", e.oldWords(both, OldPart(100_00, 9, 10)))
    }

    @Test fun `parcela antiga, a ultima nao soma nada e a zero comeca na proxima`() {
        val e = billed(card, jan to 500_00)
        assertNull(e.oldEntry(card, OldPart(100_00, 10, 10))); assertEquals("É a última. Já está na fatura.", e.oldWords(card, OldPart(100_00, 10, 10)))
        val zero = e.oldEntry(card, OldPart(100_00, 0, 4))!!
        assertEquals(listOf(1, 400_00L, feb), listOf(zero.firstInstallment, zero.amount, zero.statement)); assertTrue(e.oldWords(card, OldPart(100_00, 0, 4)).endsWith("Termina em mai/2027."))
        assertFalse(OldPart(100_00, 11, 10).ready); assertFalse(OldPart(0, 6, 10).ready); assertFalse(OldPart(100_00, 1, 1).ready)
    }

    @Test fun `parcela antiga em fatura nao informada entra nela`() {
        val e = billed(card); val old = e.oldEntry(card, sixOfTen)!!
        assertEquals(listOf(6, 500_00L, jan), listOf(old.firstInstallment, old.amount, old.statement)); assertTrue(e.oldWords(card, sixOfTen).startsWith("A fatura que vence"))
    }

    private val mar = YearMonth.of(2027, 3); private val apr = YearMonth.of(2027, 4)
    /** Como o painel grava: a compra e os acertos dela, juntos. */
    private fun Engine.withOld(c: Card, part: OldPart) = oldEntry(c, part)!!.let { e -> Engine(book.copy(entries = book.entries + e.copy(id = 90, groupId = 90) + oldMates(c, e).mapIndexed { i, m -> m.copy(id = 91L + i, groupId = 90) }), today) }

    @Test fun `parcela antiga que passa por fatura futura ja informada nao conta duas vezes`() {
        val e = billed(card, jan to 500_00, mar to 300_00); val after = e.withOld(card, sixOfTen)
        assertEquals(500_00, after.statement(3, jan).total); assertEquals(100_00, after.statement(3, feb).total)
        assertEquals("a de março já estava nos 300", 300_00, after.statement(3, mar).total); assertEquals(100_00, after.statement(3, apr).total)
        assertEquals("Faltam 4 depois desta fatura. Termina em mai/2027. A fatura de mar/2027 você já informou: não somo de novo.", e.oldWords(card, sixOfTen))
        assertEquals("o mês não ganha ajuste", 0, after.month(dec).adjustments)
        assertTrue("o acerto não é notícia no Extrato", extractLines(after, dec, MonthView(dec, extract = true)).none { it.entry.groupId == 90L && it.entry.kind == EntryKind.ADJUSTMENT })
        // Sem nada informado no meio, nenhum acerto nasce.
        assertEquals(emptyList<Entry>(), billed(card, jan to 500_00).let { it.oldMates(card, it.oldEntry(card, sixOfTen)!!) })
        // A de março conta para dizer que a fatura foi copiada menor que as parcelas dela.
        assertEquals(350_00, after.oldExcess(card, OldPart(250_00, 6, 10))!!.parts); assertNull(after.oldExcess(card, OldPart(200_00, 6, 10)))
    }

    @Test fun `corrigir parcela antiga leva junto o acerto da fatura ja informada`() {
        val e = billed(card, jan to 500_00, mar to 300_00).withOld(card, sixOfTen); val old = e.book.entries.single { it.id == 90L }
        fun Engine.fix(part: OldPart): Engine {
            val was = book.entries.single { it.id == 90L }; val next = oldEdit(card, was, part)!!
            val fresh = oldMates(card, next, was).mapIndexed { i, m -> m.copy(id = 200L + i, groupId = 90) }
            return Engine(book.copy(entries = book.entries.mapNotNull { x -> if (x.id == 90L) next else if (x.groupId == 90L) follow(was, next, x) else x } + fresh), today)
        }
        fun totals(x: Engine) = listOf(jan, feb, mar, apr).map { x.statement(3, it).total }
        assertEquals(listOf(500_00L, 120_00L, 300_00L, 120_00L), totals(e.fix(OldPart(120_00, 6, 10))))
        // Passou a 0: ainda não começou. As faturas andam, o que foi informado fica.
        assertEquals(listOf(500_00L, 100_00L, 300_00L, 100_00L), totals(e.fix(OldPart(100_00, 0, 10))))
        // Acabava em fevereiro e na verdade vai até abril: março entra agora, já com o acerto.
        val short = billed(card, jan to 500_00, mar to 300_00).withOld(card, OldPart(100_00, 9, 10)); assertEquals(1, short.book.entries.count { it.groupId == 90L })
        assertEquals(listOf(500_00L, 100_00L, 300_00L, 100_00L), totals(short.fix(OldPart(100_00, 9, 12))))
        assertEquals(listOf(500_00L, 100_00L, 300_00L, 0L), totals(short.fix(OldPart(100_00, 9, 12)).fix(OldPart(100_00, 9, 10))))
        // Fatura informada depois da compra já conta com ela: corrigir não cria acerto.
        val later = Engine(e.book.copy(entries = e.book.entries + Entry(70, EntryKind.CARD_OPENING, 40_00, today, cardId = 3, statement = apr)), today)
        assertEquals(emptyList<Entry>(), later.oldMates(card, later.oldEdit(card, old, OldPart(120_00, 6, 10))!!, old))
        // Trocar só a data no painel de lançamento não muda a fatura dela.
        val form = Draft(editing = old).toForm(e).copy(date = today.minusDays(3)); assertEquals(feb, form.toEntry(e).statement)
    }

    @Test fun `extrato separa as compras de antes`() {
        val e = billed(card, jan to 500_00).withOld(card, sixOfTen.copy(name = "Celular")); fun old(m: YearMonth) = extractLines(e, m, MonthView(m, extract = true)).filter { it.entry.isOldPart }.map { Triple(it.entry.description, it.number, it.amount) }
        // A 7 de 10 está na fatura que vence em fevereiro: é lá que ela aparece, e não em dezembro, quando foi contada.
        assertEquals(emptyList<Any>(), old(dec)); assertEquals(emptyList<Any>(), old(jan)); assertEquals(listOf(Triple("Celular", 7, 100_00L)), old(feb)); assertEquals(listOf(Triple("Celular", 10, 100_00L)), old(YearMonth.of(2027, 5))); assertEquals(emptyList<Any>(), old(YearMonth.of(2027, 6)))
        assertEquals(listOf(0L, 100_00L), listOf(dec, feb).map { e.monthLines(it).spent }); assertEquals("a compra nova continua no mês dela", 30_00, e.with(listOf(Entry(0, EntryKind.CARD_PURCHASE, 90_00, today, cardId = 3, installments = 3))).monthLines(dec).spent)
        assertEquals("Netflix".let { initials(it) to initials(it, 2) }, "N" to "Ne"); assertEquals("iF", initials("iFood", 2)); assertEquals("Ma", initials("max", 2)); assertEquals("?", initials(" "))
    }

    @Test fun `parcelas somando mais que a fatura avisam`() {
        val e = billed(card, jan to 150_00).let { it.plus(it.oldEntry(card, sixOfTen)) }
        assertNull(e.oldExcess(card)); assertNull(e.oldExcess(card, OldPart(50_00, 2, 3)))
        e.oldExcess(card, OldPart(60_00, 2, 3))!!.let { assertEquals(160_00, it.parts); assertEquals(150_00, it.total) }
        assertNull(e.oldExcess(card, OldPart(60_00, 0, 3))) // Ainda não começou: não está nesta fatura.
        val two = billed(both, dec to 500_00, jan to 80_00); assertEquals(80_00, two.oldExcess(both, sixOfTen)!!.total); assertNull(two.oldExcess(both, OldPart(100_00, 10, 10)))
    }

    @Test fun `corrigir parcela antiga nao move os meses que ja passaram`() {
        val e = billed(card, jan to 500_00).let { it.plus(it.oldEntry(card, sixOfTen)) }; val old = e.book.entries.last()
        assertEquals(sixOfTen.copy(name = "Compra parcelada"), e.oldPart(card, old)); assertEquals(old, e.oldEdit(card, old, e.oldPart(card, old)))
        e.oldEdit(card, old, OldPart(120_00, 7, 10, "Celular"))!!.let { assertEquals(listOf(8, 360_00L, feb, "Celular"), listOf(it.firstInstallment, it.amount, it.statement, it.description)) }
        // Dois meses depois, a mesma compra se lê com a fatura da vez.
        val later = Engine(e.book, today.plusMonths(2)); assertEquals(8, later.oldPart(card, old).at); assertEquals(old, later.oldEdit(card, old, later.oldPart(card, old)))
        assertNull(e.oldEdit(card, old, OldPart(100_00, 10, 10)))
    }

    // ---- assinaturas
    private val tv = Category(9, "Assinaturas", "")
    private fun Engine.after(c: Change): Engine {
        val id = (book.planned.maxOfOrNull { it.id } ?: 0) + 1
        return Engine(book.copy(planned = book.planned + c.planned.map { it.copy(id = id) }, entries = book.entries + c.add.mapIndexed { i, e -> e.copy(id = 300L + i, plannedId = if (e.plannedId == 0L) id else e.plannedId) }), today)
    }

    @Test fun `busca acha a assinatura pelo apelido`() {
        for ((q, name) in listOf("netf" to "Netflix", "disney plus" to "Disney+", "globo" to "Globoplay", "gemini" to "Gemini", "claude" to "Claude", "gpt" to "ChatGPT", "openai" to "ChatGPT", "gmail" to "Google One", "drive" to "Google One", "hbo" to "HBO Max", "max" to "HBO Max", "gympass" to "Wellhub", "melimais" to "Meli+", "meli mais" to "Meli+", "chat gpt" to "ChatGPT", "música" to "Spotify", "YOU TUBE" to "YouTube Premium", "smartfit" to "Smart Fit", "ps plus" to "PlayStation Plus"))
            assertTrue("$q não achou $name: ${findServices(q).map { it.name }}", findServices(q).any { it.name == name })
        assertEquals(services.size, findServices("  ").size); assertEquals(emptyList<Service>(), findServices("padaria")); assertEquals(services.size, services.map { it.name }.toSet().size)
        assertEquals("Netflix", serviceOf("netflix 4K")?.name); assertEquals("YouTube Music", serviceOf("Youtube music")?.name); assertEquals("Prime Video", serviceOf("Amazon Prime Video")?.name); assertEquals("Amazon Prime", serviceOf("Amazon Prime")?.name)
        assertNull(serviceOf("Academia")); assertNull(serviceOf("Max Titanium")); assertEquals("HBO Max", serviceOf("Max")?.name); assertNull(serviceOf("")); assertNull(serviceOf("Internet"))
    }

    @Test fun `assinei hoje grava a mensal e a cobranca, sem pesar no dia nem contar duas vezes`() {
        val e = engine(base.copy(categories = listOf(tv))); val source = e.subscriptionSource()!!; assertEquals(Source(cardId = 3), source)
        val (words, change) = e.subscribe("Netflix", 44_90, source, Repeat.MONTHLY, today, true)
        assertEquals("Netflix salva: R$ 44,90, todo mês. A de hoje cai na fatura de 10/jan.", words)
        assertEquals(listOf(0L, today, 3L, EntryKind.CARD_PURCHASE, 9L), change.add.single().let { listOf(it.plannedId, it.plannedDate, it.cardId, it.kind, it.categoryId) })
        val after = e.after(change); assertEquals(LocalDate.of(2027, 1, 18), after.subscriptions().single().next.date); assertEquals(44_90, after.statement(3, jan).total); assertEquals(0, after.overview().weighedToday)
        // Quem espera a cobrança de hoje e quem já a teve acabam com o mesmo dinheiro.
        val waiting = e.after(e.subscribe("Netflix", 44_90, source, Repeat.MONTHLY, today, false).second)
        assertEquals(waiting.overview().remainingToday, after.overview().remainingToday); assertEquals(today, waiting.subscriptions().single().next.date)
        // Na conta, a cobrança de hoje sai do saldo.
        val paid = e.after(e.subscribe("Spotify", 21_90, Source(accountId = 1), Repeat.MONTHLY, today, true).second); assertEquals(978_10, paid.balance(1)); assertEquals(0, paid.overview().weighedToday)
        assertEquals("Canva salva: R$ 300,00, todo ano. A próxima é em 28/dez e cai na fatura de 10/jan.", e.subscribe("Canva", 300_00, source, Repeat.YEARLY, LocalDate.of(2026, 12, 28), false).first)
        assertEquals("Canva salva: R$ 30,00, todo mês. A próxima é em 28/dez.", e.subscribe("Canva", 30_00, Source(accountId = 1), Repeat.MONTHLY, LocalDate.of(2026, 12, 28), false).first)
    }

    @Test fun `assinatura ja anotada como previsto aparece uma vez so`() {
        fun bill(id: Long, name: String, category: Long? = null, repeat: Repeat = Repeat.MONTHLY, until: LocalDate? = null) = Planned(id, PlannedKind.EXPENSE, name, 40_00, LocalDate.of(2026, 12, 28), repeat, until, accountId = 1, categoryId = category)
        val e = engine(base.copy(categories = listOf(tv), planned = listOf(salary, bill(5, "NETFLIX família"), bill(6, "Aluguel"), bill(7, "Clube do livro", 9), bill(8, "Spotify", repeat = Repeat.NONE), bill(9, "Deezer").copy(archived = true), bill(10, "Canva", repeat = Repeat.YEARLY))))
        assertEquals(listOf(5L, 7L, 10L), e.subscriptions().map { it.planned.id }.sorted()); assertEquals("Netflix", e.subscriptions().first { it.planned.id == 5L }.service?.name)
        assertEquals("fica só em um lugar", listOf(6L), e.book.fixed.map { it.id })
        assertEquals(LocalDate.of(2027, 1, 10), e.billedOn(3, LocalDate.of(2027, 1, 2))); assertEquals(LocalDate.of(2027, 2, 10), e.billedOn(3, LocalDate.of(2027, 1, 3))); assertNull(e.billedOn(null, today))
    }

    @Test fun `conta com fim termina sozinha`() {
        val bill = engine().fixedBill("Empréstimo", 300_00, LocalDate.of(2027, 1, 5), 3)
        assertEquals(LocalDate.of(2027, 3, 5), bill.until); assertEquals(3, billsLeft(bill, bill.date)); assertEquals(1, billsLeft(bill, LocalDate.of(2027, 3, 5)))
        val e = engine(base.copy(planned = listOf(bill.copy(id = 7)))); assertEquals(3, e.occurrences(today.plusDays(400)).size)
        assertNull(engine().fixedBill("Aluguel", 1_00, today, null).until)
    }

    @Test fun `desfazer do cadastro volta o que havia e guarda o novo`() {
        val change = Change(accounts = listOf(bank.copy(name = "Outro")), cards = listOf(card.copy(closingDay = 28, dueDay = 5)))
        val back = change.back(base.copy(cards = listOf(card.copy(checkedMonth = jan))), Change(accounts = listOf(safe.copy(id = 9))))
        assertEquals("Banco", back.accounts[0].name); assertTrue(back.accounts[1].archived); assertEquals(3 to 10, back.cards[0].let { it.closingDay to it.dueDay })
        assertEquals(dec, back.cards[0].checkedMonth) // Gravar soma o mês de volta.
    }

    @Test fun `entrada nunca vira salario sozinha`() {
        val cats = listOf(Category(1, "Mercado", ""), Category(2, "Salário", "", income = true))
        val e = engine(base.copy(categories = cats, entries = listOf(Entry(9, EntryKind.INCOME, 10_00, today, 1, categoryId = 2), Entry(10, EntryKind.EXPENSE, 10_00, today, 1, categoryId = 1))))
        for (v in listOf(Verb.GOT, Verb.SPENT)) assertNull(Draft(v, 50_00).toForm(e).toEntry(e).categoryId)
        assertNull(Draft(template = e.book.entries[1].copy(id = 0)).toForm(e).toEntry(e).categoryId)
        assertEquals(1L, Draft(editing = e.book.entries[1]).toForm(e).toEntry(e).categoryId)
    }

    @Test fun `do painel ao lancamento`() {
        val e = engine(); fun entry(f: EntryForm) = f.toEntry(e)
        val f = EntryForm(amount = 100_00, source = Source(cardId = 3), date = today, installments = 3, amountIsInstallment = true)
        assertEquals(Triple(EntryKind.CARD_PURCHASE, 300_00L, 3), entry(f).let { Triple(it.kind, it.amount, it.installments) })
        assertEquals(EntryKind.EXPENSE, entry(f.copy(source = Source(accountId = 1), installments = 1)).kind)
        assertEquals(EntryKind.CARD_REFUND, entry(f.copy(verb = Verb.GOT, refund = true)).kind)
        val move = Draft(Verb.MOVED, 50_00, Source(accountId = 1)).toForm(e); assertEquals(2L, move.to?.accountId); assertNull(entry(move).problem())
        val paid = entry(move.copy(to = Destination(statement = e.openStatement(3)))); assertEquals(EntryKind.STATEMENT_PAYMENT, paid.kind); assertNull(paid.problem())
    }

    @Test fun `editar e salvar sem mexer devolve o mesmo lancamento`() {
        val old = Entry(9, EntryKind.CARD_PURCHASE, 1_500_00, today, cardId = 3, categoryId = null, description = "Curso", installments = 10, firstInstallment = 5, statement = YearMonth.of(2027, 1), outsideDay = true)
        val e = engine(base.copy(entries = listOf(old))); assertEquals(old, Draft(editing = old).toForm(e).toEntry(e))
    }

    @Test fun `devolucao desconta no total do filtro`() {
        val e = engine(base.copy(entries = listOf(Entry(9, EntryKind.EXPENSE, 139_70, today, 1), Entry(10, EntryKind.ACCOUNT_REFUND, 32_00, today, 1), Entry(11, EntryKind.INCOME, 5_00, today, 1))))
        val month = YearMonth.from(today); fun total(t: ExtractType) = extractTotal(extractLines(e, month, MonthView(month, extract = true, type = t)))
        assertEquals(107_70L, total(ExtractType.SPENDING)); assertEquals(5_00L, total(ExtractType.INCOME)); assertNull(total(ExtractType.ALL))
    }

    @Test fun `faturas da mesma conta somam no aviso e salario atrasado pergunta`() {
        val start = today.minusDays(20); val cards = listOf(3L, 5L).map { Card(it, null, "C$it", 0, 10, 20, 1) }
        val buys = cards.map { Entry(it.id + 10, EntryKind.CARD_PURCHASE, 600_00, start, cardId = it.id) }
        val late = salary.copy(date = LocalDate.of(2026, 12, 15))
        val e = engine(base.copy(accounts = listOf(bank.copy(openedOn = start), safe), cards = cards, entries = buys, planned = listOf(late)))
        val texts = warningsOf(e, e.overview(), emptyMap(), actions, Nav()).map { it.text }
        assertTrue("$texts", texts.any { "As 2 faturas de R$ 1.200,00" in it && "Faltam R$ 200,00" in it }); assertTrue("$texts", texts.any { "Salário era para 15/dez" in it })
    }

    @Test fun `a conta do dia explica por que ha dois totais para a mesma data`() {
        val day = LocalDate.of(2027, 1, 6)
        val conta = Account(1, null, "Itaú", AccountKind.EVERYDAY, 3_360_70, day); val cartao = Card(2, null, "Itaú", 0, 20, 27, 1)
        val pay = Planned(3, PlannedKind.INCOME, "Salário", 3_200_00, LocalDate.of(2027, 2, 5), Repeat.MONTHLY, accountId = 1)
        val e = Engine(Book(accounts = listOf(conta), cards = listOf(cartao), planned = listOf(pay), entries = listOf(Entry(4, EntryKind.CARD_PURCHASE, 330_00, day, cardId = 2, statementShift = 1)), settings = Settings(organize = true)), day)
        val o = e.overview(); val plan = o.plan!!
        assertEquals(o.leftoverDate, plan.until); assertEquals(3_360_70, o.leftover); assertEquals(3_030_70, plan.slack)
        assertEquals(" Desse dinheiro, R$ 330,00 já são do cartão, que vence depois. Tirando isso, ficam R$ 3.030,70 livres.", boughtWords(o, plan).replace('\u00A0', ' '))
        assertEquals("", boughtWords(o.copy(leftoverDate = plan.until.plusDays(6)), plan))
    }
}
