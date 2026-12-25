package com.invisia.financeiro.engine

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

/** Furos achados pelas pessoas simuladas. */
class PersonasTest {
    private val b = BookBuilder().apply { level = true }
    private fun put(list: List<Entry>) { b.entries += list.mapIndexed { i, e -> e.copy(id = 900L + b.entries.size + i) } }

    /** 3.000 na conta, 2 dias para o salário de 1.200, e 31 dias depois dele. */
    private fun vespera(): Account = b.account(3_000_00).also { b.plan(PlannedKind.INCOME, 1_200_00, "12-20", it, repeat = Repeat.MONTHLY) }

    @Test fun `o dia nao libera o que o periodo seguinte vai precisar`() {
        vespera(); val o = b.at("12-18").overview()
        assertEquals(4_200_00L / 33, o.dayBudget); assertEquals(d("2027-01-20"), o.levelUntil); assertEquals(o.dayBudget, o.basis.parts.total / o.basis.days)
        b.level = false; val plain = b.at("12-18").overview(); assertEquals(1_500_00, plain.dayBudget); assertNull(plain.levelUntil)
    }

    @Test fun `periodo seguinte mais folgado nao muda o dia`() {
        val c = b.account(100_00); b.plan(PlannedKind.INCOME, 3_000_00, "12-28", c, repeat = Repeat.MONTHLY)
        val o = b.at("12-18").overview(); assertEquals(10_00, o.dayBudget); assertNull(o.levelUntil)
    }

    @Test fun `credito que vence no periodo seguinte pesa hoje`() {
        val c = vespera(); val k = b.card(5, 12, c); val before = b.at("12-18").overview().remainingToday
        b.buy(100_00, "12-18", k); val o = b.at("12-18").overview()
        assertEquals(before - 100_00, o.remainingToday); assertEquals(100_00, o.weighedToday); assertEquals(0, o.laterToday)
    }

    @Test fun `gastar sempre o que o app libera no credito nunca deixa faltar`() {
        val c = vespera(); val k = b.card(5, 12, c); var day = d("12-18")
        repeat(33) { val v = b.at(day.toString()).overview().remainingToday; if (v > 0) b.buy(v, day.toString(), k); day = day.plusDays(1) }
        val end = b.at("2027-01-19").overview(); assertNull(end.shortfall); assertTrue("${end.free}", end.free >= 0)
    }

    @Test fun `amanha usa a mesma regra de hoje`() {
        vespera(); b.spend(b.at("12-18").overview().dayBudget, "12-18", b.accounts[0])
        val tomorrow = b.at("12-18").overview().tomorrow; assertEquals(b.at("12-19").overview().dayBudget, tomorrow)
    }

    @Test fun `avisa quando falta so no periodo seguinte`() {
        val c = b.account(1_000_00); b.plan(PlannedKind.INCOME, 1_500_00, "2027-01-05", c, repeat = Repeat.MONTHLY); b.plan(PlannedKind.EXPENSE, 3_000_00, "2027-01-06", c)
        val o = b.at("12-18").overview(); assertEquals(0, o.dayBudget); assertNull(o.shortfall); assertEquals(Shortfall(d("2027-01-06"), 500_00), o.laterShortfall)
    }

    @Test fun `credito do cartao cobre o previsto no mesmo cartao`() {
        val c = b.account(10_000_00); val k = b.card(27, 5, c); b.entry(EntryKind.CARD_REFUND, 3_000_00, "12-18") { copy(cardId = k.id) }
        b.plan(PlannedKind.EXPENSE, 1_000_00, "12-20", card = k); assertEquals(10_000_00, b.at("12-18").overview().leftover)
    }

    @Test fun `previsto de outra origem so e sugerido pelo nome inteiro`() {
        val c = b.account(0); val k = b.card(27, 5, c); b.plan(PlannedKind.EXPENSE, 30_00, "12-19", card = k); b.planned[0] = b.planned[0].copy(name = "Luz", categoryId = 3)
        val e = b.at("12-18"); fun x(text: String, v: Cents = 30_00) = Entry(0, EntryKind.EXPENSE, v, d("12-18"), c.id, description = text)
        assertNull(e.likelyPlanned(x("cinema"))); assertNull(e.likelyPlanned(x("Presente da Luzia"))); assertNotNull(e.likelyPlanned(x("conta de luz")))
        b.planned[0] = b.planned[0].copy(cardId = null, accountId = c.id, amount = 10_00); val f = b.at("12-18")
        assertNull(f.likelyPlanned(x("padaria", 6_97).copy(categoryId = 3))); assertNotNull(f.likelyPlanned(x("padaria", 8_00).copy(categoryId = 3)))
    }

