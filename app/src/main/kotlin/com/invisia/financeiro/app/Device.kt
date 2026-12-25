package com.invisia.financeiro.app

import android.content.Context
import com.invisia.financeiro.app.ui.Eye

/**
 * O olho ao abrir. Vive com o processo, como a porta: app encerrado volta com o olho que o aparelho guardou, mesmo que o Android devolva a tela antiga;
 * tela recriada (girar, mudar o tema) não mexe no olho. A hora da saída fica aqui pelo mesmo motivo: a tela pode ser refeita enquanto o app está fora.
 */
internal object Wake {
    const val AWAY_MS = 60_000L
    private var awake = false
    private var leftAt: Long? = null

    /** A primeira tela do processo: o olho volta como estava; com "Abrir com valores escondidos", volta sempre fechado. */
    fun start(device: Device) { if (awake) return; awake = true; Eye.shut = device.opensHidden || device.hidden }
    fun left(now: Long) { if (leftAt == null) leftAt = now }
    /** Voltar depois de um minuto conta como abrir de novo. */
    fun back(now: Long, device: Device) {
        val away = leftAt?.let { now - it } ?: 0
        leftAt = null
        if (away > AWAY_MS && device.opensHidden) Eye.shut = true
    }
    /** O processo acabou. Só os testes chamam: no aparelho, quem faz isto é o Android. */
    fun sleep() { awake = false; leftAt = null }
}

/** O que é deste aparelho e não vai na cópia de segurança. */
class Device(context: Context) {
    private val box = context.applicationContext.getSharedPreferences("aparelho", Context.MODE_PRIVATE)
    /** A abertura já passou aqui alguma vez. */
    var opened: Boolean get() = box.getBoolean("abertura", false); set(value) = box.edit().putBoolean("abertura", value).apply()
    /** A tela pede a confirmação do celular para abrir. */
    var locked: Boolean get() = box.getBoolean("trava", false); set(value) = box.edit().putBoolean("trava", value).apply()
    /** O olho ficou fechado da última vez. */
    var hidden: Boolean get() = box.getBoolean("olho", false); set(value) = box.edit().putBoolean("olho", value).apply()
    /** O app abre sempre com os valores escondidos. */
    var opensHidden: Boolean get() = box.getBoolean("abre-escondido", false); set(value) = box.edit().putBoolean("abre-escondido", value).apply()
    /** A aparência escolhida: "auto", "claro" ou "escuro". */
    var theme: String get() = box.getString("tema", "auto") ?: "auto"; set(value) = box.edit().putString("tema", value).apply()
    /** Os valores não devem aparecer fora do app: tela trancada ou olho fechado. */
    val discreet: Boolean get() = locked || hidden || opensHidden
    fun forget() = box.edit().clear().apply()
}
