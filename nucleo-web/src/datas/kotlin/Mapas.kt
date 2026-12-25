@file:Suppress("PackageDirectoryMismatch")

package com.invisia.financeiro.engine

/** Mapa que se percorre em ordem de chave, como o do Java. As chaves são ordenadas na leitura. */
internal class SortedMap<K : Comparable<K>, V : Any> : AbstractMutableMap<K, V>() {
    private val inner = HashMap<K, V>()

    override fun put(key: K, value: V): V? = inner.put(key, value)
    override fun get(key: K): V? = inner[key]
    override fun containsKey(key: K) = inner.containsKey(key)
    override fun remove(key: K): V? = inner.remove(key)
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>>
        get() = inner.entries.sortedBy { it.key }.toMutableSet()

    fun merge(key: K, value: V, join: (V, V) -> V): V = (inner[key]?.let { join(it, value) } ?: value).also { inner[key] = it }
}

internal fun <K : Comparable<K>, V : Any> sortedMapOf() = SortedMap<K, V>()

internal fun <K, V : Any> MutableMap<K, V>.merge(key: K, value: V, join: (V, V) -> V): V = (this[key]?.let { join(it, value) } ?: value).also { this[key] = it }
