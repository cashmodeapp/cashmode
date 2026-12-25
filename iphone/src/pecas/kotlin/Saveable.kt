@file:Suppress("PackageDirectoryMismatch")

package androidx.compose.runtime.saveable

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable fun <T : Any> rememberSaveable(vararg inputs: Any?, init: () -> T): T = remember(*inputs) { init() }
