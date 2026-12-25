package com.invisia.financeiro.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.lifecycleScope
import com.invisia.financeiro.R
import com.invisia.financeiro.app.ui.FileActions
import com.invisia.financeiro.app.ui.FinanceiroApp
import com.invisia.financeiro.app.ui.FinanceiroTheme
import androidx.compose.foundation.isSystemInDarkTheme
import com.invisia.financeiro.app.ui.LocalBehindGate
import com.invisia.financeiro.app.ui.LocalCover
import com.invisia.financeiro.app.ui.LocalDoor
import com.invisia.financeiro.app.ui.LockedScreen
import com.invisia.financeiro.app.ui.Opening
import com.invisia.financeiro.app.ui.copyName
import com.invisia.financeiro.ledger.DailySummary
import java.time.LocalDate
import java.time.YearMonth

private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

class MainActivity : FragmentActivity(), FileActions {

    private val model: LedgerViewModel by viewModels()
    /** O que exportar quando a pessoa escolher a pasta: "2026-12" ou "2026", e se é CSV. Sobrevive ao app ser fechado no meio. */
    private var wanted: Pair<String, Boolean>? = null
    private var daily: DailySummary? = null

    private val sheet = registerForActivityResult(CreateDocument(XLSX)) { it?.let(::write) }
    private val csv = registerForActivityResult(CreateDocument("text/csv")) { it?.let(::write) }
    private val copy = registerForActivityResult(CreateDocument("application/octet-stream")) { it?.let(model::backup) }
    private val open = registerForActivityResult(OpenDocument()) { it?.let(model::restoreBackup) }
    /** Quem pediu o extrato. Se o Android derrubou o app com o seletor aberto, não sobra ninguém: a pessoa escolhe de novo. */
    private var statementFor: ((String, ByteArray?) -> Unit)? = null
    private val statement = registerForActivityResult(OpenDocument()) { uri ->
        val then = statementFor
        statementFor = null
        if (uri != null) {
            if (then == null) model.say("Escolha o arquivo de novo.")
            else lifecycleScope.launch {
                val (name, bytes) = withContext(Dispatchers.IO) { readStatement(uri) }
                then(name, bytes)
            }
        }
    }

    /** Lê no máximo o limite do leitor mais um byte: arquivo maior nem entra na memória. Qualquer erro vira "não deu para ler". */
    private fun readStatement(uri: android.net.Uri): Pair<String, ByteArray?> {
        val name = runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: "arquivo"
        val bytes = runCatching {
            contentResolver.openInputStream(uri)?.use { input ->
                val limit = com.invisia.financeiro.export.StatementReader.MAX_BYTES + 1
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (out.size() < limit) { val n = input.read(buffer, 0, minOf(buffer.size, limit - out.size())); if (n < 0) break; out.write(buffer, 0, n) }
                out.toByteArray()
            }
        }.getOrNull()
        return name to bytes
    }
    private val permission = registerForActivityResult(RequestPermission()) { granted ->
        if (granted) daily?.let(model::setDaily) else model.say("O Android está bloqueando o aviso. Libere nas configurações do celular.")
    }

