package com.invisia.financeiro.app

import androidx.biometric.BiometricPrompt
import com.invisia.financeiro.app.ui.Door
import com.invisia.financeiro.app.ui.homeWords
import com.invisia.financeiro.app.ui.meets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TravaTest {
    @Before fun processo_novo() = Gate.close()

    @Test fun app_encerrado_volta_trancado() { assertTrue(Gate.asks(0)); assertTrue(Gate.asks(5)); Gate.opened(); assertFalse(Gate.asks(10)) }

    @Test fun um_minuto_fora_tranca_e_menos_nao() {
        Gate.opened(); Gate.left(1_000); assertFalse(Gate.asks(60_999))
        // Várias saídas curtas não se somam.
        Gate.left(70_000); assertFalse(Gate.asks(100_000)); Gate.left(101_000); assertFalse(Gate.asks(140_000))
        Gate.left(200_000); assertTrue(Gate.asks(260_000)); assertTrue("fica trancado até confirmar", Gate.asks(260_001))
    }

    @Test fun sair_trancado_nao_abre() { Gate.left(0); assertTrue(Gate.asks(10)) }

    @Test fun ninguem_fica_preso_fora() {
        val all = (1..15).toList()
        assertTrue("sem senha no celular, toda falha abre", all.all { afterError(it, secure = false) == Fail.OPEN })
        val gaveUp = setOf(BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED, BiometricPrompt.ERROR_TIMEOUT)
        // Com senha: desistir deixa trancado, e qualquer defeito cai na senha do celular. Nunca abre sem confirmar.
        assertEquals(gaveUp, all.filter { afterError(it, secure = true) == Fail.STAY }.toSet())
        assertTrue(all.none { afterError(it, secure = true) == Fail.OPEN })
        assertEquals(Fail.CREDENTIAL, afterError(BiometricPrompt.ERROR_LOCKOUT_PERMANENT, true)); assertEquals(Fail.CREDENTIAL, afterError(BiometricPrompt.ERROR_HW_UNAVAILABLE, true))
    }

    @Test fun a_pergunta_vem_uma_vez_na_segunda_abertura() {
        val first = object : Door {}; val second = object : Door { override val returning = true }
        assertFalse(meets(emptyMap(), first)); assertTrue(meets(emptyMap(), second)); assertFalse(meets(mapOf("apresentado" to "1"), second))
    }

    @Test fun o_nome_vem_na_frente_do_dia() { assertEquals("Lia, terça, 22", homeWords(" Lia Moura ", "Terça, 22")); assertEquals("Terça, 22", homeWords(" ", "Terça, 22")) }
}
