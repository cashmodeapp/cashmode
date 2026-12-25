@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")

package androidx.compose.foundation.lazy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.Step

class LazyListState
@Composable fun rememberLazyListState() = LazyListState()

class LazyListScope { internal val items = mutableListOf<Pair<Any, @Composable () -> Unit>>(); fun item(key: Any? = null, content: @Composable () -> Unit) { items += (key ?: items.size) to content } }

/** A lista inteira de uma vez: são dezenas de blocos, não milhares, e o navegador só pinta o que aparece. */
@Composable
fun LazyColumn(modifier: Modifier = Modifier, state: LazyListState? = null, contentPadding: PaddingValues = PaddingValues(), verticalArrangement: Arrangement.Gap = Arrangement.None, content: LazyListScope.() -> Unit) {
    val items = LazyListScope().apply(content).items
    Column(modifier.add(Step.Cls("rola pagina")).padding(contentPadding), verticalArrangement) { items.forEach { (k, c) -> key(k) { Column(Modifier.add(Step.Cls("fw item"))) { c() } } } }
}
