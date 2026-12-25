package com.invisia.financeiro.engine

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class HealthTest {
    private val day = LocalDate.of(2026, 12, 18)
    private val account = Account(1, null, "Conta", AccountKind.EVERYDAY, 100_00, day)
    private val card = Card(1, null, "Cartão", 1_000_00, 27, 5, 1)
    private val buy = Entry(1, EntryKind.CARD_PURCHASE, 30_00, day, cardId = 1, installments = 3)
    private val book = Book(accounts = listOf(account), cards = listOf(card), entries = listOf(buy), planned = listOf(Planned(1, PlannedKind.INCOME, "Salário", 3_000_00, day.plusDays(9), Repeat.MONTHLY, accountId = 1)))

    @Test fun `livro comum e livro vazio abrem`() { assertTrue(book.opens(day)); assertTrue(Book().opens(day)) }

    @Test fun `valor que pararia o app e recusado`() {
        val bad = mapOf(
            "fecha no dia 0" to book.copy(cards = listOf(card.copy(closingDay = 0))), "vence no dia 45" to book.copy(cards = listOf(card.copy(dueDay = 45))),
            "ano 999999" to book.copy(entries = listOf(buy.copy(date = LocalDate.of(999_999, 1, 1)))), "fatura no ano 1" to book.copy(entries = listOf(buy.copy(statement = YearMonth.of(1, 1)))),
            "um milhão de parcelas" to book.copy(entries = listOf(buy.copy(installments = 1_000_000))), "valor sem fim" to book.copy(accounts = listOf(account.copy(openingBalance = Long.MAX_VALUE))),
            "previsto desde o ano 1" to book.copy(planned = book.planned.map { it.copy(date = LocalDate.of(1, 1, 1), repeat = Repeat.WEEKLY) }), "passo de 9000%" to book.copy(settings = Settings(stepPercent = 9000)),
        )
        bad.forEach { (name, b) -> assertFalse(name, b.opens(day)) }
        assertFalse("histórico estragado", book.opens(day, listOf(buy.copy(date = LocalDate.of(999_999, 1, 1)))))
        for ((k, v) in listOf("sem_gasto" to "banana", "sem_gasto" to "", "ultima_copia" to "", "ultima_copia" to "+99999-01-01", "antes_restaurar" to "", "durar_ate" to "banana", "resumo_hora" to "24:00", "resumo_hora" to "")) assertFalse("$k=[$v]", mapOf(k to v).opens())
        assertTrue(mapOf("durar_ate" to "", "sem_gasto" to "2026-12-17", "antes_restaurar" to "2026-12-16", "resumo_hora" to "21:30").opens()); assertTrue(mapOf("resumo_hora" to "00:00:01.5").opens())
        assertFalse(mapOf("ultima_copia" to "banana").opens()); assertTrue(mapOf("ultima_copia" to "2026-12-18", "tutorial" to "visto").opens())
    }

    @Test fun `estranho, mas possivel nas telas, continua valendo`() {
        for (e in listOf(buy.copy(statementShift = -30), buy.copy(date = LocalDate.of(1965, 5, 1)), buy.copy(installments = 999), buy.copy(amount = 99_999_999_999_99))) assertTrue(e.toString(), book.copy(entries = listOf(e)).opens(day))
        assertTrue("o que já é da pessoa só precisa abrir", book.copy(entries = listOf(buy.copy(date = LocalDate.of(1700, 1, 1)))).computes(day))
        assertFalse(book.copy(cards = listOf(card.copy(closingDay = 0))).computes(day))
    }

    @Test fun `preferencia que nao e data vale como nenhuma`() {
        assertEquals(day, noteDate(day.toString())); for (v in listOf(null, "", "banana", "2026-02-31", "9999-01-01")) assertNull(v, noteDate(v))
    }

    @Test fun `ligacao quebrada aparece, no lancamento e no previsto`() {
        assertTrue(book.linked()); assertTrue(Book().linked())
        for (b in listOf(book.copy(entries = listOf(buy.copy(cardId = 99))), book.copy(entries = listOf(buy.copy(cardId = null, accountId = 99))), book.copy(planned = book.planned.map { it.copy(toAccountId = 99) }))) assertFalse(b.linked())
    }

    @Test fun `arquivo de fora - categoria, conta que paga o cartao, meta e historico tambem precisam existir`() {
        assertTrue(book.linkedAll()); assertTrue(Book().linkedAll()); assertTrue(book.linkedAll(listOf(buy)))
        val broken = listOf(
            book.copy(entries = listOf(buy.copy(categoryId = 99))), book.copy(planned = book.planned.map { it.copy(categoryId = 99) }),
            book.copy(cards = book.cards.map { it.copy(payFromAccountId = 99) }), book.copy(settings = book.settings.copy(goals = listOf(Goal(99, 1_00)))),
            book.copy(entries = listOf(buy.copy(cardId = 99))),
        )
        for (b in broken) { assertFalse(b.linkedAll()) }
        // as três primeiras passavam na conferência antiga
        assertTrue(broken.take(4).all { it.linked() })
        for (old in listOf(buy.copy(accountId = 99), buy.copy(cardId = 99), buy.copy(toAccountId = 99), buy.copy(categoryId = 99))) assertFalse(book.linkedAll(listOf(old)))
    }
}
