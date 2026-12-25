package com.invisia.financeiro.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import java.time.LocalDate

/* Sair do aperto aos poucos: docs/EXPERIENCIA.md, seção 10. Nenhuma conta aqui; todo número vem de Engine.plan(). */

// -------------------------------------------------------------------- palavras

private val Stage.title get() = when (this) {
    Stage.CLOSE_MONTH -> "Fechar o mês sem faltar"
    Stage.DEPEND_LESS -> "Depender menos do próximo salário"
    Stage.RESERVE -> "Começar uma reserva"
    Stage.GOALS -> "Guardar para seus planos"
}

/** O herói de Hoje no modo que organiza. */
internal fun planHero(engine: Engine, o: Overview, plan: Plan): Hero {
    val until = engine.dateText(plan.until)
    val short = plan.short
    val cash = plan.cashToday
    return when {
        plan.dayBudget == 0L && short != null -> Hero("Hoje, melhor não gastar", 0, "A partir de ${shortDate(short.date)} falta dinheiro. Até $until, ${if (short.missing == 0L) "o saldo zera" else "faltam ${money(short.missing)}"}.", true)
        plan.remaining < 0 && plan.dayBudget > 0 -> Hero("Você passou do valor de hoje", -plan.remaining, "Amanhã dá para gastar ${money(o.tomorrow)}.", true)
        plan.dayBudget == 0L -> Hero(
            "Hoje, melhor guardar", 0,
            if (plan.reason == PlanReason.SPREAD) "O mês que vem já está apertado. O que ficar agora ajuda lá."
            else plan.payday?.let { "O combinado deste mês já foi usado. Em ${shortDate(it)} começa outro." } ?: "O que você tem já está todo separado.", true,
        )
        plan.remaining == 0L -> Hero("Por hoje, deu", 0, "Amanhã dá para gastar ${money(o.tomorrow)}.", false)
        else -> Hero(
            "Hoje você pode gastar", plan.remaining,
            when {
                cash != null && cash > 0 -> "O resto é no cartão e sai do próximo salário."
                cash != null -> "O dinheiro da conta já tem dono. No cartão, o gasto sai do próximo salário."
                plan.reason == PlanReason.STEP -> "Cabe na sua renda e já tira um pouco do que o cartão leva do próximo salário."
                plan.payday == null -> "Para durar até $until, com contas e cartão já descontados."
                plan.reason == PlanReason.SPREAD -> "Já separa um pouco para o mês que vem."
                plan.reason == PlanReason.CASH -> "É o que cabe na conta até entrar mais dinheiro."
                else -> "Contas e cartão já descontados, até $until."
            },
            false,
        )
    }
}

// -------------------------------------------------------------------- cards de Hoje

