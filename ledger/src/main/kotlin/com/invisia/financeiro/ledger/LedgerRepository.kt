package com.invisia.financeiro.ledger

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.invisia.financeiro.engine.*
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class DailySummary(val enabled: Boolean = false, val at: LocalTime = LocalTime.of(21, 0), val showValues: Boolean = false)

/** A única porta para o livro-caixa gravado no aparelho. */
@OptIn(ExperimentalCoroutinesApi::class)
class LedgerRepository private constructor(private val context: Context) {

    private val database = MutableStateFlow(run { finishInterrupted(context); build(context) })
    private val dao get() = database.value.dao()
    private val swap = Mutex()

    val book: Flow<Book> = database.flatMapLatest { bookOf(it) }.distinctUntilChanged()

    private fun bookOf(db: LedgerDatabase): Flow<Book> {
        val d = db.dao()
        val people = combine(d.institutions(), d.accounts(), d.cards(), d.categories()) { i, a, c, g ->
            Book(i.map { it.toModel() }, a.map { it.toModel() }, c.map { it.toModel() }, g.map { it.toModel() })
        }
        return combine(people, d.entries(), d.planned(), d.overrides(), d.settings()) { base, e, p, o, s ->
            base.copy(
                entries = e.map { it.fields.toModel(it.id) }, planned = p.map { it.toModel() }, overrides = o.map { it.toModel() },
                settings = Settings(
                    cut = s.read(CUT)?.let { name -> DayCut.entries.firstOrNull { it.name == name } } ?: DayCut.NEXT_INCOME,
                    spreadUntil = noteDate(s.read(UNTIL)),
                    level = s.read(LEVEL) != "0",
                    organize = s.read(ORGANIZE) != "0",
                    stepPercent = s.read(STEP)?.toIntOrNull() ?: 10,
                    goals = s.mapNotNull { it.toGoal() },
                ),
            )
        }
    }

    val dailySummary: Flow<DailySummary> = database.flatMapLatest { it.dao().settings() }.map(::dailyOf).distinctUntilChanged()

    private fun dailyOf(s: List<SettingRow>) = DailySummary(s.read(DAILY_ON) == "1", s.read(DAILY_AT)?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: DailySummary().at, s.read(DAILY_VALUES) == "1")

    private fun List<SettingRow>.read(name: String) = firstOrNull { it.name == name }?.value

    /**
     * Tudo que [block] grava entra junto, ou nada entra: nem erro nem app morto no meio deixam metade. Pode ser chamado de dentro de outro.
     * Espera a cópia, a restauração e o apagar tudo acabarem: sem isso, uma gravação em grupo podia começar num livro e terminar com ele fechado.
     */
    suspend fun <T> together(block: suspend () -> T): T =
        if (kotlin.coroutines.coroutineContext[Inside] != null) block()
        else swap.withLock { database.value.withTransaction { withContext(Inside()) { block() } } }

    /** Marca quem já está dentro de [together]: a trava não é de entrar duas vezes. */
    private class Inside : kotlin.coroutines.AbstractCoroutineContextElement(Inside) { companion object Key : kotlin.coroutines.CoroutineContext.Key<Inside> }

    suspend fun saveInstitution(value: Institution): Long = dao.upsert(value.toRow()).orId(value.id)
    suspend fun saveAccount(value: Account): Long = dao.upsert(value.toRow()).orId(value.id)
    suspend fun saveCard(value: Card): Long = dao.saveCard(value.toRow()).orId(value.id)
    suspend fun saveCategory(value: Category): Long = dao.upsert(value.toRow()).orId(value.id)
    suspend fun savePlanned(value: Planned): Long = dao.upsert(value.toRow()).orId(value.id)
    suspend fun saveOverride(value: PlannedOverride) = dao.upsert(value.toRow())
    suspend fun setCut(cut: DayCut) = dao.upsert(SettingRow(CUT, cut.name))
    suspend fun setLevel(on: Boolean) = dao.upsert(SettingRow(LEVEL, if (on) "1" else "0"))
    suspend fun setOrganize(on: Boolean) = dao.upsert(SettingRow(ORGANIZE, if (on) "1" else "0"))
    suspend fun setStep(percent: Int) = dao.upsert(SettingRow(STEP, percent.toString()))

