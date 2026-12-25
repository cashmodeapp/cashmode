@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")

package java.util

class Locale private constructor() { companion object { private val only = Locale(); fun forLanguageTag(tag: String) = only } }
