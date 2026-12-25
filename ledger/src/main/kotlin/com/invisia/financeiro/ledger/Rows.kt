package com.invisia.financeiro.ledger

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.invisia.financeiro.engine.*
import java.time.LocalDate
import java.time.YearMonth

@Entity(tableName = "institution")
data class InstitutionRow(@PrimaryKey(autoGenerate = true) val id: Long, val name: String)

@Entity(tableName = "account")
data class AccountRow(
    @PrimaryKey(autoGenerate = true) val id: Long, val institutionId: Long?, val name: String, val kind: AccountKind,
    val openingBalance: Long, val openedOn: LocalDate, val countsAsFree: Boolean, val archived: Boolean,
    val checkedOn: LocalDate?, val balancePending: Boolean,
)

@Entity(tableName = "card")
data class CardRow(
    @PrimaryKey(autoGenerate = true) val id: Long, val institutionId: Long?, val name: String, val creditLimit: Long,
    val closingDay: Int, val dueDay: Int, val payFromAccountId: Long?, val archived: Boolean,
    val addedOn: LocalDate?, val checkedOn: LocalDate?, val checkedMonth: YearMonth?,
)

@Entity(tableName = "category")
data class CategoryRow(
    @PrimaryKey(autoGenerate = true) val id: Long, val name: String, val icon: String, val budget: Long?,
    val income: Boolean, val archived: Boolean,
)

/** Os campos de um lançamento, iguais na tabela viva e no histórico. */
data class EntryFields(
    val kind: EntryKind, val amount: Long, val date: LocalDate, val accountId: Long?, val cardId: Long?, val toAccountId: Long?,
    val categoryId: Long?, val description: String, val installments: Int, val firstInstallment: Int, val statement: YearMonth?,
    val statementShift: Int, val plannedId: Long?, val plannedDate: LocalDate?, val outsideDay: Boolean,
    val groupId: Long?, val deleted: Boolean,
)

@Entity(tableName = "entry", indices = [Index("date")])
data class EntryRow(@PrimaryKey(autoGenerate = true) val id: Long, @Embedded val fields: EntryFields)

/** Como o lançamento era antes de cada mudança. Nada se perde, e desfazer é voltar a última linha. */
@Entity(tableName = "entry_revision", indices = [Index("entryId")])
data class EntryRevisionRow(
    @PrimaryKey(autoGenerate = true) val revisionId: Long = 0, val entryId: Long, val changedAt: Long, @Embedded val fields: EntryFields,
)

@Entity(tableName = "planned")
data class PlannedRow(
    @PrimaryKey(autoGenerate = true) val id: Long, val kind: PlannedKind, val name: String, val amount: Long, val date: LocalDate,
    val repeat: Repeat, val until: LocalDate?, val certain: Boolean, val accountId: Long?, val cardId: Long?, val toAccountId: Long?,
    val categoryId: Long?, val archived: Boolean,
)

@Entity(tableName = "planned_override", primaryKeys = ["plannedId", "date"])
data class OverrideRow(val plannedId: Long, val date: LocalDate, val amount: Long?, val newDate: LocalDate?, val skipped: Boolean)

@Entity(tableName = "setting")
data class SettingRow(@PrimaryKey val name: String, val value: String)

class Converters {
    @TypeConverter fun fromDate(value: LocalDate?): Long? = value?.toEpochDay()
    @TypeConverter fun toDate(value: Long?): LocalDate? = value?.let(LocalDate::ofEpochDay)
    @TypeConverter fun fromMonth(value: YearMonth?): String? = value?.toString()
    @TypeConverter fun toMonth(value: String?): YearMonth? = value?.let(YearMonth::parse)
}

internal fun InstitutionRow.toModel() = Institution(id, name)
internal fun Institution.toRow() = InstitutionRow(id, name)
internal fun AccountRow.toModel() = Account(id, institutionId, name, kind, openingBalance, openedOn, countsAsFree, archived, checkedOn, balancePending)
internal fun Account.toRow() = AccountRow(id, institutionId, name, kind, openingBalance, openedOn, countsAsFree, archived, checkedOn, balancePending)
internal fun CardRow.toModel() = Card(id, institutionId, name, creditLimit, closingDay, dueDay, payFromAccountId, archived, addedOn, checkedOn, checkedMonth)
internal fun Card.toRow() = CardRow(id, institutionId, name, limit, closingDay, dueDay, payFromAccountId, archived, addedOn, checkedOn, checkedMonth)
internal fun CategoryRow.toModel() = Category(id, name, icon, budget, income, archived)
internal fun Category.toRow() = CategoryRow(id, name, icon, budget, income, archived)
internal fun EntryFields.toModel(id: Long) = Entry(
    id, kind, amount, date, accountId, cardId, toAccountId, categoryId, description, installments, firstInstallment,
    statement, statementShift, plannedId, plannedDate, outsideDay, groupId, deleted,
)
internal fun Entry.toFields() = EntryFields(
    kind, amount, date, accountId, cardId, toAccountId, categoryId, description, installments, firstInstallment,
    statement, statementShift, plannedId, plannedDate, outsideDay, groupId, deleted,
)
internal fun PlannedRow.toModel() =
    Planned(id, kind, name, amount, date, repeat, until, certain, accountId, cardId, toAccountId, categoryId, archived)
internal fun Planned.toRow() =
    PlannedRow(id, kind, name, amount, date, repeat, until, certain, accountId, cardId, toAccountId, categoryId, archived)
internal fun OverrideRow.toModel() = PlannedOverride(plannedId, date, amount, newDate, skipped)
internal fun PlannedOverride.toRow() = OverrideRow(plannedId, date, amount, newDate, skipped)