    @Test fun `fatura fechada aparece ao conferir a conta que paga`() {
        val c = b.account(1_000_00); val o = b.account(0); val k = b.card(5, 20, c); b.buy(262_79, "12-01", k)
        assertEquals(listOf(262_79L), b.at("12-18").unpaidFrom(c.id).map { it.outstanding }); assertTrue(b.at("12-18").unpaidFrom(o.id).isEmpty())
    }

    @Test fun `tudo que e do dia da conferencia pode ja estar no saldo ou na fatura`() {
        val c = b.account(100_00); val o = b.account(0); val k = b.card(27, 5, c); b.accounts[0] = c.copy(checkedOn = d("12-18")); b.cards[0] = k.copy(checkedOn = d("12-18"), checkedMonth = YearMonth.of(2026, 12))
        val list = listOf(
            Entry(0, EntryKind.INCOME, 10_00, d("12-18"), c.id), Entry(0, EntryKind.TRANSFER, 20_00, d("12-18"), c.id, toAccountId = o.id),
            Entry(0, EntryKind.CARD_PURCHASE, 60_00, d("12-18"), cardId = k.id, installments = 2), Entry(0, EntryKind.STATEMENT_PAYMENT, 5_00, d("12-18"), c.id, k.id, statement = YearMonth.of(2026, 11)),
        )
        list.forEach { x -> val e = b.at("12-18"); assertTrue("$x", e.mayBeInBalance(x)); put(e.alreadyInBalance(x)) }
        val e = b.at("12-18"); assertEquals(100_00, e.balance(c.id)); assertEquals(20_00, e.balance(o.id))
        assertEquals(listOf(0L, 30_00L), listOf(YearMonth.of(2026, 12), YearMonth.of(2027, 1)).map { e.statement(k.id, it).total })
    }

    @Test fun `conferir uma fatura nao vale para a seguinte`() {
        val c = b.account(0); val k = b.card(25, 5, c); b.cards[0] = k.copy(checkedOn = d("12-27"), checkedMonth = YearMonth.of(2026, 12))
        fun buy(day: String) = Entry(0, EntryKind.CARD_PURCHASE, 35_40, d(day), cardId = k.id)
        assertNull(b.at("12-28").question(buy("12-26"))); assertTrue(b.at("12-28").question(buy("12-20")) is Question.AlreadyInStatement)
    }

    @Test fun `lembrar o gasto depois do acerto zera o ajuste do mes`() {
        val c = b.account(100_00); b.accounts[0] = c.copy(checkedOn = d("12-17")); b.entry(EntryKind.ADJUSTMENT, -27_80, "12-17") { copy(accountId = c.id) }
        val x = Entry(0, EntryKind.EXPENSE, 27_80, d("12-16"), c.id); val e = b.at("12-18"); put(e.answer(x, e.question(x)!!, true).map { it.copy(groupId = 5) })
        assertEquals(0, b.at("12-18").month(YearMonth.of(2026, 12)).adjustments)
    }

    @Test fun `fechar o cartao segue o cartao mais usado`() {
        val c = b.account(1_000_00); b.card(20, 28, c); val k = b.card(25, 5, c); repeat(3) { b.buy(10_00, "12-1$it", k) }
        b.cut = DayCut.STATEMENT_CLOSING; b.level = false; val e = b.at("12-18"); assertEquals(d("12-25"), e.overview().cutoff); assertEquals(k.id, e.mainCard()?.id)
    }

    @Test fun `amanha ja sabe da fatura que entra amanha`() {
        val c = b.account(1_000_00); b.level = false; val k = b.card(19, 2, c); b.plan(PlannedKind.INCOME, 100_00, "12-28", c, repeat = Repeat.MONTHLY)
        b.entry(EntryKind.CARD_OPENING, 900_00, "12-18") { copy(cardId = k.id, statement = YearMonth.of(2027, 1)) }
        assertEquals(b.at("12-19").overview().dayBudget, b.at("12-18").overview().tomorrow)
    }

    @Test fun `amanha conta o salario que cai hoje`() {
        val c = b.account(10_00); b.plan(PlannedKind.INCOME, 3_100_00, "12-18", c, repeat = Repeat.MONTHLY); assertTrue(b.at("12-18").overview().tomorrow > 90_00)
    }

