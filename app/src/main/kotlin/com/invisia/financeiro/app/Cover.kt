package com.invisia.financeiro.app

import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager

/**
 * Tapa as janelas do app. Painel e calendário são janelas próprias, por cima da tela: cada uma precisa do seu véu.
 * Aqui só se tapa e destapa; quando fazer isso é do [Lock].
 */
class Cover {
    private val veils = LinkedHashMap<Window, View>()
    /** Coberto: véu preto em cada janela. */
    private var covered = false
    /** Trancado: os painéis somem por inteiro, também para quem lê a tela por voz. Seguem vivos, com o que foi digitado. */
    private var hidden = false

    fun add(window: Window) {
        // O Compose levanta o conteúdo dos diálogos, e o Android desenha o mais alto por cima, seja qual for a ordem: o véu fica acima, sem fazer sombra.
        val veil = View(window.context).apply { setBackgroundColor(Color.BLACK); isClickable = true; outlineProvider = null; elevation = 100 * resources.displayMetrics.density }
        window.addContentView(veil, ViewGroup.LayoutParams(-1, -1)); veils[window] = veil
        show(window, veil)
    }
    fun remove(window: Window) { veils.remove(window) }
    /** Quantas janelas estão com véu agora. */
    val size get() = veils.size

    fun cover(yes: Boolean) { covered = yes; veils.forEach(::show) }
    fun hide(yes: Boolean) { hidden = yes; veils.forEach(::show) }

    private fun show(window: Window, veil: View) {
        veil.visibility = if (covered) View.VISIBLE else View.GONE
        // A primeira janela é a da tela: nela fica a porta.
        if (window !== veils.keys.first()) window.decorView.visibility = if (hidden) View.GONE else View.VISIBLE
        // Até o Android 12, só isto apaga a foto que o sistema guarda para a lista de recentes. Ligado apenas com o app fora da frente, o print funciona.
        if (Build.VERSION.SDK_INT < 33) if (covered) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
