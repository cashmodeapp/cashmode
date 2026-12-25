package com.invisia.financeiro.app

import com.invisia.financeiro.app.ui.*
import com.invisia.financeiro.engine.*
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

/** Quem depende do cartão vê um valor que a conta não aguenta: a tela inicial e o painel de lançar avisam antes. */
class FaltaNaContaTest {
    private val first = LocalDate.of(2026, 12, 23)
    private val dec = YearMonth.of(2026, 12)
    private val itau = Account(1, null, "Itaú", AccountKind.EVERYDAY, 500_00, first)
    private val card = Card(3, null, "Itaú", 0, 16, 23, 1)
    private val salary = Planned(4, PlannedKind.INCOME, "Salário", 2_100_00, LocalDate.of(2026, 12, 31), Repeat.MONTHLY, accountId = 1)
    private val start = Book(
        accounts = listOf(itau), cards = listOf(card), planned = listOf(salary), settings = Settings(organize = true),
        entries = listOf(
            Entry(10, EntryKind.CARD_OPENING, 350_00, first, cardId = 3, statement = dec), Entry(11, EntryKind.CARD_OPENING, 80_00, first, cardId = 3, statement = dec.plusMonths(1)),
            Entry(12, EntryKind.EXPENSE, 25_00, first, 1, description = "Lanche"),
        ),
    )
    private fun debit(value: Cents, day: LocalDate, account: Long = 1) = Entry(0, EntryKind.EXPENSE, value, day, account)
    private fun Engine.home() = headlineOf(this, overview())

    /** O uso que achou a falha: gastar no débito, todo dia, o número amarelo inteiro. */
    @Test fun `gastar o numero inteiro no debito avisa na inicial todo dia e antes de faltar`() {
        var book = start; var id = 20L
        val seen = (0L..3L).map { n ->
            val day = first.plusDays(n); val e = Engine(book, day); val value = maxOf(0, e.overview().remainingToday)
            val home = e.home(); val lack = lackOf(e, debit(maxOf(value, 1_00), day))
            if (value > 0) book = book.copy(entries = book.entries + debit(value, day).copy(id = id++))
            Triple(home.big, home.label, lack)
        }
        assertEquals("35,96" to "pra gastar hoje,\nsó no cartão", seen[0].let { it.first to it.second })
        assertEquals("60,96" to "pra gastar hoje,\nsó R$ 12,72 na conta", seen[1].let { it.first to it.second })
        assertEquals("60,97" to "pra gastar hoje,\nsó R$ 4,68 na conta", seen[2].let { it.first to it.second })
        // Nos dois primeiros dias ainda não falta nada: a frase é calma. No terceiro, faltaria, e o alerta diz quanto e quando.
        assertEquals("Hoje não cabe mais gasto na conta. Melhor no cartão." to false, seen[0].third!!.let { it.text to it.falls })
        assertEquals("Na conta só cabem R$ 12,72 hoje. O resto, melhor no cartão." to false, seen[1].third!!.let { it.text to it.falls })
        assertEquals("Hoje vão faltar R$ 32,89 para o que já está marcado." to true, seen[2].third!!.let { it.text to it.falls })
        assertTrue(seen[3].third!!.falls)
        // Com a fatura já paga, a falta é na própria conta, hoje.
        val paid = book.copy(entries = book.entries.filter { it.date < first.plusDays(2) } + Entry(40, EntryKind.STATEMENT_PAYMENT, 350_00, first, 1, cardId = 3, statement = dec))
        assertEquals("Itaú fica R$ 32,89 no negativo hoje.", lackOf(Engine(paid, first.plusDays(2)), debit(60_97, first.plusDays(2)))!!.text)
        assertNull("no crédito não sai da conta", lackOf(Engine(start, first), Entry(0, EntryKind.CARD_PURCHASE, 60_00, first, cardId = 3)))
    }

    @Test fun `o que cabe na conta nao tem aviso`() {
        val day = first.plusDays(1); val e = Engine(start, day); val fits = e.plan()!!.cashToday!!
        assertEquals(17_85, fits); assertNull(lackOf(e, debit(fits, day))); assertFalse(lackOf(e, debit(fits + 1, day))!!.falls)
        // Quem não depende do cartão continua com a frase de sempre, mesmo gastando acima do dia, enquanto a conta aguenta.
        val calm = Engine(start.copy(cards = emptyList(), entries = emptyList()), first)
        assertEquals("pra gastar hoje", calm.home().label); assertNull(lackOf(calm, debit(400_00, first))); assertTrue(lackOf(calm, debit(600_00, first))!!.falls)
        assertNull("saldo não informado", lackOf(Engine(calm.book.copy(accounts = listOf(itau.copy(openingBalance = 0, balancePending = true))), first), debit(25_00, first)))
    }

