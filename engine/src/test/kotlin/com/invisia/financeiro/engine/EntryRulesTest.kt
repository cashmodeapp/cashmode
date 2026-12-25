package com.invisia.financeiro.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EntryRulesTest {
    private fun e(kind: EntryKind, amount: Cents = 10_00, block: Entry.() -> Entry = { this }) =
        Entry(kind = kind, amount = amount, date = d("12-18")).block()

    @Test fun `gasto precisa de conta e valor positivo`() {
        assertNull(e(EntryKind.EXPENSE) { copy(accountId = 1) }.problem())
        assertNotNull(e(EntryKind.EXPENSE).problem()); assertNotNull(e(EntryKind.ACCOUNT_REFUND).problem()); assertNotNull(e(EntryKind.EXPENSE, 0) { copy(accountId = 1) }.problem())
        assertNotNull(e(EntryKind.EXPENSE, -5) { copy(accountId = 1) }.problem())
    }

    @Test fun `transferencia precisa de duas contas diferentes`() {
        assertNotNull(e(EntryKind.TRANSFER) { copy(accountId = 1, toAccountId = 1) }.problem())
        assertNotNull(e(EntryKind.TRANSFER) { copy(accountId = 1) }.problem())
        assertNull(e(EntryKind.TRANSFER) { copy(accountId = 1, toAccountId = 2) }.problem())
    }

    @Test fun `credito precisa de cartao e parcelas coerentes`() {
        assertNotNull(e(EntryKind.CARD_PURCHASE).problem())
        assertNotNull(e(EntryKind.CARD_PURCHASE) { copy(cardId = 1, installments = 3, firstInstallment = 4) }.problem())
        assertNotNull(e(EntryKind.CARD_PURCHASE, 2) { copy(cardId = 1, installments = 3) }.problem())
        assertNull(e(EntryKind.CARD_PURCHASE) { copy(cardId = 1, installments = 3, firstInstallment = 2) }.problem())
    }

    @Test fun `pagamento precisa de conta, cartao e fatura`() {
        assertNotNull(e(EntryKind.STATEMENT_PAYMENT) { copy(accountId = 1, cardId = 1) }.problem())
        assertNull(e(EntryKind.STATEMENT_PAYMENT) { copy(accountId = 1, cardId = 1, statement = java.time.YearMonth.of(2026, 12)) }.problem())
    }

    @Test fun `so ajuste pode ser negativo`() = assertNull(e(EntryKind.ADJUSTMENT, -5) { copy(accountId = 1) }.problem())

    @Test fun `le e escreve dinheiro em portugues`() {
        assertEquals("R$ 1.234,56", money(1_234_56)); assertEquals("−R$ 0,05", money(-5)); assertEquals("R$ 0,00", money(0))
        assertEquals(6_97L, parseMoney("6,97")); assertEquals(1_234_50L, parseMoney("R$ 1.234,5")); assertEquals(1_500_00L, parseMoney("1.500"))
        assertEquals(12_50L, parseMoney("12.50")); assertEquals(-30_00L, parseMoney("-30")); assertNull(parseMoney("abc")); assertNull(parseMoney(""))
        assertEquals(1_234_567_89L, parseMoney("1.234.567,89"))
    }
}
