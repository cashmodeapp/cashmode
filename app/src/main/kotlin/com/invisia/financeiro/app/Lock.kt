package com.invisia.financeiro.app

import android.app.Activity
import android.app.KeyguardManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.invisia.financeiro.app.ui.Door
import com.invisia.financeiro.app.ui.Eye

/** Se a porta está aberta. Vive com o processo: app encerrado volta trancado, tela recriada não. */
internal object Gate {
    const val AWAY_MS = 60_000L
    private var open = false
    private var leftAt: Long? = null

    fun opened() { open = true; leftAt = null }
    fun left(now: Long) { if (open && leftAt == null) leftAt = now }
    /** Voltou à tela: verdadeiro se precisa pedir de novo. */
    fun asks(now: Long): Boolean {
        val away = leftAt?.let { now - it } ?: 0
        leftAt = null
        if (away >= AWAY_MS) open = false
        return !open
    }
    fun close() { open = false; leftAt = null }
}

/** O que fazer quando o celular não confirmou. */
internal enum class Fail { STAY, CREDENTIAL, OPEN }

/** Sem senha no celular não há o que pedir: abre. Desistência deixa trancado. Qualquer outra falha tenta a senha do celular pelo caminho do próprio Android. */
internal fun afterError(code: Int, secure: Boolean): Fail = when {
    !secure -> Fail.OPEN
    code == BiometricPrompt.ERROR_USER_CANCELED || code == BiometricPrompt.ERROR_NEGATIVE_BUTTON || code == BiometricPrompt.ERROR_CANCELED || code == BiometricPrompt.ERROR_TIMEOUT -> Fail.STAY
    else -> Fail.CREDENTIAL
}

/**
 * Tranca a tela com o que o celular já usa. Esconde a tela, e só: os dados continuam como estavam.
 * O print funciona com o app na frente, mesmo trancável: quem tira é a própria pessoa. O que fica escondido é o app fora da frente, na lista de recentes.
 * Regra que vem antes de todas: ninguém fica preso fora. Celular sem senha, ou sem caminho nenhum para confirmar, abre e desliga a trava.
 */
class Lock(private val activity: FragmentActivity, private val say: (String) -> Unit) : Door {
    private val device = Device(activity)
    override val returning = device.opened
    override val hasLock = true
    override var hidden: Boolean get() = device.hidden; set(value) { device.hidden = value; if (value) clearBar() }
    private var opens by mutableStateOf(device.opensHidden)
    override var opensHidden: Boolean get() = opens; set(value) { opens = value; device.opensHidden = value; if (value) clearBar() }
    /** Um aviso já na barra do celular pode ter valores: quem pede para esconder os valores não quer que ele fique lá. O próximo já vem sem eles. */
    private fun clearBar() = NotificationManagerCompat.from(activity).cancelAll()
    private var look by mutableStateOf(device.theme)
    override var theme: String get() = look; set(value) { look = value; device.theme = value }
    override var canLock by mutableStateOf(secure()); private set
    override var lockOn by mutableStateOf(device.locked); private set
    /** Enquanto verdadeiro, só a porta aparece. Mude por [shut]. */
    var closed by mutableStateOf(device.locked); private set
    /** Já abriu nesta tela: o app está montado, à vista ou escondido. Antes disso, nada do livro é montado. */
    var entered by mutableStateOf(!closed); private set
    val cover = Cover()
    /** Avisa a tela para esconder o app inteiro, já, sem esperar o próximo desenho. */
    var onShut: (Boolean) -> Unit = {}
    private fun shut(yes: Boolean) { closed = yes; if (!yes) entered = true; cover.hide(yes); onShut(yes) }
    /** Muda a cada volta à tela trancada: o pedido sobe de novo sozinho. */
    var calls by mutableIntStateOf(0); private set
    private var asking = false
    private var answer: ((Boolean) -> Unit)? = null

    private val hand = Handler(Looper.getMainLooper())
    private val lift = Runnable { cover.cover(false) }
    private val credential = activity.registerForActivityResult(StartActivityForResult()) { confirmed(it.resultCode == Activity.RESULT_OK) }

