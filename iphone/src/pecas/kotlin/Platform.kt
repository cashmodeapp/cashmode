@file:Suppress("PackageDirectoryMismatch")

package androidx.compose.ui.platform

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.FocusManager
import kotlinx.browser.document
import org.w3c.dom.HTMLElement

val LocalFocusManager = staticCompositionLocalOf<FocusManager> { object : FocusManager { override fun clearFocus() { (document.activeElement as? HTMLElement)?.blur() } } }
