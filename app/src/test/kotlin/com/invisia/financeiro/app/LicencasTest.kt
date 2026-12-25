package com.invisia.financeiro.app

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.app.ui.APACHE_DOC
import com.invisia.financeiro.app.ui.Actions
import com.invisia.financeiro.app.ui.FONT_DOC
import com.invisia.financeiro.app.ui.FileActions
import com.invisia.financeiro.app.ui.FinanceiroApp
import com.invisia.financeiro.app.ui.FinanceiroTheme
import com.invisia.financeiro.app.ui.GPL_DOC
import com.invisia.financeiro.app.ui.LICENSE_DOCS
import com.invisia.financeiro.app.ui.Leaf
import com.invisia.financeiro.app.ui.LocalMotionAllowed
import com.invisia.financeiro.app.ui.NOTICES_DOC
import com.invisia.financeiro.app.ui.Nav
import com.invisia.financeiro.app.ui.Screen
import com.invisia.financeiro.app.ui.paragraphs
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.ledger.DailySummary
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Quem distribui o app distribui junto as licenças do que ele usa: os textos vão no pacote e a tela Licenças abre cada um. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LicencasTest {
    @get:Rule(order = 0) val door = object : ExternalResource() {
        override fun before() { shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java)) }
    }
    @get:Rule(order = 1) val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun packed(file: String) = app.assets.open(file).bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test fun os_quatro_textos_vao_no_pacote() {
        assertEquals(listOf("GPL-3.0.txt", "Apache-2.0.txt", "Archivo-OFL.txt", "AVISOS.txt"), LICENSE_DOCS.map { it.file })
        assertTrue("GNU GENERAL PUBLIC LICENSE" in packed(GPL_DOC.file) && "Version 3, 29 June 2007" in packed(GPL_DOC.file))
        assertTrue("Apache License" in packed(APACHE_DOC.file) && "Version 2.0, January 2004" in packed(APACHE_DOC.file) && "END OF TERMS AND CONDITIONS" in packed(APACHE_DOC.file))
        assertTrue("SIL OPEN FONT LICENSE" in packed(FONT_DOC.file).uppercase())
        val notices = packed(NOTICES_DOC.file)
        listOf("Kotlin", "kotlinx.coroutines", "Compose", "AndroidX", "Room", "WorkManager", "Biometric", "Archivo", "Guava", "Apache 2.0", "The Android Open Source Project", "JetBrains").forEach { assertTrue("falta $it nos avisos", it in notices) }
    }

    @Test fun a_licenca_do_pacote_e_a_do_projeto() = assertEquals(File("../LICENSE").readText(), packed(GPL_DOC.file))

    @Test fun o_paragrafo_cortado_em_colunas_vira_um_texto_so() {
        assertEquals(listOf("Título", "uma linha e outra linha", "fim"), paragraphs("  Título\r\n\r\numa linha\n   e outra   linha\n \n\n\nfim\n"))
        assertTrue(paragraphs(packed(APACHE_DOC.file)).size > 30)
    }

    private fun open(files: FileActions) {
        val nav = Nav().apply { open(Screen.Settings); open(Screen.More(Leaf.LICENSES)) }
        val book = Book(accounts = listOf(Account(1, null, "Nubank", AccountKind.EVERYDAY, 3_400_00, LocalDate.of(2026, 12, 2))))
        rule.setContent {
            FinanceiroTheme(false) {
                CompositionLocalProvider(LocalMotionAllowed provides false, LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    FinanceiroApp(Engine(book, LocalDate.of(2026, 12, 22)), mapOf("apresentado" to "1"), DailySummary(), null, nav, Actions.None, files, "0.6.0")
                }
            }
        }
    }

    @Test fun a_tela_abre_o_texto_de_cada_licenca_e_volta() {
        val asked = mutableListOf<String>()
        open(object : FileActions { override fun readLicense(file: String, then: (String?) -> Unit) { asked += file; then(packed(file)) } })
        rule.onNodeWithText("Kotlin e Jetpack Compose").performClick()
        rule.onNodeWithText("Licença Apache 2.0").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("Apache License Version 2.0", substring = true).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("‹ Voltar").performClick()
        // A última linha pode estar atrás do menu de vidro: aqui vale a ação da linha, não o ponto da tela.
        rule.onNodeWithText("Avisos das bibliotecas").performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(rule.onAllNodesWithText("CASH MODE: AVISOS DAS BIBLIOTECAS").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("‹ Voltar").performClick()
        rule.onNodeWithText("Licença GPL-3.0").performClick()
        assertTrue(rule.onAllNodesWithText("GNU GENERAL PUBLIC LICENSE Version 3", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals(listOf("Apache-2.0.txt", "AVISOS.txt", "GPL-3.0.txt"), asked)
    }

    @Test fun texto_que_nao_abre_diz_que_nao_abriu() {
        open(FileActions.None)
        rule.onNodeWithText("Archivo").performClick()
        rule.onNodeWithText("Não deu para abrir este texto.").assertIsDisplayed()
    }
}
