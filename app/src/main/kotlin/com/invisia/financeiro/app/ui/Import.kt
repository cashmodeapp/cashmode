package com.invisia.financeiro.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.export.StatementFile
import com.invisia.financeiro.export.StatementLine
import com.invisia.financeiro.export.StatementReader
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* Importar o extrato do banco: escolher o arquivo, dizer de qual conta é, conferir e só então gravar. Um Desfazer tira tudo. */

/** Uma linha do extrato, já como lançamento da conta escolhida. [twin]: já existe um igual no app. [ask]: o app perguntaria algo antes de gravar. */
internal class ImportRow(val line: StatementLine, val entry: Entry, val twin: Boolean, val ask: Boolean) {
    /** Vem marcada só a que é nova e não deixa dúvida. */
    val picked get() = !twin && !ask
}

/**
 * As linhas do arquivo, viradas lançamentos de [account]. Repetido é o que já tem, no mesmo dia e na mesma conta, o mesmo efeito no saldo:
 * cada lançamento do app casa com uma linha só, então dois cafés iguais no extrato e um no app dão um repetido e um novo.
 */
internal fun importRows(engine: Engine, account: Account, lines: List<StatementLine>): List<ImportRow> {
    val have = mutableMapOf<String, Int>()
    // O acerto "já estava no saldo" não é movimento do banco: não casa com linha nenhuma.
    engine.book.entries.filter { !it.deleted && it.kind != EntryKind.ADJUSTMENT && (it.accountId == account.id || it.toAccountId == account.id) }.forEach { e ->
        val effect = effect(e, account.id)
        if (effect != 0L) { val key = "${e.date}|$effect"; have[key] = (have[key] ?: 0) + 1 }
    }
    // Só o que é de agora pode ser a fatura ou a conta que o app espera.
    val recent = engine.today.minusDays(60)
    return lines.map { l ->
        val entry = Entry(kind = if (l.amount < 0) EntryKind.EXPENSE else EntryKind.INCOME, amount = if (l.amount < 0) -l.amount else l.amount, date = l.date, accountId = account.id, description = l.text)
        val key = "${l.date}|${l.amount}"
        val twin = (have[key] ?: 0) > 0
        if (twin) have[key] = have[key]!! - 1
        // Fatura, conta fixa ou salário que o app já espera: gravar solto contaria duas vezes. Vem desmarcado, para a pessoa lançar pelo app.
        val ask = !twin && l.date >= recent && engine.question(entry).let { it is Question.IsStatement || it is Question.IsPlanned }
        ImportRow(l, entry, twin, ask)
    }
}

/** Quanto o lançamento mexe no saldo da conta. Compra no cartão não mexe. */
private fun effect(e: Entry, id: Long): Cents = when (e.kind) {
    EntryKind.EXPENSE, EntryKind.STATEMENT_PAYMENT -> if (e.accountId == id) -e.amount else 0
    EntryKind.INCOME, EntryKind.ACCOUNT_REFUND, EntryKind.ADJUSTMENT -> if (e.accountId == id) e.amount else 0
    EntryKind.TRANSFER -> (if (e.toAccountId == id) e.amount else 0) - (if (e.accountId == id) e.amount else 0)
    else -> 0
}

/**
 * O que gravar. O saldo que a pessoa informou já contava tudo o que o banco tinha feito até aquele dia.
 * Então o que é do dia do saldo, ou de antes, entra sem mexer nele; só o que veio depois muda o saldo.
 */
internal fun importGroups(engine: Engine, rows: List<ImportRow>): List<List<Entry>> = rows.map { r ->
    val entry = engine.prepare(r.entry)
    val account = engine.book.accounts.firstOrNull { it.id == entry.accountId }
    val checked = account?.checkedOn
    when {
        account == null || entry.date < account.openedOn -> listOf(entry)
        checked != null && entry.date < checked -> engine.answer(entry, Question.AlreadyInBalance(checked), true)
        engine.mayBeInBalance(entry) -> engine.alreadyInBalance(entry)
        else -> listOf(entry)
    }.filter { it.problem() == null }
}

/** O dia a partir do qual um lançamento trazido muda o saldo da conta. */
internal fun countsAfter(account: Account) = maxOf(account.openedOn, account.checkedOn ?: account.openedOn)

/** Lê o arquivo fora da linha que desenha a tela: um arquivo grande ou estranho não pode prender o toque. [reader] só muda nos testes. */
internal suspend fun readStatementAside(bytes: ByteArray, today: LocalDate, reader: (ByteArray, LocalDate) -> StatementFile = StatementReader::read): StatementFile =
    withContext(Dispatchers.Default) { reader(bytes, today) }