    /** A meta mora nas preferências: "meta-<conta>" guarda "centavos|data". Assim o banco continua na versão 1. */
    suspend fun saveGoal(goal: Goal) = dao.upsert(SettingRow("$GOAL${goal.accountId}", "${goal.target}|${goal.until ?: ""}"))
    suspend fun removeGoal(accountId: Long) = dao.upsert(SettingRow("$GOAL$accountId", ""))

    private fun SettingRow.toGoal(): Goal? {
        if (!name.startsWith(GOAL) || value.isEmpty()) return null
        val (target, until) = value.split("|").let { it[0] to it.getOrElse(1) { "" } }
        return Goal(name.removePrefix(GOAL).toLongOrNull() ?: return null, target.toLongOrNull() ?: return null, until.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
    }

    suspend fun setSpreadUntil(date: LocalDate?) = dao.upsert(SettingRow(UNTIL, date?.toString().orEmpty()))

    /** Preferências simples do app, como avisos dispensados. Vão junto na cópia de segurança. */
    val notes: Flow<Map<String, String>> = database.flatMapLatest { it.dao().settings() }.map { s -> s.associate { it.name to it.value } }.distinctUntilChanged()
    suspend fun note(name: String, value: String) = dao.upsert(SettingRow(name, value))

    suspend fun setDailySummary(value: DailySummary) = together {
        dao.upsert(SettingRow(DAILY_ON, if (value.enabled) "1" else "0"))
        dao.upsert(SettingRow(DAILY_AT, value.at.toString()))
        dao.upsert(SettingRow(DAILY_VALUES, if (value.showValues) "1" else "0"))
    }

    /** O Room devolve -1 quando o upsert atualizou em vez de inserir. */
    private fun Long.orId(id: Long) = if (this == -1L) id else this

    suspend fun add(entry: Entry): Long = addTogether(listOf(entry)).first()

    /** Grava de uma vez lançamentos que nascem, somem e voltam juntos. */
    suspend fun addTogether(entries: List<Entry>): List<Long> {
        entries.forEach { entry -> require(entry.problem() == null) { entry.problem()!! } }
        return dao.insertTogether(entries.map { it.toFields() })
    }

    suspend fun expand(id: Long, entries: List<Entry>) = dao.expand(id, entries.map { it.toFields() })

    /** Altera o lançamento. Os acertos que o anulavam, se houver, acompanham: ver [follow]. [mates] são acertos novos, que entram na mesma mudança. */
    suspend fun update(entry: Entry, mates: List<Entry> = emptyList()): Boolean {
        (mates + entry).forEach { e -> require(e.problem() == null) { e.problem()!! } }
        val old = dao.entry(entry.id)?.fields?.toModel(entry.id) ?: return false
        val engine = if (old.groupId != null) Engine(book.first(), LocalDate.now()) else null
        val change = { row: EntryRow ->
            val f = row.fields
            when {
                row.id == entry.id -> entry.toFields().copy(groupId = f.groupId)
                engine == null || f.deleted -> f
                else -> engine.follow(old, entry, f.toModel(row.id))?.toFields() ?: f.copy(deleted = true)
            }
        }
        return if (mates.isEmpty()) dao.changeTogether(entry.id, change) else dao.changeWith(entry.id, mates.map { it.toFields() }, change)
    }

    suspend fun delete(id: Long): Boolean = dao.changeTogether(id) { it.fields.copy(deleted = true) }

    /** Volta o lançamento e o que saiu junto com ele. Acerto que já tinha saído antes, em uma correção, continua fora. */
    suspend fun restore(id: Long): Boolean = dao.restoreTogether(id)

    /** Volta ao que era antes da última mudança. A própria volta fica no histórico. */
    suspend fun undo(id: Long): Boolean = dao.undoTogether(id)

    /** Versões anteriores, da mais recente para a mais antiga. */
    suspend fun history(id: Long): List<Entry> = dao.revisions(id).map { it.fields.toModel(id) }

    // ---------------------------------------------------------------- cópia de segurança

    private val points = RestorePoints(context.filesDir)

    /** Restaura guardando antes o livro de agora, com o dia, para [undoRestore]. Falso: não é uma cópia que o app abra. */
    suspend fun restoreKeeping(input: InputStream, today: LocalDate): Boolean {
        val point = points.push { backupTo(it) }
        val done = try { restoreFrom(input, mark = today.toString()) } catch (e: Exception) { point.delete(); throw e }
        if (done) points.trim() else point.delete()
        return done
    }

    /** Volta uma restauração. O livro que volta já diz se há outra antes dela. Nulo: não há o que voltar. Falso: o guardado não abre, e fica onde está. */
    suspend fun undoRestore(): Boolean? {
        val point = points.last() ?: return null
        return point.inputStream().use { restoreFrom(it, ours = true) }.also { if (it) point.delete() }
    }

    /**
     * A cópia sai em dois tempos. Com a gravação parada, o livro vai para um arquivo do próprio app, o que é rápido.
     * Só depois, já com o app livre para gravar, esse arquivo segue para o destino, que pode ser lento (nuvem, cartão de memória).
     */
    suspend fun backupTo(out: OutputStream) = withContext(Dispatchers.IO) {
        val still = File.createTempFile(LEAVING, ".db", context.cacheDir)
        try {
            swap.withLock {
                val db = database.value; val file = context.getDatabasePath(FILE)
                // Copia com a gravação parada e só com tudo no arquivo principal: sem isso, a cópia sairia sem os últimos lançamentos, calada.
                var done = false
                var tries = 0
                while (!done && tries++ < TRIES) {
                    db.flush()
                    val now = db.openHelper.writableDatabase
                    now.beginTransactionNonExclusive()
                    try {
                        if (File(file.path + "-wal").length() == 0L) { file.inputStream().use { from -> still.outputStream().use { from.copyTo(it) } }; done = true }
                    } finally { now.endTransaction() }
                }
                if (!done) throw IOException("o livro não parou de mudar")
            }
            still.inputStream().use { it.copyTo(out) }
        } finally { still.delete() }
    }

    /**
     * Troca tudo pelo conteúdo da cópia. Arquivo que não é uma cópia do app é recusado (falso) sem mexer em nada.
     * O livro de agora só sai depois que o novo abriu: sem espaço, ou com o app morto no meio, ele continua valendo.
     * [ours]: é um livro que já esteve neste app, então basta que ele abra. [mark]: o dia desta restauração, gravado junto com a troca.
     * @throws IOException se o aparelho não conseguiu gravar; nada mudou.
     */
    suspend fun restoreFrom(input: InputStream, ours: Boolean = false, mark: String? = null): Boolean = swap.withLock {
        withContext(Dispatchers.IO) {
            val target = context.getDatabasePath(FILE)
            // Na mesma pasta do livro, para a troca ser só de nome.
            val candidate = context.getDatabasePath(INCOMING)
            val old = context.getDatabasePath(OUTGOING)
            try {
                candidate.outputStream().use { input.copyTo(it); it.fd.sync() }
                val mine = database.value.openHelper.readableDatabase.query(IDENTITY).use { if (it.moveToFirst()) it.getString(0) else null }
                if (!looksLikeLedger(candidate, mine, ours) || !opens(ours, mark)) return@withContext false
                clearSideFiles(candidate)
                database.value.flush()
                database.value.close()
                try {
                    move(target, old)
                    clearSideFiles(target)
                    move(candidate, target)
                    database.value = build(context).also { it.openHelper.writableDatabase }
                    if (!old.delete()) throw IOException("não consegui encerrar a troca")
                } catch (e: Exception) {
                    // Volta o livro de antes, inteiro, e só então conta o que houve.
                    runCatching { database.value.close() }
                    if (old.exists()) { clearSideFiles(target); old.renameTo(target) } // se nem isso der, volta ao abrir o app
                    database.value = build(context)
                    throw if (e is IOException) e else IOException("não consegui abrir a cópia", e)
                }
                true
            } finally {
                clearSideFiles(candidate)
                candidate.delete()
            }
        }
    }

    /** Abre a cópia à parte, como o app abriria, e faz as contas da abertura. O que não abre não entra no lugar do livro. */
    private suspend fun opens(ours: Boolean, mark: String?): Boolean = runCatching {
        val db = build(context, INCOMING)
        try {
            val settings = db.dao().settings().first()
            val book = bookOf(db).first(); val today = LocalDate.now()
            val opens = if (ours) book.computes(today)
            else db.dao().allRevisions().map { it.fields.toModel(it.entryId) }.let { old -> settings.associate { it.name to it.value }.opens() && book.linkedAll(old) && book.opens(today, old) }
            if (opens && mark != null) db.dao().upsert(SettingRow(BEFORE, mark))
            db.flush()
            opens
        } finally { db.close() }
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else false }

    /** Junta ao arquivo principal o que ainda está no registro de escrita. Quem lê ou grava na mesma hora impede; insiste e, se não der, avisa. */
    private suspend fun LedgerDatabase.flush() {
        repeat(TRIES) { n ->
            // A primeira coluna diz se ficou algo para trás.
            if (openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() && it.getInt(0) == 0 }) return
            delay(50L * (n + 1))
        }
        throw IOException("não consegui juntar os últimos lançamentos ao arquivo")
    }

