package com.invisia.financeiro.app

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.app.ui.*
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
import org.robolectric.annotation.GraphicsMode

/**
 * O dedo na linha. Na primeira 0.6.0, os botões do Hoje ficavam invisíveis por cima da lista e recebiam o toque
 * ("Foi fora do comum" mudava o valor do dia), e o puxão para cima parava no meio quando a cor do pé trocava.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w393dp-h851dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ToqueNaLinhaTest {
    @get:Rule(order = 0) val door = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<android.app.Application>(); shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }
    @get:Rule(order = 1) val rule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 22)
    private val nav = Nav()

    @After fun abre() { Eye.shut = false }

    /** Cinco dias sem anotar: o Hoje mostra um aviso com dois botões. */
    private val parado = Book(
        accounts = listOf(Account(1, null, "Nubank", AccountKind.EVERYDAY, 3_400_00, today.minusDays(20))),
        categories = listOf(Category(1, "Mercado", "")),
        entries = (1L..12L).map { Entry(it, EntryKind.EXPENSE, 10_00 + it, today.minusDays(4 + it / 4), accountId = 1, categoryId = 1, description = "Gasto $it") },
        planned = listOf(Planned(1, PlannedKind.INCOME, "Salário", 3_200_00, LocalDate.of(2027, 1, 5), Repeat.MONTHLY, accountId = 1)),
    )

    private fun home(moving: Boolean) = rule.setContent {
        FinanceiroTheme(false) {
            CompositionLocalProvider(LocalMotionAllowed provides moving, LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                FinanceiroApp(Engine(parado, today), mapOf("apresentado" to "1"), DailySummary(), null, nav, Actions.None, FileActions.None, "0.6.0")
            }
        }
    }

    @Test fun com_a_linha_aberta_nenhum_toque_chega_aos_botoes_do_hoje() {
        nav.line = true
        home(moving = false)
        rule.waitForIdle()
        val size = rule.onRoot().fetchSemanticsNode().size
        val wrong = mutableListOf<String>(); val dead = mutableListOf<String>(); var right = 0
        // Cada gasto à vista, tocado na ponta esquerda do nome: tem de abrir o próprio gasto.
        (1L..12L).forEach { id ->
            val at = rule.onAllNodes(hasText("Gasto $id"), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: return@forEach
            if (at.bottom > size.height - 220) return@forEach
            rule.onRoot().performTouchInput { click(Offset(at.left + 12f, at.center.y)) }
            rule.runOnIdle {
                val open = nav.panels.lastOrNull()
                if (open is Panel.Add && open.draft.editing?.id == id) right++ else if (open == null) dead += "Gasto $id em ${at.top}" else wrong += "Gasto $id abriu $open"
                nav.panels.clear(); nav.screens.clear()
            }
        }
        assertEquals("o toque foi para outro lugar", emptyList<String>(), wrong)
        assertEquals("o toque não fez nada", emptyList<String>(), dead)
        assertTrue("poucos gastos à vista para o teste valer: $right", right >= 4)
    }

    /** Dedo devagar, do meio da tela até perto do alto, com quadros entre um ponto e outro, como no aparelho. */
    private fun pull(from: Float, to: Float, steps: Int = 24) {
        val root = rule.onRoot(); val h = root.fetchSemanticsNode().size.height
        root.performTouchInput { down(Offset(center.x, h * from)) }
        repeat(steps) { i -> root.performTouchInput { moveTo(Offset(center.x, h * (from + (to - from) * (i + 1) / steps))) }; rule.waitForIdle() }
        root.performTouchInput { up() }
        rule.waitForIdle()
    }

    @Test fun puxar_para_cima_abre_a_linha_e_nao_para_no_meio() {
        home(moving = true)
        rule.waitForIdle()
        pull(0.80f, 0.25f)
        assertTrue("a linha não abriu", nav.line)
        // Aberta de verdade: a lista responde ao toque.
        val at = rule.onAllNodes(hasText("Gasto 1"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        rule.onRoot().performTouchInput { click(Offset(at.right - 4f, at.center.y)) }
        rule.runOnIdle { assertEquals(1L, (nav.panels.lastOrNull() as? Panel.Add)?.draft?.editing?.id) }
    }

    @Test fun puxar_a_partir_do_botao_ver_a_linha_tambem_abre() {
        home(moving = true)
        rule.waitForIdle()
        val at = rule.onNode(hasText("Ver a linha"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val h = rule.onRoot().fetchSemanticsNode().size.height
        pull(at.center.y / h, 0.3f)
        assertTrue("a linha não abriu", nav.line)
    }

    @Test fun toque_tremido_no_lancar_ainda_abre_o_lancar() {
        home(moving = true)
        rule.waitForIdle()
        val at = rule.onNode(hasText("Lançar"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
        val root = rule.onRoot()
        root.performTouchInput { down(at) }
        (1..4).forEach { i -> root.performTouchInput { moveTo(Offset(at.x, at.y - 7f * i)) }; rule.waitForIdle() }
        root.performTouchInput { up() }
        rule.runOnIdle { assertTrue("o Lançar não abriu: ${nav.panels}", nav.panels.lastOrNull() is Panel.Add) }
    }
}