@Composable
internal fun MonthCard(engine: Engine, plan: Plan, nav: Nav) = Block(onClick = { nav.open(Screen.Plan) }) {
    val short = plan.short
    val next = plan.next
    // Com o salário adiantado, o dinheiro vai até o seguinte, mais de um mês à frente: "este mês" já não diz isso.
    Text(if (next == null) "Para durar até ${engine.dateText(plan.until)}" else if (plan.daysLeft > 31) "Até o próximo salário" else "Para fechar este mês", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    VSpace(4.dp)
    when {
        short != null -> {
            Hint("Faltam até ${shortDate(plan.until)}")
            Money(short.missing, MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.error)
        }
        plan.slack > 0 -> {
            Hint(if (next == null) "Ainda dá para gastar" else "Ainda dá para gastar até ${shortDate(plan.until)}, sem tocar no próximo salário")
            Money(plan.slack, MaterialTheme.typography.displaySmall)
            Hint(
                when {
                    plan.allowance > 0 -> "Passou disso, o gasto já sai dele."
                    plan.heldBack -> "O valor do dia usa menos, para ${if (plan.reason == PlanReason.CASH) "caber na conta" else "guardar para o mês que vem"}."
                    else -> "São ${money(plan.slackPerDay)} por dia."
                },
            )
        }
        next != null -> Hint("O dinheiro deste mês já tem dono. O que você gastar agora sai do próximo salário.")
        else -> Hint("O que você tem já está todo separado para contas e cartão.")
    }
    if (next != null) {
        VSpace(14.dp); Divider(); VSpace(12.dp)
        NextSalaryBlock(next, plan)
    }
    Text("Ver meu plano", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun ColumnScope.NextSalaryBlock(next: NextSalary, plan: Plan) {
    Text("Próximo salário, ${shortDate(next.date)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    VSpace(8.dp)
    ShareBar(next.fixedShare, next.purchasesShare)
    VSpace(8.dp)
    Legend(MaterialTheme.colorScheme.secondary, "Contas fixas", "${next.fixedShare}%", next.fixed)
    Legend(MaterialTheme.colorScheme.primary, "Compras já feitas", "${next.purchasesShare}%", next.purchases)
    if (plan.allowance > 0 && plan.short == null && next.purchases < plan.allowance) Hint("Seguindo o valor do dia, as compras chegam a ${money(plan.forecast)} até lá.${if (plan.before > plan.forecast) " Sem essa ajuda, seriam ${money(plan.before)}." else ""}")
    else if (next.purchases == 0L && plan.purchases > 0) Hint("Os ${money(plan.purchases)} do cartão já têm dinheiro separado.")
}

/** Quanto do salário já tem dono. O que falta da barra está livre. */
@Composable
private fun ShareBar(fixed: Int, purchases: Int) {
    val scheme = MaterialTheme.colorScheme
    val a = fixed.coerceIn(0, 100)
    val b = purchases.coerceIn(0, 100 - a)
    // A barra cresce até o valor novo, para a mudança ser vista.
    val spec = if (motionOn()) tween<Float>(400, easing = Motion.Glide) else snap()
    val wa by animateFloatAsState(a.toFloat(), spec, label = "fixas")
    val wb by animateFloatAsState(b.toFloat(), spec, label = "compras")
    Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(scheme.surfaceContainerHighest).clearAndSetSemantics { }) {
        if (wa > 0.01f) Box(Modifier.weight(wa).fillMaxHeight().background(scheme.secondary))
        if (wb > 0.01f) Box(Modifier.weight(wb).fillMaxHeight().background(scheme.primary))
        if (wa + wb < 99.99f) Box(Modifier.weight(100 - wa - wb))
    }
}

@Composable
private fun Legend(color: Color, label: String, share: String, value: Cents) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(color)); HSpace(8.dp)
    Text("$label · $share", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    HSpace(8.dp)
    Text(money(value).glued(), style = MaterialTheme.typography.titleSmall, color = Ledger.colors.money)
}

// -------------------------------------------------------------------- de onde vem

@Composable
internal fun MonthLines(plan: Plan, result: Boolean = true) {
    val p = plan.parts
    Sum("Você tem hoje", p.balance)
    if (p.income != 0L) Sum("+ Ainda entra, certo", p.income)
    if (p.statements != 0L) Sum("− Faturas até ${shortDate(plan.until)}", p.statements)
    if (p.fixed != 0L) Sum("− Contas até ${shortDate(plan.until)}", p.fixed)
    if (p.transfers != 0L) Sum(if (p.transfers < 0) "− Separado para guardar" else "+ Vem do guardado", Math.abs(p.transfers))
    if (p.scheduled != 0L) Sum(if (p.scheduled < 0) "− Já marcado para outro dia" else "+ Já marcado para outro dia", Math.abs(p.scheduled))
    if (plan.purchases != 0L) Sum("− Já comprado no cartão", plan.purchases)
    if (result) Sum(if (plan.slack < 0 && plan.short != null) "= Faltam, contando o cartão" else if (plan.slack < 0) "= Já sai do próximo salário" else "= Sem usar o próximo salário".takeIf { plan.next != null } ?: "= Dá para gastar", Math.abs(plan.slack), strong = true)
}

/** Por que o valor do dia é este, conforme a regra que o motor usou. */
internal fun basisWords(engine: Engine, plan: Plan): String {
    val b = plan.basis
    val until = engine.dateText(b.until)
    if (b.rule != PlanRule.SHORT && b.total < 0) return "A conta ficou abaixo de zero, então o valor do dia é zero."
    return when (b.rule) {
        PlanRule.MONEY -> if (plan.payday == null) "Para durar até $until." else "De hoje a $until, só com o dinheiro que você já tem."
        PlanRule.SPREAD -> "Seu dinheiro e o próximo salário precisam durar juntos até $until. Por isso o salário não aumenta o valor do dia sozinho."
        PlanRule.STEP_LIMIT -> "O limite deste mês é quanto das compras pode ficar para o próximo salário pagar." + if (plan.step > 0) " Ele já vem ${money(plan.step)} menor, para o salário chegar mais inteiro." else ""
        PlanRule.STEP_INCOME -> "É o que a sua renda aguenta por dia, em um mês comum."
        PlanRule.STEP_NEXT -> "O próximo salário só cobre isto."
        PlanRule.CASH_ACCOUNT -> b.cardTurns?.let { "É o que cabe na conta até o cartão virar, em ${shortDate(it)}." } ?: "É o que cabe na conta até $until."
        PlanRule.CASH_CARD -> "É o que cabe na conta e no limite do cartão."
        PlanRule.SHORT -> (if (b.tight == b.until) "" else "Começa a faltar em ${shortDate(b.tight!!)}. ") + "Não sobra para dividir: faltam ${money(-b.total)} no pior dia, ${shortDate(b.until)}. Por isso o valor do dia é zero."
    }
}

// -------------------------------------------------------------------- meu plano

@Composable
fun PlanScreen(engine: Engine, actions: Actions, nav: Nav) {
    if (Eye.shut) { HiddenPage("Meu plano", "O plano está escondido", "Ele é feito", nav::back); return }
    val plan = remember(engine) { engine.plan() }
    val history = heavy(engine, emptyList()) { engine.planHistory() }
    Page {
        item { TopBar("Meu plano", nav::back) }
        if (plan == null || engine.book.accounts.any { !it.archived && it.countsAsFree && it.balancePending }) {
            item { Empty("Conte quanto você tem na conta e eu monto o plano.", "Contas e cartões") { nav.open(Screen.Accounts) } }
            return@Page
        }
        item { StageCard(plan, actions, nav) }
        item {
            Block {
                SectionTitle("Este mês, até ${engine.dateText(plan.until)}")
                MonthLines(plan)
                if (plan.spare > 0 && plan.next != null) Hint("Seguindo o valor do dia, ainda sobram ${money(plan.spare)} em ${shortDate(plan.until)}.", Modifier.padding(top = 6.dp))
            }
        }
        item {
            Block {
                val next = plan.next
                if (next != null) {
                    NextSalaryBlock(next, plan)
                    if (next.saving > 0) Sum("Separado para guardar", next.saving)
                    } else {
                    SectionTitle("Tem uma entrada que se repete?")
                    Hint("Com ela, o plano mostra quanto do próximo dinheiro já tem dono.")
                    SoftButton("Contar o que entra", Modifier.padding(top = 8.dp)) { nav.open(Panel.EditPlanned(kind = PlannedKind.INCOME)) }
                }
            }
        }
        if (history.isNotEmpty() && history.any { it.purchases > 0 }) item {
            Block {
                SectionTitle("Compras que sobraram para cada salário")
                history.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(shortDate(m.payday), Modifier.weight(0.28f), style = MaterialTheme.typography.bodyMedium)
                        Box(Modifier.weight(0.4f)) { Meter(m.share / 100f, over = false) }
                        Text(money(m.purchases).glued(), Modifier.weight(0.42f), style = MaterialTheme.typography.titleSmall, color = Ledger.colors.money, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                    }
                }
                Hint("Quanto menor a barra, mais do salário é seu quando cai.", Modifier.padding(top = 6.dp))
            }
        }
        item {
            Block {
                SectionTitle("Metas", action = "+ Meta") { nav.open(Panel.EditGoal()) }
                if (plan.goals.isEmpty()) Hint("Um nome, um valor e uma data. O dinheiro fica guardado, fora do valor do dia.")
                plan.goals.forEach { GoalLine(engine, it, nav) }
            }
        }
}
}

@Composable
private fun StageCard(plan: Plan, actions: Actions, nav: Nav) = Block {
    val number = plan.stage.ordinal + 1
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..Stage.entries.size).forEach { i -> Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(if (i <= number) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)) }
    }
    Hint("Etapa $number de ${Stage.entries.size}", Modifier.padding(top = 10.dp))
    Text(plan.stage.title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
    VSpace(8.dp)
    @Composable fun say(text: String) = Text(text.glued(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    val short = plan.short
    val over = plan.fixedOver
    when (plan.stage) {
        Stage.CLOSE_MONTH -> {
            if (over != null) say("Contas fixas e parcelas passam da sua renda em ${money(over)} por mês. Cortar gasto pequeno não resolve: é preciso mexer em uma conta fixa ou na renda.")
            if (short != null) { if (over != null) VSpace(8.dp); say("Faltam ${money(short.missing)} até ${shortDate(plan.until)}. Veja qual conta dá para adiar, combinando antes de vencer, e o que pode virar dinheiro até lá.") }
            SoftButton("Ver o que vem aí", Modifier.padding(top = 12.dp)) { nav.go(Tab.COMING) }
        }
        Stage.DEPEND_LESS -> {
            say("Próximo passo: chegar ao salário de ${shortDate(plan.payday!!)} com no máximo ${money(plan.allowance)} em compras. Sem mudar nada, seriam ${money(plan.before)}.")
            Hint("Seguindo o valor do dia, você chega lá. Dinheiro extra adianta o caminho.", Modifier.padding(top = 8.dp, bottom = 10.dp))
            StepPicker(plan.stepPercent, actions)
        }
        Stage.RESERVE -> {
            val mark = if (plan.reserveTarget == 0L) "Conte o que entra e as contas que se repetem, e eu sugiro quanto." else if (plan.reserve < plan.reserveFirst) "Primeira marca: ${money(plan.reserveFirst)}." else "Próxima marca: ${money(plan.reserveTarget)}, um mês de contas fixas."
            if (plan.typical.saving > 0) say("Você separa ${money(plan.typical.saving)} por mês antes de gastar. Continue assim. $mark")
            else if (plan.suggestedSaving > 0) {
                say("Próximo passo: separar ${money(plan.suggestedSaving)} no dia do salário, antes de gastar. $mark")
                SoftButton("Separar todo mês", Modifier.padding(top = 12.dp)) { nav.open(Panel.SetAside(amount = plan.suggestedSaving)) }
            } else say("O que sobrar no fim do mês pode virar a sua reserva. $mark")
            if (plan.reserveFirst > 0) {
                VSpace(12.dp); Meter(plan.reserveProgress / 100f, over = false)
                Hint("Na reserva: ${money(plan.reserve)}", Modifier.padding(top = 6.dp))
            }
        }
        Stage.GOALS -> {
            say("Sua reserva cobre um mês de contas fixas. ${if (plan.goals.isEmpty()) "Próximo passo: dar nome a um plano." else "Agora é seguir as metas."}")
            if (plan.goals.isEmpty()) SoftButton("Criar uma meta", Modifier.padding(top = 12.dp)) { nav.open(Panel.EditGoal()) }
            else if (plan.suggestedSaving > 0) SoftButton("Separar todo mês", Modifier.padding(top = 12.dp)) { nav.open(Panel.SetAside(plan.goals.first().goal.accountId, plan.suggestedSaving)) }
        }
    }
}

@Composable
internal fun StepPicker(percent: Int, actions: Actions) = Column {
    Segments(listOf(5 to "Leve", 10 to "Normal", 20 to "Firme"), percent) { actions.setStep(it) }
    Hint("Do que sobra depois das contas fixas, $percent% vão para depender menos do cartão.", Modifier.padding(vertical = 8.dp))
}

@Composable
private fun GoalLine(engine: Engine, g: GoalProgress, nav: Nav) = Column(Modifier.padding(vertical = 8.dp)) {
    Line(engine.book.accountName(g.goal.accountId), subtitle = "${money(g.saved)} de ${money(g.goal.target)}${g.goal.until?.let { ", até ${engine.dateText(it)}" }.orEmpty()}", onClick = { nav.open(Panel.EditGoal(g.goal)) }) {
        Text("${g.percent}%", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
    Meter(g.percent / 100f, over = false)
    val need = g.perMonth
    when {
        g.missing == 0L -> Hint("Chegou lá.", Modifier.padding(top = 6.dp))
        need == null -> if (g.planned > 0) Hint("Você separa ${money(g.planned)} por mês.", Modifier.padding(top = 6.dp))
        g.planned >= need -> Hint("Você separa ${money(g.planned)} por mês. Dá tempo.", Modifier.padding(top = 6.dp))
        else -> Hint("Para dar tempo, ${money(need)} por mês${if (g.planned > 0) ". Hoje são ${money(g.planned)}" else ""}. Se apertar, mude a data.", Modifier.padding(top = 6.dp))
    }
    if (g.missing > 0 && g.planned == 0L) TextAction("Separar todo mês") { nav.open(Panel.SetAside(g.goal.accountId, need ?: 0)) }
}

// -------------------------------------------------------------------- painéis

/** Guardar primeiro: vira um "Vou guardar" no dia do salário, que sai da conta antes do valor do dia. */
@Composable
internal fun SetAsidePanel(engine: Engine, panel: Panel.SetAside, actions: Actions, onClose: () -> Unit) {
    val book = engine.book
    val plan = remember(engine) { engine.plan() }
    val places = book.accounts.filter { !it.archived && !it.countsAsFree }
    var amount by remember { mutableStateOf<Cents?>(panel.amount.takeIf { it > 0 }) }
    var to by remember { mutableStateOf(panel.accountId ?: places.firstOrNull { it.kind == AccountKind.RESERVE }?.id) }
    var error by remember { mutableStateOf<String?>(null) }
    val day = plan?.payday ?: engine.today.plusDays(1)
    val from = engine.mainAccount()?.id
    val draft = amount?.takeIf { it > 0 }?.let { Planned(0, PlannedKind.TRANSFER, "Guardar", it, day, Repeat.MONTHLY, accountId = from, toAccountId = to) }
    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Separar todo mês", style = MaterialTheme.typography.headlineSmall)
        Hint("Sai no dia ${day.dayOfMonth}, antes do valor do dia. Comece com pouco: dá para mudar quando quiser.")
        MoneyField(amount, { amount = it; error = null }, "Quanto por mês", error = error)
        if (places.isNotEmpty()) {
            Text("Para onde?", style = MaterialTheme.typography.titleMedium)
            places.forEach { a -> Chip(book.label(Source(accountId = a.id)), to == a.id) { to = a.id } }
            if (places.none { it.kind == AccountKind.RESERVE }) Chip("Nova reserva", to == null) { to = null }
        } else Hint("Crio um guardado chamado Reserva. Não é uma conta de banco: é só para o app saber que esse dinheiro não é de gastar.")
        PrimaryButton("Separar todo mês") {
            val value = draft
            if (value == null) error = "Informe o valor"
            else if (to != null) actions.savePlanned(value.copy(name = "Guardar: ${book.accountName(to)}")) { onClose() }
            else actions.saveAccount(Account(0, null, "Reserva", AccountKind.RESERVE, 0, engine.today)) { id -> actions.savePlanned(value.copy(name = "Guardar: Reserva", toAccountId = id)) { onClose() } }
        }
    }
}

@Composable
internal fun GoalPanel(engine: Engine, panel: Panel.EditGoal, actions: Actions, onClose: () -> Unit) {
    val book = engine.book
    val old = panel.existing
    val taken = book.settings.goals.map { it.accountId }.toSet()
    val places = book.accounts.filter { !it.archived && !it.countsAsFree && it.id !in taken }
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf(old?.target) }
    var saved by remember { mutableStateOf<Cents?>(null) }
    var until by remember { mutableStateOf<LocalDate?>(old?.until) }
    var place by remember { mutableStateOf(old?.accountId) }
    var pick by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (old == null) "Nova meta" else book.accountName(old.accountId), style = MaterialTheme.typography.headlineSmall)
        if (old == null && places.isNotEmpty()) {
            Chip("Guardado novo", place == null) { place = null }
            places.forEach { a -> Chip("Usar ${a.name}", place == a.id) { place = a.id } }
        }
        if (place == null) Field(name, { name = it; error = null }, "Para quê? (viagem, notebook...)")
        MoneyField(target, { target = it; error = null }, "Quanto precisa ter")
        if (place == null) MoneyField(saved, { saved = it }, "Já tem algo guardado para isso?", hint = "Fora das contas que você já anotou.")
        BorderedRow(onClick = { pick = true }) { Text("Até quando?", Modifier.weight(1f)); Text(until?.let { "${shortDate(it)}/${it.year}" } ?: "Sem data", color = MaterialTheme.colorScheme.primary) }
        ErrorText(error)
        PrimaryButton("Pronto") {
            val value = target ?: 0
            val where = place
            when {
                value <= 0 -> error = "Informe o valor da meta"
                where != null -> actions.saveGoal(Goal(where, value, until)) { onClose() }
                name.isBlank() -> error = "Dê um nome"
                else -> actions.saveAccount(Account(0, null, name.trim(), AccountKind.LOCKED, saved ?: 0, engine.today)) { id -> actions.saveGoal(Goal(id, value, until)) { onClose() } }
            }
        }
        if (old != null) TextAction("Tirar a meta", color = MaterialTheme.colorScheme.onSurfaceVariant) { actions.removeGoal(old); onClose() }
    }
    if (pick) PickDate(until ?: engine.today.plusMonths(6), onClose = { pick = false }, first = engine.today.plusDays(1)) { until = it; pick = false }
}
