package com.invisia.financeiro.engine

import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonthTest {
    private val b = BookBuilder()
    private val dez = YearMonth.of(2026, 12)

    @Test fun `parcela conta um mes por vez a partir da compra`() {
        val c = b.account(0); val k = b.card(27, 5, c); b.buy(90_00, "12-29", k, n = 3)
        assertEquals(30_00, b.at("12-30").month(dez).spent)
        assertEquals(30_00, b.at("12-30").month(YearMonth.of(2027, 2)).spent)
    }

    @Test fun `soma por categoria, conta e cartao com estorno abatendo`() {
        val c = b.account(0); val k = b.card(27, 5, c)
        b.entry(EntryKind.EXPENSE, 10_00, "12-01") { copy(accountId = c.id, categoryId = 7) }
        b.entry(EntryKind.CARD_PURCHASE, 20_00, "12-02") { copy(cardId = k.id, categoryId = 7) }
        b.entry(EntryKind.CARD_REFUND, 5_00, "12-03") { copy(cardId = k.id, categoryId = 7) }
        val m = b.at("12-18").month(dez)
        assertEquals(mapOf<Long?, Long>(7L to 25_00L), m.byCategory)
        assertEquals(10_00L, m.byAccount[c.id]); assertEquals(15_00L, m.byCard[k.id])
    }

    @Test fun `atalho aparece na segunda vez e traz o ultimo valor e origem`() {
        val c = b.account(0)
        fun pao(v: Cents, day: String) = b.entry(EntryKind.EXPENSE, v, day) { copy(accountId = c.id, categoryId = 3, description = if (day == "12-02") "Padaria " else "padaria") }
        pao(6_97, "12-01"); assertTrue(b.at("12-18").shortcuts().isEmpty())
        pao(7_50, "12-02")
        val s = b.at("12-18").shortcuts().single()
        assertEquals("Padaria", s.description); assertEquals(7_50, s.amount); assertEquals(3L, s.categoryId); assertEquals(c.id, s.accountId)
    }

    @Test fun `sugere categoria pelo valor parecido`() {
        val c = b.account(0)
        repeat(3) { b.entry(EntryKind.EXPENSE, 80_00, "12-0${it + 1}") { copy(accountId = c.id, categoryId = 1) } }
        repeat(2) { b.entry(EntryKind.EXPENSE, 2_50, "12-0${it + 4}") { copy(accountId = c.id, categoryId = 2) } }
        assertEquals(2L, b.at("12-18").suggestCategory(2_60)); assertEquals(1L, b.at("12-18").suggestCategory(0))
    }

    @Test fun `ultima origem usada vira padrao`() {
        val c = b.account(0); val k = b.card(27, 5, c); b.spend(1_00, "12-01", c); b.buy(1_00, "12-02", k)
        assertEquals(k.id, b.at("12-18").lastSource()?.cardId)
    }
}
