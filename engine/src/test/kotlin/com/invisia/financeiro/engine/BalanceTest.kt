package com.invisia.financeiro.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class BalanceTest {

    @Test fun `gasto tira e receita poe`() {
        val b = BookBuilder(); val conta = b.account(100_00)
        b.spend(6_97, "12-10", conta); b.receive(50_00, "12-11", conta)
        assertEquals(143_03, b.at("12-18").balance(conta.id))
    }

    @Test fun `transferencia muda as duas contas e nao e gasto nem receita`() {
        val b = BookBuilder(); val conta = b.account(100_00); val caixinha = b.account(0, AccountKind.POCKET)
        b.move(30_00, "12-10", conta, caixinha)
        val e = b.at("12-18")
        assertEquals(70_00, e.balance(conta.id)); assertEquals(30_00, e.balance(caixinha.id))
        assertEquals(0, e.month(java.time.YearMonth.of(2026, 12)).spent)
        assertEquals(0, e.month(java.time.YearMonth.of(2026, 12)).income)
    }

    @Test fun `lancamento excluido nao conta`() {
        val b = BookBuilder(); val conta = b.account(100_00)
        b.entry(EntryKind.EXPENSE, 10_00, "12-10") { copy(accountId = conta.id, deleted = true) }
        assertEquals(100_00, b.at("12-18").balance(conta.id))
    }

    @Test fun `lancamento com data futura so pesa no dia`() {
        val b = BookBuilder(); val conta = b.account(100_00); b.spend(10_00, "12-20", conta)
        assertEquals(100_00, b.at("12-18").balance(conta.id)); assertEquals(90_00, b.at("12-20").balance(conta.id))
    }

    @Test fun `gasto anterior ao saldo informado ja estava dentro dele`() {
        val b = BookBuilder(); val conta = b.account(100_00, opened = "12-15"); b.spend(10_00, "12-14", conta)
        assertEquals(100_00, b.at("12-18").balance(conta.id))
        assertEquals(10_00, b.at("12-18").month(java.time.YearMonth.of(2026, 12)).spent)
    }

    @Test fun `ajuste fecha o saldo com o banco sem virar gasto`() {
        val b = BookBuilder(); val conta = b.account(100_00); b.spend(10_00, "12-10", conta)
        val ajuste = b.at("12-18").reconcileAccount(conta.id, 85_50)!!
        assertEquals(-4_50, ajuste.amount)
        b.entries += ajuste
        assertEquals(85_50, b.at("12-18").balance(conta.id))
        assertEquals(10_00, b.at("12-18").month(java.time.YearMonth.of(2026, 12)).spent)
        assertEquals(null, b.at("12-18").reconcileAccount(conta.id, 85_50))
    }
}