    @Test fun `pagar fatura por conta sem saldo avisa, e pela conta que tem, nao`() {
        val low = Account(2, null, "Nubank", AccountKind.EVERYDAY, 40_00, first)
        val e = Engine(start.copy(accounts = listOf(itau, low)), first); fun pay(from: Long) = Entry(0, EntryKind.STATEMENT_PAYMENT, 350_00, first, from, cardId = 3, statement = dec)
        assertNull(lackOf(e, pay(1))); assertEquals("Nubank fica R$ 310,00 no negativo hoje.", lackOf(e, pay(2))!!.text)
    }

    @Test fun `corrigir um gasto nao conta o antigo duas vezes`() {
        val e = Engine(start.copy(cards = emptyList(), entries = listOf(Entry(12, EntryKind.EXPENSE, 300_00, first, 1))), first); val old = e.book.entries.single()
        assertNull(lackOf(e, old)); assertNull(lackOf(e, old.copy(amount = 450_00))); assertTrue(lackOf(e, old.copy(amount = 550_00))!!.falls)
    }

    /**
     * Alarme falso, conferido por uma conta à parte: paga dia a dia tudo que está marcado até a véspera do salário, sem usar a resposta do motor.
     * O alerta só pode aparecer se algum dia fica abaixo de zero, e tem de aparecer sempre que o gasto cria a falta.
     */
    @Test fun `o alerta so aparece quando falta de verdade`() {
        var alarms = 0; var quiet = 0
        for (seed in 1..20_000) {
            val r = Random(seed); val today = first.plusDays(r.nextLong(0, 300))
            fun near(a: Long, b: Long) = today.plusDays(r.nextLong(a, b + 1))
            fun money(max: Int) = r.nextLong(1, max * 100L)
            val accounts = listOf(itau.copy(openingBalance = money(3000), openedOn = today.minusDays(40))) + if (r.nextInt(3) == 0) listOf(Account(2, null, "Outra", AccountKind.EVERYDAY, money(800), today.minusDays(40))) else emptyList()
            fun account() = accounts.random(r).id
            val pay = near(2, 28)
            val planned = listOf(salary.copy(date = pay)) + List(r.nextInt(0, 4)) { Planned(5L + it, PlannedKind.EXPENSE, "Conta $it", money(500), near(1, 28), accountId = account()) }
            val cards = if (r.nextInt(4) == 0) emptyList() else listOf(card.copy(closingDay = r.nextInt(1, 28), dueDay = r.nextInt(1, 28)))
            val entries = cards.flatMap { c -> List(r.nextInt(0, 4)) { Entry(20L + it, EntryKind.CARD_PURCHASE, money(400), near(-25, 0), cardId = c.id) } } + List(r.nextInt(0, 3)) { Entry(30L + it, EntryKind.EXPENSE, money(200), near(-20, 0), account()) }
            val e = Engine(Book(accounts = accounts, cards = cards, planned = planned, entries = entries, settings = Settings(organize = r.nextInt(4) > 0)), today)
            val from = account(); val value = money(1200); val lack = lackOf(e, debit(value, today, from))
            /** O pior saldo, somando as contas, de hoje até a véspera do salário. */
            fun worst(spent: Cents): Cents {
                val now = accounts.sumOf { a -> a.openingBalance - entries.filter { it.accountId == a.id }.sumOf { it.amount } } - spent
                val bills = planned.filter { it.kind == PlannedKind.EXPENSE }.map { it.date to it.amount } + cards.flatMap { e.statements(it.id) }.filter { it.outstanding > 0 }.map { maxOf(it.due, today) to it.outstanding }
                return generateSequence(today) { it.plusDays(1) }.takeWhile { it < pay }.minOf { d -> now - bills.filter { it.first <= d }.sumOf { it.second } }
            }
            val own = accounts.first { it.id == from }.openingBalance - entries.filter { it.accountId == from }.sumOf { it.amount } - value
            val real = own < 0 || worst(value) < 0
            if (lack?.falls == true) { alarms++; assertTrue("alarme falso no livro $seed: ${lack.text}", real) } else { quiet++; assertFalse("calou no livro $seed", real) }
        }
        assertTrue("$alarms $quiet", alarms > 2_000 && quiet > 2_000)
    }
}