    @Test fun `entrou e saiu da conta fecham com o saldo`() {
        val c = b.account(100_00, opened = "12-01"); val o = b.account(0); b.spend(30_00, "12-02", c); b.receive(50_00, "12-03", c); b.move(20_00, "12-04", c, o); b.spend(5_00, "12-20", c)
        assertEquals(AccountFlow(100_00, 50_00, 50_00, 100_00), b.at("12-18").flowOf(c.id, d("12-01"), d("12-18")))
    }

    @Test fun `credito de uma fatura futura nao tira nada do dia, o da fatura aberta tira a cada compra`() {
        val c = b.account(330_00); b.level = true; val k = b.card(25, 5, c); val far = b.card(17, 10, c); b.plan(PlannedKind.INCOME, 5_000_00, "12-29", c, repeat = Repeat.MONTHLY)
        b.buy(46_70, "12-18", far); assertEquals(30_00, b.at("12-18").overview().dayBudget)
        b.buy(10_00, "12-18", k); val one = b.at("12-18").overview().remainingToday; b.buy(10_00, "12-18", k); assertTrue(b.at("12-18").overview().remainingToday < one)
    }

    @Test fun `avisa no mes em que as parcelas nao cabem na folga`() {
        val c = b.account(5_000_00); val k = b.card(25, 5, c); b.plan(PlannedKind.INCOME, 3_000_00, "12-28", c, repeat = Repeat.MONTHLY); b.plan(PlannedKind.EXPENSE, 2_500_00, "12-20", c, repeat = Repeat.MONTHLY)
        fun tv(v: Cents) = Entry(0, EntryKind.CARD_PURCHASE, v, d("12-18"), cardId = k.id, installments = 10)
        assertNull(b.at("12-18").tightInstallments(tv(4_000_00))); assertEquals(YearMonth.of(2027, 1), b.at("12-18").tightInstallments(tv(6_000_00)))
        b.buy(3_000_00, "12-18", k, n = 10); assertEquals(YearMonth.of(2027, 1), b.at("12-18").tightInstallments(tv(4_000_00)))
    }

    @Test fun `compra parecida com previsto mas de outra categoria nao pergunta`() {
        val c = b.account(0); val k = b.card(27, 5, c); b.plan(PlannedKind.EXPENSE, 27_90, "12-19", card = k); b.planned[0] = b.planned[0].copy(name = "Streaming", categoryId = 3)
        val x = Entry(0, EntryKind.CARD_PURCHASE, 27_80, d("12-18"), cardId = k.id, categoryId = 4)
        assertNull(b.at("12-18").likelyPlanned(x)); assertNotNull(b.at("12-18").likelyPlanned(x.copy(categoryId = 3))); assertNotNull(b.at("12-18").likelyPlanned(x.copy(categoryId = null)))
    }

    @Test fun `previsto trazido de volta comeca na proxima data sem atrasados`() {
        val c = b.account(0); b.plan(PlannedKind.EXPENSE, 900_00, "09-05", c, repeat = Repeat.MONTHLY); b.planned[0] = b.planned[0].copy(archived = true)
        val p = b.at("12-18").fromNow(b.planned[0])!!; assertEquals(d("01-05").plusYears(1), p.date); assertFalse(p.archived)
        b.planned[0] = b.planned[0].copy(repeat = Repeat.NONE); assertNull(b.at("12-18").fromNow(b.planned[0]))
    }

    @Test fun `D44 acha o resto previsto que nasceu de um recebimento`() {
        val c = b.account(0); b.plan(PlannedKind.INCOME, 3_000_00, "12-18", c, repeat = Repeat.MONTHLY); val p = b.planned[0]
        b.plan(PlannedKind.INCOME, 400_00, "12-25", c); b.planned[1] = b.planned[1].copy(name = "${p.name} (resto)")
        val got = Entry(9, EntryKind.INCOME, 2_600_00, d("12-18"), c.id, plannedId = p.id, plannedDate = d("12-18"))
        assertEquals(b.planned[1].id, b.at("12-18").restOf(got)?.id); assertNull(b.at("12-18").restOf(got.copy(plannedId = null)))
        b.entries += got.copy(id = 10, amount = 400_00, plannedId = b.planned[1].id, plannedDate = d("12-25")); assertNull(b.at("12-18").restOf(got))
    }
}
