package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*

internal val commonBanks = listOf("Nubank", "Santander", "Itaú", "Bradesco", "Banco do Brasil", "Caixa", "Inter", "C6 Bank", "Mercado Pago", "PicPay")
internal const val CASH_NAME = "Dinheiro vivo"

/** Sem saber o fechamento, o mais comum é uma semana antes do vencimento. */
internal fun guessClosing(dueDay: Int): Int = if (dueDay > 7) dueDay - 7 else dueDay + 23

/** Fatura que a pessoa informou: não é gasto novo. */
internal fun opening(engine: Engine, amount: Cents, month: java.time.YearMonth, card: Long = 0) =
    Entry(kind = EntryKind.CARD_OPENING, amount = amount, date = engine.today, cardId = card, statement = month, description = "Fatura que já existia")

/** Quem paga este cartão, se ninguém disser: a conta do mesmo banco, senão a do dia a dia. */
internal fun Engine.payerFor(bank: String): Account? = book.accounts.firstOrNull { !it.archived && it.kind == AccountKind.EVERYDAY && book.bankOf(it.institutionId).equals(bank, ignoreCase = true) } ?: mainAccount()

private enum class BankStep { PICK, NAME, VALUE, DUE, OPEN, SPENT }

/** Banco, quanto tem, fatura e dia. A última resposta salva; vazio não salva. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddBankPanel(engine: Engine, panel: Panel.AddBank, actions: Actions, nav: Nav, onClose: () -> Unit) {
    val book = engine.book
    val today = engine.today
    val onlyCard = panel.only == Panel.AddBank.Part.CARD
    val onlyAccount = panel.only == Panel.AddBank.Part.ACCOUNT
    val given = panel.bank.isNotEmpty()
    val from = if (given) BankStep.VALUE else BankStep.PICK
    var step by remember { mutableStateOf(from) }
    var bank by remember { mutableStateOf(panel.bank) }
    var cash by remember { mutableStateOf(panel.bank == CASH_NAME) }
    // Nulo: não respondeu. Zero: respondeu que está zerada.
    var balance by remember { mutableStateOf<Cents?>(null) }
    var bill by remember { mutableStateOf<Cents?>(null) }
    var second by remember { mutableStateOf<Cents?>(null) }
    /** Tem a conta, mas não sabe o saldo agora. */
    var unknown by remember { mutableStateOf(false) }
    var negative by remember { mutableStateOf(false) }
    var onBill by remember { mutableStateOf(onlyCard) }
    var due by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var shakes by remember { mutableIntStateOf(0) }

    fun choose(name: String) {
        bank = name; cash = name == CASH_NAME; error = null; balance = null; bill = null; negative = false; unknown = false
        // Quem já tem a conta deste banco aqui veio pelo cartão.
        onBill = onlyCard || !onlyAccount && !cash && book.accounts.any { !it.archived && book.bankOf(it.institutionId).equals(name, ignoreCase = true) }
        step = BankStep.VALUE
    }
    // Lido na hora do toque: o dia acabou de ser escolhido.
    fun cardNow() = if (due == 0) null else Card(0, null, freshName(bank, book.cards.filter { !it.archived }.map { it.name }), 0, guessClosing(due), due, null, addedOn = today)

    fun store(settled: Boolean = false) {
        val card = cardNow()
        val taken = book.accounts.filter { !it.archived }.map { it.name }
        val money = balance?.let { if (negative) -it else it }
        val account = if (money == null && !unknown) null
        else Account(0, null, freshName(if (cash) "Dinheiro" else bank, taken), if (cash) AccountKind.CASH else AccountKind.EVERYDAY, money ?: 0, today, balancePending = money == null)
        val open = card?.let { engine.statementMonthFor(it, today) }
        // Entre o fechamento e o vencimento, a que a pessoa vai pagar é a que já fechou.
        val first = if (card != null && step == BankStep.OPEN) open!!.minusMonths(1) else open
        val openings = listOf(first to bill, open to second.takeIf { first != open }).mapNotNull { (m, v) -> if (m == null || (v ?: 0) <= 0) null else opening(engine, v!!, m) }
        val payer = if (account != null) 0L else engine.payerFor(bank)?.id
        // Zerada também é resposta: a fatura está informada.
        val zero = bill == 0L
        val closes = card?.let { " Fecha dia ${it.closingDay}." }.orEmpty()
        actions.change(
            if (account == null) "Cartão $bank adicionado.$closes" else if (card != null) "Conta e cartão $bank adicionados.$closes" else "Conta nova: ${account.name}.",
            Change(listOfNotNull(account), listOfNotNull(card?.copy(payFromAccountId = payer, checkedOn = today.takeIf { zero }, checkedMonth = first.takeIf { zero })), add = openings, bank = if (cash) null else bank),
        ) { made -> if (settled) nav.settledAccount = made.accountId; onClose(); panel.then(made) }
    }
    fun next() {
        when {
            bill != null && !cash && due == 0 -> step = BankStep.DUE
            balance == null && bill == null && !unknown -> { error = if (onBill) "Falta o valor da fatura" else "Falta o saldo"; shakes++ }
            panel.spent > 0 && balance != null -> step = BankStep.SPENT
            else -> store()
        }
    }
    fun back() {
        error = null
        step = when (step) { BankStep.OPEN -> BankStep.DUE; BankStep.DUE, BankStep.SPENT -> BankStep.VALUE; else -> BankStep.PICK }
        if (step != BankStep.OPEN) due = 0
    }
    BackHandler(step != from) { back() }

    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (step) {
            BankStep.PICK -> {
                StepTitle(if (onlyCard) "Cartão de qual banco?" else "Onde está o dinheiro?", null)
                val mine = book.institutions.map { it.name }.filter { m -> commonBanks.none { it.equals(m, ignoreCase = true) } }
                Grid(commonBanks + mine + if (onlyCard) emptyList() else listOf(CASH_NAME), 3) { name, m -> Tile(name, m) { choose(name) } }
                SoftButton("Outro banco", Modifier.fillMaxWidth()) { bank = ""; step = BankStep.NAME }
                if (!onlyCard) TextAction("É reserva, caixinha ou vale") { onClose(); nav.open(Panel.EditAccount(kind = AccountKind.RESERVE) { panel.then(Source(accountId = it)) }) }
            }
            BankStep.NAME -> {
                StepTitle("Qual banco?", ::back)
                Field(bank, { bank = it; error = null }, "Nome do banco")
                ErrorText(error)
                PrimaryButton("Continuar") { if (bank.isBlank()) error = "Escreva o nome" else choose(bank.trim()) }
            }
            BankStep.VALUE -> {
                StepTitle(if (onlyCard) "Cartão $bank" else bank, if (given) null else ::back)
                val both = !onlyCard && !onlyAccount && !cash
                if (both) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slot("Na conta", balance?.let { money(if (negative) -it else it) } ?: "Quanto tem?", Modifier.weight(1f), !onBill) { onBill = false; unknown = false; error = null }
                    Slot("Fatura do cartão", bill?.let { money(it) } ?: "Se tiver", Modifier.weight(1f), onBill) { onBill = true; error = null }
                }
                BigValue(if (onBill) bill ?: 0 else (balance ?: 0).let { if (negative) -it else it }, (if (onBill) bill else balance) != null, shakes)
                Hint(if (onBill) "Quanto está a fatura que você ainda vai pagar?" else if (cash) "Quanto tem na carteira agora?" else "O que o banco mostra agora, sem o cheque especial.")
                ErrorText(error)
                Keypad({ key ->
                    error = null
                    if (onBill) bill = typeKey(bill ?: 0, key).takeIf { it > 0 } else balance = typeKey(balance ?: 0, key).takeIf { it > 0 }
                }, { if (onBill) bill = null else balance = null })
                PrimaryButton(if (bill != null) "Continuar" else "Pronto") { next() }
                FlowRow {
                    TextAction("Está zerada") { if (onBill) bill = 0 else { balance = 0; negative = false }; next() }
                    if (!onBill && !cash) TextAction(if (negative) "Está no positivo" else "Está no negativo") { negative = !negative }
                    if (!onBill && balance == null) TextAction("Não sei agora") { unknown = true; next() }
                }
            }
            BankStep.DUE -> {
                StepTitle("Vence que dia?", ::back)
                Hint("Tocar no dia já salva.")
                DayGrid { day ->
                    due = day
                    val c = Card(0, null, "", 0, guessClosing(day), day, null)
                    if (engine.dueOf(c, engine.statementMonthFor(c, today).minusMonths(1)) >= today && (bill ?: 0) > 0) { second = null; step = BankStep.OPEN } else store()
                }
            }
            BankStep.OPEN -> {
                val card = cardNow() ?: return@Column
                val open = engine.statementMonthFor(card, today)
                StepTitle("E a que está aberta agora?", ::back)
                Hint("A de ${money(bill ?: 0)} vence ${shortDate(engine.dueOf(card, open.minusMonths(1)))} e já fechou. A aberta vence ${shortDate(engine.dueOf(card, open))}.")
                BigValue(second ?: 0, second != null)
                Keypad({ key -> second = typeKey(second ?: 0, key).takeIf { it > 0 } }, { second = null })
                PrimaryButton("Pronto") { store() }
                TextAction("Não sei agora") { second = null; store() }
            }
            BankStep.SPENT -> {
                StepTitle("Esse saldo já tem este gasto de ${money(panel.spent)} descontado?", ::back)
                PrimaryButton("Já tem") { store(settled = true) }
                SoftButton("Ainda não", Modifier.fillMaxWidth()) { store() }
            }
        }
    }
}

