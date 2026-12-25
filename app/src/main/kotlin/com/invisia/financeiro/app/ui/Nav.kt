package com.invisia.financeiro.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.ledger.DailySummary
import java.time.LocalDate
import java.time.YearMonth

/** Tudo o que uma tela pode pedir. Sem nada por trás, serve para as fotos de teste. */
interface Actions {
    /** Grava juntos, mostra o efeito na faixa e chama [then]. */
    /** Com [rest], cria também o previsto do que ainda vem; desfazer tira os dois. */
    fun add(entries: List<Entry>, rest: Planned? = null, then: () -> Unit = {}) {}
    /** Vários lançamentos independentes, com uma mensagem só. */
    fun addQuietly(entries: List<Entry>, message: String, then: () -> Unit = {}) {}
    fun addLinked(entries: List<Entry>, message: String) {}
    /** Vários de uma vez, cada grupo com os seus acertos, numa gravação só. Um Desfazer tira todos. */
    fun addGroups(groups: List<List<Entry>>, message: String, then: () -> Unit = {}) {}
    fun update(entry: Entry, keep: List<Entry> = emptyList(), then: () -> Unit = {}) {}
    /** Corrige [entry] e põe para andar com ele os acertos novos [mates]; um só Desfazer. */
    fun updateLinked(entry: Entry, mates: List<Entry>) {}
    fun delete(entry: Entry, keep: List<Entry> = emptyList()) {}
    fun restore(id: Long, keep: List<Entry> = emptyList()) {}
    fun undoRestore() {}
    fun saveAccount(account: Account, bank: String? = null, then: (Long) -> Unit = {}) {}
    fun saveCard(card: Card, bank: String? = null, openings: List<Entry> = emptyList(), then: (Long) -> Unit = {}) {}
    fun saveCategory(category: Category, then: (Long) -> Unit = {}) {}
    fun savePlanned(planned: Planned, then: () -> Unit = {}) {}
    fun replacePlanned(old: Planned, new: Planned, keep: List<PlannedOverride> = emptyList()) {}
    fun changeOnce(value: PlannedOverride, before: PlannedOverride?, message: String) {}
    fun note(name: String, value: String) {}
    fun setCut(cut: DayCut) {}
    fun setLevel(on: Boolean) {}
    fun setOrganize(on: Boolean) {}
    fun setStep(percent: Int) {}
    fun saveGoal(goal: Goal, then: () -> Unit = {}) {}
    fun removeGoal(goal: Goal) {}
    fun setSpreadUntil(date: LocalDate?) {}
    fun setDaily(value: DailySummary) {}
    /** Mexe no cadastro de uma vez, com uma faixa e um Desfazer que volta tudo. */
    fun change(message: String, change: Change, then: (Source) -> Unit = {}) {}
    fun say(text: String) {}
    /** Apaga tudo de verdade. Não tem volta. */
    fun reset() {}

    object None : Actions
}

/**
 * Contas, cartões, previstos e lançamentos que mudam juntos. Id 0 é novo, e quem aponta para 0 (conta, cartão ou previsto) aponta para o novo desta mudança.
 * [bank] é o banco das contas e dos cartões daqui; nulo não mexe nele. [drop] são lançamentos que saem.
 */
class Change(
    val accounts: List<Account> = emptyList(), val cards: List<Card> = emptyList(), val planned: List<Planned> = emptyList(),
    val add: List<Entry> = emptyList(), val drop: List<Entry> = emptyList(), val bank: String? = null,
) {
    /** O que gravar para voltar, visto do livro de antes. [made] são os novos, já com o número deles: saem de vista, nada se apaga. */
    fun back(before: Book, made: Change) = Change(
        accounts.mapNotNull { a -> before.accounts.firstOrNull { it.id == a.id } } + made.accounts.map { it.copy(archived = true) },
        // Gravar um cartão com outra relação entre fechar e vencer empurra a fatura conferida: aqui ela já vai descontada.
        cards.mapNotNull { c -> before.cards.firstOrNull { it.id == c.id }?.let { b -> b.copy(checkedMonth = b.checkedMonth?.minusMonths(c.wait() - b.wait())) } } + made.cards.map { it.copy(archived = true) },
        planned.mapNotNull { p -> before.planned.firstOrNull { it.id == p.id } } + made.planned.map { it.copy(archived = true) },
    )
    private fun Card.wait() = if (dueDay > closingDay) 0L else 1L
}

enum class Tab(val label: String) { TODAY("Hoje"), COMING("Vem aí"), MONTH("Mês") }