    private fun move(from: File, to: File) { if (!from.renameTo(to)) throw IOException("não consegui renomear ${from.name}") }

    /** Apaga tudo de verdade, com histórico e preferências, e recomeça do zero. Não tem volta. */
    suspend fun reset() = swap.withLock {
        withContext(Dispatchers.IO) {
            database.value.close()
            context.deleteDatabase(OUTGOING)
            points.clear()
            clearLeaving(context)
            // Vai junto o que versões antigas deixaram. O banco do WorkManager é do Android.
            context.databaseList().filterNot { it.startsWith("androidx.") || it.endsWith("-journal") || it.endsWith("-wal") || it.endsWith("-shm") }.forEach { context.deleteDatabase(it) }
            database.value = build(context)
        }
    }

    /** [mine] é a identidade do banco deste app: versão igual com outra identidade faria o app fechar ao abrir. */
    private fun looksLikeLedger(file: File, mine: String?, ours: Boolean): Boolean {
        val header = ByteArray(16).also { b -> file.inputStream().use { it.read(b) } }
        if (!String(header, Charsets.US_ASCII).startsWith("SQLite format 3")) return false
        return runCatching {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                    buildSet { while (c.moveToNext()) add(c.getString(0)) }
                }
                val healthy = db.rawQuery("PRAGMA quick_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
                val theirs = db.rawQuery(IDENTITY, null).use { if (it.moveToFirst()) it.getString(0) else null }
                // O app não cria gatilho nem visão: vindo de fora, eles mudariam os valores a cada lançamento.
                val strange = !ours && db.rawQuery("SELECT 1 FROM sqlite_master WHERE type IN ('trigger', 'view')", null).use { it.moveToFirst() }
                healthy && !strange && (db.version != LedgerDatabase.VERSION || theirs == mine) && db.version in 1..LedgerDatabase.VERSION && tables.containsAll(listOf("entry", "entry_revision", "account", "card", "planned"))
            }
        }.getOrDefault(false)
    }

    fun close() = database.value.close()

    companion object {
        const val FILE = "livro.db"
        private const val TRIES = 6
        private const val INCOMING = "livro-novo.db"
        private const val OUTGOING = "livro-anterior.db"
        /** Começo do nome do arquivo de passagem da cópia, na pasta de temporários do app. */
        private const val LEAVING = "copia-saindo"
        private const val IDENTITY = "SELECT identity_hash FROM room_master_table WHERE id = 42"
        private const val BEFORE = "antes_restaurar"
        private const val CUT = "corte"
        private const val UNTIL = "durar_ate"
        private const val LEVEL = "nivelar"
        private const val ORGANIZE = "organizar"
        private const val STEP = "passo_do_mes"
        private const val GOAL = "meta-"
        private const val DAILY_ON = "resumo_ligado"
        private const val DAILY_VALUES = "resumo_valores"
        private const val DAILY_AT = "resumo_hora"

        @Volatile private var shared: LedgerRepository? = null

        fun get(context: Context): LedgerRepository = shared ?: synchronized(this) {
            shared ?: open(context).also { shared = it }
        }

        internal fun open(context: Context) = LedgerRepository(context.applicationContext).also { clearLeaving(context.applicationContext) }

        /** Se o app morreu no meio de uma cópia, o arquivo de passagem ficou: sai ao abrir e ao apagar tudo. */
        private fun clearLeaving(context: Context) { runCatching { context.cacheDir.listFiles()?.filter { it.name.startsWith(LEAVING) }?.forEach { it.delete() } } }

        /** O livro de antes só é apagado quando a restauração termina. Se ele ainda está aqui, ela parou no meio: ele volta. */
        private fun finishInterrupted(context: Context) {
            val target = context.getDatabasePath(FILE)
            val old = context.getDatabasePath(OUTGOING)
            if (!old.exists()) return
            clearSideFiles(target)
            old.renameTo(target)
        }

        private fun clearSideFiles(db: File) = listOf("-wal", "-shm", "-journal").forEach { File(db.path + it).delete() }

        private fun build(context: Context, name: String = FILE): LedgerDatabase =
            Room.databaseBuilder(context, LedgerDatabase::class.java, name).addCallback(FirstCategories).addCallback(NoStrangers).build()
    }
}