    // Criado junto com a tela: se ela for recriada com o pedido aberto (girar o celular), a resposta chega aqui.
    private val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = confirmed(true)
        override fun onAuthenticationError(code: Int, text: CharSequence) = when (afterError(code, secure())) {
            Fail.STAY -> confirmed(false)
            Fail.CREDENTIAL -> fallback(OPEN)
            Fail.OPEN -> release()
        }
    })
    private fun confirmed(yes: Boolean) { if (answer == null && yes && lockOn) { asking = false; unlock() } else finish(yes) }

    private fun secure() = runCatching { activity.getSystemService(KeyguardManager::class.java).isDeviceSecure }.getOrDefault(false)
    /** Do Android 13 em diante dá para pedir ao sistema que não guarde foto para a lista de recentes, sem impedir o print. Antes, ver [Cover]. */
    private fun shield() { if (Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(!lockOn) }

    /** Depois que a tela já tem conteúdo: o véu fica por cima dele. */
    fun create() { cover.add(activity.window); shield() }

    fun start() {
        canLock = secure()
        val asks = Gate.asks(SystemClock.elapsedRealtime())
        if (lockOn && !canLock) { drop(); say(NO_PASSWORD) }
        else if (lockOn && asks) { shut(true); if (!asking) calls++ }
    }

    /**
     * Na lista de recentes o app ainda está vivo e aparece como está: a foto guardada só vale depois.
     * Por isso o véu sobe assim que ele deixa de ser o app da frente, e não só quando some.
     * Em tela dividida também: com o outro app em uso, abrir os recentes não avisa nada a este aqui, e os valores ficavam à mostra. Tocar nele descobre.
     */
    fun front(yes: Boolean) {
        hand.removeCallbacks(lift)
        if (yes) canLock = secure()
        // A tela trancada precisa se montar antes de o véu sair.
        if (yes) { if (closed) hand.postDelayed(lift, 150) else lift.run() }
        else if (lockOn && !activity.isChangingConfigurations) cover.cover(true)
    }

    fun stop() {
        if (activity.isChangingConfigurations) return
        Gate.left(SystemClock.elapsedRealtime())
        if (lockOn) { hand.removeCallbacks(lift); cover.cover(true) }
    }

    /** Pede a confirmação para abrir. */
    fun open() { if (closed) ask(OPEN) { if (it) unlock() } }
    /** O botão vale sempre, mesmo que um pedido anterior tenha sumido sem resposta. */
    fun retry() { asking = false; open() }
    private fun unlock() { Gate.opened(); shut(false) }

    override fun setLock(on: Boolean, then: (Boolean) -> Unit) {
        if (on == lockOn) return then(true)
        if (!secure()) { if (!on) drop() else say("Ponha uma senha no celular para poder trancar."); return then(!on) }
        ask(if (on) "Trancar o Cash Mode" else "Tirar a trava") { yes ->
            if (yes) {
                device.locked = on; lockOn = on; Gate.opened(); shield()
                if (on) clearBar()
            }
            then(yes)
        }
    }

    private fun drop() { device.locked = false; lockOn = false; Gate.opened(); shut(false); shield() }

    private fun finish(yes: Boolean) { asking = false; val then = answer; answer = null; then?.invoke(yes) }

    private fun ask(title: String, then: (Boolean) -> Unit) {
        if (asking) return
        asking = true; answer = then
        val ways = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        val ready = runCatching { BiometricManager.from(activity).canAuthenticate(ways) }.getOrDefault(BiometricManager.BIOMETRIC_STATUS_UNKNOWN)
        if (ready != BiometricManager.BIOMETRIC_SUCCESS && ready != BiometricManager.BIOMETRIC_STATUS_UNKNOWN) return fallback(title)
        try {
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setAllowedAuthenticators(ways).setConfirmationRequired(false).build())
        } catch (_: Exception) { fallback(title) }
    }

    /** A senha do celular pela tela do próprio Android, sem passar pela biblioteca. */
    fun password() { asking = true; answer = { if (it) unlock() }; fallback(OPEN) }

    /** Apagou tudo: a trava sai junto, como no primeiro dia. */
    /** "Apagar tudo": o aparelho já esqueceu as escolhas ([Device.forget]); a tela aberta esquece junto, e não só na próxima vez. */
    fun forget() { if (lockOn) drop(); opens = false; look = "auto"; Eye.shut = false }

    private fun fallback(title: String) {
        @Suppress("DEPRECATION") val intent = runCatching { activity.getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(title, null) }.getOrNull()
        if (intent == null || !secure()) return release()
        try { credential.launch(intent) } catch (_: Exception) { release() }
    }

    /** O celular não tem mais como confirmar. Trancado, abre e desliga a trava; ligando, só avisa. */
    private fun release() {
        val opening = lockOn
        if (opening) drop()
        say(if (opening) NO_PASSWORD else "Este celular não conseguiu confirmar. A tela continua sem trava.")
        finish(opening)
    }

    private companion object {
        const val OPEN = "Abrir o Cash Mode"
        const val NO_PASSWORD = "O celular está sem senha, então a trava foi desligada."
    }
}
