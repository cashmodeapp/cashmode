package com.invisia.financeiro.engine

import java.time.LocalDate
import java.time.YearMonth

/** Dinheiro é sempre em centavos. Nunca Double. */
typealias Cents = Long

enum class AccountKind(val freeByDefault: Boolean) {
    /** Conta corrente do dia a dia. */
    EVERYDAY(true),
    /** Caixinha onde o dinheiro de gastar fica rendendo. */
    POCKET(true),
    /** Emergência: não se toca. */
    RESERVE(false),
    /** Investimento ou dinheiro com data para usar. */
    LOCKED(false),
    CASH(true),
}

data class Institution(val id: Long, val name: String)

data class Account(
    val id: Long,
    val institutionId: Long?,
    val name: String,
    val kind: AccountKind,
    /** Saldo no começo do dia [openedOn]. O que veio antes dessa data já está dentro dele. */
    val openingBalance: Cents,
    val openedOn: LocalDate,
    val countsAsFree: Boolean = kind.freeByDefault,
    val archived: Boolean = false,
    /** Última vez em que a pessoa conferiu o saldo com o banco. */
    val checkedOn: LocalDate? = null,
    /** A pessoa ainda não informou o saldo: sem ele, não há número do dia. */
    val balancePending: Boolean = false,
)

data class Card(
    val id: Long,
    val institutionId: Long?,
    val name: String,
    val limit: Cents,
    val closingDay: Int,
    val dueDay: Int,
    val payFromAccountId: Long?,
    val archived: Boolean = false,
    val addedOn: LocalDate? = null,
    /** Última conferência com o banco, e de qual fatura. */
    val checkedOn: LocalDate? = null,
    val checkedMonth: YearMonth? = null,
)

data class Category(
    val id: Long,
    val name: String,
    val icon: String = "",
    val budget: Cents? = null,
    val income: Boolean = false,
    val archived: Boolean = false,
)

enum class EntryKind {
    /** Débito, Pix ou dinheiro: sai de uma conta. */
    EXPENSE,
    /** Crédito: vai para a fatura, inteiro ou em parcelas. */
    CARD_PURCHASE,
    /** Estorno no cartão: abate a fatura. */
    CARD_REFUND,
    /** Fatura que já existia quando o cartão foi cadastrado. Não é gasto novo. */
    CARD_OPENING,
    INCOME,
    /** Alguém devolveu parte de um gasto: volta à conta e abate a categoria. Não é renda. */
    ACCOUNT_REFUND,
    /** Entre contas próprias. Não é gasto nem receita. */
    TRANSFER,
    /** Quita a fatura. Os gastos já foram contados na compra. */
    STATEMENT_PAYMENT,
    /** Diferença achada ao conferir com o banco. É o único valor que pode ser negativo. */
    ADJUSTMENT,
}

data class Entry(
    val id: Long = 0,
    val kind: EntryKind,
    val amount: Cents,
    val date: LocalDate,
    val accountId: Long? = null,
    val cardId: Long? = null,
    /** Destino da transferência. */
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val description: String = "",
    /** Total de parcelas da compra, e a primeira que entra aqui. [amount] é a soma das que faltam. */
    val installments: Int = 1,
    val firstInstallment: Int = 1,
    /** Fatura, pelo mês em que fecha. Obrigatória em pagamento; no resto, vale no lugar da data. */
    val statement: YearMonth? = null,
    /** Empurra a compra de fatura, quando o banco lançou em outra. */
    val statementShift: Int = 0,
    val plannedId: Long? = null,
    /** A data original do previsto que este lançamento realizou. */
    val plannedDate: LocalDate? = null,
    /** Não é gasto do dia a dia: já existia antes do app, estava agendado ou foi fora do comum. O peso se divide pelos dias. */
    val outsideDay: Boolean = false,
    /** Lançamentos que nascem, somem e voltam juntos. */
    val groupId: Long? = null,
    val deleted: Boolean = false,
)

enum class PlannedKind { INCOME, EXPENSE, TRANSFER }
enum class Repeat { NONE, WEEKLY, MONTHLY, YEARLY }

data class Planned(
    val id: Long,
    val kind: PlannedKind,
    val name: String,
    val amount: Cents,
    val date: LocalDate,
    val repeat: Repeat = Repeat.NONE,
    val until: LocalDate? = null,
    val certain: Boolean = true,
    val accountId: Long? = null,
    val cardId: Long? = null,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val archived: Boolean = false,
)

/** Mudança em uma ocorrência só: outro valor, outra data ou pulada. */
data class PlannedOverride(
    val plannedId: Long,
    val date: LocalDate,
    val amount: Cents? = null,
    val newDate: LocalDate? = null,
    val skipped: Boolean = false,
)

/** Até quando o dinheiro livre precisa durar. */
enum class DayCut { NEXT_INCOME, STATEMENT_CLOSING, MONTH_END }

data class Settings(
    val cut: DayCut = DayCut.NEXT_INCOME,
    /** Sem receita certa, o dinheiro precisa durar estes dias, ou até [spreadUntil]. */
    val spreadDays: Int = 30,
    val spreadUntil: LocalDate? = null,
    /** Não libera hoje o que vai faltar no período seguinte. */
    val level: Boolean = true,
    /** O modo que organiza: compra no cartão pesa no dia, e quem depende do próximo salário diminui um passo por mês. */
    val organize: Boolean = false,
    /** Tamanho do passo, em porcentagem do mês típico. */
    val stepPercent: Int = 10,
    val goals: List<Goal> = emptyList(),
)

/** Uma conta guardada com destino: quanto precisa ter e até quando. */
data class Goal(val accountId: Long, val target: Cents, val until: LocalDate? = null)

/** Tudo o que se sabe sobre o dinheiro da pessoa. */
data class Book(
    val institutions: List<Institution> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val cards: List<Card> = emptyList(),
    val categories: List<Category> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val planned: List<Planned> = emptyList(),
    val overrides: List<PlannedOverride> = emptyList(),
    val settings: Settings = Settings(),
)