/**
 * O app não cria gatilho nem visão. Um que esteja no arquivo veio de fora e mudaria os valores a cada lançamento: sai toda vez que o livro abre.
 * Os gatilhos de trabalho do Room são temporários e moram em outra lista; estes aqui são só os gravados no arquivo.
 */
private object NoStrangers : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) {
        val found = db.query("SELECT type, name FROM sqlite_master WHERE type IN ('trigger', 'view')").use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) } }
        found.forEach { (type, name) -> db.execSQL("DROP ${if (type == "view") "VIEW" else "TRIGGER"} IF EXISTS \"${name.replace("\"", "\"\"")}\"") }
    }
}

/** Categorias de partida. Todas podem ser renomeadas ou arquivadas. */
private object FirstCategories : RoomDatabase.Callback() {
    private val spending = listOf(
        "Alimentação" to "🍽️", "Mercado" to "🛒", "iFood" to "🛵", "Lanche" to "🥐", "Transporte" to "🚗", "Compras gerais" to "🛍️",
        "Contas da casa" to "🏠", "Assinaturas" to "📺", "Saúde" to "💊", "Lazer" to "🎉", "Roupas" to "👕", "Presentes" to "🎁",
        "Estudo" to "📚", "Pet" to "🐾", "Empréstimos" to "🤝", "Outros" to "📌",
    )
    private val income = listOf("Salário" to "💼", "Pix recebido" to "📥", "Venda" to "🏷️", "Outras entradas" to "➕")

    override fun onCreate(db: SupportSQLiteDatabase) {
        (spending.map { Triple(it.first, it.second, 0) } + income.map { Triple(it.first, it.second, 1) }).forEach { (name, icon, isIncome) ->
            db.execSQL("INSERT INTO category (name, icon, budget, income, archived) VALUES (?, ?, NULL, ?, 0)", arrayOf(name, icon, isIncome))
        }
    }
}
