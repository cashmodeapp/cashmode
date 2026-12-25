package com.invisia.financeiro.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Trancado: a marca e a porta. O pedido do celular sobe sozinho; os botões são para quem o fechou. */
@Composable
internal fun LockedScreen(onOpen: () -> Unit, onPassword: () -> Unit) {
    SystemBars(INK, INK)
    Column(Modifier.fillMaxSize().background(INK).safeDrawingPadding().padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            BrandMark(136.dp)
            VSpace(12.dp)
            Text("Tela trancada", style = MaterialTheme.typography.headlineSmall, color = PAPER)
        }
        ButtonShape("Abrir", YELLOW, INK, Modifier.fillMaxWidth(), 56.dp, onOpen)
        TextAction("Usar a senha do celular", color = PAPER, onClick = onPassword)
    }
}
