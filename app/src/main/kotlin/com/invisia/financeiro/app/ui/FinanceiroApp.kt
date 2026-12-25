package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.app.Notice
import com.invisia.financeiro.app.NoticeAction
import com.invisia.financeiro.engine.Engine
import com.invisia.financeiro.ledger.DailySummary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun FinanceiroApp(
    engine: Engine?, notes: Map<String, String>, daily: DailySummary, notice: Notice?, nav: Nav, actions: Actions, files: FileActions, version: String,
    onNotice: (NoticeAction) -> Unit = {}, onNoticeGone: (Long) -> Unit = {},
) {
    // Enquanto os dados carregam, a cor é a mesma da abertura do Android: o fundo não pisca.
    Box(Modifier.fillMaxSize().background(if (engine == null) INK else MaterialTheme.colorScheme.background)) {
        if (engine == null) return@Box
        val heroState = remember { HeroState() }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, LocalHeroState provides heroState, LocalName provides notes["nome"].orEmpty()) {
            val triage = triageOf(notes, engine.book)
            val door = LocalDoor.current
            if (triage != null) nav.fresh = true
            val meeting = triage == null && !nav.fresh && meets(notes, door)
            val place = if (triage != null) Place.Start(triage) else if (meeting) Place.Meet else Place.Inside(nav.screens.lastOrNull(), nav.tab)
            // A primeira pergunta é amarela de ponta a ponta. Na inicial, quem decide é o bloco aceso.
            val yellow = triage?.lit(engine.book) == true
            // As boas-vindas e o nome são pretos nos dois temas: é a primeira tela que um estranho vê, e a hora e os botões do celular precisam aparecer nela.
            val black = meeting || triage != null && (greets(triage, notes, engine.book) || nav.naming && renames(triage, notes, engine.book))
            val top = if (black) INK else if (yellow) YELLOW else heroState.top.takeIf { place is Place.Inside && place.home }
            SystemBars(top, bottom = if (black) INK else if (yellow) YELLOW else heroState.foot.takeIf { place is Place.Inside && place.home })
            val menu = place is Place.Inside && nav.spot != null
            val backdrop = rememberBackdrop()
            Box(Modifier.fillMaxSize().feeds(backdrop.takeIf { menu })) { Places(place) { at ->
                when (at) {
                    is Place.Start -> TriageScreen(engine, at.triage, notes, actions, files, nav)
                    Place.Meet -> MeetScreen(notes, actions)
                    // A tela inicial vai até o alto do celular; as outras começam abaixo da hora e da bateria.
                    is Place.Inside -> Box(if (at.home) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding()) {
                        when (val screen = at.screen) {
                            null -> when (at.tab) {
                                Tab.TODAY -> TodayScreen(engine, notes, actions, nav)
                                Tab.COMING -> ComingScreen(engine, actions, nav)
                                Tab.MONTH -> MonthScreen(engine, nav)
                            }
                            Screen.Accounts -> AccountsScreen(engine, notes, nav)
                            Screen.Income -> IncomeScreen(engine, notes, actions, nav)
                            is Screen.AccountDetail -> AccountScreen(engine, screen.id, nav)
                            is Screen.CardDetail -> CardScreen(engine, screen.id, nav)
                            Screen.Repeats -> RepeatsScreen(engine, nav)
                            Screen.Subscriptions -> SubscriptionsScreen(engine, nav)
                            Screen.Count -> CountScreen(engine, nav)
                            Screen.Fixed -> FixedScreen(engine, actions, nav)
                            Screen.Settings -> SettingsScreen(engine, daily, notes, actions, files, nav, version)
                            is Screen.More -> if (screen.leaf == Leaf.IMPORT) ImportScreen(engine, actions, files, nav) else SettingsLeaf(engine, screen.leaf, daily, notes, actions, files, nav, version)
                            Screen.Categories -> CategoriesScreen(engine, nav)
                            Screen.Trash -> TrashScreen(engine, notes, actions, nav)
                            Screen.Plan -> PlanScreen(engine, actions, nav)
                        }
                    }
                }
            } }
            if (menu) GlassMenu(nav, light = if (place is Place.Inside && place.home) heroState.top == INK else MaterialTheme.colorScheme.background == INK, plain = place is Place.Inside && place.home, backdrop = backdrop)
            if (triage == null && !meeting) BackHandler(nav.panels.isEmpty() && (nav.screens.isNotEmpty() || nav.tab != Tab.TODAY)) { nav.back() }
            CompositionLocalProvider(LocalNotice provides notice) { nav.panels.forEach { panel -> key(panel) { PanelSheet({ nav.close(panel) }, scroll = panel !is Panel.Add, behind = top, held = { panel == nav.panels.lastOrNull() && nav.guard?.invoke() == true }) { PanelContent(engine, panel, actions, nav, notes) } } } }
        }
        // Na tela inicial acesa, o alto é o único lugar vazio: embaixo estão os avisos e os botões.
        val first = triageOf(notes, engine.book) != null
        // Na tela inicial, o único lugar sem botão é logo abaixo do menu: embaixo estão os avisos, "Ver a conta" e o botão de lançar.
        val home = !first && nav.screens.isEmpty() && nav.tab == Tab.TODAY; val high = home && !nav.line
        val heard = notice?.takeIf { !first || saysInTriage(it.actions.map(NoticeAction::label)) }
        LaunchedEffect(notice?.id) { if (notice != null && heard == null) onNoticeGone(notice.id) }
        NoticeBar(heard, high, if (home) 116.dp else if (first) 84.dp else 12.dp, Modifier.align(if (high) Alignment.TopCenter else Alignment.BottomCenter), onNotice, onNoticeGone)
    }
}

