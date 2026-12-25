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
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.app.ui.Actions
import com.invisia.financeiro.app.ui.FileActions
import com.invisia.financeiro.app.ui.FinanceiroTheme
import com.invisia.financeiro.app.ui.ImportScreen
import com.invisia.financeiro.app.ui.LocalMotionAllowed
import com.invisia.financeiro.app.ui.Nav
import com.invisia.financeiro.app.ui.readStatementAside
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.export.StatementFile
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** O arquivo do banco é lido fora da linha que desenha a tela, e a conferência aparece quando a leitura chega. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ImportarNaTelaTest {
    @get:Rule(order = 0) val door = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<android.app.Application>(); shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }
    @get:Rule(order = 1) val rule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 22)
    private val book = Book(accounts = listOf(Account(1, null, "Nubank", AccountKind.EVERYDAY, 3_400_00, today.minusDays(20))))

    @Test fun a_leitura_nao_roda_na_linha_de_quem_chamou() {
        val caller = Thread.currentThread(); var reader: Thread? = null
        val file = runBlocking { readStatementAside(ByteArray(1), today) { _, _ -> reader = Thread.currentThread(); StatementFile(error = "x") } }
        assertTrue(file.error == "x"); assertNotSame(caller, reader)
    }

    private fun screen(name: String, bytes: ByteArray?) {
        val files = object : FileActions { override fun pickStatement(then: (String, ByteArray?) -> Unit) = then(name, bytes) }
        rule.setContent {
            FinanceiroTheme(false) {
                CompositionLocalProvider(LocalMotionAllowed provides false, LocalContentColor provides MaterialTheme.colorScheme.onSurface) { ImportScreen(Engine(book, today), Actions.None, files, Nav()) }
            }
        }
        // O botão ignora toque dobrado em menos de meio segundo, e o relógio da máquina de teste começa perto do zero.
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(2))
        rule.onNodeWithText("Escolher arquivo").performClick()
    }

    @Test fun escolhido_o_arquivo_a_conferencia_aparece() {
        screen("extrato.ofx", "<OFX><STMTTRN><DTPOSTED>20261220<TRNAMT>-50.00<MEMO>Straße</STMTTRN></OFX>".toByteArray())
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Confira antes de trazer").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Achamos 1 lançamento em extrato.ofx", substring = true).assertIsDisplayed()
    }

    @Test fun arquivo_que_nao_e_extrato_volta_com_a_frase_e_o_botao() {
        screen("foto.png", "isto não é um extrato".toByteArray())
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Nada foi mudado", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Escolher arquivo").assertIsDisplayed()
    }

    @Test fun arquivo_que_nao_abriu_volta_com_a_frase_e_o_botao() {
        screen("grande.csv", null)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Não consegui abrir este arquivo", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Escolher arquivo").assertIsDisplayed()
    }
}
