package com.invisia.financeiro.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.detectEnvironment
import com.android.resources.NightMode
import com.invisia.financeiro.app.ui.*
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.ledger.DailySummary
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test

/** Fotos das telas com dados inventados. Gerar: recordPaparazziDebug. Conferir: verifyPaparazziDebug. */
class TelasSnapshotTest {
    /** O desenhista desta versão do Paparazzi só conhece até o Android 14. O app compila com o 16; as fotos, com o 14. */
    @get:Rule val paparazzi = Paparazzi(environment = detectEnvironment().copy(compileSdkVersion = 34), deviceConfig = DeviceConfig.PIXEL_6, maxPercentDifference = 0.1)

    private val today = LocalDate.of(2026, 12, 18)
    private fun d(day: Int, month: Int = 12) = LocalDate.of(if (month == 1) 2027 else 2026, month, day)

    private val book = Book(
        institutions = listOf(Institution(1, "Nubank"), Institution(2, "Santander")),
        accounts = listOf(
            Account(1, 2, "Santander", AccountKind.EVERYDAY, 2_860_40, d(1)), Account(2, 1, "Caixinha", AccountKind.POCKET, 640_00, d(1)),
            Account(3, 1, "Emergência", AccountKind.RESERVE, 5_000_00, d(1)), Account(4, null, "Dinheiro", AccountKind.CASH, 45_00, d(1)),
        ),
        cards = listOf(Card(1, 1, "Nubank", 4_000_00, 3, 10, 1), Card(2, 2, "Santander", 0, 12, 20, 1)),
        categories = listOf(Category(1, "Alimentação", "🍽️", 600_00), Category(2, "iFood", "🛵", 100_00), Category(3, "Transporte", "🚗"), Category(4, "Lanche", "🥐"), Category(5, "Salário", "💼", income = true)),
        entries = listOf(
            Entry(1, EntryKind.EXPENSE, 6_97, d(16), 1, categoryId = 4, description = "Padaria"), Entry(2, EntryKind.EXPENSE, 7_50, d(17), 1, categoryId = 4, description = "Padaria"),
            Entry(3, EntryKind.CARD_PURCHASE, 138_90, d(15), cardId = 1, categoryId = 2, description = "iFood"), Entry(4, EntryKind.CARD_PURCHASE, 960_00, d(8), cardId = 2, categoryId = 1, description = "Geladeira", installments = 10),
            Entry(5, EntryKind.TRANSFER, 200_00, d(12), 1, toAccountId = 3), Entry(6, EntryKind.INCOME, 250_00, d(11), 1, categoryId = 5, description = "Aula particular"),
            Entry(7, EntryKind.CARD_OPENING, 312_40, d(1), cardId = 2, statement = java.time.YearMonth.of(2026, 12)), Entry(8, EntryKind.EXPENSE, 13_94, today, 1, categoryId = 3, description = "Uber"),
            Entry(9, EntryKind.EXPENSE, 210_00, d(5), 1, categoryId = 1, description = "Mercado"),
        ),
        planned = listOf(
            Planned(1, PlannedKind.INCOME, "Salário", 3_200_00, d(5, 1), Repeat.MONTHLY, accountId = 1, categoryId = 5), Planned(2, PlannedKind.EXPENSE, "Internet", 89_90, d(18), Repeat.MONTHLY, accountId = 1, categoryId = 1),
            Planned(3, PlannedKind.INCOME, "Venda da bicicleta", 400_00, d(28), certain = false, accountId = 1),
        ),
    )
    private val on = Settings(organize = true)
    private val engine = Engine(book.copy(settings = on), today)
    private val simple = Engine(Book(accounts = listOf(Account(1, null, "Minha conta", AccountKind.EVERYDAY, 900_00, d(1))), categories = book.categories, settings = on), today)
    private val free = Engine(book, today)
    /** Depende do próximo salário, no terceiro mês de uso: cenarios/7. */
    private val credit = Scenario(java.io.File("../cenarios/7-vive-no-credito.txt").readText()).last.book.let { b ->
        val day = LocalDate.of(2027, 3, 27)
        Engine(b.copy(entries = b.entries.filter { it.date < day }), day)
    }
    /** Saiu do buraco e guardou a primeira parte: cenarios/6. */
    private val starter = Engine(Scenario(java.io.File("../cenarios/6-sai-do-buraco.txt").readText()).last.book, LocalDate.of(2027, 5, 21))
    private val saver = Engine(book.copy(
        settings = on.copy(goals = listOf(Goal(5, 1_800_00, LocalDate.of(2027, 7, 10)))), accounts = book.accounts + Account(5, null, "Viagem", AccountKind.LOCKED, 450_00, d(1)),
        planned = book.planned + Planned(4, PlannedKind.TRANSFER, "Guardar: Viagem", 150_00, d(5, 1), Repeat.MONTHLY, accountId = 1, toAccountId = 5) + Planned(5, PlannedKind.EXPENSE, "Aluguel", 1_100_00, d(10, 1), Repeat.MONTHLY, accountId = 1),
    ), today)
    private val over = Engine(credit.book.copy(planned = credit.book.planned + Planned(900, PlannedKind.EXPENSE, "Escola", 2_000_00, LocalDate.of(2027, 3, 29), Repeat.MONTHLY, accountId = 1)), credit.today)
    private val broke = Engine(book.copy(settings = on, accounts = book.accounts.map { if (it.id <= 2) it.copy(openingBalance = 300_00) else it }), today)
    private val notes = mapOf("passo" to "4", "nao-fixos" to "1", "nao-aviso" to "1", "tutorial" to "visto")
    private fun spending(amount: Cents) = Engine(engine.book.copy(entries = engine.book.entries + Entry(20, EntryKind.EXPENSE, amount, today, 1, categoryId = 1, description = "Mercado")), today)
    private val past = spending(150_00)
    private val half = spending(50_00)
    private val enough = spending(engine.overview().remainingToday)
    private val unknown = Engine(engine.book.copy(accounts = engine.book.accounts.map { if (it.id == 1L) it.copy(balancePending = true) else it }), today)