/** Nome, vencimento, fechamento, quem paga e limite: uma pergunta por vez. */
@Composable
fun TweakPanel(engine: Engine, panel: Panel.Tweak, actions: Actions, onClose: () -> Unit) {
    val book = engine.book
    val account = book.accounts.firstOrNull { it.id == panel.source.accountId }
    val card = book.cards.firstOrNull { it.id == panel.source.cardId }
    fun put(message: String, next: Card) { if (next != card) actions.change(message, Change(cards = listOf(next))); onClose() }
    Column(Modifier.padding(horizontal = GUTTER).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (panel.what) {
            Panel.Tweak.What.NAME -> {
                val now = account?.name ?: card?.name ?: return@Column
                var name by remember { mutableStateOf(now) }
                var bad by remember { mutableStateOf(false) }
                val home = book.bankOf(card?.institutionId).orEmpty()
                var bank by remember { mutableStateOf(home) }
                StepTitle("Como quer chamar?", null)
                Field(name, { name = it; bad = false }, "Nome", error = if (bad) "Escreva um nome que ainda não existe." else null)
                if (card != null) Column(Modifier.fillMaxWidth().bleed(GUTTER)) { Label("De qual banco?"); BankPicker(book, bank) { bank = it } }
                PrimaryButton("Salvar nome") {
                    val clean = name.trim()
                    val taken = if (account != null) book.accounts.filter { !it.archived && it.id != account.id }.map { it.name } else book.cards.filter { !it.archived && it.id != card!!.id }.map { it.name }
                    bad = clean.isEmpty() || taken.any { it.equals(clean, ignoreCase = true) }
                    if (bad) return@PrimaryButton
                    if (clean != now || bank != home) actions.change("Agora é $clean.", if (account != null) Change(accounts = listOf(account.copy(name = clean))) else Change(cards = listOf(card!!.copy(name = clean)), bank = bank))
                    onClose()
                }
            }
            Panel.Tweak.What.DUE -> {
                StepTitle("Vence que dia?", null)
                Hint("Corrigiu um dia errado? Mude aqui. Se foi o banco que mudou, confira as duas próximas faturas.")
                // Fechamento que era palpite acompanha; o que a pessoa disse fica.
                DayGrid(card!!.dueDay) { day -> val guess = if (card.closingDay == guessClosing(card.dueDay)) guessClosing(day) else card.closingDay; put("Vence dia $day, fecha dia $guess.", card.copy(dueDay = day, closingDay = guess)) }
            }
            Panel.Tweak.What.CLOSING -> {
                StepTitle("Fecha que dia?", null)
                Hint("Compra feita nesse dia em diante cai na fatura seguinte. O app do banco mostra como “melhor dia de compra”.")
                DayGrid(card!!.closingDay) { day -> put("Fecha dia $day.", card.copy(closingDay = day)) }
            }
            Panel.Tweak.What.PAYER -> {
                StepTitle("Qual conta paga este cartão?", null)
                Column { book.accounts.filter { !it.archived }.forEach { a -> AccountPick(engine, a, a.id == card!!.payFromAccountId) { put("Pago por ${a.name}.", card.copy(payFromAccountId = a.id)) } } }
            }
            Panel.Tweak.What.LIMIT -> {
                var limit by remember { mutableStateOf(card!!.limit) }
                var fresh by remember { mutableStateOf(true) }
                StepTitle("Qual é o limite?", null)
                BigValue(limit)
                Keypad({ key -> limit = typeKey(if (fresh && key != "⌫") 0 else limit, key); fresh = false }, { limit = 0 })
                PrimaryButton("Pronto") { put(if (limit == 0L) "Limite tirado." else "Limite de ${money(limit)}.", card!!.copy(limit = limit)) }
            }
        }
    }
}

/** Uma conta para escolher, com o saldo. */
@Composable
internal fun AccountPick(engine: Engine, a: Account, chosen: Boolean = false, onClick: () -> Unit) =
    Line(engine.book.label(Source(accountId = a.id)), subtitle = if (chosen) "escolhida" else null, leading = { BankTile(engine.book.bankOf(a.institutionId) ?: a.name) }, onClick = onClick) {
        if (a.balancePending) Hint("?") else Money(engine.balance(a.id), MaterialTheme.typography.titleMedium)
    }