/** Os cinco lugares do menu do alto. */
enum class Spot(val label: String) { TODAY("Hoje"), ACCOUNTS("Contas"), SUBS("Assinaturas"), MONTH("Mês"), SETTINGS("Ajustes") }

/** As páginas de dentro de Ajustes. */
enum class Leaf { PROFILE, NAME, SECURITY, PRIVACY, DAY, NOTICES, LOOK, SAVE_COPY, BRING_COPY, SHEET, IMPORT, HELP, ABOUT, POLICY, TERMS, LICENSES, RESET }

sealed interface Screen {
    data object Accounts : Screen
    data class AccountDetail(val id: Long) : Screen
    data class CardDetail(val id: Long) : Screen
    data object Settings : Screen
    data object Categories : Screen
    data object Trash : Screen
    data object Plan : Screen
    /** Aluguel, luz, empréstimo: o que sai todo mês. */
    data object Fixed : Screen
    data object Subscriptions : Screen
    /** O que entra todo mês: o salário e as outras rendas. */
    data object Income : Screen
    /** A conta do dia, linha por linha. */
    data object Count : Screen
    /** Tudo o que se repete: contas fixas, assinaturas, salário. */
    data object Repeats : Screen
    /** Uma página de dentro de Ajustes. */
    data class More(val leaf: Leaf) : Screen
}

enum class Verb(val label: String) { SPENT("Gastei"), GOT("Recebi"), MOVED("Transferi") }

/** Como o painel + abre. Com [editing], muda um lançamento que já existe. */
data class Draft(
    val verb: Verb = Verb.SPENT, val amount: Cents = 0, val source: Source? = null, val toAccountId: Long? = null, val date: LocalDate? = null,
    val refund: Boolean = false, val statement: YearMonth? = null, val editing: Entry? = null, val template: Entry? = null,
    /** Abre já num passo de dentro: "quando", "descricao", "mais" ou "categoria". */
    val step: String? = null,
)

sealed interface Panel {
    data class Add(val draft: Draft = Draft()) : Panel
    data object Notices : Panel
    data object Setup : Panel
    data class EditAccount(val existing: Account? = null, val kind: AccountKind = AccountKind.EVERYDAY, val then: (Long) -> Unit = {}) : Panel
    /** Banco, saldo, fatura e vencimento. [only] pede só um dos dois. Com [bank], começa já no valor. */
    data class AddBank(val only: Part? = null, val spent: Cents = 0, val bank: String = "", val then: (Source) -> Unit = {}) : Panel { enum class Part { ACCOUNT, CARD } }
    /** Muda uma coisa só do que já existe. */
    data class Tweak(val source: Source, val what: What) : Panel { enum class What { NAME, DUE, CLOSING, PAYER, LIMIT } }
    /** O que sai ou, com [income], entra todo mês: do catálogo, pelo nome, ou um que já existe. */
    data class Fixed(val name: String = "", val existing: Planned? = null, val income: Boolean = false, val day: Boolean = false) : Panel
    /** Uma assinatura do catálogo, pelo nome, ou uma que já existe. [other]: a pessoa escreve o nome. */
    data class Subscribe(val name: String = "", val existing: Planned? = null, val other: Boolean = false) : Panel
    data class EditCategory(val existing: Category? = null, val income: Boolean = false, val then: (Long) -> Unit = {}) : Panel
    data class Check(val source: Source, val month: YearMonth? = null) : Panel
    data class Pay(val cardId: Long, val month: YearMonth) : Panel
    data class EditPlanned(val existing: Planned? = null, val kind: PlannedKind? = null, val from: Occurrence? = null, val monthly: Boolean = true) : Panel
    data class Happened(val occurrence: Occurrence) : Panel
    data class ChangeOnce(val occurrence: Occurrence) : Panel
    data class Archive(val source: Source) : Panel
    data class Remove(val entry: Entry) : Panel
    data class Restore(val entry: Entry) : Panel
    /** Guardar todo mês no dia do salário. */
    data class SetAside(val accountId: Long? = null, val amount: Cents = 0) : Panel
    data class EditGoal(val existing: Goal? = null) : Panel
    data class OldInstallments(val card: Card, val existing: Entry? = null) : Panel
}

/** Onde a pessoa está: aba, telas abertas por cima e painéis empilhados. */
class Nav {
    var tab by mutableStateOf(Tab.TODAY)
    /** A tela inicial está aberta como linha do tempo. Vive aqui para voltar de um lançamento no mesmo lugar. */
    var line by mutableStateOf(false)
    val screens = mutableStateListOf<Screen>()
    val panels = mutableStateListOf<Panel>()
    /** Muda quando os dados são outros (apagou tudo, trouxe uma cópia): o número entra de novo. */
    var life by mutableStateOf(0)
    /** Filtro com que o extrato abre, quando vem de um toque em categoria. */
    var monthView by mutableStateOf(MonthView())

