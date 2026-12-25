@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")

package androidx.compose.animation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.Step
import androidx.compose.foundation.layout.Column

@Composable
fun AnimatedVisibility(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) { if (visible) Column(modifier.add(Step.Cls("fw surge"))) { content() } }

@Composable
fun <T> AnimatedContent(target: T, modifier: Modifier = Modifier, label: String = "", content: @Composable (T) -> Unit) = Column(modifier.add(Step.Cls("fw"))) { key(target) { Column(Modifier.add(Step.Cls("fw surge cheio"))) { content(target) } } }
