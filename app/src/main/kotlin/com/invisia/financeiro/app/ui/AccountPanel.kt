package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*

private enum class SaveStep { KIND, WHERE, BANK, VALUE, NAME, MORE }

/** As contas que não são a do dia a dia. O vale é uma conta comum que fica fora do valor do dia. */
private class Purpose(val title: String, val hint: String, val kind: AccountKind, val free: Boolean, val name: String)
private val purposes = listOf(
    Purpose("Reserva", "Só para emergência", AccountKind.RESERVE, false, "Reserva"),
    Purpose("Guardado para um plano", "Viagem, investimento, um sonho", AccountKind.LOCKED, false, "Guardado"),
    Purpose("Caixinha de gastar", "Rende, mas é para usar", AccountKind.POCKET, true, "Caixinha"),
    Purpose("Vale", "Só paga comida, fica fora do valor do dia", AccountKind.EVERYDAY, false, "Vale"),
)

/** Reserva, caixinha ou vale: para que serve, onde está e quanto tem. A que já existe abre na lista do que dá para mudar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountPanel(engine: Engine, panel: Panel.EditAccount, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val old = panel.existing
    val book = engine.book
    var kind by remember { mutableStateOf(old?.kind ?: panel.kind) }
    var free by remember { mutableStateOf(old?.countsAsFree ?: kind.freeByDefault) }
    var plain by remember { mutableStateOf("") }
    var bank by remember { mutableStateOf(book.bankOf(old?.institutionId).orEmpty()) }
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var balance by remember { mutableStateOf<Cents?>(null) }
    var negative by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf(if (old == null) SaveStep.KIND else SaveStep.MORE) }
    /** Por onde se veio. Vindo de "Mais", a resposta volta para lá. */
    var back by remember { mutableStateOf(emptyList<SaveStep>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var shakes by remember { mutableIntStateOf(0) }

    fun store(opening: Cents?) {
        val taken = book.accounts.filter { !it.archived && it.id != old?.id }.map { it.name }
        val finalName = freshName(name.trim().ifEmpty { plain.ifEmpty { if (kind == AccountKind.CASH) "Dinheiro" else if (kind == AccountKind.EVERYDAY) bank.trim().ifEmpty { "Minha conta" } else kind.label } }, taken)
        val home = if (kind == AccountKind.CASH) "" else bank
        if (old == null) actions.change("Conta nova: $finalName.", Change(accounts = listOf(Account(0, null, finalName, kind, opening ?: 0, engine.today, free, balancePending = opening == null)), bank = home)) { onClose(); panel.then(it.accountId!!) }
        else { actions.change("Mudança salva.", Change(accounts = listOf(old.copy(name = finalName, kind = kind, countsAsFree = free)), bank = home)); onClose() }
    }
    fun open(next: SaveStep) { back = back + step; error = null; step = next }
    fun goBack() { error = null; step = back.last(); back = back.dropLast(1) }
    fun answered(next: SaveStep) { if (SaveStep.MORE in back) { back = back.takeWhile { it != SaveStep.MORE }; step = SaveStep.MORE; error = null } else open(next) }
    BackHandler(back.isNotEmpty()) { goBack() }
    val before: (() -> Unit)? = if (back.isEmpty()) null else ::goBack

    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (step) {
            SaveStep.KIND -> {
                StepTitle(if (old == null) "Para que é esse dinheiro?" else "Para que serve?", before)
                Column {
                    if (old == null) purposes.forEach { p -> Line(p.title, subtitle = p.hint, onClick = { kind = p.kind; free = p.free; plain = p.name; answered(if (p.name == "Vale") SaveStep.VALUE else SaveStep.WHERE) }) }
                    else AccountKind.entries.forEach { k -> Line(k.label, subtitle = k.hint.replaceFirstChar { it.uppercase() }, onClick = { if (k != kind) free = k.freeByDefault; kind = k; answered(SaveStep.MORE) }) { if (k == kind) Hint("✓") } }
                }
                if (old == null && back.isEmpty()) TextAction("É conta do dia a dia ou dinheiro vivo") { onClose(); nav.open(Panel.AddBank(Panel.AddBank.Part.ACCOUNT) { panel.then(it.accountId!!) }) }
            }
            SaveStep.WHERE -> {
                StepTitle("Onde está?", before)
                Grid((book.institutions.map { it.name } + commonBanks).distinctBy { it.lowercase() }, 3) { n, m -> Tile(n, m, n.equals(bank, ignoreCase = true)) { bank = n; answered(SaveStep.VALUE) } }
                SoftButton("Outro banco", Modifier.fillMaxWidth()) { open(SaveStep.BANK) }
                TextAction("Não está em banco") { bank = ""; answered(SaveStep.VALUE) }
            }
            SaveStep.BANK -> {
                StepTitle("Qual banco?", before)
                Field(bank, { bank = it; error = null }, "Nome do banco")
                ErrorText(error)
                PrimaryButton("Continuar") { if (bank.isBlank()) error = "Escreva o nome" else { bank = bank.trim(); answered(SaveStep.VALUE) } }
            }
            SaveStep.VALUE -> {
                fun signed() = balance?.let { if (negative) -it else it }
                StepTitle("Quanto tem agora?", before)
                BigValue(signed() ?: 0, balance != null, shakes)
                ErrorText(error)
                Keypad({ key -> error = null; balance = typeKey(balance ?: 0, key).takeIf { it > 0 } }, { balance = null })
                PrimaryButton("Pronto") { if (balance == null) { error = "Falta o saldo"; shakes++ } else store(signed()) }
                FlowRow {
                    TextAction("Está zerada") { store(0) }
                    TextAction("Não sei agora") { store(null) }
                    TextAction("Mais") { open(SaveStep.MORE) }
                }
            }
            SaveStep.NAME -> {
                StepTitle("Como quer chamar?", before)
                Field(name, { name = it }, "Nome")
                PrimaryButton("Continuar") { answered(SaveStep.MORE) }
            }
            SaveStep.MORE -> {
                StepTitle(if (old == null) "Mais" else "Mudar ${old.name}", before)
                Column {
                    Answer("Nome", name.ifBlank { plain.ifEmpty { kind.label } }) { open(SaveStep.NAME) }
                    if (old != null) Answer("Para que serve", kind.label) { open(SaveStep.KIND) }
                    if (kind != AccountKind.CASH) Answer("Banco", bank.ifBlank { "Nenhum" }) { open(SaveStep.WHERE) }
                    SwitchLine("Entra no valor do dia", "Só serve para comida, como vale-refeição? Desligue.", free) { free = it }
                    if (old == null) SwitchLine("Está no negativo", null, negative) { negative = it }
                }
                if (old != null && !free && book.cards.any { !it.archived && it.payFromAccountId == old.id }) Hint("A fatura do cartão pago por esta conta também sai do valor do dia.")
                PrimaryButton(if (old == null) "Continuar" else "Salvar mudanças") { if (old == null) goBack() else store(null) }
            }
        }
    }
}
