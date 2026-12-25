@file:Suppress("PackageDirectoryMismatch")

package java.util.zip

import java.io.ByteArrayOutputStream
import java.io.OutputStream

class ZipEntry(val name: String)

/** Um zip sem compressão: o bastante para a planilha, que o Excel abre igual. */
class ZipOutputStream(private val out: OutputStream) : OutputStream() {
    private class Done(val name: ByteArray, val crc: Int, val size: Int, val at: Int)
    private val done = mutableListOf<Done>()
    private var name = ""; private var body = ByteArrayOutputStream(); private var at = 0

    fun putNextEntry(e: ZipEntry) { name = e.name; body = ByteArrayOutputStream() }
    override fun write(bytes: ByteArray) = body.write(bytes)
    fun closeEntry() {
        val data = body.toByteArray(); val d = Done(name.encodeToByteArray(), crc(data), data.size, at)
        put(le4(0x04034b50) + header(d) + d.name + data); done += d
    }
    fun finish() {
        val start = at
        done.forEach { d -> put(le4(0x02014b50) + le2(20) + header(d) + le2(0) + le2(0) + le2(0) + le4(0) + le4(d.at) + d.name) }
        val length = at - start
        put(le4(0x06054b50) + le2(0) + le2(0) + le2(done.size) + le2(done.size) + le4(length) + le4(start) + le2(0))
    }
    /** Versão, UTF-8 nos nomes, sem compressão, 1/1/2000, soma, tamanhos, tamanho do nome e nada de extra. */
    private fun header(d: Done) = le2(20) + le2(0x800) + le2(0) + le2(0) + le2((20 shl 9) or (1 shl 5) or 1) + le4(d.crc) + le4(d.size) + le4(d.size) + le2(d.name.size) + le2(0)
    private fun put(b: ByteArray) { out.write(b); at += b.size }
    private fun le2(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
    private fun le4(v: Int) = le2(v) + le2(v shr 16)

    private companion object {
        val table = IntArray(256) { n -> var c = n; repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }; c }
        fun crc(b: ByteArray): Int { var c = -1; b.forEach { c = table[(c xor it.toInt()) and 255] xor (c ushr 8) }; return c.inv() }
    }
}
