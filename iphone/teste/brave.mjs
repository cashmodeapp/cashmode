// Dirige o Brave do Windows a partir do WSL: serve a pasta em 127.0.0.1, abre o Brave sem janela, com perfil descartável,
// e conversa com ele pela porta de depuração. O WSL não enxerga o 127.0.0.1 do Windows, então o PowerShell faz a ponte.
import { spawn, execFileSync } from 'node:child_process'
import { createServer as http } from 'node:http'
import { createServer as tcp } from 'node:net'
import { readFile, rm, writeFile } from 'node:fs/promises'
import { extname, join, normalize } from 'node:path'

const BRAVE = '/mnt/c/Program Files/BraveSoftware/Brave-Browser/Application/brave.exe'
const TIPOS = { '.html': 'text/html', '.js': 'text/javascript', '.mjs': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.png': 'image/png', '.ttf': 'font/ttf', '.webmanifest': 'application/manifest+json' }
export const espera = ms => new Promise(r => setTimeout(r, ms))

export async function abrir(pasta) {
  const estado = { fora: false, pasta }
  const site = http(async (q, r) => {
    if (estado.fora) return q.socket.destroy()
    let p = normalize(decodeURIComponent(new URL(q.url, 'http://x').pathname)); if (p.endsWith('/')) p += 'index.html'
    try { const b = await readFile(join(estado.pasta, p)); r.writeHead(200, { 'content-type': TIPOS[extname(p)] ?? 'application/octet-stream', 'cache-control': 'no-store' }); r.end(b) } catch { r.writeHead(404); r.end() }
  })
  await new Promise(r => site.listen(0, '127.0.0.1', r))
  const porta = 20000 + Math.floor(Math.random() * 20000)
  const temp = execFileSync('cmd.exe', ['/c', 'echo %TEMP%'], { cwd: '/mnt/c' }).toString().trim() + `\\af-teste-${porta}`
  const perfilNoWsl = execFileSync('wslpath', [temp]).toString().trim()
  const brave = spawn(BRAVE, ['--headless=new', `--remote-debugging-port=${porta}`, `--user-data-dir=${temp}`, '--no-first-run', '--hide-scrollbars', '--disable-extensions', '--disable-backgrounding-occluded-windows', '--disable-renderer-backgrounding', '--disable-background-timer-throttling', '--disable-features=CalculateNativeWinOcclusion', 'about:blank'], { stdio: 'ignore', cwd: '/mnt/c' })
  const ponte = tcp(s => {
    const ps = spawn('powershell.exe', ['-NoProfile', '-Command', `$c=New-Object Net.Sockets.TcpClient('127.0.0.1',${porta});$c.NoDelay=$true;$s=$c.GetStream();$i=[Console]::OpenStandardInput();$o=[Console]::OpenStandardOutput();$t=$s.CopyToAsync($o);$b=New-Object byte[] 65536;while(($n=$i.Read($b,0,65536)) -gt 0){$s.Write($b,0,$n)};$c.Close()`], { stdio: ['pipe', 'pipe', 'ignore'], cwd: '/mnt/c' })
    s.pipe(ps.stdin); ps.stdout.pipe(s); s.on('close', () => ps.kill()); s.on('error', () => {}); ps.stdin.on('error', () => {})
  })
  await new Promise(r => ponte.listen(0, '127.0.0.1', r))
  const meio = `127.0.0.1:${ponte.address().port}`
  let ws
  for (let i = 0; i < 20 && !ws; i++) {
    await espera(400)
    try { const j = await (await fetch(`http://${meio}/json/version`, { headers: { connection: 'close' }, signal: AbortSignal.timeout(5000) })).json(); ws = new WebSocket(`ws://${meio}${new URL(j.webSocketDebuggerUrl).pathname}`) } catch {}
  }
  if (!ws) throw new Error('o Brave não abriu a porta de depuração')
  await new Promise((r, x) => { ws.onopen = r; ws.onerror = x })
  let n = 0; const vai = new Map(), ouve = []
  ws.onmessage = e => { const m = JSON.parse(e.data); if (m.id) { const [r, x] = vai.get(m.id); vai.delete(m.id); m.error ? x(new Error(m.error.message)) : r(m.result) } else ouve.forEach(f => f(m)) }
  const manda = (method, params = {}, sessionId) => new Promise((r, x) => { const id = ++n; vai.set(id, [r, x]); ws.send(JSON.stringify({ id, method, params, sessionId })) })

  /** Uma aba com o tamanho de um iPhone. Cada perfil é um aparelho: dados e cópias separados. */
  async function aba({ largura = 390, altura = 844, escuro = true, calmo = false, alto = 47, baixo = 34, perfil, instalado = true, abertura = false, antes = '' } = {}) {
    perfil ??= (await manda('Target.createBrowserContext')).browserContextId
    const { targetId } = await manda('Target.createTarget', { url: 'about:blank', browserContextId: perfil, newWindow: true })
    const { sessionId } = await manda('Target.attachToTarget', { targetId, flatten: true })
    const m = (a, b) => manda(a, b, sessionId), erros = []
    ouve.push(e => { if (e.sessionId !== sessionId) return
      if (e.method === 'Runtime.exceptionThrown') erros.push(e.params.exceptionDetails.exception?.description ?? e.params.exceptionDetails.text)
      if (e.method === 'Runtime.consoleAPICalled' && e.params.type === 'error') erros.push(e.params.args.map(a => a.description ?? a.value).join(' '))
      if (e.method === 'Log.entryAdded' && e.params.entry.level === 'error' && !estado.fora) erros.push(`${e.params.entry.text} ${e.params.entry.url ?? ''}`) })
    await m('Page.enable'); await m('Runtime.enable'); await m('Log.enable'); await m('Emulation.setFocusEmulationEnabled', { enabled: true })
    const tamanho = (l, a) => m('Emulation.setDeviceMetricsOverride', { width: l, height: a, deviceScaleFactor: 2, mobile: true })
    await tamanho(largura, altura)
    await m('Emulation.setTouchEmulationEnabled', { enabled: true })
    await m('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: escuro ? 'dark' : 'light' }, { name: 'prefers-reduced-motion', value: calmo ? 'reduce' : 'no-preference' }] })
    await m('Emulation.setSafeAreaInsetsOverride', { insets: { top: alto, bottom: baixo } }).catch(() => {})
    await m('Page.addScriptToEvaluateOnNewDocument', { source: (instalado ? `Object.defineProperty(navigator,'standalone',{get:()=>true});` : '') + (abertura ? '' : `try{localStorage.setItem('abertura','1')}catch(e){};Object.defineProperty(window,'volta',{get:()=>false,set(){}});`) + antes })
    const roda = async expr => { const r = await m('Runtime.evaluate', { expression: expr, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? r.exceptionDetails.text); return r.result.value }
    const ate = async (expr, o = expr, ms = 8000) => { const fim = Date.now() + ms; while (Date.now() < fim) { if (await roda(expr).catch(() => false)) return; await espera(60) } throw new Error(`não aconteceu: ${o}`) }
    let ultimo = 0; const conta = { toques: 0, teclas: 0 }
    const aqui = {
      erros, perfil, roda, ate, manda: m, tamanho, conta,
      async vai(caminho = 'index.html') { await m('Page.navigate', { url: `http://127.0.0.1:${site.address().port}/${caminho}` }); if (caminho.startsWith('index')) await ate('window.pronto===true', 'o app abrir', 15000) },
      async foto(arquivo) { const { data } = await m('Page.captureScreenshot', { format: 'png' }); await writeFile(arquivo, Buffer.from(data, 'base64')) },
      /** Toque de verdade no meio do elemento visível cujo texto ou rótulo é (ou começa com) [texto], no que estiver por cima. */
      async toca(texto, { n = 0, dentro = '' } = {}) {
        const achar = `(()=>{const t=${JSON.stringify(texto)},raiz=${dentro ? `[...document.querySelectorAll(${JSON.stringify(dentro)})].filter(e=>!e.closest('.saindo')).pop()` : `[...document.querySelectorAll('.calendario,.veu:not(.saindo)')].pop()??document`};
          if(!raiz)return null;
          const nome=e=>(e.getAttribute('aria-label')||e.innerText||'').replace(/\\u00a0/g,' ').trim();
          const todos=[...raiz.querySelectorAll('button,.tap,[role=switch],.faixa button,label.campo')].concat(raiz===document?[]:[...document.querySelectorAll('.faixa button')]).filter(e=>e.getClientRects().length);
          const e=todos.filter(e=>nome(e)===t)[${n}]??todos.filter(e=>nome(e).startsWith(t))[${n}]??todos.filter(e=>nome(e).includes(t))[${n}];if(!e)return null;
          const r0=e.getBoundingClientRect();if(r0.top<60||r0.bottom>innerHeight-100)e.scrollIntoView({block:'center'});if(r0.left<0||r0.right>innerWidth)e.scrollIntoView({block:'nearest',inline:'center'});
          const r=e.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2,em=document.elementFromPoint(x,y);return{x,y,livre:!!em&&(e.contains(em)||em.contains(e)),cobre:em?.className}})()`
        // O app ignora toque em botão a menos de 450 ms do anterior, e a máquina cheia encurta o intervalo: o piloto toca no ritmo de gente.
        if (dentro !== '.teclado') { await espera(Math.max(0, ultimo + 700 - Date.now())) }
        const fim = Date.now() + 5000; let p
        while (Date.now() < fim) { p = await roda(achar); const q = p; await espera(60); p = await roda(achar); if (q?.livre && p?.livre && Math.abs(p.x - q.x) + Math.abs(p.y - q.y) < 1) break }
        if (!p) throw new Error(`não achei "${texto}"`)
        if (!p.livre) throw new Error(`"${texto}" está coberto por .${p.cobre}`)
        await m('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: p.x, y: p.y }] }); await m('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] }); ultimo = Date.now(); conta[dentro === '.teclado' ? 'teclas' : 'toques']++; await espera(60)
      },
      async escreve(rotulo, texto) { await aqui.toca(rotulo); await m('Input.insertText', { text: texto }); await espera(40) },
      async numero(rotulo, digitos) { await aqui.toca(rotulo); for (const d of digitos) { await m('Input.insertText', { text: d }); await espera(25) } },
      // O aviso que surge com o primeiro dígito empurra o teclado 48 px, uns 180 ms depois (visto no SE de 320 px). Mais rápido que isso, o segundo toque cai em Parcelas.
      async teclas(s) { let n = 0; for (const d of s) { await aqui.toca(d, { dentro: '.teclado' }); if (!n++) await espera(350) } },
      tem: t => roda(`document.body.innerText.replace(/\\u00a0/g,' ').includes(${JSON.stringify(t)})`),
      async espera(t) { await ate(`document.body.innerText.replace(/\\u00a0/g,' ').includes(${JSON.stringify(t)})`, `aparecer "${t}"`) },
      texto: (sel = 'body') => roda(`(document.querySelector(${JSON.stringify(sel)})?.innerText??'').replace(/\\u00a0/g,' ')`),
      fecha: () => manda('Target.closeTarget', { targetId }),
    }
    return aqui
  }
  return { aba, estado, endereco: `http://127.0.0.1:${site.address().port}/`, async fim() { await manda('Browser.close').catch(() => {}); ws.close(); ponte.close(); site.close(); brave.kill(); await espera(600); for (let i = 0; ; i++) try { await rm(perfilNoWsl, { recursive: true, force: true }); break } catch (e) { if (i === 20) { console.log('sobrou o perfil ' + temp + ': ' + e.code); break } await espera(500) } } }
}