    private fun shot(dark: Boolean = true, config: DeviceConfig = DeviceConfig.PIXEL_6, content: @Composable () -> Unit) {
        paparazzi.unsafeUpdateConfig(config.copy(nightMode = if (dark) NightMode.NIGHT else NightMode.NOTNIGHT))
        paparazzi.snapshot(letter) { FinanceiroTheme(dark) { CompositionLocalProvider(LocalMotionAllowed provides false, LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content) } }
    }
    private fun app(engine: Engine, dark: Boolean = true, config: DeviceConfig = DeviceConfig.PIXEL_6, notes: Map<String, String> = this.notes, notice: Notice? = null, nav: Nav.() -> Unit = {}) =
        shot(dark, config) { FinanceiroApp(engine, notes, DailySummary(), notice, Nav().apply(nav), Actions.None, FileActions.None, "0.4.1") }
    private fun panel(panel: Panel, engine: Engine = this.engine, dark: Boolean = true, config: DeviceConfig = DeviceConfig.PIXEL_6) = shot(dark, config) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow), contentAlignment = Alignment.BottomCenter) { Column(Modifier.padding(top = 40.dp)) { PanelContent(engine, panel, Actions.None, Nav()) } }
    }
    /** O ícone nas três formas e a marca solta. */
    @Composable private fun Brand() = Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.White).padding(24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(24.dp)) {
        listOf(androidx.compose.foundation.shape.CircleShape, MaterialTheme.shapes.extraLarge).forEach { shape ->
            Box(Modifier.size(160.dp).clip(shape).background(INK), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.invisia.financeiro.R.drawable.ic_foreground), null, Modifier.requiredSize(240.dp))
            }
        }
        Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).background(INK), contentAlignment = Alignment.Center) { BrandMark(40.dp) }
    }
    private val small = DeviceConfig.NEXUS_4
    private val bigFont = DeviceConfig.PIXEL_6.copy(fontScale = 2f)

    private val million = Engine(engine.book.copy(accounts = engine.book.accounts.map { if (it.id == 1L) it.copy(openingBalance = 99_000_000_00) else it }), today)
    private val calm = Engine(engine.book.copy(entries = engine.book.entries.filter { it.date < today }, planned = engine.book.planned.filter { it.id != 2L }), today)
    private val low = DeviceConfig.PIXEL_6.copy(screenWidth = 720, screenHeight = 1280, xdpi = 320, ydpi = 320, density = com.android.resources.Density.XHIGH)
    private val done = notes + listOf("nao-receita", "nao-cartao", "nao-guardado").associateWith { "1" }
    @Test fun hoje_sem_aviso() = app(calm, notes = done)
    @Test fun hoje_sem_aviso_claro() = app(calm, dark = false, notes = done)
    @Test fun hoje_sete_digitos() = app(million, dark = false)
    @Test fun hoje_baixo() = app(engine, dark = false, config = low)
    @Test fun hoje_baixo_letra_grande() = app(broke, config = low.copy(fontScale = 2f))
    @Test fun hoje_baixo_passou() = app(past, dark = false, config = low)
    /** 360 dp de largura nas letras que o celular oferece: nada cortado no menu, em Lançar e em Contas. */
    private val letters = listOf(1f, 1.15f, 1.3f, 1.5f, 2f)
    private var letter: String? = null
    private fun each(run: (DeviceConfig) -> Unit) = letters.forEach { letter = "${(it * 100).toInt()}"; run(low.copy(fontScale = it)) }
    private val many = Engine(engine.book.copy(institutions = engine.book.institutions + Institution(3, "Mercado Pago") + Institution(4, "Banco do Brasil"), accounts = engine.book.accounts + Account(7, 3, "Mercado Pago", AccountKind.EVERYDAY, 12_345_67, d(1)) + Account(8, 4, "Banco do Brasil", AccountKind.EVERYDAY, 980_00, d(1))), today)
    @Test fun letra_menu() = each { app(engine, config = it) }
    @Test fun letra_menu_avisos() = each { app(broke, dark = false, config = it) }
    @Test fun letra_lancar() = each { panel(Panel.Add(Draft(amount = 1_234_56, date = d(17))), many, config = it) }
    @Test fun letra_lancar_credito() = each { panel(Panel.Add(Draft(amount = 1_234_56, source = Source(cardId = 1))), many, dark = false, config = it) }
    @Test fun letra_rascunho() = each { shot(config = it) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow), contentAlignment = Alignment.BottomCenter) { Column(Modifier.padding(top = 40.dp)) { EntryPanel(many, Draft(amount = 1_234_56), Actions.None, Nav(), resumed = true) {} } } } }
    /** Celular de 360x640 com três botões: sobram 568 dp de altura, e 36 são do puxador. O painel liga o modo apertado, como no app. */
    private val short = low.copy(screenHeight = 1136)
    private fun snug(engine: Engine, draft: Draft, dark: Boolean = true, resumed: Boolean = false) = shot(dark, short) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow), contentAlignment = Alignment.BottomCenter) {
            val type = MaterialTheme.typography
            MaterialTheme(typography = type.copy(displayMedium = type.displaySmall)) { CompositionLocalProvider(LocalSnug provides true) { Column(Modifier.padding(top = 36.dp)) { EntryPanel(engine, draft, Actions.None, Nav(), resumed = resumed) {} } } }
        }
    }
    @Test fun lancar_640_debito() = snug(many, Draft(amount = 1_234_56), dark = false)
    @Test fun lancar_640_credito() = snug(many, Draft(amount = 1_234_56, source = Source(cardId = 1)))
    @Test fun lancar_640_rascunho() = snug(many, Draft(amount = 1_234_56), resumed = true)
    @Test fun lancar_640_rascunho_credito() = snug(many, Draft(amount = 1_234_56, source = Source(cardId = 1)), dark = false, resumed = true)
    @Test fun letra_contas() = each { app(many, config = it) { open(Screen.Accounts) } }
    @Test fun letra_menu_aberto() = each { app(engine, dark = false, config = it) { menu = true } }
    @Test fun menu_aberto() = app(calm, notes = done) { menu = true }
    @Test fun menu_aberto_contas_claro() = app(engine, dark = false) { open(Screen.Accounts); menu = true }
    @Test fun menu_aberto_ajustes() = app(engine) { open(Screen.Settings); menu = true }
    @Test fun menu_apagado() = app(past)
    // ------------------------------------------------ o olho fechado: nenhum valor, em tela nenhuma
    private fun hidden(run: () -> Unit) { Eye.shut = true; try { run() } finally { Eye.shut = false } }
    @Test fun olho_hoje() = hidden { app(engine) }
    @Test fun olho_hoje_claro() = hidden { app(broke, dark = false) }
    @Test fun olho_letra_hoje() = hidden { each { app(past, dark = false, config = it) } }
    @Test fun olho_linha() = hidden { app(engine, dark = false) { line = true } }
    @Test fun olho_contas() = hidden { app(engine, dark = false) { open(Screen.Accounts) } }
    @Test fun olho_cartao() = hidden { app(engine) { open(Screen.CardDetail(2)) } }
    @Test fun olho_mes() = hidden { app(engine, dark = false) { tab = Tab.MONTH } }
    @Test fun olho_extrato() = hidden { app(engine) { tab = Tab.MONTH; monthView = MonthView(extract = true) } }
    @Test fun olho_conta_do_dia() = hidden { app(engine, dark = false) { open(Screen.Count) } }
    @Test fun olho_plano() = hidden { app(credit) { open(Screen.Plan) } }
    @Test fun olho_assinaturas() = hidden { app(shows, dark = false) { open(Screen.Subscriptions) } }
    @Test fun olho_fixas() = hidden { app(saver) { open(Screen.Fixed) } }
    @Test fun olho_vem_ai() = hidden { app(shows, dark = false) { tab = Tab.COMING } }
    @Test fun olho_lancar_digitando() = hidden { panel(Panel.Add(Draft(amount = 25_90))) }
    @Test fun olho_corrigir() = hidden { panel(Panel.Add(Draft(editing = book.entries.first { it.id == 9L })), dark = false) }
    @Test fun olho_conferir() = hidden { panel(Panel.Check(Source(accountId = 1))) }
    @Test fun olho_com_faixa() = hidden { app(engine, notice = Notice("Salvo. Hoje ainda dá R$ 33,00.", listOf(NoticeAction("Desfazer") {}))) }
    @Test fun hoje_vazio() = app(Engine(Book(), today), dark = false)
    @Test fun linha() = app(engine) { line = true }
    @Test fun linha_claro() = app(engine, dark = false) { line = true }
    @Test fun linha_passou_claro() = app(past, dark = false) { line = true }
    @Test fun linha_falta_claro() = app(broke, dark = false) { line = true }
    @Test fun linha_letra_grande() = app(engine, config = bigFont) { line = true }
    @Test fun linha_baixo() = app(million, dark = false, config = low) { line = true }
    /** Tablet e dobrável aberto: do Android 16 em diante, tela grande ignora o retrato fixo e o app ocupa a largura toda. */
    private val wide = DeviceConfig.PIXEL_C
    @Test fun larga_hoje() = app(engine, dark = false, config = wide)
    @Test fun larga_linha() = app(engine, config = wide) { line = true }
    @Test fun larga_conta() = app(engine, config = wide) { open(Screen.Count) }
    @Test fun larga_ajustes() = app(engine, dark = false, config = wide) { open(Screen.Settings) }
    @Test fun larga_mes() = app(engine, config = wide) { tab = Tab.MONTH }
    @Test fun larga_primeira() = app(Engine(Book(), today), config = wide, notes = emptyMap())
    @Test fun larga_trancada() = shot(config = wide) { LockedScreen({}, {}) }
    @Test fun avisos() = panel(Panel.Notices, broke)
    private val shows = saver.book.let { b -> Engine(b.copy(categories = b.categories + Category(9, "Assinaturas", ""), planned = b.planned +
        Planned(20, PlannedKind.EXPENSE, "Netflix", 44_90, d(28), Repeat.MONTHLY, cardId = 1, categoryId = 9) + Planned(21, PlannedKind.EXPENSE, "Spotify", 21_90, d(22), Repeat.MONTHLY, accountId = 1, categoryId = 9) + Planned(22, PlannedKind.EXPENSE, "Canva", 289_90, d(9, 1), Repeat.YEARLY, cardId = 1, categoryId = 9)), today) }
    private val dear = Engine(shows.book.copy(planned = shows.book.planned.map { if (it.id == 20L) it.copy(amount = 1_234_567_89) else it }), today)
    @Test fun assinaturas() = app(shows) { open(Screen.Subscriptions) }
    @Test fun assinaturas_claro() = app(shows, dark = false) { open(Screen.Subscriptions) }
    @Test fun assinaturas_vazio_claro() = app(engine, dark = false) { open(Screen.Subscriptions) }
    @Test fun assinaturas_baixo_sete_digitos() = app(dear, dark = false, config = low) { open(Screen.Subscriptions) }
    @Test fun assinaturas_letra_grande() = app(shows, config = bigFont) { open(Screen.Subscriptions) }
    @Test fun assinar() = panel(Panel.Subscribe("Netflix"))
    @Test fun assinar_claro_baixo() = panel(Panel.Subscribe("PlayStation Plus"), dark = false, config = low)
    @Test fun assinar_letra_grande() = panel(Panel.Subscribe("Netflix"), config = bigFont)
    @Test fun assinatura_corrigir_claro() = panel(Panel.Subscribe("Netflix", dear.book.planned.first { it.id == 20L }), dear, dark = false)
    @Test fun assinatura_outra() = panel(Panel.Subscribe("clube", other = true))
    @Test fun vem_ai_cartao_claro() = app(shows, dark = false) { tab = Tab.COMING }
    @Test fun repetem() = app(saver) { open(Screen.Repeats) }
    @Test fun contas() = app(engine) { open(Screen.Accounts) }
    @Test fun contas_claro() = app(engine, dark = false) { open(Screen.Accounts) }
    @Test fun renda() = app(engine, dark = false) { open(Screen.Income) }
    @Test fun renda_escuro() = app(saver) { open(Screen.Income) }
    @Test fun renda_vazia() = app(Engine(book.copy(planned = emptyList(), settings = on), today), dark = false) { open(Screen.Income) }
    @Test fun renda_sem_renda_certa() = app(Engine(book.copy(planned = emptyList(), settings = on), today), notes = notes + ("nao-receita" to "1")) { open(Screen.Income) }
    @Test fun letra_renda() = each { app(engine, config = it) { open(Screen.Income) } }
    @Test fun renda_dia() = panel(Panel.Fixed(existing = book.planned.first { it.kind == PlannedKind.INCOME && it.repeat == Repeat.MONTHLY }, day = true), dark = false)
    @Test fun fixa_aberta_claro() = panel(Panel.Fixed(existing = saver.book.planned.first { it.kind == PlannedKind.EXPENSE && it.repeat == Repeat.MONTHLY }), saver, dark = false)
    @Test fun letra_fixas() = each { app(saver, dark = false, config = it) { open(Screen.Fixed) } }
    @Test fun hoje_escuro() = app(engine)
    @Test fun hoje_claro() = app(engine, dark = false)
    @Test fun hoje_simples() = app(simple)
    @Test fun hoje_apertado() = app(broke)
    @Test fun hoje_letra_grande() = app(engine, config = bigFont)
    @Test fun hoje_com_faixa() = app(engine, notice = Notice("Salvo. Hoje ainda dá R$ 33,00.", listOf(NoticeAction("Desfazer") {}, NoticeAction("Já estava no saldo") {})))
    @Test fun hoje_pequeno() = app(engine, config = small)
    @Test fun hoje_passou() = app(past)
    @Test fun hoje_passou_claro() = app(past, dark = false)
    @Test fun hoje_deu() = app(enough)
    @Test fun hoje_sem_saldo() = app(unknown)
    @Test fun hoje_sem_saldo_claro_pequeno() = app(unknown, dark = false, config = small)
    @Test fun hoje_apertado_claro() = app(broke, dark = false)
    @Test fun hoje_metade_do_dia() = app(half)
    @Test fun comeco_0_claro_pequeno() = app(Engine(Book(), today), dark = false, config = small, notes = emptyMap())
    @Test fun comeco_0_letra_grande() = app(Engine(Book(), today), config = bigFont, notes = emptyMap())
    @Test fun marca() = shot { Brand() }
    @Test fun vem_ai() = app(engine) { tab = Tab.COMING }
    @Test fun mes_resumo() = app(engine) { tab = Tab.MONTH }
    @Test fun mes_extrato_claro() = app(engine, dark = false) { tab = Tab.MONTH; monthView = MonthView(extract = true) }
    @Test fun cartao() = app(engine) { open(Screen.CardDetail(2)) }
    @Test fun conta() = app(engine) { open(Screen.AccountDetail(1)) }
    @Test fun apagar_tudo() = shot { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(16.dp)) { ResetBlock(engine, notes, Actions.None, FileActions.None, start = true) } }
    @Test fun ajustes() = app(engine) { open(Screen.Settings) }
    @Test fun ajustes_claro_com_nome() = app(engine, dark = false, notes = notes + mapOf("nome" to "Lia Moura", "ultima_copia" to "2026-12-18")) { open(Screen.Settings) }
    @Test fun letra_ajustes() = each { c -> app(engine, config = c) { open(Screen.Settings) } }
    private fun leaf(l: Leaf, dark: Boolean = false, config: DeviceConfig = DeviceConfig.PIXEL_6, notes: Map<String, String> = this.notes) = app(engine, dark, config, notes) { open(Screen.Settings); open(Screen.More(l)) }
    @Test fun ajustes_perfil() = leaf(Leaf.PROFILE, notes = notes + ("nome" to "Lia Moura"))
    @Test fun ajustes_nome() = leaf(Leaf.NAME, dark = true)
    @Test fun ajustes_seguranca() = leaf(Leaf.SECURITY)
    @Test fun ajustes_privacidade() = leaf(Leaf.PRIVACY)
    @Test fun ajustes_valor_do_dia() = leaf(Leaf.DAY)
    @Test fun ajustes_notificacoes() = leaf(Leaf.NOTICES)
    @Test fun ajustes_aparencia() = leaf(Leaf.LOOK, dark = true)
    @Test fun ajustes_salvar_copia() = leaf(Leaf.SAVE_COPY)
    @Test fun ajustes_trazer_copia() = leaf(Leaf.BRING_COPY, dark = true)
    @Test fun ajustes_planilha() = leaf(Leaf.SHEET)
    @Test fun ajustes_ajuda() = leaf(Leaf.HELP)
    @Test fun ajustes_sobre() = leaf(Leaf.ABOUT)
    @Test fun ajustes_sobre_escuro() = leaf(Leaf.ABOUT, dark = true)
    @Test fun ajustes_politica() = leaf(Leaf.POLICY)
    @Test fun ajustes_termos() = leaf(Leaf.TERMS, dark = true)
    @Test fun ajustes_licencas() = leaf(Leaf.LICENSES)
    @Test fun ajustes_apagar() = leaf(Leaf.RESET)
    @Test fun letra_ajustes_valor_do_dia() = each { leaf(Leaf.DAY, config = it) }
    @Test fun letra_ajustes_sobre() = each { leaf(Leaf.ABOUT, dark = true, config = it) }
    @Test fun letra_ajustes_salvar_copia() = each { leaf(Leaf.SAVE_COPY, config = it) }
    private val extrato = "extrato-dezembro.ofx" to com.invisia.financeiro.export.StatementFile(listOf(
        com.invisia.financeiro.export.StatementLine(today.minusDays(1), -184_50, "Supermercado Bom Preço"), com.invisia.financeiro.export.StatementLine(today.minusDays(2), -120_00, "Posto Avenida"),
        com.invisia.financeiro.export.StatementLine(today.minusDays(2), 80_00, "Pix recebido, Carla"), com.invisia.financeiro.export.StatementLine(today.minusDays(3), -1_234_567_89, "Transferência enviada para a conta de investimento da corretora"),
    ), skipped = 1)
    private fun importar(dark: Boolean = false, config: DeviceConfig = DeviceConfig.PIXEL_6, start: Pair<String, com.invisia.financeiro.export.StatementFile>? = null, picked: Long? = null) =
        shot(dark, config) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = 40.dp)) { ImportScreen(engine, Actions.None, FileActions.None, Nav(), start, picked) } }
    @Test fun importar_claro() = importar()
    @Test fun importar_escuro() = importar(dark = true)
    @Test fun importar_erro() = importar(start = "foto.pdf" to com.invisia.financeiro.export.StatementFile(error = "Este arquivo não parece um extrato em OFX ou CSV. Nada foi mudado."))
    @Test fun importar_conta() = importar(start = extrato)
    @Test fun importar_conferir() = importar(start = extrato, picked = engine.book.accounts.first().id)
    @Test fun importar_conferir_escuro() = importar(dark = true, start = extrato, picked = engine.book.accounts.first().id)
    @Test fun importar_conferir_escondido() = hidden { importar(start = extrato, picked = engine.book.accounts.first().id) }
    @Test fun letra_importar() = each { importar(config = it) }
    @Test fun letra_importar_conferir() = each { importar(config = it, start = extrato, picked = engine.book.accounts.first().id) }
    @Test fun entrada() = app(Engine(Book(), today), notes = emptyMap())
    @Test fun entrada_nome() = shot { Welcome(emptyMap(), Actions.None, FileActions.None, start = 1) }
    @Test fun entrada_trazer() = shot { Welcome(emptyMap(), Actions.None, FileActions.None, start = 2) }
    @Test fun letra_entrada() = each { c -> app(Engine(Book(), today), config = c, notes = emptyMap()) }
    @Test fun letra_entrada_nome() = each { c -> shot(config = c) { Welcome(emptyMap(), Actions.None, FileActions.None, start = 1) } }
    @Test fun comeco_0() = app(Engine(Book(), today), notes = emptyMap())
    // ------------------------------------------------ nome e trava
    private fun door(can: Boolean, on: Boolean = false, back: Boolean = true) = object : Door { override val returning = back; override val hasLock = true; override val canLock = can; override val lockOn = on }
    private fun atDoor(door: Door, dark: Boolean = true, config: DeviceConfig = DeviceConfig.PIXEL_6, notes: Map<String, String> = this.notes, nav: Nav = Nav()) = shot(dark, config) { CompositionLocalProvider(LocalDoor provides door) { FinanceiroApp(calm, notes, DailySummary(true), null, nav, Actions.None, FileActions.None, "0.4.1") } }
    @Test fun nome_e_trava() = atDoor(door(true))
    @Test fun nome_e_trava_claro_pequena() = atDoor(door(true), dark = false, config = low)
    @Test fun nome_e_trava_letra_grande() = atDoor(door(true), config = bigFont)
    @Test fun nome_escrito_e_trava() = atDoor(door(true), notes = notes + ("nome" to "Lia Moura"))
    @Test fun nome_sem_trava() = atDoor(door(false))
    @Test fun nome_na_inicial() = atDoor(door(true), notes = notes + mapOf("nome" to "Lia Moura", "apresentado" to "1"))
    @Test fun trancada() = shot(true) { LockedScreen({}, {}) }
    @Test fun trancada_letra_grande_pequena() = shot(false, low.copy(fontScale = 2f)) { LockedScreen({}, {}) }
    @Test fun ajustes_trava_claro() = atDoor(door(true, on = true), dark = false, notes = notes + mapOf("nome" to "Lia", "apresentado" to "1"), nav = Nav().apply { open(Screen.Settings); open(Screen.More(Leaf.SECURITY)) })
    // ------------------------------------------------ a abertura, parada em cada momento
    private fun opening(ms: Int) = shot(true) { FinanceiroApp(Engine(Book(), today), emptyMap(), DailySummary(), null, Nav(), Actions.None, FileActions.None, "0.4.1"); Opening(ms) {} }
    @Test fun abertura_1_ponto() = opening(200)
    @Test fun abertura_2_c() = opening(550)
    @Test fun abertura_3_nome() = opening(1500)
    @Test fun abertura_4_cresce() = opening(2020)
    @Test fun abertura_5_vira_a_tela() = opening(2350)
    // ------------------------------------------------ a primeira vez
    private fun first(t: Topic, engine: Engine = simple, dark: Boolean = true, asking: Boolean = false, queue: List<String> = emptyList(), config: DeviceConfig = DeviceConfig.PIXEL_6) = app(engine, dark, config, mapOf("triagem" to Triage(t, asking, false, queue).text))
    @Test fun primeira_1_bancos() = app(Engine(Book(), today), notes = emptyMap())
    @Test fun primeira_1_bancos_letra_grande() = app(Engine(Book(), today), notes = emptyMap(), config = bigFont)
    @Test fun primeira_1_bancos_pequena() = app(Engine(Book(), today), notes = emptyMap(), config = low)
    @Test fun primeira_1_saldo_pequena() = first(Topic.MONEY, asking = true, queue = listOf("Santander"), config = low)
    @Test fun primeira_3_fatura_pequena_claro() = first(Topic.CARDS, dark = false, asking = true, queue = listOf("Santander"), config = low)
    @Test fun primeira_4_fixas_pequena() = first(Topic.FIXED, credit, config = low)
    @Test fun primeira_1_de_volta() = first(Topic.MONEY)
    @Test fun primeira_1_saldo() = first(Topic.MONEY, asking = true, queue = listOf("Santander", "Itaú"))
    @Test fun primeira_1_saldo_letra_grande() = first(Topic.MONEY, dark = false, asking = true, queue = listOf("Santander"), config = bigFont)
    @Test fun primeira_2_renda_claro() = first(Topic.INCOME, Engine(simple.book.copy(planned = emptyList()), today), dark = false)
    @Test fun primeira_2_mais() = first(Topic.INCOME)
    @Test fun primeira_3_cartoes_claro() = first(Topic.CARDS, dark = false)
    @Test fun primeira_3_fatura() = first(Topic.CARDS, asking = true, queue = listOf("Santander"))
    @Test fun primeira_3_parcelas() = first(Topic.CARDS, credit, asking = true, queue = listOf("roxo"))
    @Test fun primeira_4_fixas_claro() = first(Topic.FIXED, credit, dark = false)
    @Test fun primeira_5_assinaturas() = first(Topic.SUBS)
    @Test fun primeira_resumo() = first(Topic.CHECK, credit)
    @Test fun primeira_resumo_claro() = first(Topic.CHECK, credit, dark = false)
    @Test fun primeira_resumo_letra_grande() = first(Topic.CHECK, credit, config = bigFont)
    @Test fun lancar_debito() = panel(Panel.Add(Draft(amount = 6_97)))
    @Test fun lancar_claro() = panel(Panel.Add(Draft(amount = 25_90)), dark = false)
    @Test fun lancar_vazio_claro() = panel(Panel.Add(Draft()), dark = false)
    @Test fun lancar_quando() = panel(Panel.Add(Draft(amount = 18_00, step = "quando")), dark = false)
    @Test fun letra_lancar_quando() = each { panel(Panel.Add(Draft(amount = 18_00, step = "quando")), config = it) }
    @Test fun lancar_descricao() = panel(Panel.Add(Draft(amount = 18_00, step = "descricao")))
    @Test fun lancar_mais_claro() = panel(Panel.Add(Draft(amount = 18_00, source = Source(cardId = 1), step = "mais")), dark = false)
    @Test fun lancar_categorias() = panel(Panel.Add(Draft(amount = 18_00, step = "categoria")), dark = false)
    @Test fun letra_lancar_categorias() = each { panel(Panel.Add(Draft(amount = 18_00, step = "categoria")), many, config = it) }
    private fun asked(q: Question, entry: Entry, dark: Boolean = true, config: DeviceConfig = DeviceConfig.PIXEL_6) = shot(dark, config) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow), contentAlignment = Alignment.BottomCenter) { Column(Modifier.padding(top = 40.dp)) { QuestionView(engine, Asked(entry, q, listOf(q), false), {}) {} } }
    }
    private fun soon(kind: PlannedKind, name: String, value: Long) = Occurrence(Planned(90, kind, name, value, d(5, 1), Repeat.MONTHLY, accountId = 1), d(5, 1), d(5, 1), value)
    @Test fun pergunta_salario_adiantou() = asked(Question.IsPlanned(soon(PlannedKind.INCOME, "Salário", 3_200_00)), Entry(0, EntryKind.INCOME, 3_200_00, today, 1), dark = false)
    @Test fun pergunta_conta_paga_antes() = asked(Question.IsPlanned(soon(PlannedKind.EXPENSE, "Aluguel", 900_00)), Entry(0, EntryKind.EXPENSE, 900_00, today, 1))
    @Test fun letra_pergunta_outra_renda() = each { asked(Question.IsPlanned(soon(PlannedKind.INCOME, "Bico do sábado", 400_00)), Entry(0, EntryKind.INCOME, 400_00, today, 1), config = it) }
    @Test fun lancar_credito_claro() = panel(Panel.Add(Draft(amount = 1_000_00, source = Source(cardId = 1))), dark = false)
    @Test fun lancar_movi() = panel(Panel.Add(Draft(Verb.MOVED)))
    @Test fun lancar_celular_pequeno() = panel(Panel.Add(Draft(amount = 6_97)), config = small)
    @Test fun lancar_letra_grande() = panel(Panel.Add(Draft(amount = 6_97)), config = bigFont)
    @Test fun conta_do_dia() = app(engine) { open(Screen.Count) }
    @Test fun conta_do_dia_claro() = app(engine, dark = false) { open(Screen.Count) }
    @Test fun novo_cartao() = panel(Panel.AddBank(Panel.AddBank.Part.CARD))
    @Test fun novo_banco_claro() = panel(Panel.AddBank(), dark = false)
    @Test fun novo_banco_baixo() = panel(Panel.AddBank(), config = low)
    @Test fun lancar_baixo_claro() = panel(Panel.Add(Draft(amount = 1_234_567_89, source = Source(cardId = 1))), million, dark = false, config = low)
    @Test fun lancar_recebi() = panel(Panel.Add(Draft(Verb.GOT, 50_00)))
    @Test fun corrigir_parcelado_claro() = panel(Panel.Add(Draft(editing = book.entries.first { it.id == 4L })), dark = false)
    @Test fun corrigir_gasto_baixo() = panel(Panel.Add(Draft(editing = book.entries.first { it.id == 9L })), config = low)
    @Test fun parcela_antiga() = panel(Panel.OldInstallments(book.cards[1]))
    @Test fun parcela_antiga_baixo_claro() = panel(Panel.OldInstallments(book.cards[1]), dark = false, config = low)
    @Test fun cartao_claro_baixo() = app(engine, dark = false, config = low) { open(Screen.CardDetail(2)) }
    @Test fun contas_sete_digitos_claro() = app(million, dark = false, config = low) { open(Screen.Accounts) }
    @Test fun contas_letra_grande() = app(engine, config = bigFont) { open(Screen.Accounts) }
    @Test fun fixas() = app(saver) { open(Screen.Fixed) }
    @Test fun fixas_baixo_claro() = app(saver, dark = false, config = low) { open(Screen.Fixed) }
    @Test fun fixa_emprestimo_claro() = panel(Panel.Fixed("Empréstimo"), dark = false)
    @Test fun mudar_vencimento() = panel(Panel.Tweak(Source(cardId = 1), Panel.Tweak.What.DUE))
    @Test fun tirar_conta() = panel(Panel.Archive(Source(accountId = 1)))
    @Test fun conferir() = panel(Panel.Check(Source(accountId = 1)))
    @Test fun pagar() = panel(Panel.Pay(2, java.time.YearMonth.of(2026, 12)))
    @Test fun previsto() = panel(Panel.EditPlanned(kind = PlannedKind.INCOME))
    @Test fun previsto_o_que() = panel(Panel.EditPlanned())
    @Test fun previsto_mudar_claro() = panel(Panel.EditPlanned(engine.book.planned.first()), dark = false)
    @Test fun conta_de_guardar() = panel(Panel.EditAccount(kind = AccountKind.RESERVE))
    @Test fun conta_mudar_claro() = panel(Panel.EditAccount(engine.book.accounts[2]), dark = false)
    @Test fun corrigir_saldo_com_previsto() = panel(Panel.Check(Source(accountId = 1)), engine)
    @Test fun contas_sem_saldo() = app(Engine(unknown.book.copy(accounts = unknown.book.accounts.take(1), cards = emptyList(), entries = listOf(Entry(1, EntryKind.EXPENSE, 25_00, today, 1))), today)) { open(Screen.Accounts) }
    @Test fun hoje_depende_do_salario() = app(credit)
    @Test fun hoje_modo_desligado() = app(free)
    @Test fun plano_depende() = app(credit) { open(Screen.Plan) }
    @Test fun plano_depende_claro() = app(credit, dark = false) { open(Screen.Plan) }
    @Test fun plano_sem_entrada() = app(simple) { open(Screen.Plan) }
    @Test fun plano_reserva() = app(starter) { open(Screen.Plan) }
    @Test fun plano_metas() = app(saver) { open(Screen.Plan) }
    @Test fun plano_falta() = app(over) { open(Screen.Plan) }
    @Test fun plano_letra_grande() = app(credit, config = bigFont) { open(Screen.Plan) }
    /** Um livro para cada regra do valor do dia, com nomes de gente. */
    private fun counted(rule: PlanRule, balance: Cents, bill: Cents = 90_00, card: Cents = 0, limit: Cents = 0, from: LocalDate = today, more: List<Planned> = emptyList(), spent: Cents = 0): Engine {
        fun bill(id: Long, name: String, v: Cents, date: LocalDate) = Planned(id, PlannedKind.EXPENSE, name, v, date, Repeat.MONTHLY, accountId = 1)
        val b = Book(
            accounts = listOf(Account(1, null, "Santander", AccountKind.EVERYDAY, balance, from)), cards = if (card > 0) listOf(Card(3, null, "Nubank", limit, 3, 10, 1)) else emptyList(), categories = book.categories, settings = on,
            planned = listOf(Planned(1, PlannedKind.INCOME, "Salário", 3_000_00, d(5, 1), Repeat.MONTHLY, accountId = 1), bill(2, "Aluguel", 900_00, d(10, 1)), bill(3, "Luz", bill, d(20))) + more,
            entries = listOfNotNull(if (card > 0) Entry(1, EntryKind.CARD_OPENING, card, from, cardId = 3) else null, if (spent > 0) Entry(2, EntryKind.EXPENSE, spent, today, 1, categoryId = 1, description = "Mercado") else null),
        )
        return Engine(b, today).also { check(it.plan()!!.basis.rule == rule) { "${it.plan()!!.basis}" } }
    }
    @Test fun conta_regra_money() = app(counted(PlanRule.MONEY, 1_800_00, card = 630_00)) { open(Screen.Count) }
    @Test fun conta_regra_step_limite() = app(counted(PlanRule.STEP_LIMIT, 990_00, card = 1_200_00, spent = 20_00)) { open(Screen.Count) }
    @Test fun conta_regra_step_renda() = app(counted(PlanRule.STEP_INCOME, 1_000_00, card = 1_200_00, limit = 5_000_00, from = d(5))) { open(Screen.Count) }
    @Test fun conta_regra_step_salario() = app(counted(PlanRule.STEP_NEXT, 990_00, card = 1_200_00, more = listOf(Planned(9, PlannedKind.EXPENSE, "IPTU", 1_200_00, d(12, 1), accountId = 1)))) { open(Screen.Count) }
    @Test fun conta_regra_cash_conta() = app(counted(PlanRule.CASH_ACCOUNT, 400_00, more = listOf(Planned(9, PlannedKind.EXPENSE, "Conserto", 250_00, d(21), accountId = 1), Planned(10, PlannedKind.INCOME, "Décimo terceiro", 2_000_00, d(22), accountId = 1)))) { open(Screen.Count) }
    @Test fun conta_regra_cash_cartao() = app(counted(PlanRule.CASH_CARD, 990_00, card = 1_200_00, limit = 1_300_00)) { open(Screen.Count) }
    @Test fun conta_regra_short() = app(counted(PlanRule.SHORT, 60_00)) { open(Screen.Count) }
    @Test fun conta_passo_1_claro() = app(credit, dark = false) { open(Screen.Count) }
    @Test fun conta_falta() = app(broke) { open(Screen.Count) }
    @Test fun conta_passou_claro() = app(past, dark = false) { open(Screen.Count) }
    @Test fun conta_baixo() = app(engine, dark = false, config = low) { open(Screen.Count) }
    @Test fun conta_sete_digitos() = app(million, dark = false, config = low) { open(Screen.Count) }
    @Test fun conta_letra_grande() = app(engine, config = bigFont) { open(Screen.Count) }
    @Test fun conta_modo_desligado() = app(free) { open(Screen.Count) }
    @Test fun lancar_credito_depende() = panel(Panel.Add(Draft(amount = 50_00, source = Source(cardId = credit.book.cards.single().id))), credit)
    @Test fun separar_todo_mes() = panel(Panel.SetAside(amount = 100_00))
    @Test fun nova_meta() = panel(Panel.EditGoal())
}
