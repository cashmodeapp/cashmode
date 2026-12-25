package com.invisia.financeiro.app

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.app.ui.Actions
import com.invisia.financeiro.app.ui.Eye
import com.invisia.financeiro.app.ui.FileActions
import com.invisia.financeiro.app.ui.FinanceiroApp
import com.invisia.financeiro.app.ui.FinanceiroTheme
import com.invisia.financeiro.app.ui.LocalMotionAllowed
import com.invisia.financeiro.app.ui.Nav
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.ledger.DailySummary
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Fechar o olho com a tela já desenhada. Na primeira 0.6.0 a linha de hoje guardava a frase pronta
 * ("1 de 10 · hoje conta R$ 240,00") e, fechado o olho, ela continuava lá com o valor.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class OlhoNaLinhaTest {
    @get:Rule(order = 0) val door = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<android.app.Application>(); shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }
    @get:Rule(order = 1) val rule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 22)
    private val value = Regex("\\d,\\d\\d")

    @After fun abre() { Eye.shut = false }

    /** Tudo o que a tela escreve e tudo o que ela diz ao leitor de tela. */
    private fun words(): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { out += it }
            n.config.getOrNull(SemanticsProperties.StateDescription)?.let { out += it }
            n.children.forEach(::walk)
        }
        rule.waitForIdle()
        walk(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        return out
    }

    private fun home(book: Book, line: Boolean) {
        val nav = Nav().apply { this.line = line }
        rule.setContent {
            FinanceiroTheme(true) {
                CompositionLocalProvider(LocalMotionAllowed provides false, LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    FinanceiroApp(Engine(book, today), mapOf("apresentado" to "1"), DailySummary(), null, nav, Actions.None, FileActions.None, "0.6.0")
                }
            }
        }
    }

    /** R$ 1.200,00 em 10 vezes hoje: a linha mostra a parcela e diz quanto o dia perde. */
    private val parcelado = Book(
        accounts = listOf(Account(1, null, "Nubank", AccountKind.EVERYDAY, 3_400_00, today.minusDays(20))),
        cards = listOf(Card(1, null, "Cartão Nubank", 5_000_00, 28, 5, 1, addedOn = today.minusDays(20))),
        categories = listOf(Category(1, "Casa", "")),
        entries = listOf(Entry(1, EntryKind.CARD_PURCHASE, 1_200_00, today, cardId = 1, categoryId = 1, description = "Geladeira", installments = 10)),
        // Duas faturas vencem antes do próximo salário: o dia perde duas parcelas, e a linha mostra uma.
        planned = listOf(Planned(1, PlannedKind.INCOME, "Salário", 3_200_00, LocalDate.of(2027, 2, 10), Repeat.MONTHLY, accountId = 1)),
    )

    @Test fun fechar_o_olho_com_a_linha_aberta_nao_deixa_valor() {
        home(parcelado, line = true)
        val open = words()
        assertTrue("o caso do teste precisa ter a frase com valor na linha: $open", open.any { "hoje conta R$" in it })
        Eye.shut = true
        val shut = words()
        assertEquals("sobrou valor com o olho fechado", emptyList<String>(), shut.filter { value.containsMatchIn(it) })
    }

    @Test fun fechar_o_olho_com_a_linha_fechada_tambem_nao() {
        home(parcelado, line = false)
        assertTrue(words().any { value.containsMatchIn(it) })
        Eye.shut = true
        assertEquals(emptyList<String>(), words().filter { value.containsMatchIn(it) })
    }

    @Test fun abrir_o_olho_traz_os_valores_de_volta() {
        Eye.shut = true
        home(parcelado, line = true)
        assertEquals(emptyList<String>(), words().filter { value.containsMatchIn(it) })
        Eye.shut = false
        assertTrue(words().any { "hoje conta R$" in it })
    }
}
