package com.invisia.financeiro.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.invisia.financeiro.R
import com.invisia.financeiro.app.Cover

/** A marca sem moldura: o desenho do ícone, recortado na área útil. Só sobre preto. */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier) = Box(modifier.size(size).clipToBounds(), contentAlignment = Alignment.Center) {
    Image(painterResource(R.drawable.ic_foreground), null, Modifier.requiredSize(size * (108f / 58f)))
}

/** Hora, bateria e gestos legíveis sobre a cor que está atrás deles; nulo é o fundo do tema. Um só lugar decide, para uma tela que sai não desfazer a que entra. */
@Composable
internal fun SystemBars(top: Color?, bottom: Color?) {
    val view = LocalView.current
    val window = (view.context as? android.app.Activity)?.window ?: return
    val background = MaterialTheme.colorScheme.background
    val behind = LocalBehindGate.current
    SideEffect {
        // Atrás da porta quem manda na cor é ela.
        if (behind) return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = (top ?: background).luminance() > 0.5f
            isAppearanceLightNavigationBars = (bottom ?: background).luminance() > 0.5f
        }
    }
}

/**
 * O painel é outra janela, e o Material acerta os ícones dela pelo tema do celular. Aqui valem as cores que estão de fato atrás:
 * no alto, a tela de baixo; embaixo, o próprio painel. Sem isto, quem escolhe a aparência à mão fica sem ver os botões do celular.
 */
@Composable
internal fun PanelBars(top: Color, bottom: Color) {
    val window = panelWindow(LocalView.current) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = top.luminance() > 0.5f
            isAppearanceLightNavigationBars = bottom.luminance() > 0.5f
        }
    }
}

/** As janelas que a trava cobre; nulo onde não há trava. */
internal val LocalCover = staticCompositionLocalOf<Cover?> { null }
/** O app está montado, mas escondido atrás da tela trancada. */
internal val LocalBehindGate = staticCompositionLocalOf { false }

/** A janela do painel ou diálogo em que [view] está. Nulo fora de um. Se o Compose mudar por dentro e isto parar de achar, o véu não cobriria os painéis: há teste que falha. */
internal fun panelWindow(view: android.view.View): android.view.Window? = (view.parent as? DialogWindowProvider)?.window

/** Chame dentro de todo painel ou diálogo: cada um é uma janela própria, e o véu da tela não chega nela. */
@Composable
internal fun CoverThisWindow() {
    val cover = LocalCover.current ?: return
    val window = panelWindow(LocalView.current) ?: return
    DisposableEffect(window) { cover.add(window); onDispose { cover.remove(window) } }
}

/** Altura útil da janela, sem as barras do sistema. Do Android 15 em diante, o tamanho que o sistema informa passou a incluir as barras. */
@Composable
internal fun usefulHeight(): Dp {
    val all = LocalConfiguration.current.screenHeightDp.dp
    return if (Build.VERSION.SDK_INT < 35) all else with(LocalDensity.current) { all - WindowInsets.systemBars.let { it.getTop(this) + it.getBottom(this) }.toDp() }
}