    /** O que foi digitado no + e ainda não foi salvo, com o dia em que foi. */
    private var kept: Pair<LocalDate, EntryForm>? = null
    fun keep(form: EntryForm?, today: LocalDate) { kept = form?.let { today to it } }
    fun kept(today: LocalDate): EntryForm? = kept?.takeIf { it.first == today }?.second

    /** Respondeu às perguntas da primeira vez agora há pouco: o nome fica para a próxima abertura. */
    var fresh = false

    /** Conta criada no meio de um gasto que o saldo informado já descontava. Não se pergunta de novo. */
    var settledAccount: Long? = null

    /** A conta do dia já se montou, e quais linhas estão abertas: voltar de uma linha acha tudo como estava. */
    var counted = false
    var countOpen by mutableStateOf(emptySet<String>())

    /** O menu do alto está aberto. */
    var menu by mutableStateOf(false)
    /** Em qual lugar do menu a pessoa está. Nulo nas telas de dentro, que não mostram o menu. */
    val spot: Spot? get() = when (val top = screens.singleOrNull()) {
        null -> if (screens.isNotEmpty()) null else when (tab) { Tab.TODAY -> Spot.TODAY; Tab.MONTH -> Spot.MONTH; Tab.COMING -> null }
        Screen.Accounts -> Spot.ACCOUNTS; Screen.Subscriptions -> Spot.SUBS; Screen.Settings -> Spot.SETTINGS
        else -> null
    }
    /** Vai direto a um lugar do menu: o que estava aberto por cima sai. */
    fun jump(to: Spot) {
        menu = false
        // "Hoje" no menu sempre leva à tela acesa, mesmo de dentro da linha.
        if (to == spot) { if (to == Spot.TODAY) line = false; return }
        line = false
        when (to) {
            Spot.TODAY -> go(Tab.TODAY); Spot.MONTH -> { monthView = MonthView(); go(Tab.MONTH) }
            Spot.ACCOUNTS -> { go(Tab.TODAY); screens.add(Screen.Accounts) }; Spot.SUBS -> { go(Tab.TODAY); screens.add(Screen.Subscriptions) }; Spot.SETTINGS -> { go(Tab.TODAY); screens.add(Screen.Settings) }
        }
    }

    fun open(screen: Screen) { menu = false; if (screen == Screen.Count) { counted = false; countOpen = emptySet() }; screens.add(screen) }
    fun open(panel: Panel) { menu = false; panels.add(panel) }
    fun close(panel: Panel) { panels.remove(panel) }
    /** O painel de cima pode pedir para não fechar ainda: há mudança sem salvar. Devolve true se segurou. */
    var guard: (() -> Boolean)? = null
    /** Na primeira pergunta, a pessoa voltou para corrigir o nome. */
    var naming by mutableStateOf(false)
    /** Fechar pelo X, pelo fundo, pelo gesto ou pelo voltar. Quem salvou e acabou usa [close]. */
    fun dismiss(panel: Panel) { if (panel == panels.lastOrNull() && guard?.invoke() == true) return; close(panel) }
    /** Uma tela para trás: a de baixo, ou a inicial. */
    /** A tela de cima tem passos por dentro (importar extrato): responde true se voltou um passo, e a tela fica. */
    var inner: (() -> Boolean)? = null
    fun back() { menu = false; if (inner?.invoke() == true) return; if (screens.isNotEmpty()) screens.removeLastOrNull2() else tab = Tab.TODAY }
    fun go(target: Tab) { screens.clear(); tab = target }
    /** Como se o app abrisse pela primeira vez. */
    fun reset() { menu = false; panels.clear(); line = false; go(Tab.TODAY); monthView = MonthView(); kept = null; settledAccount = null }

    // removeLast() do Kotlin colide com o do Java novo em Android antigo.
    private fun <T> MutableList<T>.removeLastOrNull2() { if (isNotEmpty()) removeAt(lastIndex) }
}

data class MonthView(
    val month: YearMonth? = null, val extract: Boolean = false, val query: String = "", val source: Source? = null,
    val categoryId: Long? = null, val noCategory: Boolean = false, val type: ExtractType = ExtractType.ALL,
) {
    val filtered get() = query.isNotBlank() || source != null || categoryId != null || noCategory || type != ExtractType.ALL
}

enum class ExtractType(val label: String) { ALL("Tudo"), SPENDING("Gastos"), INCOME("Entradas"), MOVES("Movimentações") }