    private lateinit var lock: Lock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lock = Lock(this, model::say)
        model.onReset = lock::forget
        savedInstanceState?.getString("exportar")?.let { wanted = it to savedInstanceState.getBoolean("csv") }
        // Barra de baixo sem faixa: no Android 8 e 9 o padrão pinta uma clara, e os botões brancos somem nela.
        enableEdgeToEdge(navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        // A marca da abertura não pode reaparecer atrás do teclado.
        window.setBackgroundDrawableResource(R.color.window_background)
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val device = Device(this)
        // Uma vez por processo, com ou sem tela guardada: o Android pode encerrar o app parado e devolver a tela antiga.
        Wake.start(device)
        // Uma vez só em cada aparelho. Vale desde que começa: fechar no meio não a traz de volta.
        var opening by mutableStateOf(!device.opened)
        // O tema de partida é só preto, para o sistema não mostrar a marca pronta antes de ela se desenhar. Daqui em diante, mostra.
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setSplashScreenTheme(R.style.Theme_Financeiro_Marca)
        // Duas folhas: o app e, por cima, a porta. Trancar esconde a folha do app inteira, sem desmontar: o que estava digitado continua lá.
        val app = ComposeView(this); val gate = ComposeView(this)
        app.setContent {
            val dark = when (lock.theme) { "claro" -> false; "escuro" -> true; else -> isSystemInDarkTheme() }
            // Os ícones das barras do celular acompanham a aparência escolhida, não a do sistema.
            // Feito antes das telas, e não depois: quem acerta os ícones sobre cada cor é a tela (SystemBars), e ela tem de ser a última a falar.
            val styled = remember { arrayOfNulls<Boolean>(1) }
            SideEffect {
                if (styled[0] == dark) return@SideEffect
                styled[0] = dark
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(bars, bars)
            }
            if (lock.entered) FinanceiroTheme(dark) {
                val engine by model.engine.collectAsStateWithLifecycle()
                val notes by model.notes.collectAsStateWithLifecycle()
                val daily by model.daily.collectAsStateWithLifecycle()
                val notice by model.notice.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalDoor provides lock, LocalCover provides lock.cover, LocalBehindGate provides lock.closed) {
                    FinanceiroApp(engine, notes, daily, notice, model.nav, model, this@MainActivity, version, { model.run(it) }, model::noticeShown)
                    // Espera os dados: ao sumir, já há uma tela pronta embaixo.
                    if (opening && engine != null) { SideEffect { device.opened = true }; Opening { opening = false } }
                }
            }
        }
        gate.setContent {
            if (lock.closed) FinanceiroTheme(when (lock.theme) { "claro" -> false; "escuro" -> true; else -> isSystemInDarkTheme() }) {
                // O voltar daqui sai do app; sem isto, mexeria na tela escondida atrás da porta.
                BackHandler { moveTaskToBack(true) }
                LockedScreen(lock::retry, lock::password)
                LaunchedEffect(lock.calls) { lifecycle.withResumed { lock.open() } }
            }
        }
        setContentView(FrameLayout(this).apply { addView(app); addView(gate) })
        lock.onShut = { app.visibility = if (it) View.GONE else View.VISIBLE }
        lock.onShut(lock.closed)
        lock.create()
    }

    override fun onStart() {
        super.onStart(); lock.start()
        Wake.back(android.os.SystemClock.elapsedRealtime(), Device(this))
    }
    override fun onDestroy() { if (!isChangingConfigurations) model.onReset = {}; super.onDestroy() }
    override fun onPause() { lock.front(false); super.onPause() }
    // Do Android 10 em diante o app pode seguir ativo atrás da lista de recentes.
    override fun onTopResumedActivityChanged(top: Boolean) { super.onTopResumedActivityChanged(top); lock.front(top) }
    // Tela refeita no lugar (girar, mudar o tema) não é sair.
    override fun onStop() { lock.stop(); if (!isChangingConfigurations) Wake.left(android.os.SystemClock.elapsedRealtime()); super.onStop() }

    override fun onResume() {
        super.onResume()
        // Em tela dividida, voltar a aparecer não quer dizer ser o app em uso: quem diz é o aviso acima, que vem logo depois.
        lock.front(Build.VERSION.SDK_INT < 29 || !isInMultiWindowMode)
        model.refreshDay()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        wanted?.let { (what, csv) -> outState.putString("exportar", what); outState.putBoolean("csv", csv) }
    }

    private fun write(uri: Uri) {
        val (what, csv) = wanted ?: return model.say("Não consegui salvar. Exporte de novo.")
        if (what.length > 4) model.exportMonth(uri, YearMonth.parse(what), csv) else model.exportYear(uri, what.toInt(), csv)
    }

    private fun create(what: String, asCsv: Boolean) {
        wanted = what to asCsv
        if (asCsv) csv.launch("financas-$what.csv") else sheet.launch("financas-$what.xlsx")
    }

    override fun exportMonth(month: YearMonth, csv: Boolean) = create(month.toString(), csv)
    override fun exportYear(year: Int, csv: Boolean) = create(year.toString(), csv)
    /** Quem abre é o navegador do celular: o app continua sem permissão de internet. */
    override fun openLink(url: String) { runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }.onFailure { model.say("Não achei um navegador neste celular.") } }
    /** Os textos de licença vão no pacote, como arquivos soltos (assets). Só abre os nomes da lista. */
    override fun readLicense(file: String, then: (String?) -> Unit) {
        if (com.invisia.financeiro.app.ui.LICENSE_DOCS.none { it.file == file }) return then(null)
        lifecycleScope.launch { then(withContext(Dispatchers.IO) { runCatching { assets.open(file).bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrNull() }) }
    }
    override fun backup() = copy.launch("${copyName(LocalDate.now())}.db")
    override fun restore() = open.launch(arrayOf("*/*"))
    override fun pickStatement(then: (String, ByteArray?) -> Unit) {
        statementFor = then
        // Os bancos entregam OFX e CSV com tipos variados; o leitor é quem recusa o que não for extrato.
        runCatching { statement.launch(arrayOf("*/*")) }.onFailure { statementFor = null; model.say("Não achei um app de arquivos neste celular.") }
    }

    override fun enableDaily(value: DailySummary) {
        daily = value
        val needsAsking = Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsAsking) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else model.setDaily(value)
    }
}
