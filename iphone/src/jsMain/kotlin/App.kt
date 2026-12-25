package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.Step
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.app.Notice
import com.invisia.financeiro.app.NoticeAction
import com.invisia.financeiro.engine.Engine
import com.invisia.financeiro.ledger.DailySummary
import com.invisia.financeiro.web.El
import com.invisia.financeiro.web.Look
import com.invisia.financeiro.web.calm
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.delay
import org.w3c.dom.HTMLElement

internal val LocalNotice = staticCompositionLocalOf<Notice?> { null }

/** A mesma ordem de FinanceiroApp.kt: as perguntas da primeira vez, ou aba e telas por cima, painéis, e a faixa. */
@Composable
fun FinanceiroApp(engine: Engine, notes: Map<String, String>, notice: Notice?, nav: Nav, actions: Actions, files: FileActions, version: String, onNotice: (NoticeAction) -> Unit, onNoticeGone: (Long) -> Unit) {
    val heroState = remember(nav.life) { HeroState() }
    CompositionLocalProvider(LocalHeroState provides heroState, LocalNotice provides notice, LocalName provides notes["nome"].orEmpty()) {
        val triage = triageOf(notes, engine.book)
        val screen = nav.screens.lastOrNull()
        if (triage != null) nav.fresh = true
        val meeting = triage == null && !nav.fresh && meets(notes, LocalDoor.current)
        val home = triage == null && !meeting && screen == null && nav.tab == Tab.TODAY
        val place: Any = if (triage != null) "começo" else if (meeting) "nome" else screen ?: nav.tab
        El("div", Look("base" + if (triage != null || meeting) " em-perguntas" else if (!home) " dentro" else if (nav.line) " em-linha" else " em-casa", "", if (nav.panels.isEmpty()) emptyMap() else mapOf("inert" to ""))) {
            key(place) {
                El("main", Look(if (home || meeting || triage != null) "lugar" else "lugar abaixo-da-hora")) {
                    if (triage != null) TriageScreen(engine, triage, notes, actions, files, nav)
                    else if (meeting) MeetScreen(notes, actions)
                    else when (screen) {
                        null -> when (nav.tab) {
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
                        Screen.Settings -> SettingsScreen(engine, DailySummary(), notes, actions, files, nav, version)
                        is Screen.More -> if (screen.leaf == Leaf.IMPORT) ImportScreen(engine, actions, files, nav) else SettingsLeaf(engine, screen.leaf, DailySummary(), notes, actions, files, nav, version)
                        Screen.Categories -> CategoriesScreen(engine, nav)
                        Screen.Trash -> TrashScreen(engine, notes, actions, nav)
                        Screen.Plan -> PlanScreen(engine, actions, nav)
                    }
                }
            }
            if (triage == null && !meeting) BackHandler(nav.panels.isEmpty() && (nav.screens.isNotEmpty() || nav.tab != Tab.TODAY)) { nav.back() }
            if (triage == null && !meeting) GlassMenu(nav, light = false)
        }
        nav.panels.forEach { panel -> key(panel) { Sheet({ nav.dismiss(panel) }, scroll = panel !is Panel.Add) { PanelContent(engine, panel, actions, nav, notes) } } }
        val heard = notice?.takeIf { triage == null || saysInTriage(it.actions.map(NoticeAction::label)) }
        LaunchedEffect(notice?.id) { if (notice != null && heard == null) onNoticeGone(notice.id) }
        NoticeBar(heard, onNotice, onNoticeGone)
    }
}

@Composable
private fun PanelContent(engine: Engine, panel: Panel, actions: Actions, nav: Nav, notes: Map<String, String>) {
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

/** O painel que sobe de baixo. Fecha no X, tocando fora, arrastando a alça ou com Esc. */
@Composable
private fun Sheet(onClose: () -> Unit, scroll: Boolean, content: @Composable () -> Unit) {
    val close by rememberUpdatedState(onClose)
    val el = remember { arrayOfNulls<HTMLElement>(1) }
    BackHandler(true) { close() }
    DisposableEffect(Unit) {
        el[0]?.asDynamic()?.focus(js("({preventScroll:true})"))
        onDispose {
            // O painel já saiu da lista: quem desce é um retrato dele.
            val ghost = el[0]?.parentElement?.cloneNode(true) as? HTMLElement
            if (ghost != null && !calm) { ghost.classList.add("saindo"); ghost.setAttribute("aria-hidden", "true"); document.body!!.appendChild(ghost); window.setTimeout({ ghost.remove() }, 200) }
        }
    }
    El("div", Look("veu"), click = onClose) {
        El("section", Look("painel" + if (scroll) " rola" else "", "", mapOf("role" to "dialog", "aria-modal" to "true", "tabindex" to "-1")), click = {}, setup = { el[0] = it }) {
            El("div", Look("alca"), setup = { grip -> drag(grip, { el[0] }) { close() } }) { El("i"); IconAction(LedgerIcons.Close, "Fechar", tint = MaterialTheme.colorScheme.onSurfaceVariant) { close() } }
            content()
        }
    }
}

private fun drag(grip: HTMLElement, sheet: () -> HTMLElement?, close: () -> Unit) {
    var from: Double? = null; var moved = 0.0
    grip.addEventListener("pointerdown", { e -> if (e.target == grip || e.target.asDynamic().tagName == "I") { from = e.asDynamic().clientY as Double; moved = 0.0; grip.asDynamic().setPointerCapture(e.asDynamic().pointerId) } })
    grip.addEventListener("pointermove", { e -> from?.let { moved = maxOf(0.0, (e.asDynamic().clientY as Double) - it); sheet()?.style?.transform = "translateY(${moved}px)" } })
    fun end() { if (from == null) return; from = null; if (moved > 90) close() else sheet()?.style?.transform = "" }
    grip.addEventListener("pointerup", { end() }); grip.addEventListener("pointercancel", { moved = 0.0; end() })
}

@Composable
private fun NoticeBar(notice: Notice?, onAction: (NoticeAction) -> Unit, onGone: (Long) -> Unit) {
    LaunchedEffect(notice?.id) { notice?.let { delay(8_000); onGone(it.id) } }
    El("div", Look("faixas", "", mapOf("role" to "status", "aria-live" to "polite"))) {
        if (notice != null) key(notice.id) {
            El("div", Look("faixa")) {
                Text(hush(notice.text).glued(), style = MaterialTheme.typography.titleSmall)
                if (notice.actions.isNotEmpty()) Row { notice.actions.forEach { a -> Press(a.label, Modifier, "toque labelLarge") { onAction(a); onGone(notice.id) } } }
                El("i")
            }
        }
    }
}

internal const val NAME = "Cash Mode"
