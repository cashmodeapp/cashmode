package com.invisia.financeiro.ledger

import java.io.File
import java.io.IOException

/**
 * O livro de antes de cada restauração, em pilha: desfazer volta uma por vez, e o que foi lançado entre duas não se perde.
 * [folder] é a pasta privada do app.
 */
class RestorePoints(private val folder: File) {
    private val old = File(folder, "antes-de-restaurar.db") // o único lugar até a 0.4.1: fica no fundo da pilha
    private val part = File(folder, "antes-de-restaurar.parte") // só existe durante a gravação, ou se o app morreu nela
    private fun number(f: File) = f.name.removePrefix("antes-de-restaurar-").removeSuffix(".db").toIntOrNull()
    private fun numbered() = folder.listFiles().orEmpty().filter { number(it) != null }.sortedBy { number(it) }
    private fun all() = listOf(old).filter { it.exists() } + numbered()

    fun last(): File? = all().lastOrNull()

    /** Guarda o livro de agora: inteiro ou nada. Uma cópia pela metade passaria por boa depois. */
    suspend fun push(write: suspend (java.io.OutputStream) -> Unit): File {
        val point = File(folder, "antes-de-restaurar-${(numbered().lastOrNull()?.let(::number) ?: 0) + 1}.db")
        try {
            part.outputStream().use { write(it); it.fd.sync() }
            if (!part.renameTo(point)) throw IOException("não guardei o livro de antes")
        } finally { part.delete() }
        return point
    }

    /** Só depois que a restauração deu certo: guarda os [KEEP] mais novos. */
    fun trim() = all().dropLast(KEEP).forEach { it.delete() }

    fun clear() = (all() + part).forEach { it.delete() }

    private companion object { const val KEEP = 5 }
}
