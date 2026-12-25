package com.invisia.financeiro.ledger

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class LedgerDao {
    @Query("SELECT * FROM institution ORDER BY id") abstract fun institutions(): Flow<List<InstitutionRow>>
    @Query("SELECT * FROM account ORDER BY id") abstract fun accounts(): Flow<List<AccountRow>>
    @Query("SELECT * FROM card ORDER BY id") abstract fun cards(): Flow<List<CardRow>>
    @Query("SELECT * FROM category ORDER BY id") abstract fun categories(): Flow<List<CategoryRow>>
    @Query("SELECT * FROM entry ORDER BY id") abstract fun entries(): Flow<List<EntryRow>>
    @Query("SELECT * FROM planned ORDER BY id") abstract fun planned(): Flow<List<PlannedRow>>
    @Query("SELECT * FROM planned_override ORDER BY plannedId, date") abstract fun overrides(): Flow<List<OverrideRow>>
    @Query("SELECT * FROM setting") abstract fun settings(): Flow<List<SettingRow>>

    @Upsert abstract suspend fun upsert(row: InstitutionRow): Long
    @Upsert abstract suspend fun upsert(row: AccountRow): Long
    @Upsert abstract suspend fun upsert(row: CardRow): Long
    @Upsert abstract suspend fun upsert(row: CategoryRow): Long
    @Upsert abstract suspend fun upsert(row: PlannedRow): Long
    @Upsert abstract suspend fun upsert(row: OverrideRow)
    @Upsert abstract suspend fun upsert(row: SettingRow)

    @Insert abstract suspend fun insert(row: EntryRow): Long
    @Query("SELECT * FROM entry WHERE id = :id") abstract suspend fun entry(id: Long): EntryRow?
    @Upsert protected abstract suspend fun write(row: EntryRow)
    @Insert protected abstract suspend fun keep(row: EntryRevisionRow)
    @Query("SELECT * FROM entry_revision WHERE entryId = :id ORDER BY revisionId DESC") abstract suspend fun revisions(id: Long): List<EntryRevisionRow>

    @Query("SELECT * FROM entry_revision") abstract suspend fun allRevisions(): List<EntryRevisionRow>

    @Query("SELECT * FROM entry WHERE groupId = :group ORDER BY id") abstract suspend fun group(group: Long): List<EntryRow>
    @Query("SELECT COALESCE(MAX(changedAt), 0) FROM entry_revision") abstract suspend fun lastChange(): Long

    @Query("SELECT * FROM card WHERE id = :id") abstract suspend fun card(id: Long): CardRow?
    @Query("SELECT * FROM entry WHERE cardId = :card AND statement IS NOT NULL") protected abstract suspend fun pinned(card: Long): List<EntryRow>
    @Query("SELECT * FROM entry_revision WHERE cardId = :card AND statement IS NOT NULL") protected abstract suspend fun pinnedRevisions(card: Long): List<EntryRevisionRow>
    @Upsert protected abstract suspend fun write(row: EntryRevisionRow)

    /**
     * Grava o cartão. A fatura é guardada pelo mês em que fecha; se o dia novo muda a relação entre fechar e vencer,
     * os meses guardados andam junto, para cada fatura continuar vencendo quando vencia.
     */
    @Transaction
    open suspend fun saveCard(row: CardRow): Long {
        fun CardRow.monthsToDue() = if (dueDay > closingDay) 0L else 1L
        val shift = card(row.id)?.let { it.monthsToDue() - row.monthsToDue() } ?: 0
        if (shift != 0L) {
            pinned(row.id).forEach { write(it.copy(fields = it.fields.copy(statement = it.fields.statement!!.plusMonths(shift)))) }
            pinnedRevisions(row.id).forEach { write(it.copy(fields = it.fields.copy(statement = it.fields.statement!!.plusMonths(shift)))) }
        }
        return upsert(if (shift != 0L) row.copy(checkedMonth = row.checkedMonth?.plusMonths(shift)) else row)
    }

    /** Grava juntos os lançamentos que só fazem sentido juntos. O primeiro dá nome ao grupo. */
    @Transaction
    open suspend fun insertTogether(all: List<EntryFields>): List<Long> {
        val first = insert(EntryRow(0, all.first()))
        if (all.size == 1) return listOf(first)
        write(EntryRow(first, all.first().copy(groupId = first)))
        return listOf(first) + all.drop(1).map { insert(EntryRow(0, it.copy(groupId = first))) }
    }

    /** Troca um lançamento por um grupo: ele mesmo alterado e os que passam a andar com ele. */
    @Transaction
    open suspend fun expand(id: Long, all: List<EntryFields>) {
        change(id, maxOf(System.currentTimeMillis(), lastChange() + 1)) { all.first().copy(groupId = id) }
        all.drop(1).forEach { insert(EntryRow(0, it.copy(groupId = id))) }
    }

    /** A mesma mudança em todo o grupo, com o mesmo horário, para desfazer junto. */
    @Transaction
    open suspend fun changeTogether(id: Long, transform: (EntryRow) -> EntryFields): Boolean {
        val at = maxOf(System.currentTimeMillis(), lastChange() + 1)
        val current = entry(id) ?: return false
        val rows = current.fields.groupId?.let { group(it) } ?: listOf(current)
        return rows.map { row -> change(row.id, at) { transform(row) } }.any { it }
    }

    /** [mates] passam a andar com [id]. Nascem fora de vista: quem os traz é a mudança seguinte, e desfazê-la os tira de novo. */
    @Transaction
    open suspend fun changeWith(id: Long, mates: List<EntryFields>, transform: (EntryRow) -> EntryFields): Boolean {
        val current = entry(id) ?: return false
        val group = current.fields.groupId ?: id.also { write(current.copy(fields = current.fields.copy(groupId = id))) }
        val fresh = mates.map { insert(EntryRow(0, it.copy(groupId = group, deleted = true))) }
        return changeTogether(id) { if (it.id in fresh) it.fields.copy(deleted = false) else transform(it) }
    }

    /** Desfaz a exclusão de [id] e do que foi excluído na mesma hora que ele. */
    @Transaction
    open suspend fun restoreTogether(id: Long): Boolean {
        val gone = revisions(id).firstOrNull { !it.fields.deleted }?.changedAt
        val out = entry(id)?.fields?.groupId?.let { group(it) }.orEmpty().filter { row -> row.id != id && row.fields.deleted && revisions(row.id).firstOrNull { !it.fields.deleted }?.changedAt != gone }.map { it.id }
        return changeTogether(id) { if (it.id in out) it.fields else it.fields.copy(deleted = false) }
    }

    /** Volta a última mudança de [id] e o que mudou junto com ela. */
    @Transaction
    open suspend fun undoTogether(id: Long): Boolean {
        val last = revisions(id).firstOrNull() ?: return false
        val rows = last.fields.groupId?.let { group(it).map(EntryRow::id) } ?: listOf(id)
        val at = maxOf(System.currentTimeMillis(), lastChange() + 1)
        rows.mapNotNull { row -> revisions(row).firstOrNull { it.changedAt == last.changedAt } }.forEach { rev -> change(rev.entryId, at) { rev.fields } }
        return true
    }

    /** Troca o lançamento guardando como ele era. Retorna falso se nada mudou. */
    @Transaction
    open suspend fun change(id: Long, at: Long, transform: (EntryFields) -> EntryFields): Boolean {
        val current = entry(id) ?: return false
        val next = transform(current.fields)
        if (next == current.fields) return false
        keep(EntryRevisionRow(entryId = id, changedAt = at, fields = current.fields))
        write(current.copy(fields = next))
        return true
    }
}

@Database(
    entities = [
        InstitutionRow::class, AccountRow::class, CardRow::class, CategoryRow::class, EntryRow::class,
        EntryRevisionRow::class, PlannedRow::class, OverrideRow::class, SettingRow::class,
    ],
    version = LedgerDatabase.VERSION,
)
@TypeConverters(Converters::class)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun dao(): LedgerDao

    companion object { const val VERSION = 1 }
}