@Composable
fun ImportScreen(engine: Engine, actions: Actions, files: FileActions, nav: Nav, start: Pair<String, StatementFile>? = null, picked: Long? = null) {
    val accounts = engine.book.accounts.filter { !it.archived }
    var name by remember { mutableStateOf(start?.first.orEmpty()) }
    var file by remember { mutableStateOf(start?.second?.takeIf { it.error == null }) }
    var error by remember { mutableStateOf(start?.second?.error) }
    var account by remember { mutableStateOf(accounts.firstOrNull { it.id == picked }) }
    val lines = file?.lines
    // O voltar do celular anda um passo, igual ao "Voltar" da tela, em vez de largar a conferência inteira.
    DisposableEffect(nav) {
        nav.inner = { when { file == null -> false; account != null && accounts.size > 1 -> { account = null; true }; else -> { file = null; true } } }
        onDispose { nav.inner = null }
    }
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    fun choose() = files.pickStatement { fileName, bytes ->
        reading = true; error = null
        scope.launch {
            val read = try {
                if (bytes == null) StatementFile(error = "Não consegui abrir este arquivo, ou ele tem mais de 2 MB. Nada foi mudado.") else readStatementAside(bytes, engine.today)
            } finally { reading = false }
            name = StatementReader.clean(fileName).ifEmpty { "arquivo" }
            error = read.error
            file = read.takeIf { it.error == null }
            account = accounts.singleOrNull()
        }
    }
    when {
        lines == null -> Page {
            item { TopBar("Importar extrato", nav::back, eye = false) }
            item { Text("Baixe o extrato no app do seu banco (OFX ou CSV) e traga para cá. Você confere antes de entrar.".whole(), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) }
            item {
                // Texto corrido, para quebrar linha com a letra grande em vez de cortar.
                Block {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("No app do banco, abra o extrato.", "Escolha exportar ou compartilhar, em OFX ou CSV.", "Volte aqui e escolha o arquivo.").forEachIndexed { i, step ->
                            Text("${i + 1}. $step".whole(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            error?.let { item { ErrorText(it) } }
            if (accounts.isEmpty()) item { Hint("Antes, conte onde está seu dinheiro: o extrato entra em uma conta.", Modifier.padding(horizontal = 4.dp)) }
            else if (reading) item { Hint("Lendo o arquivo…", Modifier.padding(horizontal = 4.dp)) }
            else item { PrimaryButton("Escolher arquivo") { choose() } }
            item { Hint("Vale para extrato de conta. Fatura de cartão ainda não entra por aqui. O app lê o arquivo aqui no celular: ele não é enviado a lugar nenhum.", Modifier.padding(horizontal = 4.dp)) }
        }
        account == null -> Page {
            item { TopBar("De qual conta é este extrato?", { file = null }, eye = false) }
            item { Text("Assim cada lançamento cai no lugar certo.", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { Group { accounts.forEach { a -> Go(engine.book.label(Source(accountId = a.id)), chevron = false, lead = { Radio(false) }) { account = a } } } }
        }
        else -> Review(engine, account!!, name, file!!, actions, nav) { if (accounts.size > 1) account = null else file = null }
    }
}

@Composable
private fun Review(engine: Engine, account: Account, name: String, file: StatementFile, actions: Actions, nav: Nav, back: () -> Unit) {
    val rows = remember(engine, account, file) { importRows(engine, account, file.lines) }
    var picked by remember(rows) { mutableStateOf(rows.indices.filter { rows[it].picked }.toSet()) }
    var shown by remember(rows) { mutableStateOf(100) }
    val twins = rows.count { it.twin }
    val asks = rows.count { it.ask }
    val label = engine.book.label(Source(accountId = account.id))
    Page {
        item { TopBar("Confira antes de trazer", back, eye = false) }
        item {
            Text(
                (listOfNotNull(
                    "${if (rows.size == 1) "Achamos 1 lançamento" else "Achamos ${rows.size} lançamentos"} em $name, da conta $label.",
                    if (twins == 1) "1 já está no app e vem desmarcado." else if (twins > 1) "$twins já estão no app e vêm desmarcados." else null,
                    if (asks > 0) "${if (asks == 1) "1 parece" else "$asks parecem"} fatura, conta fixa ou renda que o app já espera: para não contar duas vezes, vem desmarcado. Lance pelo app." else null,
                    if (file.skipped > 0) "${if (file.skipped == 1) "1 linha ficou de fora" else "${file.skipped} linhas ficaram de fora"}, com data ou valor que não entendi." else null,
                    "Desmarque o que não quer.",
                ).joinToString(" ")).whole(),
                Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface,
            )
        }
        item {
            Group {
                rows.take(shown).forEachIndexed { i, r ->
                    val on = i in picked
                    val flip = { picked = if (on) picked - i else picked + i }
                    val sign = if (Eye.shut) "" else if (r.line.amount < 0) "− " else "+ "
                    Go(
                        r.line.text, subtitle = listOfNotNull(shortDate(r.line.date), if (r.twin) "Já está no app" else if (r.ask) "O app já espera" else null).joinToString(" · "),
                        value = sign + plainMoney(if (r.line.amount < 0) -r.line.amount else r.line.amount), chevron = false,
                        spoken = (if (on) "Marcado: " else "Desmarcado: ") + r.line.text, onClick = flip, lead = { Checkbox(on, { flip() }) },
                    )
                }
            }
        }
        if (rows.size > shown) item { SoftButton("Mostrar mais ${minOf(100, rows.size - shown)}", Modifier.fillMaxWidth()) { shown += 100 } }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (picked.isEmpty()) Hint("Nenhum marcado.", Modifier.padding(horizontal = 4.dp))
                else PrimaryButton(if (picked.size == 1) "Trazer 1 lançamento" else "Trazer ${picked.size} lançamentos") {
                    val chosen = picked.sorted().map { rows[it] }
                    actions.addGroups(importGroups(engine, chosen), "${if (chosen.size == 1) "1 lançamento trazido" else "${chosen.size} lançamentos trazidos"} para $label.") { nav.inner = null; nav.back() }
                }
                Hint("Só muda o saldo o que é de depois de ${shortDate(countsAfter(account))}, o dia do saldo que você informou. Depois de trazer, Desfazer tira todos de uma vez.".whole(), Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}
