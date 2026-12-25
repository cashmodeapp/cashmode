@file:Suppress("PackageDirectoryMismatch")

package java.io

abstract class Writer { abstract fun write(text: String) }
class StringWriter : Writer() { private val all = StringBuilder(); override fun write(text: String) { all.append(text) }; override fun toString() = all.toString() }

abstract class OutputStream { abstract fun write(bytes: ByteArray); open fun flush() {} }
class ByteArrayOutputStream : OutputStream() {
    private val parts = mutableListOf<ByteArray>()
    var size = 0; private set
    override fun write(bytes: ByteArray) { parts += bytes; size += bytes.size }
    fun toByteArray() = ByteArray(size).also { all -> var at = 0; parts.forEach { it.copyInto(all, at); at += it.size } }
}
