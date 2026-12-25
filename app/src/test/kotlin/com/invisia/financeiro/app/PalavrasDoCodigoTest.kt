package com.invisia.financeiro.app

import com.invisia.financeiro.app.ui.FAQ
import com.invisia.financeiro.app.ui.Home
import com.invisia.financeiro.app.ui.POLICY
import com.invisia.financeiro.app.ui.TERMS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** O que as telas dizem sobre o código e sobre avisar mudanças. Toda tela diz só a verdade. */
class PalavrasDoCodigoTest {
    private fun all(w: Home.Words) = listOf(w.group, w.link, w.madeBy, w.licenses, w.free, w.terms)

    @Test fun com_o_codigo_fechado_nenhuma_tela_diz_que_da_para_ler() {
        val w = Home.words(public = false)
        assertEquals("Licença GPL-3.0", w.group); assertEquals("Página do projeto", w.link)
        all(w).forEach { assertFalse(it, "código" in it.lowercase()) }
    }

    @Test fun com_o_codigo_publicado_a_tela_diz() {
        val w = Home.words(public = true)
        assertEquals("Código aberto (GPL-3.0)", w.group); assertEquals("Ver o código", w.link)
        assertTrue("Qualquer pessoa pode ler o código" in w.licenses)
    }

    @Test fun o_endereco_sai_de_um_lugar_so_e_nenhum_texto_tem_e_mail() {
        assertEquals("https://github.com/${Home.ORG}/cashmode", Home.PAGE)
        // O contato é a página do projeto. E-mail de pessoa não aparece em tela nenhuma.
        val texts = (FAQ + TERMS + POLICY).flatMap { listOf(it.first, it.second) } + all(Home.words(true)) + all(Home.words(false))
        texts.forEach { assertFalse(it, "@" in it) }
    }

    @Test fun nenhuma_promessa_de_avisar_dentro_do_app() {
        // O app não fala com a internet: um aviso só chega junto com uma atualização.
        val texts = (FAQ + TERMS + POLICY).map { it.second }
        texts.forEach { assertFalse(it, "avisamos" in it) }
        assertEquals(2, texts.count { "o aviso vem na atualização" in it })
    }
}
