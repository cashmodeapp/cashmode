package com.invisia.financeiro.app

import android.content.ComponentName
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.isRoot
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.app.ui.Actions
import com.invisia.financeiro.app.ui.Asked
import com.invisia.financeiro.app.ui.Draft
import com.invisia.financeiro.app.ui.Eye
import com.invisia.financeiro.app.ui.FileActions
import com.invisia.financeiro.app.ui.FinanceiroApp
import com.invisia.financeiro.app.ui.FinanceiroTheme
import com.invisia.financeiro.app.ui.ImportScreen
import com.invisia.financeiro.app.ui.Leaf
import com.invisia.financeiro.app.ui.LocalMotionAllowed
import com.invisia.financeiro.app.ui.Nav
import com.invisia.financeiro.app.ui.Panel
import com.invisia.financeiro.app.ui.PanelContent
import com.invisia.financeiro.app.ui.QuestionView
import com.invisia.financeiro.app.ui.Screen
import com.invisia.financeiro.app.ui.Tab
import com.invisia.financeiro.app.ui.Topic
import com.invisia.financeiro.app.ui.Triage
import com.invisia.financeiro.app.ui.Verb
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.export.StatementFile
import com.invisia.financeiro.export.StatementLine
import com.invisia.financeiro.ledger.DailySummary
import java.time.LocalDate
import java.time.YearMonth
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
 * O olho fecha com a tela já desenhada: é o que acontece com "Abrir com valores escondidos" quando a pessoa sai por mais de 1 minuto
 * com um painel aberto e volta. Nada que a tela guardou pronto pode continuar com valor: nem a frase do Lançar
 * ("Se salvar, hoje ainda dá R$ 123,66."), nem o "era R$ 146,66" das perguntas do começo, nem em nenhuma outra tela.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class OlhoComPainelAbertoTest {
    @get:Rule(order = 0) val door = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<android.app.Application>(); shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }
    @get:Rule(order = 1) val rule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 22)
    private fun d(day: Int, month: Int = 12) = LocalDate.of(if (month == 12) 2026 else 2027, month, day)
    private val value = Regex("\\d,\\d\\d")

    @After fun abre() { Eye.shut = false; shadowOf(Looper.getMainLooper()).idle() }

    /** Tudo o que a tela escreve e tudo o que ela diz ao leitor de tela, nas janelas todas (painel e diálogo são janelas à parte). */
    private fun words(): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.config.getOrNull(SemanticsProperties.EditableText)?.let { out += it.text }
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { out += it }
            n.config.getOrNull(SemanticsProperties.StateDescription)?.let { out += it }
            n.children.forEach(::walk)
        }
        rule.waitForIdle()
        rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out
    }
    /** As esperas da tela (a frase do Lançar sai 120 ms depois, o "era" 350 ms depois) e a conta feita fora da linha principal. */
    private fun settle() { repeat(4) { rule.mainClock.advanceTimeBy(250); rule.waitForIdle(); Thread.sleep(30) }; rule.waitForIdle() }
    private fun left() = words().filter { value.containsMatchIn(it) }

    @Composable private fun Stage(content: @Composable () -> Unit) = FinanceiroTheme(true) {
        CompositionLocalProvider(LocalMotionAllowed provides false, LocalContentColor provides MaterialTheme.colorScheme.onSurface) { Box(Modifier.fillMaxSize()) { content() } }
    }

    private val book = Book(
        institutions = listOf(Institution(1, "Nubank"), Institution(2, "Santander")),
        accounts = listOf(
            Account(1, 2, "Santander", AccountKind.EVERYDAY, 2_860_40, d(1)), Account(2, 1, "Caixinha", AccountKind.POCKET, 640_00, d(1)),
            Account(3, 1, "Emergência", AccountKind.RESERVE, 5_000_00, d(1)), Account(5, null, "Viagem", AccountKind.LOCKED, 450_00, d(1)),
        ),
        cards = listOf(Card(1, 1, "Nubank", 4_000_00, 3, 10, 1), Card(2, 2, "Santander", 0, 12, 20, 1)),
        categories = listOf(Category(1, "Alimentação", "", 600_00), Category(4, "Lanche", ""), Category(5, "Salário", "", income = true)),
        entries = listOf(
            Entry(1, EntryKind.EXPENSE, 6_97, d(16), 1, categoryId = 4, description = "Padaria"), Entry(3, EntryKind.CARD_PURCHASE, 138_90, d(15), cardId = 1, categoryId = 1, description = "Mercado"),
            Entry(4, EntryKind.CARD_PURCHASE, 960_00, d(8), cardId = 2, categoryId = 1, description = "Geladeira", installments = 10), Entry(5, EntryKind.TRANSFER, 200_00, d(12), 1, toAccountId = 3),
            Entry(6, EntryKind.INCOME, 250_00, d(11), 1, categoryId = 5, description = "Aula particular"), Entry(7, EntryKind.CARD_OPENING, 312_40, d(1), cardId = 2, statement = YearMonth.of(2026, 12)),
            Entry(8, EntryKind.EXPENSE, 13_94, today, 1, categoryId = 4, description = "Uber"), Entry(9, EntryKind.EXPENSE, 210_00, d(5), 1, categoryId = 1, description = "Mercado", deleted = true),
        ),
        planned = listOf(
            Planned(1, PlannedKind.INCOME, "Salário", 3_200_00, d(5, 1), Repeat.MONTHLY, accountId = 1, categoryId = 5), Planned(2, PlannedKind.EXPENSE, "Internet", 89_90, d(18), Repeat.MONTHLY, accountId = 1, categoryId = 1),
            Planned(3, PlannedKind.INCOME, "Venda da bicicleta", 400_00, d(28), certain = false, accountId = 1), Planned(4, PlannedKind.EXPENSE, "Netflix", 44_90, d(27), Repeat.MONTHLY, cardId = 1),
            Planned(5, PlannedKind.TRANSFER, "Guardar: Viagem", 150_00, d(5, 1), Repeat.MONTHLY, accountId = 1, toAccountId = 5),
        ),
        settings = Settings(organize = true, goals = listOf(Goal(5, 1_800_00, LocalDate.of(2027, 7, 10)))),
    )
    private val engine = Engine(book, today)
    private val notes = mapOf("passo" to "4", "nao-fixos" to "1", "nao-aviso" to "1", "tutorial" to "visto", "apresentado" to "1")

    @Test fun o_lancar_aberto_nao_guarda_o_valor_do_dia() {
        rule.setContent { Stage { PanelContent(engine, Panel.Add(Draft(amount = 25_90)), Actions.None, Nav()) } }
        rule.waitUntil(5_000) { settle(); words().any { "Se salvar" in it && value.containsMatchIn(it) } }
        Eye.shut = true
        assertEquals("sobrou valor no Lançar com o olho fechado", emptyList<String>(), left())
        settle()
        assertEquals(emptyList<String>(), left())
        assertTrue("a frase calma entra no lugar: ${words()}", words().any { "O resto continua escondido." in it })
        // E volta sozinha quando o olho abre.
        Eye.shut = false
        rule.waitUntil(5_000) { settle(); words().any { "Se salvar" in it && value.containsMatchIn(it) } }
    }

    @Test fun as_perguntas_do_comeco_nao_guardam_o_valor_de_antes() {
        val first = Engine(Book(accounts = listOf(Account(1, null, "Minha conta", AccountKind.EVERYDAY, 900_00, d(1))), settings = Settings(organize = true)), today)
        val second = Engine(first.book.copy(planned = listOf(Planned(1, PlannedKind.EXPENSE, "Internet", 89_90, d(28), Repeat.MONTHLY, accountId = 1))), today)
        var now by mutableStateOf(first)
        rule.setContent { Stage { FinanceiroApp(now, mapOf("triagem" to Triage(Topic.FIXED).text), DailySummary(), null, Nav(), Actions.None, FileActions.None, "0.6.0") } }
        settle()
        now = second
        settle()
        assertTrue("o caso precisa mostrar o valor de antes: ${words()}", words().any { it.startsWith("era R$") && value.containsMatchIn(it) })
        Eye.shut = true
        assertEquals("sobrou valor nas perguntas com o olho fechado", emptyList<String>(), left())
        settle()
        assertEquals(emptyList<String>(), left())
        assertTrue("nem a palavra: ${words()}", words().none { it.startsWith("era") })
        // Aberto de novo, o "era" não pode trazer o texto escondido nem o valor velho: recomeça.
        Eye.shut = false
        settle()
        assertTrue("${words()}", words().none { it.startsWith("era") })
    }

    /** Cada tela e cada painel: desenha com o olho aberto, espera o que chega depois, fecha o olho e procura valor. */
    @Test fun nenhuma_tela_guarda_valor_pronto() {
        val soon = engine.occurrences(today.plusDays(40))
        val internet = soon.first { it.planned.id == 2L }; val salary = soon.first { it.planned.id == 1L }
        val bill = engine.statements(2).first { it.outstanding > 0 }
        val pays = Entry(0, EntryKind.STATEMENT_PAYMENT, bill.outstanding, today, 1, cardId = 2, statement = bill.month)
        fun app(notice: Notice? = null, nav: Nav.() -> Unit = {}): @Composable () -> Unit = { val n = Nav().apply(nav); FinanceiroApp(engine, notes, DailySummary(), notice, n, Actions.None, FileActions.None, "0.6.0") }
        fun panel(p: Panel): @Composable () -> Unit = { PanelContent(engine, p, Actions.None, Nav()) }
        fun screen(s: Screen) = app { open(s) }
        val cases: List<Pair<String, @Composable () -> Unit>> = listOf(
            "inicial" to app(), "inicial em linha" to app { line = true }, "aviso de salvo" to app(Notice("Salvo. Hoje ainda dá R$ 123,66.")),
            "aviso de erro com valor" to app(Notice("A conta fica R$ 32,89 no negativo. Nada foi mudado.")),
            "vem aí" to app { tab = Tab.COMING }, "mês" to app { tab = Tab.MONTH },
            "contas" to screen(Screen.Accounts), "conta" to screen(Screen.AccountDetail(1)), "cartão" to screen(Screen.CardDetail(1)), "cartão parcelado" to screen(Screen.CardDetail(2)),
            "ajustes" to screen(Screen.Settings), "categorias" to screen(Screen.Categories), "lixeira" to screen(Screen.Trash), "plano" to screen(Screen.Plan), "fixas" to screen(Screen.Fixed),
            "assinaturas" to screen(Screen.Subscriptions), "entradas" to screen(Screen.Income), "conta do dia" to screen(Screen.Count), "o que se repete" to screen(Screen.Repeats),
            "valor do dia" to screen(Screen.More(Leaf.DAY)), "planilha" to screen(Screen.More(Leaf.SHEET)), "importar" to screen(Screen.More(Leaf.IMPORT)), "perfil" to screen(Screen.More(Leaf.PROFILE)),
            "lançar" to panel(Panel.Add(Draft(amount = 25_90))), "lançar acima da conta" to panel(Panel.Add(Draft(amount = 9_000_00))), "lançar no crédito" to panel(Panel.Add(Draft(amount = 1_234_56, source = Source(cardId = 1)))),
            "recebi" to panel(Panel.Add(Draft(Verb.GOT, amount = 300_00))), "transferi" to panel(Panel.Add(Draft(Verb.MOVED, amount = 300_00, toAccountId = 3))),
            "corrigir" to panel(Panel.Add(Draft(editing = book.entries.first { it.id == 1L }))), "corrigir parcelada" to panel(Panel.Add(Draft(editing = book.entries.first { it.id == 4L }))),
            "lançar, mais" to panel(Panel.Add(Draft(amount = 25_90, step = "mais"))),
            "avisos" to panel(Panel.Notices), "nova conta" to panel(Panel.EditAccount()), "mudar conta" to panel(Panel.EditAccount(book.accounts.first())), "novo banco" to panel(Panel.AddBank(bank = "Inter")),
            "limite" to panel(Panel.Tweak(Source(cardId = 1), Panel.Tweak.What.LIMIT)), "quem paga" to panel(Panel.Tweak(Source(cardId = 1), Panel.Tweak.What.PAYER)),
            "fixa" to panel(Panel.Fixed(existing = book.planned.first { it.id == 2L })), "renda" to panel(Panel.Fixed(existing = book.planned.first { it.id == 1L }, income = true)),
            "assinatura" to panel(Panel.Subscribe(existing = book.planned.first { it.id == 4L })), "categoria" to panel(Panel.EditCategory(book.categories.first())),
            "conferir saldo" to panel(Panel.Check(Source(accountId = 1))), "conferir fatura" to panel(Panel.Check(Source(cardId = 2), YearMonth.of(2026, 12))), "pagar fatura" to panel(Panel.Pay(2, YearMonth.of(2026, 12))),
            "previsto" to panel(Panel.EditPlanned(book.planned.first { it.id == 3L })), "aconteceu" to panel(Panel.Happened(internet)), "entrou" to panel(Panel.Happened(salary)), "só desta vez" to panel(Panel.ChangeOnce(internet)),
            "arquivar" to panel(Panel.Archive(Source(accountId = 2))), "apagar" to panel(Panel.Remove(book.entries.first { it.id == 8L })), "trazer de volta" to panel(Panel.Restore(book.entries.first { it.id == 9L })),
            "guardar" to panel(Panel.SetAside(3, 150_00)), "meta" to panel(Panel.EditGoal(book.settings.goals.first())), "parcelas antigas" to panel(Panel.OldInstallments(book.cards[1])),
            "importar com arquivo" to { ImportScreen(engine, Actions.None, FileActions.None, Nav(), "extrato.csv" to StatementFile(listOf(StatementLine(d(20), -45_90, "Mercado"), StatementLine(d(21), 300_00, "Pix recebido"))), 1) },
            "pergunta da fatura" to { QuestionView(engine, Asked(pays, Question.IsStatement(bill), emptyList(), false), {}) {} },
            "pergunta do previsto" to { QuestionView(engine, Asked(pays.copy(kind = EntryKind.EXPENSE, cardId = null, statement = null, amount = 95_00), Question.IsPlanned(internet), emptyList(), false), {}) {} },
        )
        val emptyKeypad = setOf("novo banco")
        var at by mutableIntStateOf(0)
        rule.setContent { Stage { key(at) { cases[at].second() } } }
        val bad = mutableListOf<String>(); var withValue = 0
        cases.forEachIndexed { i, (name, _) ->
            Eye.shut = false; at = i; settle()
            if (left().isNotEmpty()) withValue++
            Eye.shut = true
            val now = left(); settle(); val later = left()
            // Teclado ainda vazio não é valor guardado: é o zero de quem vai digitar.
            (now + later).distinct().filterNot { name in emptyKeypad && value.findAll(it).all { m -> m.value == "0,00" } }.takeIf { it.isNotEmpty() }?.let { bad += "$name: $it" }
        }
        assertTrue("o teste precisa de telas que mostram valor com o olho aberto: $withValue", withValue > 25)
        assertEquals("sobrou valor com o olho fechado", "", bad.joinToString("\n"))
    }
}