/** A faixa também precisa aparecer dentro do painel, que cobre a tela. */
internal val LocalNotice = staticCompositionLocalOf<Notice?> { null }

@Composable
internal fun PanelContent(engine: Engine, panel: Panel, actions: Actions, nav: Nav, notes: Map<String, String> = emptyMap()) {
    val close = { nav.close(panel) }
    when (panel) {
        is Panel.Add -> {
            // Fechar sem salvar não perde o que foi digitado.
            val fresh = panel.draft == Draft()
            val kept = remember { if (fresh) nav.kept(engine.today) else null }
            val start = remember { kept ?: panel.draft.toForm(engine) }
            EntryPanel(engine, panel.draft, actions, nav, start, kept != null, { if (fresh) nav.keep(it, engine.today) }, close)
        }
        Panel.Notices -> NoticesPanel(engine, notes, actions, nav, close)
        Panel.Setup -> SetupPanel(engine, notes, actions, nav, close)
        is Panel.EditAccount -> AccountPanel(engine, panel, actions, nav, close)
        is Panel.AddBank -> AddBankPanel(engine, panel, actions, nav, close)
        is Panel.Tweak -> TweakPanel(engine, panel, actions, close)
        is Panel.Fixed -> FixedPanel(engine, panel, actions, nav, close)
        is Panel.Subscribe -> SubscribePanel(engine, panel, actions, nav, close)
        is Panel.EditCategory -> CategoryPanel(engine, panel, actions, close)
        is Panel.Check -> CheckPanel(engine, panel, actions, nav, close)
        is Panel.Pay -> PayPanel(engine, panel, actions, nav, close)
        is Panel.EditPlanned -> PlannedPanel(engine, panel, actions, nav, close)
        is Panel.Happened -> HappenedPanel(engine, panel.occurrence, actions, nav, close)
        is Panel.ChangeOnce -> ChangeOncePanel(engine, panel.occurrence, actions, close)
        is Panel.Archive -> ArchivePanel(engine, panel.source, actions, nav, close)
        is Panel.Restore -> RestorePanel(engine, panel.entry, actions, close)
        is Panel.SetAside -> SetAsidePanel(engine, panel, actions, close)
        is Panel.EditGoal -> GoalPanel(engine, panel, actions, close)
        is Panel.OldInstallments -> OldInstallmentsPanel(engine, panel.card, panel.existing, actions, close)
        is Panel.Remove -> RemovePanel(engine, panel.entry, actions, close)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PanelSheet(onClose: () -> Unit, scroll: Boolean, behind: Color?, held: () -> Boolean, content: @Composable () -> Unit) {
    // Com mudança sem salvar, o painel não some: ele pergunta primeiro.
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden || !held() }); val scope = rememberCoroutineScope()
    // Pelo X ou pelo voltar: com mudança sem salvar, quem segura pergunta antes.
    val leave = { if (!held()) { scope.launch { state.hide() }.invokeOnCompletion { onClose() } }; Unit }
    ModalBottomSheet(
        onClose, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentColor = MaterialTheme.colorScheme.onSurface,
        // Com o gesto de voltar previsível, o painel do Material fecha inteiro e passa por cima dos passos de dentro. Aqui quem cuida do voltar é o app:
        // o passo aberto registra o seu depois deste, e por isso responde primeiro.
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
        // O puxador e o X dividem a mesma faixa, como no iPhone: quem não conhece o gesto de puxar tem onde tocar para fechar.
        dragHandle = {
            Box(Modifier.fillMaxWidth().height(36.dp)) {
                Box(Modifier.align(Alignment.TopCenter).padding(top = 10.dp).size(36.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
                // O botão tem 48 dp e desce 12 dp sobre o canto que os painéis deixam livre.
                IconAction(LedgerIcons.Close, "Fechar", Modifier.align(Alignment.TopEnd).padding(end = 6.dp).wrapContentHeight(Alignment.Top, unbounded = true), tint = MaterialTheme.colorScheme.onSurfaceVariant) { leave() }
            }
        },
    ) {
        CoverThisWindow()
        PanelBars(behind ?: MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.surfaceContainerLow)
        BackHandler { leave() }
        // No celular baixo, o Lançar encolhe teclas e espaços e usa um valor menor: a frase do dia, a conta e a data cabem sem rolar.
        val snug = !scroll && lowScreen()
        val type = MaterialTheme.typography
        MaterialTheme(typography = if (snug) type.copy(displayMedium = type.displaySmall) else type) {
            CompositionLocalProvider(LocalSnug provides snug) {
                Column(Modifier.fillMaxWidth().imePadding().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).navigationBarsPadding()) { content() }
            }
        }
    }
}

/** Um lugar do app por vez, para a troca entre eles ter sempre o mesmo gesto. */
private sealed interface Place {
    data class Start(val triage: Triage) : Place
    data object Meet : Place
    data class Inside(val screen: Screen?, val tab: Tab) : Place {
        val home get() = screen == null && tab == Tab.TODAY
    }
}

private fun counting(at: Place) = at is Place.Inside && at.screen == Screen.Count

/** O lugar antigo some em 90 ms, o novo aparece em 180 ms e os blocos dele sobem em sequência. */
@Composable
private fun Places(place: Place, content: @Composable (Place) -> Unit) {
    // As perguntas são um lugar só: quem troca é a resposta.
    val same = { at: Place -> if (at is Place.Start) "começo" else at }
    if (!motionOn()) { key(same(place)) { content(place) }; return }
    AnimatedContent(
        place, Modifier.fillMaxSize(),
        transitionSpec = {
            // O número é o mesmo nas duas telas e sobe de uma para a outra: com as duas à vista, apareciam dois, um sobre o outro.
            if (counting(initialState) || counting(targetState)) (EnterTransition.None togetherWith ExitTransition.None).using(null)
            else (fadeIn(tween(Motion.QUICK, easing = LinearEasing)) togetherWith fadeOut(tween(Motion.TAP, easing = Motion.Leave))).using(null)
        },
        label = "lugar", contentKey = same,
    ) { at ->
        val entrance = remember { Entrance() }
        LaunchedEffect(entrance) { repeat(3) { withFrameNanos { } }; entrance.open = false }
        CompositionLocalProvider(LocalEntrance provides entrance) { content(at) }
    }
}

@Composable
private fun NoticeBar(notice: Notice?, high: Boolean, foot: Dp, modifier: Modifier, onAction: (NoticeAction) -> Unit, onGone: (Long) -> Unit) {
    var shown by remember { mutableStateOf(notice) }
    if (notice != null) shown = notice
    val accessibility = LocalAccessibilityManager.current
    val left = remember { Animatable(1f) }
    val moving = motionOn()
    LaunchedEffect(notice?.id) {
        val n = notice ?: return@LaunchedEffect
        val time = accessibility?.calculateRecommendedTimeoutMillis(8_000, containsText = true, containsControls = n.actions.isNotEmpty()) ?: 8_000
        left.snapTo(1f)
        // O traço que encurta mostra quanto tempo ainda há para desfazer.
        if (moving) launch { left.animateTo(0f, tween(time.coerceAtMost(600_000).toInt(), easing = LinearEasing)) }
        delay(time)
        onGone(n.id)
    }
    val line = MaterialTheme.colorScheme.inversePrimary
    AnimatedVisibility(notice != null, modifier.then(if (high) Modifier.statusBarsPadding().padding(top = MENU_HIGH + 11.dp) else Modifier.navigationBarsPadding().padding(bottom = foot)).padding(horizontal = 12.dp), slideInVertically(tween(Motion.BASE, easing = Motion.Rise)) { if (high) -it * 2 else it * 2 }, slideOutVertically(tween(Motion.QUICK, easing = Motion.Leave)) { if (high) -it * 2 else it * 2 }) {
        shown?.let { n ->
            Column(
                Modifier.fillMaxWidth().shadow(12.dp, MaterialTheme.shapes.medium).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.inverseSurface).border(1.dp, Color(0xFF5E5E5E), MaterialTheme.shapes.medium)
                    .drawBehind { drawRect(line, Offset(0f, size.height - 3.dp.toPx()), Size(size.width * left.value, 3.dp.toPx())) }
                    .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = if (n.actions.isEmpty()) 14.dp else 4.dp),
            ) {
                Text(hush(n.text).glued(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.inverseOnSurface)
                if (n.actions.isNotEmpty()) Row { n.actions.forEach { a -> TextAction(a.label, color = MaterialTheme.colorScheme.inversePrimary) { onAction(a); onGone(n.id) } } }
            }
        }
    }
}
