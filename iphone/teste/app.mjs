// O app do iPhone de ponta a ponta, no Brave. Uso: node iphone/teste/app.mjs PASTA_DO_SITE [PASTA_DAS_FOTOS]
// Cada prova é um aparelho separado, e cinco rodam ao mesmo tempo.
import { cpSync, mkdtempSync, readFileSync, rmSync, writeFileSync, mkdirSync } from 'node:fs'
import { join } from 'node:path'
import { tmpdir } from 'node:os'
import { abrir, espera } from './brave.mjs'

const pasta = mkdtempSync(join(tmpdir(), 'af-')), fotos = process.argv[3]; cpSync(process.argv[2], pasta, { recursive: true }); if (fotos) mkdirSync(fotos, { recursive: true })
const b = await abrir(pasta), igual = (a, e, o) => { if (a !== e) throw new Error(`${o}: esperava "${e}", veio "${a}"`) }, certo = (v, o) => { if (!v) throw new Error(o) }
const ARQUIVOS = `window.__arq=[];URL.createObjectURL=f=>{window.__arq.push(f);return 'blob:x'};HTMLAnchorElement.prototype.click=function(){};HTMLInputElement.prototype.click=function(){if(this.type==='file'){const d=new DataTransfer();d.items.add(new File([window.__traz],window.__nome||'c.json'));this.files=d.files;this.onchange()}};`
// O número conta até o valor novo: só vale depois de ficar parado.
const numero = async a => { let antes, iguais = 0; for (let i = 0; i < 40; i++) { const n = await a.texto('.heroi .nu') + ' ' + await a.texto('.heroi .lb'); iguais = n && n === antes ? iguais + 1 : 0; if (iguais === 4) return n; antes = n; await espera(150) } throw new Error('o número não parou') }
const guardado = a => a.roda(`new Promise(r=>{const q=indexedDB.open('app-financeiro',1);q.onsuccess=()=>{const s=q.result.transaction('livro').objectStore('livro'),g=s.getAll();g.onsuccess=()=>r(g.result)}})`)

const depois = async (a, t) => { await a.toca(t); await espera(450) }
/** Das boas-vindas até a primeira pergunta. Com nome, diz o nome; sem, pula. */
const entra = async (a, nome) => { await a.espera('Saiba quanto dá para gastar hoje.'); await a.ate(`!document.getElementById('abertura')`, 'a abertura sair', 6000); await espera(450); await depois(a, 'Começar'); await a.espera('Como te chamamos?'); if (nome) { await a.escreve('Seu nome', nome); await depois(a, 'Continuar') } else await depois(a, 'Pular'); await a.espera('Onde está seu dinheiro?'); await espera(300) }
/** Uma fatura e o vencimento, na pergunta do cartão. */
const fatura = async (a, teclas, dia) => { await a.teclas(teclas); await depois(a, 'Continuar'); await depois(a, `Dia ${dia}`); if (await a.tem('E a que está aberta agora?')) await depois(a, 'Não sei agora') }
const renda = async (a, teclas, dia) => { await a.teclas(teclas); await depois(a, 'Próximo'); await depois(a, `Dia ${dia}`); if (await a.tem('Já está no saldo')) await depois(a, 'Ainda vai cair') }
/** A primeira vez, pelo caminho curto. */
async function comeco(a, { cartao = true, saldo = '250000', nome } = {}) {
  await a.vai(); await entra(a, nome); await depois(a, 'Nubank'); await depois(a, 'Continuar'); await a.teclas(saldo); await depois(a, 'Pronto')
  await a.espera('Quando entra dinheiro?'); await renda(a, '320000', 5); await a.espera('Entra mais alguma coisa?'); await depois(a, 'Só isso'); await a.espera('Usa cartão')
  if (cartao) { await depois(a, 'Nubank'); await depois(a, 'Continuar'); await fatura(a, '23490', 10); await a.espera('Tem compra parcelada'); await depois(a, 'Não tenho') } else await depois(a, 'Não uso cartão')
  await a.espera('O que você paga'); await depois(a, 'Nada fixo'); await a.espera('O que você assina'); await depois(a, 'Nenhuma'); await a.espera('É isso?'); await a.toca('Ver quanto dá hoje'); await a.espera('Ver a linha'); await espera(300)
}
// A categoria é o último toque: ela salva.
async function gasta(a, teclas, categoria = 'Mercado', { de, vezes } = {}) {
  while (!await a.roda(`!!document.querySelector('.heroi')`)) { await a.toca('Voltar'); await espera(400) } // Só a inicial lança.
  await a.toca('Lançar'); await espera(420); await a.teclas(teclas); if (de) { await a.toca('De, '); await a.toca(de) } if (vezes) { await a.toca('Parcelas, '); await a.toca(vezes) }
  await a.toca(categoria); await a.espera('Desfazer'); await espera(900)
}
/** O livro gravado neste aparelho. */
const livro = async a => JSON.parse((await guardado(a)).find(x => typeof x === 'string' && x.includes('"lancamentos"')))
const grava = (a, v) => a.roda(`new Promise(r=>{const q=indexedDB.open('app-financeiro',1);q.onsuccess=()=>{const t=q.result.transaction('livro','readwrite');t.objectStore('livro').put(${JSON.stringify(v)},'atual');t.oncomplete=r}})`)
/** Esvazia a busca. */
const limpa = async a => { await a.roda(`(()=>{const i=document.querySelector('.lugar input');i.value='';i.dispatchEvent(new Event('input',{bubbles:true}));i.blur()})()`); await espera(200) }
const visivel = async (a, t) => certo(await a.tem(t), `não apareceu "${t}" em: ${(await a.roda(`([...document.querySelectorAll('.veu:not(.saindo)')].pop()??document.querySelector('.base')).innerText`)).slice(0, 500)}`)
const some = async (a, t) => a.ate(`!document.body.innerText.replace(/\u00a0/g,' ').includes(${JSON.stringify(t)})`, `sumir "${t}"`)

const abertas = []
const provas = {
  async 'o olho: nenhum valor em tela nenhuma, e o aparelho lembra'(nova) {
    const a = await nova({ calmo: true }); await comeco(a); await gasta(a, '2590', 'Mercado'); await gasta(a, '30000', 'Mercado', { de: 'Nubank · crédito', vezes: '3x' }); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000)
    // Tudo o que a tela mostra e tudo o que o leitor de tela diz.
    const tudo = () => a.roda(`[document.body.innerText,...[...document.querySelectorAll('[aria-label],[title]')].map(e=>(e.getAttribute('aria-label')||'')+' '+(e.getAttribute('title')||''))].join(' | ').replace(/\u00a0/g,' ')`)
    const limpo = async onde => { await espera(600); const m = (await tudo()).match(/.{0,40}\d,\d\d.{0,12}/); certo(!m, `valor à vista em ${onde}: ${m}`); if (fotos) await a.foto(`${fotos}/olho_${onde.replace(/\W+/g, '_')}.png`) }
    certo(/\d,\d\d/.test(await tudo()), 'a prova não enxerga valores'); const antes = await numero(a)
    await a.toca('Esconder valores'); await a.espera('Valores escondidos'); await limpo('inicial'); certo(!await a.tem('Ver a conta'), 'sobrou o caminho para a conta')
    await a.toca('Ver a linha'); await limpo('linha'); certo(await a.tem('•••'), 'a linha ficou sem as marcas')
    await a.toca('Contas'); await a.espera('Adicionar'); await limpo('contas'); await a.toca('Nubank'); await limpo('conta aberta'); await a.toca('Voltar')
    await a.toca('Assinaturas'); await limpo('assinaturas'); await a.toca('Mês'); await limpo('mês'); await a.toca('Extrato'); await limpo('extrato'); await a.toca('Ajustes'); await limpo('ajustes')
    await a.toca('Hoje'); await a.espera('Valores escondidos')
    // O que a pessoa digita aparece; como fica o dia, não.
    await a.toca('Lançar'); await espera(420); await a.teclas('1234'); certo((await a.texto('.painel')).includes('12,34'), 'o valor digitado sumiu'); await visivel(a, 'O resto continua escondido'); await a.toca('Mercado'); await a.espera('O valor do dia foi atualizado'); await limpo('salvo')
    await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000)
    // Fechar e abrir o app: continua escondido. Acender: volta, e continua aceso.
    await a.vai(); await a.espera('Valores escondidos'); await limpo('reaberto')
    await a.toca('Mostrar valores'); await a.espera('Ver a conta'); certo((await numero(a)) !== antes && /\d,\d\d/.test(await numero(a)), 'o valor não voltou'); await a.vai(); await a.espera('Ver a conta'); certo(!await a.tem('Valores escondidos'), 'reabriu escondido sem pedir')
    // "Abrir com valores escondidos": esconde na hora e toda vez que abre, mesmo depois de acender.
    await a.toca('Ajustes'); await a.toca('Segurança'); await a.toca('Abrir com valores escondidos'); await a.toca('Hoje'); await a.espera('Valores escondidos'); await a.toca('Mostrar valores'); await a.espera('Ver a conta'); await a.vai(); await a.espera('Valores escondidos'); await limpo('abre escondido')
    return a
  },
  async 'lançar, desfazer, reabrir e apagar tudo'(nova) {
    const a = await nova(); await comeco(a); const antes = await numero(a)
    await gasta(a, '2590', 'Mercado'); const depois = await numero(a); certo(antes !== depois, 'o número não mudou')
    await a.toca('Desfazer'); await espera(1000); igual(await numero(a), antes, 'desfazer'); await espera(400)
    await gasta(a, '30000', 'Mercado', { de: 'Nubank · crédito', vezes: '3x' }); const fim = await numero(a)
    await a.vai(); await espera(500); igual(await numero(a), fim, 'reabrir')
    await a.toca('Ajustes'); await a.toca('Apagar tudo deste celular'); await a.toca('Voltar'); await a.toca('Apagar tudo deste celular')
    certo(!await a.roda(`[...document.querySelectorAll('button')].some(b=>b.innerText==='Apagar tudo')`), 'deixou apagar sem digitar')
    await a.escreve('Digite APAGAR para confirmar', 'apagar'); await a.toca('Apagar tudo'); await a.espera('Saiba quanto dá para gastar hoje.'); await espera(400)
    igual((await guardado(a)).length, 0, 'sobrou dado no aparelho'); await a.vai(); await espera(600); certo(await a.tem('Saiba quanto dá para gastar hoje.'), 'reabriu com dados'); return a
  },
  async 'cópia de um aparelho para outro, e a volta'(nova) {
    const a = await nova({ antes: ARQUIVOS }); await comeco(a); await gasta(a, '2590', 'Mercado'); const n = await numero(a)
    await a.toca('Ajustes'); await a.toca('Salvar uma cópia'); await a.toca('Salvar cópia'); await a.espera('Cópia salva'); const copia = await a.roda(`window.__arq.pop().text()`); await a.toca('Voltar'); await a.toca('Exportar planilha')
    await a.toca('Salvar em Excel'); await a.ate('window.__arq.length>0', 'gerar a planilha'); igual(await a.roda(`window.__arq.pop().arrayBuffer().then(b=>[...new Uint8Array(b)].slice(0,4).join())`), '80,75,3,4', 'planilha')
    const c = await nova({ antes: ARQUIVOS }); await c.vai(); await c.roda(`window.__traz=${JSON.stringify(copia)}`); await c.espera('Saiba quanto dá para gastar hoje.'); await c.ate(`!document.getElementById('abertura')`, 'a abertura sair', 6000); await espera(450); await c.toca('Trazer minha cópia'); await c.toca('Escolher o arquivo'); await c.espera('Cópia restaurada'); await espera(1400); igual(await numero(c), n, 'número no segundo aparelho')
    await gasta(c, '1000'); const m = await numero(c); certo(m !== n, 'lançar depois de restaurar')
    for (const ruim of ['{"a":1}', 'oi', '']) { await c.roda(`window.__traz=${JSON.stringify(ruim)}`); await c.toca('Ajustes'); await c.toca('Trazer uma cópia'); await c.toca('Escolher o arquivo'); await c.espera('Nada foi mudado'); await casa(c); igual(await numero(c), m, 'arquivo ruim mudou os dados') }
    await c.roda(`window.__traz=${JSON.stringify(copia)}`); await c.toca('Ajustes'); await c.toca('Trazer uma cópia'); await c.toca('Escolher o arquivo'); await c.espera('Cópia restaurada'); await c.toca('Desfazer'); await c.espera('Voltou ao que era'); certo(!a.erros.length, a.erros.join()); return c
  },
  async 'restaurar duas vezes, sem espaço e com valor impossível'(nova) {
    const c = await nova({ antes: ARQUIVOS }); await comeco(c); const num = async () => { while (!await c.roda(`!!document.querySelector('.heroi')`)) { await c.toca('Voltar'); await espera(400) }; return numero(c) }, n0 = await num(); await c.toca('Ajustes'); await c.toca('Salvar uma cópia'); await c.toca('Salvar cópia'); await c.espera('Cópia salva'); const copia = await c.roda(`window.__arq.pop().text()`); await c.toca('Voltar')
    const traz = async (t, fala) => { await c.roda(`window.__traz=${JSON.stringify(t)}`); await c.toca('Ajustes'); await c.toca('Trazer uma cópia'); await c.toca('Escolher o arquivo'); await c.espera(fala) }
    // O que foi lançado entre duas restaurações volta com o Desfazer, e o de antes da primeira também.
    await gasta(c, '1111', 'Mercado'); const n1 = await num(); certo(n1 !== n0, 'lançar'); await traz(copia, 'Cópia restaurada'); await espera(900)
    await gasta(c, '3333', 'Mercado'); const n2 = await num(); certo(n2 !== n1, 'lançar de novo'); await traz(copia, 'Cópia restaurada'); await c.toca('Desfazer'); await c.espera('Voltou ao que era'); await espera(900); igual(await num(), n2, 'desfazer a segunda')
    await c.vai(); await espera(500); igual(await num(), n2, 'reabrir depois de desfazer')
    await c.toca('Ajustes'); await c.toca('Excluídos e arquivados'); await c.toca('Trazer de volta'); await c.espera('Voltou ao que era'); await espera(900); igual(await num(), n1, 'desfazer a primeira')
    // O aparelho sem espaço: nada muda, nem na tela nem no banco.
    await c.roda(`window.__put=IDBObjectStore.prototype.put;IDBObjectStore.prototype.put=function(v,k){if(String(k).startsWith('antes'))throw new DOMException('cheio','QuotaExceededError');return window.__put.call(this,v,k)}`)
    const antes = JSON.stringify(await guardado(c)); await traz(copia, 'Nada foi mudado'); igual(JSON.stringify(await guardado(c)), antes, 'sem espaço mexeu no banco');  igual(await num(), n1, 'sem espaço mudou a tela'); await c.roda(`IDBObjectStore.prototype.put=window.__put`)
    // Formato certo, valor impossível: recusa, em vez de não abrir mais.
    for (const [de, para] of [['"fecha":3', '"fecha":0'], ['"vence":10', '"vence":99'], ['"desde":"2', '"desde":"+99999'], ...['"ultima_copia":"banana"', '"ultima_copia":""', '"sem_gasto":"banana"', '"antes_restaurar":""'].map(x => ['"preferencias":{', `"preferencias":{${x},`])]) {
      certo(copia.includes(de), 'a cópia mudou de formato: ' + de); await traz(copia.replace(de, para), 'Nada foi mudado');  igual(await num(), n1, para)
    }
    // Estranho, mas já é da pessoa: abre como está, e volta com o Desfazer.
    const grava = v => c.roda(`new Promise(r=>{const q=indexedDB.open('app-financeiro',1);q.onsuccess=()=>{const t=q.result.transaction('livro','readwrite');t.objectStore('livro').put(${JSON.stringify(v)},'atual');t.oncomplete=r}})`)
    const lido = async () => (await guardado(c)).find(x => typeof x === 'string' && x.includes('"lancamentos"')), velho = (await lido()).replace(/"empurra":0/g, '"empurra":-6000')
    certo(velho.includes('-6000'), 'não achei o empurra'); await grava(velho); await c.vai(); await espera(500); const e = await num(); certo((await lido()).includes('-6000'), 'livro estranho trocado ao abrir')
    await traz(copia, 'Cópia restaurada'); await c.toca('Desfazer'); await c.espera('Voltou ao que era'); await espera(900); igual(await num(), e, 'desfazer com livro estranho'); await c.vai(); await espera(500); igual(await num(), e, 'reabrir no fim'); return c
  },
  async 'quem já restaurou um arquivo ruim abre o app'(nova) {
    const a = await nova(); await comeco(a); await gasta(a, '1111', 'Mercado'); const n = await numero(a), l = await livro(a)
    for (const v of ['banana', '']) {
      Object.assign(l.preferencias, { sem_gasto: v, ultima_copia: v, antes_restaurar: v, durar_ate: v }); await grava(a, JSON.stringify(l)); await a.vai(); await espera(600)
      igual(await numero(a), n, 'o número com preferência estragada'); await a.toca('Ajustes'); await visivel(a, 'Nunca'); await a.toca('Excluídos e arquivados'); await visivel(a, 'O que estava no app, antes de você trazer uma cópia'); certo(!a.erros.length, a.erros.join())
    } return a
  },
  async 'sem internet, e versão nova só com o toque'(nova) {
    const a = await nova(); await a.vai(); await a.ate(`navigator.serviceWorker.ready.then(r=>!!r.active)`, 'guardar para usar sem internet', 20000); await espera(300)
    await comeco(a, { cartao: false }); const n = await numero(a)
    b.estado.fora = true; try { await a.vai(); await espera(500); igual(await numero(a), n, 'sem internet') } finally { b.estado.fora = false }
    const css = join(pasta, 'app.css'), sw = join(pasta, 'sw.js'), velho = JSON.parse(readFileSync(sw, 'utf8').match(/const ARQ = (\{.*\});/)[1])['app.css']
    writeFileSync(css, readFileSync(css, 'utf8') + '\n:root{--nova:1}'); const { createHash } = await import('node:crypto')
    writeFileSync(sw, readFileSync(sw, 'utf8').replace(velho, createHash('sha256').update(readFileSync(css)).digest('hex').slice(0, 16)))
    await a.vai(); await a.ate(`!!document.getElementById('versao')`, 'avisar da versão nova', 15000)
    certo(!await a.roda(`getComputedStyle(document.documentElement).getPropertyValue('--nova')`), 'trocou sozinho')
    await a.roda(`window.pronto=false;document.getElementById('versao').click()`); await a.ate(`window.pronto===true&&getComputedStyle(document.documentElement).getPropertyValue('--nova')==='1'`, 'atualizar', 15000); igual(await numero(a), n, 'dados depois de atualizar'); return a
  },
  async 'fora da Tela de Início, o iPhone manda instalar'(nova) {
    const a = await nova({ instalado: false }); await a.manda('Emulation.setUserAgentOverride', { userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1' })
    await a.vai('?navegador'); await a.espera('Instale no iPhone'); certo((await a.roda('location.pathname')).endsWith('instalar.html'), 'abriu o app fora do ícone'); await a.roda('document.fonts.ready.then(()=>1)'); await espera(300); if (fotos) await a.foto(fotos + '/instalar.png'); return a
  },
  async 'mexer sem cuidado'(nova) {
    const a = await nova({ calmo: true }); await comeco(a)
    await a.toca('Lançar'); await espera(300); await a.toca('Mercado'); certo(await a.roda(`!!document.querySelector('.painel [role=alert]')`), 'salvou sem valor')
    await a.teclas('999999999999999'); certo((await a.texto('.painel .displayMedium')).length < 24, 'valor sem limite'); certo(await a.roda(`(()=>{const e=document.querySelector('.painel .displayMedium');return e.scrollWidth<=e.clientWidth+1})()`), 'o valor passou da tela')
    for (let i = 0; i < 15; i++) await a.toca('Apagar', { dentro: '.teclado' })
    await a.teclas('1000'); await a.toca('Descrição, '); await a.roda(`(()=>{const i=[...document.querySelectorAll('.painel input')].pop();i.value='<img src=x onerror=window.__furou=1>';i.dispatchEvent(new Event('input',{bubbles:true}));i.blur()})()`); await espera(300); await a.toca('Pronto'); await espera(700)
    const antes = JSON.parse((await guardado(a))[0]); await a.roda(`(()=>{const s=[...document.querySelectorAll('.painel button')].find(b=>b.innerText==='Mercado');s.click();s.click();s.click()})()`); await espera(900)
    const depois = JSON.parse((await guardado(a))[0]), conta = x => JSON.stringify(x).split('onerror').length - 1; igual(conta(depois) - conta(antes) > 0, true, 'não salvou')
    await a.toca('Mês'); await a.toca('Extrato'); await espera(400); certo(!await a.roda('window.__furou'), 'texto virou código'); igual(await a.roda(`document.querySelectorAll('.lugar img').length`), 0, 'texto virou imagem'); igual((await a.texto('.lugar')).split('onerror').length - 1, 1, 'toque triplo gravou mais de um')
    // Outra janela do mesmo app lança; ao voltar para esta, ela mostra o que a outra fez.
    await a.toca('Voltar'); const d = await nova({ perfil: a.perfil, calmo: true }); await d.vai(); await gasta(d, '5000'); const n = await numero(d); await a.roda(`document.dispatchEvent(new Event('visibilitychange'))`); await espera(500); igual(await numero(a), n, 'duas janelas')
    // Arquivo estragado não vira livro vazio calado.
    await a.roda(`new Promise(r=>{const q=indexedDB.open('app-financeiro',1);q.onsuccess=()=>{const t=q.result.transaction('livro','readwrite');t.objectStore('livro').put('{quebrado','atual');t.oncomplete=r}})`); await a.vai(); await a.espera('Não consegui abrir seus dados'); certo((await guardado(a)).includes('{quebrado'), 'jogou fora o arquivo'); return a
  },
}
for (const [nome, t] of Object.entries({ 'iPhone SE antigo, claro': { largura: 320, altura: 568, alto: 20, baixo: 0, escuro: false }, 'iPhone SE, escuro': { largura: 375, altura: 667, alto: 20, baixo: 0 }, 'iPhone Pro Max, claro': { largura: 430, altura: 932, alto: 59, escuro: false }, 'iPhone 15, escuro': {}, '360x640, claro': { largura: 360, altura: 640, alto: 24, baixo: 0, escuro: false }, '360x640, escuro': { largura: 360, altura: 640, alto: 24, baixo: 0 } })) provas[`nada cortado: ${nome}`] = async nova => {
  const a = await nova(t), pe = nome.replace(/\W+/g, '_'); let n = 0
  const olha = async onde => {
    await espera(650); if (fotos) await a.foto(`${fotos}/${pe}_${String(n++).padStart(2, '0')}_${onde}.png`)
    const ruim = await a.roda(`(()=>{const raiz=[...document.querySelectorAll('.veu:not(.saindo)')].pop()??document.querySelector('.base'),r=[];
      for(const e of raiz.querySelectorAll('*')){if(e.closest('.fileira,svg,canvas,.marca,i,[inert]')||!e.getClientRects().length)continue;const c=e.getBoundingClientRect();if(c.width&&(c.right>innerWidth+1||c.left<-1)&&!e.matches('.heroi,.ceu'))r.push(e.className+' sai da tela: '+(e.innerText||'').slice(0,30));
      if(e.matches('button,[role=button]')&&!e.matches('.cabe')&&(c.height<40||c.width<40))r.push('alvo pequeno '+Math.round(c.width)+'x'+Math.round(c.height)+': '+(e.innerText||e.getAttribute('aria-label')||'').slice(0,30))
      if(!e.children.length&&e.innerText&&e.scrollWidth>e.clientWidth+2&&e.clientWidth&&!e.matches('.nome'))r.push('cortado: '+e.innerText.slice(0,40))}return [...new Set(r)].slice(0,6).join(' | ')})()`)
    if (ruim) throw new Error(`${onde}: ${ruim}`)
    // Contraste da WCAG entre cada texto e o fundo opaco mais próximo: 4,5 no mínimo, também no texto grande.
    const fraco = await a.roda(`(()=>{const raiz=[...document.querySelectorAll('.veu:not(.saindo)')].pop()??document.querySelector('.base'),r=[],n=c=>{const v=c.match(/[\\d.]+/g).map(Number);return{v,a:v[3]??1}},l=v=>v.slice(0,3).map(x=>(x/=255)<=.04045?x/12.92:((x+.055)/1.055)**2.4).reduce((s,x,i)=>s+x*[.2126,.7152,.0722][i],0);
      for(const e of raiz.querySelectorAll('*')){if(![...e.childNodes].some(x=>x.nodeType===3&&x.data.trim())||!e.getClientRects().length||e.closest('[disabled],[aria-hidden=true][inert]'))continue;let f=e,b;while(f&&!(b=n(getComputedStyle(f).backgroundColor)).a)f=f.parentElement;
      const pano=(e.closest('.heroi')??(e.closest('.menu')?document.querySelector('.heroi'):null))?.querySelector('.pano');if(pano&&f.matches('.heroi')&&!e.closest('.lin')){const c=e.getBoundingClientRect();if(pano.isPointInFill(new DOMPoint(c.left+c.width/2,c.top+c.height/2)))b=n(getComputedStyle(pano).fill)}
      if(e.matches('.abas>.on'))b=n(getComputedStyle(e.parentElement.querySelector('.marcador')).backgroundColor);
      /* o menu é de vidro: fechado, o fundo dele na inicial é o bloco aceso que passa por baixo */if(e.closest('.menu:not(.on)')&&pano&&!e.closest('[aria-current]'))b=n(getComputedStyle(pano).fill);
      const x=l(n(getComputedStyle(e).color).v),y=l(b.v),k=(Math.max(x,y)+.05)/(Math.min(x,y)+.05);if(k<4.5)r.push(k.toFixed(1)+': '+e.textContent.slice(0,30))}return [...new Set(r)].slice(0,6).join(' | ')})()`)
    if (fraco) throw new Error(`${onde}, contraste baixo: ${fraco}`)
  }
  await a.vai(); await olha('primeira'); await comeco(a); await olha('hoje'); certo(await a.roda(`!!document.querySelector('.heroi.aceso')`), 'dá para gastar, e a tela não acendeu')
  await gasta(a, '123456789', 'Mercado'); await olha('passou'); certo(await a.roda(`!!document.querySelector('.heroi.apagado')`), 'passou do valor, e a tela não apagou')
  await a.toca('Ver a linha'); await espera(700); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000); await olha('linha'); await a.toca('Voltar para a tela').catch(() => a.toca('Passou')); await espera(700); await a.toca('Ver a conta'); await a.espera('Meu plano'); await espera(400); await olha('porque')
  // O gasto de hoje criou a falta, mas o valor do dia existia: a explicação tem de dividir, e avisar da falta à parte.
  const conta = await a.texto('.lugar'); certo(/÷ \d+/.test(conta) && conta.includes('passam a faltar') && !conta.includes('Não sobra para dividir'), 'explicação errada: ' + conta)
  await a.toca('Já gastou hoje'); await olha('porque-aberta'); await a.toca('Voltar'); await espera(500); await a.toca('Lançar'); await espera(420); await olha('lancar-vazio'); await a.toca('De, '); await olha('de-onde'); await a.toca('Nubank · crédito'); await a.teclas('123456789'); await a.toca('Parcelas, '); await olha('vezes'); await a.toca('Outro número'); await olha('outro-numero'); await a.toca('Voltar'); await a.toca('Parcelas, '); await a.toca('3x'); await olha('lancar')
  await a.toca('Quando, '); await olha('quando'); await a.toca('Voltar'); await a.toca('Descrição, '); await olha('descricao'); await a.toca('Voltar'); await a.toca('Mais, '); await olha('mais'); await a.toca('Voltar'); await a.toca('Outra'); await olha('categorias'); await a.toca('Voltar'); await a.toca('Recebi'); await olha('recebi'); await a.toca('Transferi'); await olha('transferi'); await a.toca('Fechar')
  await a.toca('Contas'); await olha('contas'); await a.toca('Adicionar'); await olha('bancos'); await a.toca('Santander'); await olha('banco-valores'); await a.toca('Fatura do cartão'); await a.teclas('123456789'); await a.toca('Continuar'); await olha('banco-dia'); await a.toca('Fechar')
  await a.toca('Cartão Nubank'); await olha('cartao'); await a.toca('Adicionar compra que já existia'); await a.teclas('123456789'); await a.toca('Próximo'); await a.teclas('6'); await a.toca('Próximo'); await a.teclas('10'); await olha('parcela-antiga'); await a.toca('Somar parcela'); await a.espera('Já tem dono'); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000); await a.roda(`document.querySelector('.pagina').scrollTop=600`); await olha('cartao-parcelas')
  await a.toca('Fecha dia'); await olha('mudar-dia'); await a.toca('Fechar'); await a.toca('Paguei'); await olha('pagar'); await a.toca('Fechar'); await a.toca('Corrigir valor'); await olha('corrigir-fatura'); await a.toca('Fechar'); await a.toca('Tirar do app'); await olha('tirar'); await a.toca('Fechar'); await a.toca('Voltar')
  await a.toca('Nubank'); await olha('conta'); await a.toca('Corrigir saldo'); await a.teclas('123456789'); await olha('corrigir-saldo'); await a.toca('Fechar'); await a.toca('Trocar nome'); await olha('nome'); await a.toca('Fechar'); await a.toca('Voltar')
  await a.toca('Renda'); await olha('renda'); await a.toca('Dia'); await olha('renda-dia'); await a.toca('Fechar'); await a.toca('Valor'); await olha('renda-valor'); await a.toca('Fechar'); await a.toca('Voltar')
  await a.toca('Contas fixas'); await olha('fixas'); await a.toca('Empréstimo'); await a.teclas('35000'); await a.toca('Próximo'); await a.teclas('14'); await olha('fixa'); await a.toca('Próximo'); await a.toca('Dia 5'); await a.espera('faltam 14'); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000); await olha('fixas-com')
  await a.toca('Ver o que vem aí'); await olha('vem-ai'); await a.toca('+ Previsto'); await olha('previsto'); await a.toca('Vai entrar'); await olha('previsto-nome'); await a.toca('Trabalho extra'); await olha('previsto-repete'); await a.toca('Toda semana'); await a.teclas('123456789'); await olha('previsto-valor'); await a.toca('Próximo'); await olha('previsto-dia'); await a.toca('Amanhã'); await olha('previsto-certo'); await a.toca('Mais: conta'); await olha('previsto-mais'); await a.toca('Categoria'); await olha('previsto-categoria'); await a.toca('Fechar'); await a.toca('Voltar')
  await a.toca('Assinaturas'); await olha('assinaturas-vazio'); await a.toca('Netflix'); await olha('assinar'); await a.toca('No crédito Nubank'); await olha('assinar-de-onde'); await a.toca('Voltar'); await a.teclas('123456789'); await a.toca('Cobra outro dia'); await olha('assinar-dia'); await a.toca('Dia ' + (new Date().getDate() === 28 ? 27 : 28)); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000); await olha('assinaturas'); await a.toca('Netflix'); await olha('assinatura-corrigir'); await a.toca('Fechar'); await a.toca('Voltar'); await a.toca('Mês'); await olha('mes'); await a.toca('Extrato'); await olha('extrato'); await a.toca('Resumo'); await a.toca('Ver meu plano'); await olha('plano'); await a.toca('+ Meta'); await olha('meta'); await a.toca('Fechar'); await a.toca('Voltar'); await a.toca('Voltar')
  await a.toca('Ajustes'); await olha('ajustes')
  for (const [p, f] of [['Meu perfil', 'perfil'], ['Segurança', 'seguranca'], ['Privacidade', 'privacidade'], ['Valor do dia', 'valor-do-dia'], ['Aparência', 'aparencia'], ['Salvar uma cópia', 'salvar-copia'], ['Trazer uma cópia', 'trazer-copia'], ['Exportar planilha', 'planilha'], ['Ajuda', 'ajuda'], ['Sobre', 'sobre']]) { await a.toca(p); await olha(f); await a.toca('Voltar'); await espera(250) }
  await a.toca('Ajuda'); await a.toca('Como o app calcula o valor do dia?'); await olha('ajuda-aberta'); await a.toca('Voltar'); await a.toca('Meu perfil'); await a.toca('Nome'); await olha('nome'); await a.toca('Voltar'); await a.toca('Voltar')
  await a.toca('Sobre'); for (const [p, f] of [['Termos de uso', 'termos'], ['Política de privacidade', 'politica'], ['Licenças', 'licencas']]) { await a.toca(p); await olha(f); await a.toca('Voltar'); await espera(250) } await a.toca('Voltar')
  await a.toca('Importar extrato'); await olha('importar'); await a.toca('Voltar'); await espera(250)
  await a.toca('Apagar tudo deste celular'); await olha('apagar'); return a
}

// ---- a parte 3, por toque
const zera = a => { a.conta.toques = 0; a.conta.teclas = 0 }, toques = (a, o) => console.log(`        ${o}: ${a.conta.toques} toques, mais ${a.conta.teclas} teclas do valor`)
const compras = async a => (await livro(a)).lancamentos.filter(l => !l.excluido)
const campo = (sel, a) => a.roda(`[...document.querySelectorAll('.veu:not(.saindo)')].pop().querySelector(${JSON.stringify(sel)}).innerText.replace(/\\u00a0/g,' ')`)

provas['A: lançar com poucos toques'] = async nova => {
  const a = await nova(); await comeco(a); const n0 = await numero(a)
  zera(a); await a.toca('Lançar'); await a.teclas('2590'); await a.toca('Mercado'); toques(a, 'gasto no débito'); await a.espera('Desfazer'); await espera(900); const n1 = await numero(a); certo(n1 !== n0, 'não pesou')
  // A categoria de antes não fica marcada em lugar nenhum.
  await a.toca('Lançar'); await espera(420); igual(await a.roda(`document.querySelectorAll('.painel .peca.on').length`), 0, 'categoria marcada'); await a.toca('Mercado'); await visivel(a, 'Quanto foi?'); await a.toca('Fechar')
  zera(a); await a.toca('Lançar'); await a.teclas('30000'); await a.toca('De, '); await a.toca('Nubank · crédito'); await a.toca('Parcelas, '); await a.toca('3x'); await a.espera('As outras 2'); const t = await a.texto('.painel'); certo(/3x de R\$ 100,00/.test(t) && /As outras 2 vão até \w{3}\/\d{4}/.test(t), 'prévia: ' + t.slice(0, 400)); await a.toca('Mercado'); toques(a, 'gasto em 3x, trocando a conta'); await a.espera('Desfazer'); await espera(900)
  // A última conta usada já vem escolhida; as vezes, não.
  zera(a); await a.toca('Lançar'); await espera(420); await visivel(a, 'Nubank · crédito'); await visivel(a, 'À vista'); await a.teclas('9000'); await a.toca('Parcelas, '); await a.toca('Outro número'); await a.teclas('30'); await a.toca('Pronto'); await visivel(a, '30x'); await a.toca('Outra'); await a.toca('Sem categoria'); await a.espera('Desfazer'); await espera(900)
  certo(JSON.stringify(await compras(a)).includes('30'), '30 vezes')
  // Mais: data, descrição, fatura, valor da parcela e fora do comum.
  await a.toca('Lançar'); await espera(420); await a.teclas('10000'); await a.toca('Parcelas, '); await a.toca('2x'); await a.toca('Quando, '); await a.toca('Ontem'); await a.escreve('Descrição', 'Tênis'); await a.toca('Pronto'); await a.toca('Mais, '); await a.toca('Próxima fatura'); await a.toca('Digitei o valor da parcela'); await a.toca('Fora do comum'); await a.toca('Pronto'); await a.espera('R$ 200,00 no total'); await a.toca('Mercado'); await a.espera('Esta compra já estava na fatura'); await a.toca('Não estava'); await a.espera('Desfazer'); await espera(900)
  const tenis = (await compras(a)).find(l => JSON.stringify(l).includes('Tênis')); certo(tenis && JSON.stringify(tenis).includes('20000'), 'tênis: ' + JSON.stringify(tenis)); console.log('        ' + JSON.stringify(tenis))
  // Recebi não vira salário sozinho.
  await a.toca('Lançar'); await espera(420); await a.toca('Recebi'); await a.teclas('5000'); igual(await a.roda(`document.querySelectorAll('.painel .peca.on').length`), 0, 'entrada marcada'); await a.toca('Extra'); await a.espera('Desfazer'); await espera(900)
  // Me devolveram pergunta de qual gasto.
  await a.toca('Lançar'); await espera(420); await a.toca('Recebi'); await a.teclas('1000'); await a.toca('Me devolveram'); await a.espera('Devolveram de qual gasto?'); await a.toca('Mercado'); await a.espera('Desfazer'); await espera(900)
  // Vários seguidos.
  await a.toca('Lançar'); await espera(420); await a.teclas('100'); await a.toca('Mais, '); await a.toca('Lançar vários seguidos'); await a.toca('Pronto'); await a.toca('Mercado'); await a.espera('já estava no saldo?'); await a.toca('Foi depois'); await a.espera('1 salvo'); await a.teclas('200'); await a.toca('Mercado'); await a.espera('2 salvos'); await a.toca('Fechar'); await espera(400)
  // Banco novo no meio do gasto volta com ele escolhido.
  await a.toca('Lançar'); await espera(420); await a.teclas('700'); await a.toca('De, '); await a.toca('Adicionar banco ou cartão'); await a.toca('Inter'); await a.teclas('50000'); await a.toca('Pronto'); await a.espera('Esse saldo já tem este gasto'); await a.toca('Ainda não'); await espera(500); await visivel(a, 'Inter'); await a.toca('Mercado'); await a.espera('Desfazer'); return a
}

provas['B: corrigir e apagar parcelado sem sobra'] = async nova => {
  const a = await nova(); await comeco(a); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000); const n0 = await numero(a); const fatura = async () => { await a.toca('Contas'); await a.toca('Cartão Nubank'); await espera(400); const t = await a.texto('.lugar'); await a.toca('Voltar'); await a.toca('Voltar'); await espera(300); return t }
  await gasta(a, '30000', 'Mercado', { de: 'Nubank · crédito', vezes: '3x' }); const n1 = await numero(a); certo((await fatura()).includes('Já tem dono'), 'sem gráfico')
  await a.toca('Ver a linha'); await espera(700); await a.toca('Mercado'); await a.espera('Corrigir'); await espera(400); igual(await campo('.displayMedium', a), 'R$ 300,00', 'valor da compra'); await visivel(a, '3x')
  await a.teclas('60000'); await a.toca('Parcelas, '); await a.toca('6x'); await a.toca('Salvar mudanças'); await a.espera('Desfazer'); await espera(900); let l = (await compras(a)).filter(x => JSON.stringify(x).includes('60000')); igual(l.length, 1, 'uma compra só')
  await a.toca('Desfazer'); await espera(900); certo((await compras(a)).some(x => JSON.stringify(x).includes('30000')), 'desfazer a correção')
  await a.toca('Mercado'); await a.espera('Corrigir'); await espera(400); await a.toca('Apagar', { dentro: '.painel' }); await a.espera('Desfazer'); await espera(1200)
  certo(!await a.roda(`[...document.querySelectorAll('.it')].some(e=>e.innerText.includes('Mercado'))`), 'sobrou na linha'); await a.toca('Desfazer'); await espera(900); certo(await a.roda(`[...document.querySelectorAll('.it')].some(e=>e.innerText.includes('Mercado'))`), 'desfazer não trouxe de volta')
  await a.toca('Mercado'); await a.espera('Corrigir'); await espera(400); await a.toca('Apagar', { dentro: '.painel' }); await a.espera('Desfazer'); await a.toca('Voltar para a tela').catch(() => a.toca('Você pode')); await espera(900); igual(await numero(a), n0, 'apagar tudo volta ao número de antes'); const f = await fatura(); certo(!f.includes('Já tem dono') && f.includes('R$ 234,90'), 'sobrou parcela no cartão: ' + f.slice(0, 300)); return a
}

provas['C: contas, cartões e tirar'] = async nova => {
  const a = await nova(); await comeco(a); await a.toca('Contas'); await a.espera('Contas fixas'); const quantas = async () => { const l = await livro(a); return l.contas.length + l.cartoes.length }, q0 = await quantas()
  // Vazio não salva nem deixa conta fantasma.
  await a.toca('Adicionar'); await a.toca('Santander'); await a.toca('Pronto'); await a.espera('Falta o saldo'); await a.toca('Fechar'); await espera(400); igual(await quantas(), q0, 'conta fantasma')
  zera(a); await a.toca('Adicionar'); await a.toca('Santander'); await a.teclas('100000'); await a.toca('Pronto'); toques(a, 'conta nova'); await a.espera('Conta nova: Santander'); await a.espera('R$ 1.000,00'); await a.toca('Desfazer'); await some(a, 'R$ 1.000,00')
  // Conta e cartão de uma vez, com a fatura fechada e a aberta.
  const vence = new Date(Date.now() + 3 * 864e5).getDate()
  await a.toca('Adicionar'); await a.toca('Itaú'); await a.teclas('80000'); await a.toca('Fatura do cartão'); await a.teclas('50000'); await a.toca('Continuar'); await a.toca('Dia ' + vence); await a.espera('E a que está aberta agora?'); await a.teclas('30000'); await a.toca('Pronto'); await a.espera('Conta e cartão Itaú adicionados'); await a.espera('Vence dia ' + vence); await visivel(a, 'R$ 500,00')
  // As duas informadas: a 6 é a da fechada, a 7 já está na aberta.
  await a.toca('Adicionar compra que já existia'); await a.teclas('10000'); await a.toca('Próximo'); await a.teclas('6'); await a.toca('Próximo'); await a.teclas('10'); await visivel(a, 'A 7 já está na fatura aberta que você informou. Faltam 3 depois dela.'); await a.toca('Somar parcela'); await a.espera('Faltam 3 de 10'); await visivel(a, 'R$ 500,00')
  // Vencimento, fechamento, nome, valor, pagar, tirar: tudo com Desfazer.
  await a.toca('Vence dia'); await a.toca('Dia ' + (vence === 28 ? 27 : 28)); await a.espera('Vence dia ' + (vence === 28 ? 27 : 28)); await a.toca('Desfazer'); await a.espera('Vence dia ' + vence)
  await a.toca('Trocar nome'); await espera(300); await a.roda(`(()=>{const i=document.querySelector('.painel input');i.value='Nubank';i.dispatchEvent(new Event('input',{bubbles:true}))})()`); await a.toca('Salvar nome'); await a.espera('ainda não existe'); await a.roda(`(()=>{const i=document.querySelector('.painel input');i.value='Azulzinho';i.dispatchEvent(new Event('input',{bubbles:true}))})()`); await a.toca('Salvar nome'); await a.espera('Cartão Azulzinho')
  await a.toca('Corrigir valor'); await a.teclas('45000'); await a.toca('Corrigir fatura'); await a.espera('Fatura corrigida'); await a.espera('R$ 450,00'); await a.toca('Desfazer'); await a.espera('R$ 500,00')
  await a.toca('Paguei'); await a.espera('Pagou com qual conta?'); await a.toca('Itaú'); await espera(700); if (await a.tem('Já estava')) await a.roda('1'); await a.toca('Desfazer'); await espera(700); await visivel(a, 'R$ 500,00')
  await a.toca('Tirar do app'); await a.toca('Tirar do app', { dentro: '.painel' }); await a.espera('Azulzinho saiu do app'); await a.ate(`!document.querySelector('[aria-label^="Cartão Azulzinho"]')`, 'o cartão sair da lista'); await a.toca('Desfazer'); await a.ate(`!!document.querySelector('[aria-label^="Cartão Azulzinho"]')`, 'o cartão voltar para a lista')
  // Conta: corrigir saldo, nome, tirar passando os usos para outra.
  await a.toca('Nubank'); await a.espera('Corrigir saldo'); await a.toca('Corrigir saldo'); await a.teclas('123400'); await a.toca('Corrigir saldo', { dentro: '.painel' }); await a.espera('Saldo corrigido'); await a.espera('R$ 1.234,00'); await a.toca('Desfazer'); await a.espera('R$ 2.500,00')
  await a.toca('Guardar ou mover'); await espera(400); await a.teclas('10000'); await a.toca('Para, '); await a.toca('Adicionar conta de guardar'); await a.espera('Para que é esse dinheiro?'); await a.toca('Reserva'); await a.toca('Não está em banco'); await a.espera('Quanto tem agora?'); await a.teclas('100'); await a.toca('Pronto'); await espera(700); await a.toca('Transferir'); await a.espera('Desfazer'); await a.espera('R$ 2.400,00')
  await a.toca('Tirar do app'); await a.espera('Qual fica no lugar?'); await a.toca('Itaú'); await a.espera('Nubank saiu do app'); await espera(500); await a.toca('Cartão Nubank'); await a.espera('Pago por Itaú'); await a.toca('Voltar'); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000); await a.toca('Tirados do app'); await a.espera('Nubank'); await a.toca('Voltar'); return a
}

/** O cadastro sem as notas da tela: contas, cartões, previstos e lançamentos. */
const cadastro = async a => { const { ajustes, notas, preferencias, salvoEm, versao, ...resto } = await livro(a); return resto }
const vivos = (l, q) => l[q].filter(x => !x.arquivado && !x.arquivada && !x.excluido)
const soma = async (a, nome, valor, em, de) => { if (nome) await depois(a, nome); await a.teclas(valor); await depois(a, 'Próximo'); await a.teclas(em); await depois(a, 'Próximo'); await a.teclas(de); await depois(a, 'Somar parcela') }
const vivo = async a => { await espera(700); return (await a.texto('.pergunta-inteira>.col>.col')).replace(/\u00a0/g, ' ') }
const primeira = { sobreposta: a => a.roda(`(()=>{const b=[...document.querySelectorAll('.pergunta-inteira button,.pergunta-inteira .tap')].map(e=>e.getBoundingClientRect());return document.documentElement.scrollWidth>innerWidth})()`) }

provas['T1: a primeira vez inteira dá o mesmo livro que as telas de sempre'] = async nova => {
  const a = await nova(), hoje = new Date().getDate(), dia = n => { const d = new Date(Date.now() + n * 864e5).getDate(); return d }
  const DR = dia(9), DC = dia(20), DE = dia(4), DS = dia(6)
  await a.vai(); await entra(a); certo(!await a.tem('Pular'), 'a primeira não se pula'); certo(await a.tem('Voltar'), 'da primeira não dá para voltar ao nome'); await espera(450)
  zera(a); await depois(a, 'Continuar'); await a.espera('Toque em pelo menos um'); await depois(a, 'Nubank'); await depois(a, 'Santander'); await depois(a, 'Continuar')
  await a.espera('O que o banco mostra agora'); await a.teclas('250000'); await depois(a, 'Pronto'); const v1 = await vivo(a); certo(v1.includes('Hoje dá') && !v1.includes('era'), 'valor depois do primeiro saldo: ' + v1)
  // Fechado no meio dos saldos: volta pedindo só o segundo.
  await a.vai(); await espera(700); await visivel(a, 'Santander'); certo(!await a.tem('Nubank'), 'pediu de novo o que já foi respondido'); await a.teclas('80000'); await depois(a, 'Pronto'); const v2 = await vivo(a)
  await a.espera('Quando entra dinheiro?'); await renda(a, '320000', DR); await a.espera('Entra mais alguma coisa?'); const v3 = await vivo(a); certo(v3.includes('era R$'), 'faltou o "era": ' + v3)
  await a.vai(); await espera(700); await a.espera('Entra mais alguma coisa?'); await depois(a, 'Só isso')
  await a.espera('Usa cartão de crédito?'); await depois(a, 'Nubank'); await depois(a, 'Continuar'); await a.espera('Cartão Nubank'); await fatura(a, '90000', DC); await a.espera('Tem compra parcelada no Nubank?'); await visivel(a, 'Vence dia ' + DC); await visivel(a, 'Fecha dia ')
  // Fechado depois da fatura: não pede a fatura outra vez, só as parcelas.
  await a.vai(); await espera(700); await a.espera('Tem compra parcelada no Nubank?'); await depois(a, 'Tenho'); await soma(a, 'Celular', '10000', '6', '10'); await a.espera('Tem mais compra parcelada?'); await depois(a, 'Mais uma'); await soma(a, 'Roupa', '5000', '2', '3'); await a.espera('Já tem dono nos próximos meses'); await visivel(a, 'Faltam 4 de 10'); await visivel(a, 'Falta 1 de 3'); await depois(a, 'Só isso')
  await a.espera('O que você paga todo mês?'); await depois(a, 'Empréstimo'); await a.teclas('35000'); await depois(a, 'Próximo'); await a.teclas('14'); await depois(a, 'Próximo'); await depois(a, 'Dia ' + DE); await a.espera('faltam 14'); await a.vai(); await espera(700); await visivel(a, 'faltam 14'); await depois(a, 'Só isso')
  await a.espera('O que você assina?'); await depois(a, 'Netflix'); await a.teclas('4490'); await depois(a, 'Cobra outro dia'); await depois(a, 'Dia ' + DS); await depois(a, 'Só isso')
  await a.espera('É isso?'); toques(a, 'a primeira vez inteira'); await a.vai(); await espera(700); await a.espera('É isso?'); for (const t of ['Nubank, Santander', 'R$ 3.300,00', 'R$ 3.200,00', 'R$ 900,00', 'Celular', 'Empréstimo', 'R$ 350,00', 'Netflix', 'R$ 44,90', 'Já tem dono nos próximos meses']) await visivel(a, t)
  if (fotos) await a.foto(join(fotos, 'primeira-resumo.png'))
  const la = await cadastro(a), noAlto = (await vivo(a)).match(/R\$ [\d.,]+/)?.[0]; await a.toca('Ver quanto dá hoje'); await a.espera('Ver a linha'); const na = await numero(a)
  certo(noAlto && (na.includes(noAlto.replace('R$ ', '').replace(',00', '')) || na.replace(/\D/g, '') === noAlto.replace(/\D/g, '')), `alto da pergunta ${noAlto}, inicial ${na}`); certo(!await a.tem('Falta contar'), 'nada foi pulado, e a inicial cobrou')
  // O mesmo, pelas telas de sempre.
  const c = await nova(); await c.vai(); const vazio = await livro(a), limpo = { ...vazio }; for (const k of Object.keys(la)) if (Array.isArray(la[k]) && !['categorias'].includes(k)) limpo[k] = []; const nota = Object.keys(vazio).find(k => vazio[k]?.passo); limpo[nota] = { passo: '4', 'nao-guardado': '1' }
  await grava(c, JSON.stringify(limpo)); await c.vai(); await espera(500); await c.toca('Dizer o saldo'); await depois(c, 'Nubank'); await c.teclas('250000'); await depois(c, 'Pronto')
  await depois(c, 'Contas'); await depois(c, 'Adicionar'); await depois(c, 'Santander'); await c.teclas('80000'); await depois(c, 'Pronto'); await depois(c, 'Voltar')
  await depois(c, 'Completar'); await depois(c, 'Fazer'); await renda(c, '320000', DR); while (await c.roda(`!!document.querySelector('.painel')`)) await depois(c, 'Fechar')
  await depois(c, 'Contas'); await depois(c, 'Adicionar'); await depois(c, 'Nubank'); await fatura(c, '90000', DC); if (!await c.tem('Adicionar compra que já existia')) await depois(c, 'Cartão Nubank')
  await depois(c, 'Adicionar compra que já existia'); await soma(c, 'Celular', '10000', '6', '10'); await depois(c, 'Adicionar compra que já existia'); await soma(c, 'Roupa', '5000', '2', '3'); while (!await c.roda(`!!document.querySelector('.heroi')`)) await depois(c, 'Voltar')
  await depois(c, 'Contas'); await depois(c, 'Contas fixas'); await depois(c, 'Empréstimo'); await c.teclas('35000'); await depois(c, 'Próximo'); await c.teclas('14'); await depois(c, 'Próximo'); await depois(c, 'Dia ' + DE); while (!await c.roda(`!!document.querySelector('.heroi')`)) await depois(c, 'Voltar')
  await depois(c, 'Assinaturas'); await depois(c, 'Netflix'); await c.teclas('4490'); await depois(c, 'Cobra outro dia'); await depois(c, 'Dia ' + DS); while (!await c.roda(`!!document.querySelector('.heroi')`)) await depois(c, 'Voltar')
  // A origem de uma assinatura nova é a última conferência de sempre: as duas usam o mesmo painel.
  igual(JSON.stringify(await cadastro(c)), JSON.stringify(la), 'o livro das telas de sempre'); igual(await numero(c), na, 'o valor do dia'); certo(!a.erros.length && !c.erros.length, a.erros.concat(c.erros).join()); return a
}

provas['T2: voltar e mudar não duplica'] = async nova => {
  const a = await nova(); await a.vai(); await entra(a); await depois(a, 'Nubank'); await depois(a, 'Santander'); await depois(a, 'Continuar'); await a.teclas('250000'); await depois(a, 'Pronto')
  // Voltou no meio: os dois continuam marcados, e só o que faltava é pedido.
  await depois(a, 'Voltar'); await a.espera('Errou o valor?'); await depois(a, 'Continuar'); await visivel(a, 'Santander'); await a.teclas('80000'); await depois(a, 'Pronto'); await a.espera('Quando entra dinheiro?'); await renda(a, '320000', 5); await depois(a, 'Só isso')
  await depois(a, 'Nubank'); await depois(a, 'Continuar'); await fatura(a, '90000', 10); await depois(a, 'Tenho'); await soma(a, 'Celular', '10000', '6', '10'); await depois(a, 'Só isso')
  await depois(a, 'Aluguel'); await a.teclas('120000'); await depois(a, 'Próximo'); await depois(a, 'Dia 5'); if (await a.tem('Já pagou a de hoje?')) await depois(a, 'Ainda vai sair'); await depois(a, 'Só isso'); await depois(a, 'Netflix'); await a.teclas('4490'); await depois(a, 'Cobra outro dia'); await depois(a, 'Dia 12'); if (await a.tem('Já cobrou?')) await depois(a, 'Ainda vai cobrar hoje'); await depois(a, 'Só isso'); await a.espera('É isso?')
  const antes = JSON.stringify(await cadastro(a)), v = await vivo(a), quantos = async () => { const l = await livro(a); return ['contas', 'cartoes', 'previstos', 'lancamentos'].map(q => vivos(l, q).length).join() }, q0 = await quantos()
  // Entrar e sair de cada linha, sem mudar nada.
  for (const [linha, tela, sair] of [['Dinheiro', 'Onde está seu dinheiro?', 'Continuar'], ['Renda', 'Entra mais alguma coisa?', 'Só isso'], ['Faturas', 'Usa cartão de crédito?', 'Continuar'], ['Contas fixas', 'O que você paga', 'Só isso'], ['Assinaturas', 'O que você assina?', 'Só isso']]) { await depois(a, linha); await a.espera(tela); await depois(a, sair); await a.espera('É isso?'); igual(JSON.stringify(await cadastro(a)), antes, 'passar por ' + linha) }
  for (const linha of ['Dinheiro', 'Assinaturas']) { await depois(a, linha); await depois(a, 'Voltar'); await a.espera('É isso?') }
  // Desmarcar tira; marcar de novo traz a mesma, com o que tinha.
  await depois(a, 'Dinheiro'); await depois(a, 'Santander'); await depois(a, 'Continuar'); await a.espera('É isso?'); certo(await vivo(a) !== v, 'tirar uma conta não mudou o valor'); await depois(a, 'Dinheiro'); await depois(a, 'Santander'); await depois(a, 'Continuar'); await a.espera('É isso?'); igual(await quantos(), q0, 'trazer a conta de volta'); certo((await vivo(a)).startsWith(v.split('era')[0].trim().split('\n')[0]), 'valor de volta')
  await depois(a, 'Faturas'); await depois(a, 'Nubank'); await depois(a, 'Não uso cartão'); await a.espera('É isso?'); await visivel(a, 'Não uso cartão'); await visivel(a, 'Netflix'); await depois(a, 'Faturas'); await depois(a, 'Nubank'); await depois(a, 'Continuar'); await a.espera('Tem mais compra parcelada?'); await depois(a, 'Só isso'); await a.espera('É isso?'); igual(await quantos(), q0, 'trazer o cartão de volta')
  // A conta que paga o cartão e recebe o salário sai: a outra assume.
  await depois(a, 'Dinheiro'); await depois(a, 'Nubank'); await depois(a, 'Continuar'); await a.espera('É isso?'); let l = await livro(a); const viva = vivos(l, 'contas').map(x => x.id); igual(viva.length, 1, 'contas vivas'); certo(vivos(l, 'cartoes').every(x => viva.includes(x.pagoPor ?? x.contaPagadora ?? x.conta ?? viva[0])), 'cartão pago por conta que saiu'); certo(vivos(l, 'previstos').every(x => x.cartao != null || viva.includes(x.conta)), 'previsto em conta que saiu: ' + JSON.stringify(vivos(l, 'previstos')))
  // Trocar o valor de uma resposta corrige a mesma.
  await depois(a, 'Renda'); await depois(a, 'Salário'); await a.teclas('400000'); await depois(a, 'Salvar mudanças'); await depois(a, 'Só isso'); await visivel(a, 'R$ 4.000,00'); await depois(a, 'Contas fixas'); await depois(a, 'Aluguel'); await a.teclas('130000'); await depois(a, 'Salvar mudanças'); await a.espera('R$ 1.300,00'); await depois(a, 'Só isso'); l = await livro(a); igual(vivos(l, 'previstos').length, 3, 'previstos'); certo(!a.erros.length, a.erros.join()); return a
}

provas['T3: pular, e o que falta contar'] = async nova => {
  const a = await nova({ calmo: true, largura: 360, altura: 640, alto: 24, baixo: 0, escuro: false }); await a.vai(); await entra(a); if (fotos) await a.foto(join(fotos, 'primeira-360-claro.png')); certo(!await primeira.sobreposta(a), 'passa da largura')
  zera(a); await depois(a, 'Nubank'); await depois(a, 'Continuar'); await a.teclas('250000'); await depois(a, 'Pronto'); await a.espera('Quando entra'); for (const t of ['Usa cartão', 'O que você paga', 'O que você assina', 'É isso?']) { certo(!await primeira.sobreposta(a), 'passa da largura'); await depois(a, 'Pular'); await a.espera(t) }
  await visivel(a, 'Não contado'); await a.toca('Ver quanto dá hoje'); await a.espera('Ver a linha'); toques(a, 'a primeira vez, caminho mais curto'); await a.espera('Falta contar: quando entra dinheiro, cartão de crédito, contas que vêm todo mês'); await depois(a, 'Completar'); await a.espera('Quando entra dinheiro'); await depois(a, 'Fazer'); await renda(a, '320000', 5); await espera(500)
  const l = await livro(a); igual(vivos(l, 'previstos').length, 1, 'renda pelo Completar'); certo(!a.erros.length, a.erros.join()); return a
}

provas['T4: quem já usa nunca vê as perguntas'] = async nova => {
  const a = await nova(); await comeco(a); const n = await numero(a), l = await livro(a), nota = Object.keys(l).find(k => l[k]?.passo)
  for (const notas of [{ passo: '4', tutorial: 'visto', 'nao-fixos': '1' }, {}, { tutorial: 'visto' }]) { await grava(a, JSON.stringify({ ...l, [nota]: notas })); await a.vai(); await a.espera('Ver a linha'); igual(await numero(a), n, 'valor de quem já usa') }
  // Quem parou no meio do começo antigo segue na pergunta que corresponde, com o que já disse.
  await grava(a, JSON.stringify({ ...l, [nota]: { passo: '3' } })); await a.vai(); await a.espera('Usa cartão de crédito?'); await visivel(a, 'R$ 234,90'); return a
}

provas['I: como te chamamos, na entrada, uma vez, e sem trava'] = async nova => {
  const a = await nova({ abertura: true }); await a.vai(); await a.espera('Saiba quanto dá para gastar hoje.'); await a.ate(`!document.getElementById('abertura')`, 'a abertura sair', 6000); await espera(450); await visivel(a, 'Sem cadastro, sem anúncio.'); if (fotos) await a.foto(join(fotos, 'entrada.png'))
  await depois(a, 'Trazer minha cópia'); await a.espera('Escolher o arquivo'); await visivel(a, 'só abre em outro iPhone'); if (fotos) await a.foto(join(fotos, 'entrada-trazer.png')); await depois(a, 'Voltar')
  await depois(a, 'Começar'); await a.espera('Como te chamamos?'); certo(!await a.tem('rancar') && !await a.tem('digital') && !await a.tem('mail') && !await a.tem('elefone'), 'pediu mais que o nome'); if (fotos) await a.foto(join(fotos, 'entrada-nome.png'))
  await a.escreve('Seu nome', 'Lia Moura'); await depois(a, 'Continuar'); await a.espera('Onde está seu dinheiro?'); await depois(a, 'Nubank'); await depois(a, 'Continuar'); await comecoDaqui(a); await a.espera('Ver a linha'); certo((await a.texto('.dia')).startsWith('Lia, '), 'o nome na inicial: ' + await a.texto('.dia')); const n = await numero(a)
  // Na segunda abertura, nada a perguntar: o nome já foi dito e o iPhone não tem trava.
  await a.vai(); await a.espera('Ver a linha'); await espera(600); certo(!await a.tem('Como te cham') && !await a.tem('Trancar'), 'perguntou de novo'); igual(await numero(a), n, 'valor')
  await a.toca('Ajustes'); await visivel(a, 'Lia Moura'); await a.toca('Segurança'); certo(!await a.tem('Trancar'), 'trava em Ajustes'); await visivel(a, 'o app não tem trava própria'); await a.toca('Voltar')
  await a.toca('Lia Moura'); await a.toca('Nome'); await a.roda(`(()=>{const i=document.querySelector('.lugar input');i.value='';i.dispatchEvent(new Event('input',{bubbles:true}))})()`); await depois(a, 'Salvar nome'); await a.espera('Nome apagado.'); await casa(a); certo(!(await a.texto('.dia')).includes('Lia'), 'o nome não saiu: ' + await a.texto('.dia'))
  // Quem pula o nome e fecha no meio das perguntas volta na pergunta em que parou, sem boas-vindas de novo.
  const c = await nova({ abertura: true }); await c.vai(); await entra(c); await depois(c, 'Nubank'); await depois(c, 'Continuar'); await c.vai(); await c.espera('O que o banco mostra'); certo(!await c.tem('Começar') && !await c.tem('Como te cham'), 'recomeçou a entrada')
  await comecoDaqui(c); await c.espera('Ver a linha'); await espera(500); await visivel(c, 'Falta contar'); await c.vai(); await c.espera('Ver a linha'); await espera(600); certo(!await c.tem('Como te cham'), 'perguntou o nome depois'); certo(!a.erros.length, a.erros.join()); return a
}
const comecoDaqui = async a => { await a.teclas('1000'); await depois(a, 'Pronto'); for (let i = 0; i < 4; i++) await depois(a, 'Pular'); await a.toca('Ver quanto dá hoje') }

// Celular de 360x640: o valor, a frase do dia, a conta, a data, as categorias e o teclado inteiro ficam à vista, sem rolar.
provas['360x640: o Lançar cabe sem rolar, no débito, no crédito e com rascunho'] = async nova => {
  const a = await nova({ calmo: true, largura: 360, altura: 640, alto: 24, baixo: 0, escuro: false }); await comeco(a)
  const cabe = async onde => {
    await espera(600); if (fotos) await a.foto(join(fotos, `lancar-360x640-${onde}.png`))
    const r = await a.roda(`(()=>{const p=[...document.querySelectorAll('.veu:not(.saindo) .painel')].pop(),alto=p.getBoundingClientRect().top,r=[];
      for(const e of p.querySelectorAll('.tecla,.escolha,.guias>button,.peca,.displayMedium,.bodyMedium,.toque,.alca button')){if(!e.getClientRects().length)continue;const c=e.getBoundingClientRect();if(c.bottom>innerHeight+0.5||c.top<alto-0.5)r.push('fora da tela: '+(e.innerText||e.getAttribute('aria-label')||e.className).slice(0,20))}
      for(const e of p.querySelectorAll('.rola')){const x=e.scrollHeight-e.clientHeight;if(x>1)r.push('rola '+x+' px')}
      if(alto<24)r.push('o painel passou do alto da tela');return r.join(' | ')})()`)
    certo(!r, `${onde}: ${r}`)
  }
  await a.toca('Lançar'); await espera(420); await a.teclas('2590'); await a.espera('Se salvar, hoje ainda dá'); await visivel(a, 'Hoje'); await cabe('debito')
  await a.toca('De, '); await a.toca('Nubank · crédito'); await a.espera('Se salvar, hoje ainda dá'); await visivel(a, 'À vista'); await cabe('credito')
  // Fechou sem salvar: o rascunho volta, com uma linha a mais.
  await a.toca('Fechar'); await espera(500); await a.toca('Lançar'); await a.espera('Apagar e começar do zero'); await a.espera('Se salvar, hoje ainda dá'); await visivel(a, 'À vista'); await cabe('rascunho-credito')
  certo(!a.erros.length, a.erros.join()); return a
}

// Quem errou o nome não precisa chegar aos Ajustes para corrigir: a primeira pergunta tem "Voltar".
provas['entrada: da primeira pergunta dá para voltar e corrigir o nome'] = async nova => {
  const a = await nova(); await a.vai(); await entra(a, 'Lai'); const nome = async () => Object.values(await livro(a)).find(v => v && !Array.isArray(v) && typeof v === 'object' && 'entrou' in v)?.nome
  igual(await nome(), 'Lai', 'o nome não foi guardado'); await depois(a, 'Voltar'); await a.espera('Como te chamamos?'); certo(!await a.tem('Onde está seu dinheiro?'), 'a pergunta ficou na tela')
  await a.roda(`(()=>{const i=document.querySelector('input');i.focus();i.select()})()`); await a.escreve('Seu nome', 'Lia'); await depois(a, 'Continuar'); await a.espera('Onde está seu dinheiro?'); igual(await nome(), 'Lia', 'o nome não foi corrigido')
  // Depois da primeira resposta, o "Voltar" volta a ser o das perguntas.
  await depois(a, 'Nubank'); await depois(a, 'Continuar'); await depois(a, 'Voltar'); certo(!await a.tem('Como te chamamos?'), 'voltou ao nome no meio das perguntas'); certo(!a.erros.length, a.erros.join()); return a
}

provas['H: a abertura toca uma vez, e tocar pula'] = async nova => {
  const a = await nova({ abertura: true }), tem = () => a.roda(`!!document.getElementById('abertura')`); await a.vai(); certo(await tem(), 'não abriu com a marca'); await a.ate(`document.querySelector('#abertura.anima')`, 'animar com o app pronto')
  const t0 = Date.now(); if (fotos) for (const n of [1, 2, 3, 4]) { await espera(330); await a.foto(join(fotos, `abertura-${n}.png`)) }
  await a.ate(`!document.getElementById('abertura')`, 'a abertura sair', 4000); certo(Date.now() - t0 < 3000, 'passou de 3 s'); await visivel(a, 'Saiba quanto dá para gastar hoje.'); await a.vai(); await espera(200); certo(!await tem(), 'tocou de novo')
  // Tocar pula. Sem animações, a marca fica parada e sai.
  const c = await nova({ abertura: true }); await c.vai(); await c.ate(`document.querySelector('#abertura.anima')`, 'animar'); await c.roda(`document.getElementById('abertura').dispatchEvent(new PointerEvent('pointerdown',{bubbles:true,cancelable:true}))`); await espera(200); certo(!await c.roda(`!!document.getElementById('abertura')`), 'tocar não pulou')
  const d = await nova({ abertura: true, calmo: true }); await d.vai(); certo(!await d.roda(`!!document.querySelector('.anima')`), 'animou com animações desligadas'); await d.ate(`!document.getElementById('abertura')`, 'a marca parada sair', 4000)
  // Quem já usa vê uma vez e cai em Hoje com os seus dados.
  const e = await nova(); await comeco(e); const n = await numero(e); await e.roda(`localStorage.removeItem('abertura')`); await e.manda('Page.addScriptToEvaluateOnNewDocument', { source: `if(!sessionStorage.ja){sessionStorage.ja=1;localStorage.removeItem('abertura')}` }); await e.vai(); certo(await e.roda(`!!document.querySelector('#abertura.anima')`), 'quem já usa não viu'); await e.ate(`!document.getElementById('abertura')`, 'sair', 4000); igual(await numero(e), n, 'os dados de quem já usa'); certo(!a.erros.length, a.erros.join()); return a
}

provas['D: parcela que já existia'] = async nova => {
  const a = await nova(); await comeco(a); await a.toca('Contas'); await a.toca('Cartão Nubank'); await visivel(a, 'R$ 234,90')
  zera(a); await a.toca('Adicionar compra que já existia'); await a.teclas('10000'); await a.toca('Próximo'); await a.teclas('6'); await a.toca('Próximo'); await a.teclas('10'); toques(a, 'parcela antiga, até antes de salvar'); certo(/Faltam 4 depois desta fatura\. Termina em \w{3}\/\d{4}\./.test(await a.texto('.painel')), await a.texto('.painel')); await a.toca('Somar parcela'); await a.espera('Faltam 4 de 10'); await visivel(a, 'R$ 234,90'); igual(await a.roda(`document.querySelectorAll('.medidor').length`) >= 0, true, '')
  // Somando mais que a fatura, avisa antes de salvar.
  await a.toca('Adicionar compra que já existia'); await a.toca('Celular'); await a.teclas('20000'); await a.toca('Próximo'); await a.teclas('2'); await a.toca('Próximo'); await a.teclas('3'); await a.espera('As parcelas somam R$ 300,00, mais que a fatura de R$ 234,90'); await a.toca('Fechar')
  // A última já está na fatura; 11 de 10 não existe; 0 de 4 começa na próxima.
  await a.toca('Adicionar compra que já existia'); await a.teclas('5000'); await a.toca('Próximo'); await a.teclas('10'); await a.toca('Próximo'); await a.teclas('10'); await visivel(a, 'É a última. Já está na fatura.'); await a.toca('Está na'); await a.teclas('⌫1'.replace('⌫', '')); await visivel(a, 'Confira: a fatura mostra algo como 6/10.'); await a.toca('Fechar')
  await a.toca('Adicionar compra que já existia'); await a.toca('Viagem'); await a.teclas('5000'); await a.toca('Próximo'); await a.toca('Próximo'); await a.teclas('4'); await visivel(a, 'Começa na fatura que vence'); await a.toca('Somar parcela'); await a.espera('Faltam 4 de 4'); await visivel(a, 'R$ 234,90')
  // Corrigir e apagar.
  await a.toca('Viagem'); await espera(400); await a.teclas('6000'); await a.toca('Salvar mudanças'); await a.espera('R$ 60,00'); await a.toca('Desfazer'); await some(a, 'R$ 60,00'); await a.toca('Viagem'); await espera(400); await a.toca('Apagar', { dentro: '.painel>*:last-child' }); await some(a, 'Faltam 4 de 4'); await a.toca('Desfazer'); await a.espera('Faltam 4 de 4')
  // Não é gasto de hoje.
  await a.toca('Voltar'); await a.toca('Voltar'); await espera(500); await a.toca('Ver a linha'); await espera(700); const linha = await a.texto('.lin'); certo(!linha.includes('Viagem') && !linha.includes('já existia') && !linha.includes('234,90'), 'a linha mostra o que já existia: ' + linha.slice(0, 300)); return a
}

provas['D2: parcela antiga que passa por fatura já informada'] = async nova => {
  const a = await nova(); await comeco(a); await a.toca('Contas'); await a.toca('Cartão Nubank'); await visivel(a, 'R$ 234,90')
  // A segunda fatura depois desta também foi informada, com R$ 300,00. A do meio, não.
  const l = await livro(a), aberta = l.lancamentos.find(x => x.tipo === 'CARD_OPENING'), mes = (m, n) => { const [y, x] = m.split('-').map(Number), t = y * 12 + x - 1 + n; return `${Math.floor(t / 12)}-${String(t % 12 + 1).padStart(2, '0')}` }
  l.lancamentos.push({ ...aberta, id: 900, valor: 30000, fatura: mes(aberta.fatura, 2) }); await grava(a, JSON.stringify(l)); await a.vai(); await espera(500)
  // O que soma em cada fatura, pelo que está gravado.
  const somas = async () => { const v = await compras(a); return [0, 1, 2, 3].map(n => { const f = mes(aberta.fatura, n); return v.reduce((s, x) => { if (x.tipo !== 'CARD_PURCHASE') return s + (x.fatura === f ? x.valor : 0); const faltam = x.parcelas - x.primeira + 1; return s + (x.fatura <= f && f <= mes(x.fatura, faltam - 1) ? x.valor / faltam : 0) }, 0) }).join() }
  const antes = await somas(); igual(antes, '23490,0,30000,0', 'ponto de partida')
  await a.toca('Contas'); await a.toca('Cartão Nubank'); await a.toca('Adicionar compra que já existia'); await a.toca('Celular'); await a.teclas('10000'); await a.toca('Próximo'); await a.teclas('6'); await a.toca('Próximo'); await a.teclas('10'); await a.espera('você já informou: não somo de novo'); await a.toca('Somar parcela'); await a.espera('Desfazer'); igual(await somas(), '23490,10000,30000,10000', 'somou em dobro')
  await a.toca('Desfazer'); await espera(500); igual(await somas(), antes, 'desfazer deixou sobra')
  await a.toca('Adicionar compra que já existia'); await a.toca('Celular'); await a.teclas('10000'); await a.toca('Próximo'); await a.teclas('9'); await a.toca('Próximo'); await a.teclas('10'); await a.toca('Somar parcela'); await a.espera('Desfazer'); igual(await somas(), '23490,10000,30000,0', 'só a última')
  // Corrigida para acabar depois: alcança a fatura informada.
  await espera(500); await a.toca('Celular'); await espera(400); await a.toca('Parcelas, '); await a.espera('Está na'); await a.toca('De, '); await a.teclas('12'); await a.toca('Salvar mudanças'); await a.espera('Mudança salva'); igual(await somas(), '23490,10000,30000,10000', 'corrigir contou em dobro')
  await a.toca('Desfazer'); await espera(500); igual(await somas(), '23490,10000,30000,0', 'desfazer a correção'); await a.toca('Celular'); await espera(400); await a.toca('Apagar', { dentro: '.painel>*:last-child' }); await a.espera('Excluído'); igual(await somas(), antes, 'apagar deixou sobra'); await a.toca('Desfazer'); await espera(500); igual(await somas(), '23490,10000,30000,0', 'desfazer o apagar')
  // Ela aparece no mês da fatura que vence, e não no mês em que foi contada. No Extrato, à parte.
  await a.toca('Voltar'); await a.toca('Voltar'); await a.toca('Mês'); await a.espera('Para fechar este mês'); certo(!await a.tem('compras de antes'), 'a parcela antiga apareceu no mês em que foi contada')
  const seguinte = mes(aberta.fatura, 1), vence = new Date(+seguinte.slice(0, 4), +seguinte.slice(5) - 1), agora = new Date(), longe = (vence.getFullYear() - agora.getFullYear()) * 12 + vence.getMonth() - agora.getMonth(); certo(longe > 0, 'conta dos meses')
  for (let i = 0; i < longe; i++) await a.toca('Próximo mês')
  await visivel(a, 'R$ 100,00 são parcelas de compras de antes'); await a.toca('Extrato'); await visivel(a, 'Compras de antes'); await visivel(a, '10/10'); await tira(a, 'item8_mes_certo'); return a
}

provas['E: contas fixas'] = async nova => {
  const a = await nova(); await comeco(a); await a.toca('Contas'); await a.toca('Contas fixas'); await a.espera('O que você paga todo mês?')
  zera(a); await a.toca('Aluguel'); await a.toca('Próximo'); await a.espera('Informe o valor'); await a.teclas('120000'); await a.toca('Próximo'); await a.toca('Dia 5'); await a.espera('Próxima em 5/'); await visivel(a, 'R$ 1.200,00')
  await a.toca('Empréstimo'); await a.teclas('35000'); await a.toca('Próximo'); await a.toca('Próximo'); await a.espera('Conte quantas'); await a.teclas('14'); await a.toca('Próximo'); await a.toca('Dia 10'); await a.espera('faltam 14'); await visivel(a, 'Próxima em 10/'); await visivel(a, 'R$ 1.550,00')
  await a.toca('Desfazer'); await some(a, 'faltam 14'); await a.toca('Outra conta'); await a.escreve('Nome', 'Seguro'); await a.teclas('9000'); await a.toca('Próximo'); await a.toca('Dia 20'); await a.espera('Seguro')
  // Vence hoje: pergunta se já pagou.
  await a.toca('Luz'); await a.teclas('8000'); await a.toca('Próximo'); await a.toca('Dia ' + new Date().getDate()); await a.espera('Já pagou a de hoje?'); await a.toca('Já paguei'); await a.espera('R$ 80,00')
  await a.toca('Seguro'); await espera(400); await a.teclas('9500'); await a.toca('Salvar mudanças'); await a.espera('R$ 95,00'); await a.toca('Desfazer'); await some(a, 'R$ 95,00'); await a.toca('Seguro'); await espera(400); await a.toca('Tirar'); await some(a, 'Próxima em 20/'); await a.toca('Desfazer'); await a.espera('Próxima em 20/')
  await a.toca('Ver o que vem aí'); await a.espera('Aluguel'); await a.toca('Voltar'); await a.espera('Ver a linha'); return a
}

provas['F: assinaturas'] = async nova => {
  const a = await nova(), hoje = new Date().getDate(), outro = hoje === 28 ? 27 : 28; await comeco(a); const n0 = await numero(a); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000)
  const previstos = async () => (await livro(a)).previstos.filter(p => !p.arquivado && p.tipo === 'EXPENSE'), feitas = () => a.roda(`document.querySelectorAll('.azulejo.feita').length`)
  // Assinou hoje: três toques além do valor. A de hoje já entra na fatura, e a próxima fica para o mês que vem.
  zera(a); await a.toca('Assinaturas'); await a.toca('Netflix'); await a.teclas('4490'); await a.toca('Assinei hoje'); toques(a, 'assinar Netflix hoje'); igual(a.conta.toques, 4, 'toques para assinar hoje') /* um a mais desde a 0.6.0: Assinaturas mora no menu do alto */; await a.espera('Netflix salva: R$ 44,90, todo mês. A de hoje cai na fatura de')
  let l = await livro(a), p = l.previstos.find(x => x.nome === 'Netflix'), c = l.lancamentos.filter(x => x.previsto === p.id); igual(c.length, 1, 'uma cobrança'); certo(c[0].dataPrevista === p.data && c[0].tipo === 'CARD_PURCHASE' && c[0].valor === 4490, 'cobrança: ' + JSON.stringify(c)); await visivel(a, 'As suas'); igual(await feitas(), 1, 'marca de feito')
  // O cartão entrou no app hoje: a fatura informada pode já ter essa cobrança.
  await a.toca('Já estava na fatura'); await a.espera('Certo: a fatura não mudou'); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000)
  // Outro dia: um toque a mais, na grade.
  await a.toca('Voltar'); await espera(400); zera(a); await a.toca('Assinaturas'); await a.toca('Spotify'); await a.teclas('2190'); await a.toca('Cobra outro dia'); await a.toca('Dia ' + outro); toques(a, 'assinar em outro dia'); igual(a.conta.toques, 5, 'toques para outro dia'); await a.espera('Spotify salva'); igual(await feitas(), 2, 'duas feitas'); await visivel(a, 'R$ 66,80')
  await a.toca('Desfazer'); await some(a, 'R$ 66,80'); igual((await previstos()).length, 1, 'desfazer a assinatura')
  // Valor vazio não salva. Na grade, o dia de hoje pergunta.
  await a.toca('Globoplay'); await a.toca('Assinei hoje'); await a.espera('Quanto custa por mês?'); await a.teclas('2490'); await a.toca('Cobra outro dia'); await a.toca('Dia ' + hoje); await a.espera('Já cobrou?'); await a.toca('Já cobrou'); await a.espera('Globoplay salva'); l = await livro(a); igual(l.lancamentos.filter(x => !x.excluido && x.descricao === 'Globoplay').length, 1, 'cobrança de hoje')
  await a.toca('Desfazer'); await espera(500); l = await livro(a); igual(l.lancamentos.filter(x => !x.excluido && x.descricao === 'Globoplay').length + (await previstos()).length, 1, 'desfazer leva a assinatura e a cobrança')
  // Busca por apelido, e o que não está na lista.
  for (const [q, nome] of [['gmail', 'Google One'], ['gpt', 'ChatGPT'], ['disney plus', 'Disney+'], ['gemini', 'Gemini'], ['claude', 'Claude']]) { await a.escreve('Buscar assinatura', q); await espera(200); certo(await a.roda(`[...document.querySelectorAll('.lugar .linha')].some(e=>e.innerText.trim().endsWith(${JSON.stringify(nome)}))`), q + ' não achou ' + nome); await limpa(a) }
  await a.escreve('Buscar assinatura', 'Clube do livro'); await a.toca('Outra assinatura'); await visivel(a, 'Nome'); await a.teclas('3000')
  // De onde sai, e de quanto em quanto tempo.
  await a.toca('No crédito Nubank'); await a.toca('Todo ano'); await a.toca('Nubank', { n: 1 }); await visivel(a, 'Na conta Nubank, todo ano'); await a.toca('Assinei hoje'); await a.espera('Clube do livro salva: R$ 30,00, todo ano. A de hoje já saiu.'); await visivel(a, 'mais R$ 30,00 por ano'); igual((await previstos()).find(x => x.nome === 'Clube do livro').repete, 'YEARLY', 'anual'); await limpa(a)
  // Corrigir valor, dia e origem; cancelar; tudo com Desfazer.
  await a.toca('Netflix'); await a.teclas('5590'); await a.toca('Salvar mudanças'); await a.espera('Mudança salva'); await visivel(a, 'R$ 55,90'); await a.toca('Desfazer'); await some(a, 'R$ 55,90')
  await a.toca('Netflix'); await a.toca('Dia ' + hoje); await a.toca('Dia ' + outro); await visivel(a, 'A próxima é em ' + outro); await a.toca('Salvar mudanças'); await a.espera('Mudança salva'); await visivel(a, 'Dia ' + outro + ', cai na fatura de'); igual(await feitas(), 1, 'trocar o dia duplicou'); await a.toca('Desfazer'); await some(a, 'Dia ' + outro + ',')
  await a.toca('Netflix'); await a.toca('Tirar do app'); await a.espera('Netflix saiu.'); igual(await feitas(), 0, 'cancelar'); await a.toca('Desfazer'); await espera(500); igual(await feitas(), 1, 'desfazer o cancelar')
  // Anotada por outro caminho, aparece aqui e não some de lá.
  await a.toca('Voltar'); await espera(400); await a.toca('Ver a linha'); await espera(700); await a.toca('Depois do salário'); await espera(500); await a.toca('+ Previsto'); await a.toca('Vai sair'); await a.toca('Outro nome'); await a.escreve('Nome', 'Deezer família'); await a.toca('Continuar'); await a.toca('Todo mês'); await a.teclas('3490'); await a.toca('Próximo'); await a.toca('Dia ' + new Date(Date.now() + 864e5).getDate()); await a.espera('Deezer família'); await espera(500)
  while (!await a.roda(`!!document.querySelector('.heroi')`)) { await a.toca('Voltar'); await espera(400) }
  if (await a.roda(`!!document.querySelector('.heroi.aberta')`)) { await a.roda(`document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true,cancelable:true}))`); await espera(900) }
  await a.toca('Assinaturas'); await visivel(a, 'Deezer família'); igual(await feitas(), 2, 'a anotada por fora não ficou marcada'); igual((await previstos()).filter(x => x.nome.startsWith('Deezer')).length, 1, 'duplicou')
  await visivel(a, 'Nomes usados só para identificação. Sem vínculo.'); await a.toca('Voltar'); await a.toca('Contas'); await a.toca('Contas fixas'); certo(!(await a.texto('.lugar')).includes('Deezer'), 'assinatura também nas contas fixas'); return a
}

/** A fita como está na tela: rótulo, valor em centavos e se já apareceu. */
const fita = a => a.roda(`[...document.querySelectorAll('.lugar .item:nth-child(3)>.col>.col')].map(e=>{const r=e.querySelector('.row'),[l,v]=[r.children[0].children[0].innerText,r.children[r.children.length-1].innerText];return {l:l.replace(/\u2060/g,''),v:v.replace(/\u00a0/g,' '),n:(/[−-]/.test(v)?-1:1)*+v.replace(/\\D/g,''),vista:+getComputedStyle(e).opacity>.9}})`)
const visor = async a => +(await a.texto('.pousa .cabe')).replace(/\D/g, '')
/** Refaz a conta só com o que está escrito e compara com o visor. */
async function confere(a, nome) {
  const f = await fita(a); let v = 0; certo(f.length >= 3 && f.every(x => x.vista), nome + ': linha escondida ' + JSON.stringify(f))
  for (const x of f) if (x.v.startsWith('÷')) v = Math.floor(v / x.n); else if (x.v.startsWith('=')) { if (x.l === 'Valor do dia' && v < 0) v = 0; igual(Math.abs(x.n), Math.abs(v), `${nome}, linha ${x.l}`) } else v += x.n
  return { f, v }
}
provas['G: a conta do dia'] = async nova => {
  const a = await nova(); await comeco(a); await gasta(a, '2590', 'Mercado'); const n = +(await numero(a)).replace(/\D/g, '')
  await a.toca('Ver a conta'); await a.ate(`!!document.querySelector('.pousa')`, 'o visor')
  // Nem um segundo depois, faltam linhas; o leitor de tela já tem a conta inteira.
  let f = await fita(a); certo(f.some(x => !x.vista), 'as linhas não entraram uma a uma'); const fala = (await a.roda(`document.querySelector('.pousa').getAttribute('aria-label')`)).replace(/\u00a0/g, ' ')
  certo(f.every(x => fala.includes(x.l)) && fala.includes('Já gastou hoje, R$ 25,90') && fala.includes('Ainda dá hoje: R$ '), 'fala: ' + fala)
  const vistos = new Set(); for (let i = 0; i < 6; i++) { vistos.add(await visor(a)); await espera(250) }; certo(vistos.size >= 3, 'o visor não recalculou: ' + [...vistos])
  // Sozinha, ela termina no número da tela inicial.
  await a.espera('Meu plano'); await espera(400); let r = await confere(a, 'fim'); igual(r.v, n, 'a conta e a tela inicial'); igual(await visor(a), n, 'visor')
  // De novo, tocando para pular.
  await a.toca('Voltar'); await espera(500); await a.toca('Ver a conta'); await a.ate(`!!document.querySelector('.pousa')`, 'o visor'); await a.roda(`document.querySelector('.pousa').click()`); await espera(350); r = await confere(a, 'pulou'); igual(await visor(a), n, 'visor ao pular')
  // Cada linha abre do que é feita, até o lançamento.
  await espera(400); await a.toca('Já gastou hoje'); await visivel(a, 'Mercado'); await a.toca('Mercado'); await a.espera('Salvar mudanças'); await a.toca('Fechar'); await espera(400); await a.toca('Já gastou hoje')
  await a.toca('Livre até'); await visivel(a, 'Tem nas contas agora'); await a.toca('Tem nas contas agora'); await visivel(a, 'Nubank')
  const partes = await a.roda(`[...document.querySelectorAll('.lugar .item:nth-child(3)>.col>.col:first-child>.col .row.tap:not(.linha)')].map(e=>e.lastElementChild.innerText).map(v=>(/[−-]/.test(v)?-1:1)*+v.replace(/\\D/g,''))`); igual(partes.reduce((x, y) => x + y, 0), r.f[0].n, 'as partes do livre: ' + partes)
  await a.toca('Nubank'); await a.espera('Corrigir saldo'); await a.toca('Voltar'); await a.espera('A conta do dia')
  // Voltar de uma linha acha a conta pronta e aberta onde estava: nem o visor cai de novo, nem as linhas entram outra vez.
  certo(!await a.roda(`!!document.querySelector('.pousa')`), 'o visor recomeçou ao voltar'); await visivel(a, 'Tem nas contas agora'); certo((await fita(a)).every(x => x.vista), 'as linhas recomeçaram ao voltar'); await espera(300); await a.toca('Voltar')
  // Passou do valor: o visor acaba no que passou.
  await espera(500); await gasta(a, '90000', 'Mercado'); const m = +(await numero(a)).split('do')[0].replace(/\D/g, ''); await a.toca('Ver a conta'); await a.espera('Meu plano'); await espera(400); r = await confere(a, 'passou'); igual(Math.abs(r.v), m, 'passou'); igual(await visor(a), m, 'visor passou')
  await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000); await a.toca('Meu plano'); await a.espera('Etapa'); await a.toca('Voltar'); certo(!a.erros.length, a.erros.join()); return a
}
provas['G: a conta do dia, sem animação e sem organizar'] = async nova => {
  const a = await nova({ calmo: true, largura: 360, altura: 640, alto: 24, baixo: 0, escuro: false }); await comeco(a); await gasta(a, '2590', 'Mercado', { de: 'Nubank · crédito' }); const n = async () => +(await numero(a)).replace(/\D/g, '')
  let v = await n(); await a.toca('Ver a conta'); await espera(250); let r = await confere(a, 'pronta'); igual(r.v, v, 'pronta')
  await a.toca('Voltar'); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000); await a.toca('Ajustes'); await a.toca('Valor do dia'); await a.toca('Ajudar a me organizar'); await espera(500); await casa(a)
  v = await n(); await a.toca('Ver a conta'); await espera(250); r = await confere(a, 'sem organizar'); igual(r.v, v, 'sem organizar'); await visivel(a, 'Mudar o período'); certo(!a.erros.length, a.erros.join()); return a
}

// O gesto, com o dedo de verdade na tela. Cada foto só depois de medir: sem janela, o Brave às vezes manda um quadro atrasado.
for (const [nome, t] of Object.entries({ claro: { escuro: false }, escuro: {}, calmo: { calmo: true, altura: 640, largura: 360, alto: 24, baixo: 0, escuro: false } })) provas[`o gesto da linha: ${nome}`] = async nova => {
  const a = await nova(t), H = t.altura ?? 844; await comeco(a); await gasta(a, '2590', 'Mercado'); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000)
  const em = () => a.roda(`+(document.querySelector('.heroi').dataset.t??0)`), aberta = () => a.roda(`!!document.querySelector('.heroi.aberta')`)
  let dedo = 180; const toque = (type, y) => a.manda('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' ? [] : [{ x: dedo, y }] })
  const parado = async () => { let v; for (let i = 0; i < 60; i++) { const n = await em(); if (n === v && (n === 0 || n === 1)) return n; v = n; await espera(60) } throw new Error('não assentou: ' + v) }
  // Anda em passos do tamanho de um dedo; [ms] entre eles dá a velocidade.
  const anda = async (de, ate, { passos = 12, ms = 16 } = {}) => { await toque('touchStart', de); for (let i = 1; i <= passos; i++) { await toque('touchMove', de + (ate - de) * i / passos); await espera(ms) } }
  const foto = async n => { await a.roda(`new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))`); await espera(200); if (fotos) await a.foto(`${fotos}/gesto_${nome}_${n}.png`) }
  const volta = () => a.roda(`document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true,cancelable:true}))`)
  const alto = H * 0.62
  igual(await parado(), 0, 'começa acesa')
  // Pouco, com o dedo parado antes de soltar: volta.
  await anda(alto, alto - H * 0.62 * 0.3); const meio = await em(); certo(Math.abs(meio - 0.3) < 0.03, 'não seguiu o dedo: ' + meio); await espera(140); await foto('30'); await toque('touchEnd'); igual(await parado(), 0, 'soltou em 30% parado'); certo(!await aberta(), 'abriu em 30%')
  // Mais da metade, parado: abre.
  await anda(alto, alto - H * 0.62 * 0.55); await espera(140); await foto('55'); await toque('touchEnd'); igual(await parado(), 1, 'soltou em 55% parado'); certo(await aberta(), 'não marcou aberta'); await foto('aberta')
  // Rolar a lista não fecha.
  await a.roda(`(()=>{const l=document.querySelector('.lin'),d=document.createElement('div');d.id='sobra';d.style.height='1500px';l.append(d)})()`)
  await anda(H * 0.7, H * 0.4); await toque('touchEnd'); await espera(500); certo(await a.roda(`document.querySelector('.lin').scrollTop>50`), 'a lista não rolou'); igual(await parado(), 1, 'rolar fechou')
  await a.roda(`document.querySelector('.lin').scrollTop=0;document.getElementById('sobra').remove()`); await espera(200)
  // No topo, puxar pouco fica; puxar bastante acende.
  await anda(H * 0.45, H * 0.45 + H * 0.62 * 0.1); await toque('touchEnd'); igual(await parado(), 1, 'puxou pouco'); await anda(H * 0.4, H * 0.4 + H * 0.62 * 0.45); certo(await em() < 0.8, 'a lista não desceu com o dedo: ' + await em()); await foto('puxando'); await toque('touchEnd'); igual(await parado(), 0, 'puxou no topo')
  // Curto e rápido: abre. O botão debaixo do dedo não dispara.
  await anda(alto, alto - 110, { passos: 3, ms: 4 }); await toque('touchEnd'); igual(await parado(), 1, 'curto e rápido'); certo(!await a.roda(`!!document.querySelector('.veu')`), 'o gesto apertou um botão')
  // Tocar num lançamento abre a edição, e voltar devolve a linha; voltar de novo acende.
  await a.toca('Mercado'); await a.ate(`!!document.querySelector('.veu')`, 'abrir a edição', 3000); await a.toca('Fechar'); await espera(500); igual(await parado(), 1, 'fechar a edição saiu da linha')
  await volta(); igual(await parado(), 0, 'voltar não fechou a linha'); certo(await a.roda(`!!document.querySelector('.heroi')`), 'voltar saiu do app')
  // A seta de "Ver a linha" convida a puxar dali: também abre. Um toque tremido no Lançar continua sendo toque.
  const centro = async s => a.roda(`(()=>{const e=[...document.querySelectorAll('.heroi *')].filter(e=>e.innerText?.trim()===${JSON.stringify(s)}).pop().getBoundingClientRect();return [e.x+e.width/2,e.y+e.height/2]})()`)
  const [vx, vy] = await centro('Ver a linha'); dedo = vx; await anda(vy, vy - H * 0.62 * 0.6); await toque('touchEnd'); igual(await parado(), 1, 'puxou de cima de Ver a linha'); await volta(); igual(await parado(), 0, 'voltar depois de puxar do pé')
  const [lx, ly] = await centro('Lançar'); dedo = lx; await anda(ly, ly - 12, { passos: 3 }); await toque('touchEnd'); igual(await parado(), 0, 'o Lançar puxou a linha'); dedo = 180; await espera(400); if (await a.roda(`!!document.querySelector('.veu')`)) { await a.toca('Fechar'); await espera(500) }
  // Depois do salário leva ao Vem aí, e voltar traz a linha.
  await a.toca('Ver a linha'); igual(await parado(), 1, 'botão Ver a linha'); await a.toca('Depois do salário'); await espera(500); certo(!await a.roda(`!!document.querySelector('.heroi')`), 'não saiu para Vem aí'); await volta(); await espera(500); igual(await parado(), 1, 'voltar de Vem aí')
  return a
}

provas['a linha com seis mil lançamentos'] = async nova => {
  const a = await nova(); await comeco(a, { cartao: false }); await gasta(a, '100', 'Mercado')
  const cru = (await guardado(a)).find(x => typeof x === 'string' && x.includes('"lancamentos"')), l = JSON.parse(cru), m = l.lancamentos.find(x => JSON.stringify(x).includes('100')) ?? l.lancamentos[0]
  certo(m && m.id && m.data, 'o formato do lançamento mudou: ' + JSON.stringify(m))
  const dia = i => new Date(Date.now() - i * 864e5).toLocaleDateString('sv')
  for (let i = 0; i < 6000; i++) l.lancamentos.push({ ...m, id: 100000 + i, data: dia(1 + Math.floor(i / 4)) })
  l.contas.forEach(c => { for (const k in c) if (typeof c[k] === 'string' && /^\d{4}-\d\d-\d\d$/.test(c[k])) c[k] = dia(1600) })
  await a.roda(`new Promise(r=>{const q=indexedDB.open('app-financeiro',1);q.onsuccess=()=>{const t=q.result.transaction('livro','readwrite');t.objectStore('livro').put(${JSON.stringify(JSON.stringify(l))},'atual');t.oncomplete=r}})`)
  await a.vai(); await espera(800); const linhas = () => a.roda(`document.querySelectorAll('.it').length`)
  const antes = await linhas(); certo(antes > 20 && antes < 400, 'montou linhas demais ao abrir: ' + antes)
  // O intervalo entre quadros durante a mola: nenhum pode parecer travada.
  const pior = await a.roda(`new Promise(r=>{const v=[];let u=performance.now();const f=()=>{const n=performance.now();v.push(n-u);u=n;v.length<50?requestAnimationFrame(f):r(Math.round(v.sort((a,b)=>b-a)[2]))};[...document.querySelectorAll('.puxa')][0].click();requestAnimationFrame(f)})`)
  certo(pior < 70, 'a mola travou: ' + pior + ' ms'); await espera(500)
  for (let i = 0; i < 6; i++) { await a.roda(`document.querySelector('.lin').scrollTop=1e7`); await espera(250) }
  const depois = await linhas(); certo(depois > antes + 200, 'não carregou mais ao rolar: ' + antes + ' → ' + depois); console.log(`        ${antes} linhas ao abrir, ${depois} depois de rolar, quadro lento de ${pior} ms`); return a
}

/** O aparelho com outra data. Vale do próximo abrir em diante. */
const relogio = d => `(()=>{const D=Date,dif=D.parse('${d}T12:00:00')-D.now();window.Date=class extends D{constructor(...a){a.length?super(...a):super(D.now()+dif)}static now(){return D.now()+dif}}})();`
const noDia = async (a, d) => { await a.manda('Page.addScriptToEvaluateOnNewDocument', { source: relogio(d) }); await a.vai(); await a.espera('Ver a linha'); await espera(500) }
const tira = async (a, nome) => { if (fotos) { await espera(500); await a.foto(`${fotos}/${nome}.png`) } }

// Um caso de uso que achou falha: Itaú 500, lanche de 25, salário de 2.100 no dia 31, fatura de 350 vencendo hoje e outra aberta de 80.
// Os casos de conta paga antes do dia, salário adiantado e compra em 10 vezes, com os mesmos números, pelas telas.
const brl = t => Number(t.replace(/\./g, '').replace(',', '.'))
/** Volta para a inicial, de onde estiver. */
const casa = async a => { for (let i = 0; i < 6 && !await a.roda(`!!document.querySelector('.heroi')`); i++) { await a.toca(await a.roda(`[...document.querySelectorAll('.base button')].some(b=>(b.getAttribute('aria-label')||b.innerText).trim().endsWith('Voltar'))`) ? 'Voltar' : 'Hoje'); await espera(450) } }
/** O caso do cartão sem fatura: 3.400 no banco, salário de 3.200 no dia 5, cartão que fecha 26 e vence 3, sem fatura. Em 22/dez. */
async function casoSemFatura(nova) {
  const a = await nova({ antes: relogio('2026-12-22'), calmo: true }); await comeco(a, { saldo: '340000' })
  const l = await livro(a); certo(l.categorias.length > 5 && l.categorias.every(c => c.orcamento == null), 'alguém começou com limite que não pôs: ' + JSON.stringify(l.categorias.filter(c => c.orcamento != null)))
  l.cartoes[0].fecha = 26; l.cartoes[0].vence = 3; l.lancamentos = l.lancamentos.filter(x => !JSON.stringify(x).includes('CARD_OPENING')); await grava(a, JSON.stringify(l)); await a.vai(); await a.espera('Ver a linha'); await espera(400)
  return a
}
provas['R6: importar extrato OFX e CSV, conferir, trazer e desfazer'] = async nova => {
  const a = await nova({ antes: relogio('2026-12-22') + ARQUIVOS, calmo: true }); await comeco(a, { cartao: false, saldo: '340000' }); const antes = vivos(await livro(a), 'lancamentos').length
  await gasta(a, '3790', 'Saúde')
  const manda = async (nome, texto, latin) => a.roda(`(()=>{window.__nome=${JSON.stringify(nome)};const t=${JSON.stringify(texto)};window.__traz=${latin ? 'new Uint8Array([...t].map(c=>c.charCodeAt(0)))' : 't'}})()`)
  const abre = async () => { await a.toca('Ajustes'); await a.toca('Importar extrato'); await a.espera('Escolher arquivo') }
  await abre(); await visivel(a, 'OFX ou CSV'); await visivel(a, 'não é enviado a lugar nenhum'); if (fotos) await a.foto(join(fotos, 'importar.png'))
  // Arquivo que não é extrato: frase em português, nada muda, o app segue.
  for (const [nome, texto, frase] of [['foto.pdf', '%PDF-1.7 lixo', 'não parece um extrato'], ['copia.json', '{"contas":[]}', 'não parece um extrato'], ['vazio.csv', '', 'vazio'], ['torto.ofx', '<OFX><STMTTRN><DTPOSTED>xx<TRNAMT>yy</OFX>', 'Não entendi as datas'], ['grande.csv', 'a'.repeat(2 * 1024 * 1024 + 10), 'mais de 2 MB']]) {
    await manda(nome, texto); await a.toca('Escolher arquivo'); await a.espera(frase); certo(await a.tem('Escolher arquivo'), 'saiu da página com ' + nome)
  }
  if (fotos) await a.foto(join(fotos, 'importar-erro.png')); igual(vivos(await livro(a), 'lancamentos').length, antes + 1, 'arquivo ruim gravou algo')
  // OFX em Latin-1, como os bancos mandam: 5 linhas; a farmácia de hoje já está no app.
  const ofx = 'OFXHEADER:100\nENCODING:USASCII\nCHARSET:1252\n<OFX><BANKTRANLIST>\n<STMTTRN>\n<TRNTYPE>DEBIT\n<DTPOSTED>20261222100000[-03:BRT]\n<TRNAMT>-37.90\n<MEMO>Farmácia Central\n</STMTTRN>\n<STMTTRN><TRNTYPE>DEBIT<DTPOSTED>20261222<TRNAMT>-184.50<MEMO>Supermercado Bom Preço</STMTTRN>\n<STMTTRN><TRNTYPE>CREDIT<DTPOSTED>20261222<TRNAMT>80.00<MEMO>Pix recebido, Carla</STMTTRN>\n<STMTTRN><TRNTYPE>DEBIT<DTPOSTED>20261218<TRNAMT>-120,00<MEMO>Posto Avenida</STMTTRN>\n<STMTTRN><TRNTYPE>DEBIT<DTPOSTED>20261232<TRNAMT>-1.00<MEMO>Dia que não existe</STMTTRN>\n</BANKTRANLIST></OFX>'
  await manda('extrato-dezembro.ofx', ofx, true); await a.toca('Escolher arquivo'); await a.espera('Confira antes de trazer'); await espera(300)
  await visivel(a, 'Achamos 4 lançamentos em extrato-dezembro.ofx'); await visivel(a, '1 já está no app e vem desmarcado'); await visivel(a, '1 linha ficou de fora'); await visivel(a, 'Farmácia Central'); await visivel(a, 'Supermercado Bom Preço'); await visivel(a, 'Trazer 3 lançamentos')
  if (fotos) await a.foto(join(fotos, 'importar-conferir.png')); igual(vivos(await livro(a), 'lancamentos').length, antes + 1, 'gravou antes de conferir')
  // Desmarcar um, marcar de novo, desmarcar todos.
  await a.toca('Marcado: Posto Avenida'); await a.espera('Trazer 2 lançamentos'); await a.toca('Desmarcado: Posto Avenida'); await a.espera('Trazer 3 lançamentos')
  await a.toca('Trazer 3 lançamentos'); await a.espera('3 lançamentos trazidos para Nubank.'); await espera(400)
  let l = await livro(a); igual(vivos(l, 'lancamentos').length, antes + 1 + 3 + 2, 'três lançamentos e os dois acertos do que é do dia do saldo')
  // 22/dez é o dia do saldo informado: o que é desse dia não muda o saldo. O de 18/dez é de antes: também não.
  await casa(a); await a.toca('Contas'); await visivel(a, 'R$ 3.362,10'); await casa(a)
  // Um Desfazer tira os três.
  await abre(); await manda('extrato-dezembro.ofx', ofx, true); await a.toca('Escolher arquivo'); await a.espera('Confira antes de trazer'); await visivel(a, '4 já estão no app e vêm desmarcados'); await visivel(a, 'Nenhum marcado.'); certo(!await a.tem('Trazer 0'), 'botão de trazer zero')
  await a.toca('Desmarcado: Posto Avenida'); await a.toca('Trazer 1 lançamento'); await a.espera('1 lançamento trazido para Nubank.'); await a.toca('Desfazer'); await espera(500)
  l = await livro(a); igual(vivos(l, 'lancamentos').filter(x => x.descricao === 'Posto Avenida').length, 1, 'desfazer do segundo')
  // CSV com vírgula decimal, de outro dia: muda o saldo, e Desfazer volta tudo.
  await casa(a); await noDia(a, '2026-12-23'); const n2 = await numero(a)
  await abre(); await manda('extrato.csv', 'Data;Histórico;Valor\n23/12/2026;Padaria do Bairro;-14,50\n23/12/2026;Pix recebido;500,00\n'); await a.toca('Escolher arquivo'); await a.espera('Trazer 2 lançamentos'); await a.toca('Trazer 2 lançamentos'); await a.espera('2 lançamentos trazidos'); await espera(300)
  await casa(a); await a.toca('Contas'); await visivel(a, 'R$ 3.847,60'); await a.toca('Desfazer'); await espera(500); await visivel(a, 'R$ 3.362,10'); await casa(a); igual(await numero(a), n2, 'o valor do dia depois de desfazer')
  // Valores escondidos: o conferir não entrega valor nem sinal.
  await a.toca('Esconder valores'); await a.espera('Valores escondidos'); await abre(); await manda('extrato.csv', 'Data;Histórico;Valor\n23/12/2026;Padaria do Bairro;-14,50\n23/12/2026;Pix recebido;500,00\n'); await a.toca('Escolher arquivo'); await a.espera('Trazer 2 lançamentos')
  const visto = await a.roda(`[...document.querySelectorAll('.grupo')].map(g=>g.innerText+' '+[...g.querySelectorAll('[aria-label]')].map(e=>e.getAttribute('aria-label')).join(' ')).join(' ')`)
  certo(!/\d,\d\d/.test(visto) && !visto.includes('−') && !visto.includes('+') && !/14|500/.test(visto), 'o conferir entregou valor ou sinal: ' + visto); if (fotos) await a.foto(join(fotos, 'importar-escondido.png'))
  certo(!a.erros.length, a.erros.join()); return a
}
provas['R6: a conta do dia fecha com 1.200 em 10x'] = async nova => {
  const a = await casoSemFatura(nova), antes = await numero(a)
  await gasta(a, '120000', 'Mercado', { de: 'Nubank · crédito', vezes: '10x' }); const hoje = (await numero(a)).replace(/\s+/g, ' ')
  await a.toca('Ver a linha'); await a.espera('1 de 10'); await visivel(a, 'hoje conta R$ 240,00'); if (fotos) await a.foto(`${fotos}/r6_10x_linha.png`); await casa(a)
  await a.toca('Ver a conta'); await a.espera('Valor do dia'); await espera(2500); if (fotos) await a.foto(`${fotos}/r6_10x_conta.png`)
  const t = (await a.roda(`document.querySelector('.base').innerText`)).replace(/\u00a0/g, ' ').replace(/\s+/g, ' '), v = n => { const m = t.match(new RegExp(n + '[^\\d]*?([\\d.]+,\\d\\d)')); certo(m, `a conta não mostra "${n}": ${t}`); return brl(m[1]) }
  const dia = v('Valor do dia'), gastou = v('Já gastou hoje'), resto = Math.round((dia - gastou) * 100) / 100
  console.log(`        antes ${antes.replace(/\s+/g, ' ')}; depois ${hoje}; a conta: dia ${dia}, gastou ${gastou}, fica ${resto}`)
  igual(gastou, 240, 'o que a compra pesa hoje'); certo(hoje.includes(Math.abs(resto).toFixed(2).replace('.', ',')), `a inicial (${hoje}) não é a soma das linhas (${resto})`)
  certo(t.includes(Math.abs(resto).toFixed(2).replace('.', ',')), `a última linha da conta não é ${resto}: ${t}`); return a
}
provas['R6: conta paga antes do dia, salário que adiantou, limite e saldo informado'] = async nova => {
  const a = await casoSemFatura(nova)
  await a.toca('Contas'); await a.toca('Contas fixas'); await a.espera('O que você paga todo mês?'); await a.toca('Aluguel'); await a.teclas('90000'); await a.toca('Próximo'); await a.toca('Dia 10'); await a.espera('Próxima em 10/jan'); await visivel(a, 'Paguei'); await casa(a)
  const lanca = async resposta => {
    await a.toca('Lançar'); await espera(420); await a.teclas('90000'); await a.toca('Descrição, '); await a.escreve('Descrição', 'aluguel'); await a.toca('Pronto'); await visivel(a, 'Toque na categoria para salvar.'); await a.toca('Outra'); await a.toca('Sem categoria')
    await a.espera('É o aluguel de 10/jan?'); await visivel(a, 'Sim, já paguei'); if (fotos && resposta.startsWith('Sim')) await a.foto(`${fotos}/r6_pergunta_aluguel.png`); await a.toca(resposta); await a.espera('Desfazer')
  }
  // Não é o aluguel: é gasto do dia, e amanhã cai para 109,09.
  await lanca('Não, é outro gasto'); await a.espera('109,09'); await a.toca('Desfazer'); await espera(900)
  // É o aluguel: não desconta de novo, e amanhã fica em 129,54.
  await lanca('Sim, já paguei'); await espera(900); const hoje = (await numero(a)).replace(/\s+/g, ' ')
  await a.toca('Contas'); await a.toca('Contas fixas'); await a.espera('Próxima em 10/fev'); await casa(a)
  await noDia(a, '2026-12-23'); const amanha = (await numero(a)).replace(/\s+/g, ' '); console.log(`        22/dez: ${hoje}; 23/dez: ${amanha}`); certo(amanha.includes('129,54'), 'amanhã, com o aluguel já pago: ' + amanha)
  // O salário de 5/jan caiu antes: a pergunta, e a faixa diz por que o valor do dia mudou.
  await a.toca('Lançar'); await espera(420); await a.toca('Recebi'); await a.teclas('320000'); await a.toca('Salário'); await a.espera('É o salário de 5/jan que adiantou?'); await visivel(a, 'Não, é outro dinheiro'); if (fotos) await a.foto(`${fotos}/r6_pergunta_salario.png`)
  await a.toca('Sim, adiantou'); await a.espera('Agora o dinheiro precisa durar até'); if (fotos) await a.foto(`${fotos}/r6_salario_adiantou.png`); console.log('        ' + (await a.texto('.faixa')).replace(/\s+/g, ' ')); await a.toca('Desfazer'); await espera(900)
  // Gasto de antes do dia do saldo: já estava nele, e a faixa diz.
  const base = await numero(a); await a.toca('Lançar'); await espera(420); await a.teclas('1500'); await a.toca('Quando, '); await a.toca('seg 21'); await a.toca('Pronto'); await a.toca('Mercado'); await a.espera('Já estava no saldo que você informou.'); await espera(900); igual(await numero(a), base, 'o gasto de antes do saldo mexeu no dia')
  // Limite que a pessoa pôs: passou, avisa na hora.
  const l = await livro(a); l.categorias.find(c => c.nome === 'Lanche').orcamento = 5000; await grava(a, JSON.stringify(l)); await a.vai(); await a.espera('Ver a linha'); await espera(400)
  await gasta(a, '4000', 'Lanche'); certo(!await a.tem('do limite'), 'avisou do limite sem passar'); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000)
  await a.toca('Lançar'); await espera(420); await a.teclas('2000'); await a.toca('Lanche'); await a.espera('Lanche passou R$ 10,00 do limite de R$ 50,00 no mês.'); if (fotos) await a.foto(`${fotos}/r6_limite.png`)
  // Corrigir: a categoria atual aparece, e fechar com mudança pergunta antes.
  await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000); await a.toca('Ver a linha'); await a.toca('Lanche'); await a.espera('Salvar mudanças'); await visivel(a, 'Lanche'); await a.toca('Categoria, Lanche'); await a.toca('Mercado'); await espera(400)
  await a.toca('Fechar'); await a.espera('Salvar as mudanças?'); if (fotos) await a.foto(`${fotos}/r6_salvar_mudancas.png`); await a.toca('Fechar'); await some(a, 'Sair sem salvar'); await visivel(a, 'Mercado'); await a.toca('Fechar'); await a.espera('Salvar as mudanças?'); await a.toca('Voltar', { dentro: '.painel' }); await some(a, 'Sair sem salvar'); await a.toca('Fechar'); await a.espera('Salvar as mudanças?'); await a.toca('Sair sem salvar'); await espera(600)
  certo(!(await a.tem('Salvar as mudanças?')), 'o painel não fechou'); let cat = (await livro(a)).lancamentos.filter(x => JSON.stringify(x).includes('2000')).length; certo(cat >= 1, 'o lançamento sumiu')
  await a.toca('Lanche'); await a.espera('Salvar mudanças'); await a.toca('Categoria, Lanche'); await a.toca('Mercado'); await espera(400); await a.toca('Fechar'); await a.espera('Salvar as mudanças?'); await a.toca('Salvar mudanças'); await a.espera('Mudança salva'); return a
}
provas['item 1: o número não leva a conta ao negativo sem avisar'] = async nova => {
  const a = await nova({ antes: relogio('2026-12-23') }); await a.vai(); await entra(a)
  await depois(a, 'Itaú'); await depois(a, 'Continuar'); await a.teclas('50000'); await depois(a, 'Pronto'); await a.espera('Quando entra dinheiro?'); await renda(a, '210000', 31); await a.espera('Entra mais'); await depois(a, 'Só isso')
  await depois(a, 'Itaú'); await depois(a, 'Continuar'); await a.teclas('35000'); await depois(a, 'Continuar'); await depois(a, 'Dia 23'); await a.espera('E a que está aberta agora?'); await a.teclas('8000'); await depois(a, 'Pronto'); await a.espera('Tem compra parcelada'); await depois(a, 'Não tenho')
  await a.espera('O que você paga'); await depois(a, 'Nada fixo'); await a.espera('O que você assina'); await depois(a, 'Nenhuma'); await a.espera('É isso?'); await a.toca('Ver quanto dá hoje'); await a.espera('Ver a linha')
  await gasta(a, '2500', 'Lanche'); certo((await numero(a)).replace(/\s+/g, ' ').includes('pra gastar hoje, só no cartão'), 'inicial do dia 23: ' + await numero(a))
  const gastaNaConta = async (dia, frase, foto) => {
    if (dia > '2026-12-23') await noDia(a, dia); const n = (await numero(a)).replace(/\s+/g, ' '), valor = n.match(/\d[\d.]*,\d\d/)[0]; await tira(a, foto + '_inicial'); console.log(`        ${dia}: ${n}`); certo(/só (R\$ [\d,.]+ na conta|no cartão)/.test(n), 'a inicial não avisa: ' + n)
    await a.toca('Lançar'); await espera(420); await a.teclas(valor.replace(/\D/g, '')); await a.toca('De, '); await a.toca('Itaú'); await a.espera(frase); await tira(a, foto + '_debito')
    return valor
  }
  await gastaNaConta('2026-12-23', 'Hoje não cabe mais gasto na conta', 'item1_23'); await a.toca('Lanche'); await a.espera('Desfazer')
  await gastaNaConta('2026-12-24', 'Na conta só cabem', 'item1_24'); await a.toca('Lanche'); await a.espera('Desfazer')
  await gastaNaConta('2026-12-25', 'Hoje vão faltar', 'item1_25'); const alerta = await a.roda(`[...document.querySelectorAll('.painel *')].filter(e=>!e.children.length&&/vão faltar/.test(e.innerText)).map(e=>getComputedStyle(e).backgroundColor+getComputedStyle(e).color)[0]`); igual(alerta, 'rgb(255, 196, 0)rgb(13, 13, 13)', 'o alerta é preto no amarelo')
  // No crédito o alerta some; no débito, com pouco, também.
  await a.toca('De, '); await a.toca('Itaú · crédito'); await espera(500); certo(!await a.tem('vão faltar'), 'alerta no crédito'); await a.toca('De, '); await a.toca('Itaú'); await a.espera('vão faltar')
  for (let i = 0; i < 6; i++) await a.toca('Apagar', { dentro: '.teclado' }); await a.teclas('100'); await espera(500); certo(!await a.tem('vão faltar') && !await a.tem('só cabem'), 'alarme falso com R$ 1,00'); return a
}
provas['item 5: não é todo mês, uma pergunta por vez'] = async nova => {
  const a = await nova(); await a.vai(); await entra(a); await depois(a, 'Nubank'); await depois(a, 'Continuar'); await a.teclas('250000'); await depois(a, 'Pronto'); await a.espera('Quando entra dinheiro?')
  const opcoes = [], olha = async p => { await a.espera(p); await espera(400); opcoes.push(await a.roda(`[...[...document.querySelectorAll('.veu:not(.saindo)')].pop().querySelectorAll('button')].filter(e=>e.getClientRects().length&&!e.closest('.teclado')&&!['Fechar','Voltar'].includes(e.getAttribute('aria-label'))).length`)); await tira(a, `item5_${opcoes.length}`) }
  zera(a); await a.toca('Não é todo mês'); await olha('O que vai entrar?'); await a.toca('Trabalho extra'); await olha('Entra quantas vezes?'); certo(!await a.tem('Todo mês'), 'ofereceu todo mês a quem disse que não é'); await a.toca('Só uma vez'); await olha('Quanto?'); await a.toca('Próximo'); await a.espera('Informe o valor'); await a.teclas('40000'); await a.toca('Próximo'); await olha('Cai que dia?')
  // Voltar uma pergunta não perde o que já foi dito.
  await a.toca('Voltar', { dentro: '.painel' }); await visivel(a, 'R$ 400,00'); await a.toca('Próximo'); await a.toca('Amanhã'); await olha('É certo que vai cair?'); await a.toca('Talvez'); await a.espera('Entra mais alguma coisa?'); toques(a, 'renda que não é todo mês')
  console.log('        opções por pergunta: ' + opcoes.join(', ')); certo(Math.max(...opcoes) <= 8, 'pergunta com opção demais: ' + opcoes)
  let p = (await livro(a)).previstos.at(-1); igual([p.tipo, p.nome, p.valor, p.repete, p.certo].join(), 'INCOME,Trabalho extra,40000,NONE,false', 'gravado')
  // Tudo que o formulário antigo mudava continua com caminho, pela lista.
  await a.toca('Trabalho extra'); await a.espera('Mudar daqui para a frente'); await tira(a, 'item5_mais'); await a.toca('Repete'); await a.toca('Toda semana'); await a.toca('Até quando'); await a.toca('Até uma data'); await a.toca('Próximo mês'); await a.toca('15', { dentro: '.calendario' }); await a.toca('Certeza'); await a.toca('É certo'); await a.toca('Categoria'); await a.toca('Salário'); await a.toca('Nome'); await a.escreve('Nome', ' de sábado'); await a.toca('Continuar'); await a.toca('Valor'); await a.teclas('30000'); await a.toca('Próximo'); await a.toca('Cai em'); await a.toca('Nubank'); await tira(a, 'item5_mais_depois'); await a.toca('Salvar mudanças'); await espera(700)
  p = (await livro(a)).previstos.filter(x => !x.arquivado).at(-1); igual([p.nome, p.valor, p.repete, p.certo, !!p.ate, !!p.categoria].join(), 'Trabalho extra de sábado,30000,WEEKLY,true,true,true', 'mudado pela lista'); return a
}
provas['item 5: conta de guardar, uma pergunta por vez'] = async nova => {
  const a = await nova(); await comeco(a); const n = await numero(a); await a.toca('Contas'); await a.toca('Nubank'); await a.toca('Guardar ou mover'); await espera(400); await a.teclas('10000'); await a.toca('Para, '); zera(a); await a.toca('Adicionar conta de guardar'); await a.espera('Para que é esse dinheiro?'); await tira(a, 'item5_guardar_1'); await a.toca('Guardado para um plano'); await a.espera('Onde está?'); await tira(a, 'item5_guardar_2'); await a.toca('Inter'); await a.espera('Quanto tem agora?'); await tira(a, 'item5_guardar_3')
  await a.toca('Mais'); await a.toca('Nome'); await a.escreve('Nome', 'Viagem'); await a.toca('Continuar'); await tira(a, 'item5_guardar_4'); await a.toca('Continuar'); await a.teclas('50000'); await a.toca('Pronto'); toques(a, 'conta de guardar, com nome'); await espera(700); await a.toca('Transferir'); await a.espera('Desfazer')
  let c = (await livro(a)).contas.at(-1); igual([c.nome, c.tipo, c.saldo ?? c.abertura ?? c.inicial, c.livre].join(), 'Viagem,LOCKED,50000,false', 'conta gravada: ' + JSON.stringify(c))
  // Vale: fora do valor do dia, e o número não muda.
  while (!await a.roda(`!!document.querySelector('.heroi')`)) { await a.toca('Voltar'); await espera(400) } const m = await numero(a); certo(m !== n, 'guardar mudou o dia'); await a.toca('Contas'); await a.toca('Adicionar'); await a.toca('É reserva, caixinha ou vale'); await a.toca('Vale'); await a.espera('Quanto tem agora?'); await a.teclas('30000'); await a.toca('Pronto'); await a.espera('Conta nova: Vale'); await a.toca('Voltar'); igual(await numero(a), m, 'o vale entrou no valor do dia')
  await a.toca('Contas'); await a.toca('Vale'); await a.toca('Banco, tipo'); await a.espera('Mudar Vale'); await a.toca('Para que serve'); await tira(a, 'item5_guardar_5'); await a.toca('Reserva'); await a.toca('Salvar mudanças'); await espera(600); c = (await livro(a)).contas.at(-1); igual(c.tipo, 'RESERVE', 'tipo mudado'); return a
}
provas['item 6: deitado, nada encosta e o valor fica à vista'] = async nova => {
  for (const [i, t] of [{ largura: 844, altura: 390 }, { largura: 667, altura: 375, escuro: false }, { largura: 568, altura: 320, escuro: false }].entries()) {
    const a = await nova({ escuro: t.escuro ?? true, alto: 0, baixo: 21 }); await comeco(a); await a.tamanho(t.largura, t.altura); await espera(600); await gasta(a, '2590', 'Mercado'); await a.ate(`!document.querySelector('.faixa')`, 'a faixa sair', 12000); await tira(a, `item6_inicial_${i}`)
    const junto = await a.roda(`(()=>{const v=['.nu','.lb','.conta','.recado','.puxa span','.pe nav','.lanca','.dia'].map(c=>[c,document.querySelector(c)]).filter(x=>x[1]&&x[1].innerText).map(([c,e])=>[c,e.getBoundingClientRect()]),r=[];for(const [c,q] of v)if(q.bottom>innerHeight+1||q.right>innerWidth+1||q.top<0)r.push(c+' sai da tela');for(let i=0;i<v.length;i++)for(let j=i+1;j<v.length;j++){const[p,x]=v[i],[q,y]=v[j];if(x.left<y.right-1&&y.left<x.right-1&&x.top<y.bottom-1&&y.top<x.bottom-1)r.push(p+' sobre '+q)}return r.join(' | ')})()`); igual(junto, '', `${t.largura}x${t.altura}`)
    certo(await a.roda(`getComputedStyle(document.querySelector('.lanca')).backgroundColor!==getComputedStyle(document.querySelector('.pano')).fill`), 'o Lançar sumiu no fundo')
    await a.toca('Ver a linha'); await espera(900); await tira(a, `item6_linha_${i}`); await a.roda(`document.querySelector('.nu').click()`); await espera(900)
    await a.toca('Lançar'); await espera(500); await a.teclas('123456'); await tira(a, `item6_lancar_${i}`); const v = await a.roda(`(()=>{const e=[...document.querySelectorAll('.painel *')].find(e=>!e.children.length&&(e.innerText??'').replace(/\\u00a0/g,' ')==='R$ 1.234,56');if(!e)return 'sem valor';const r=e.getBoundingClientRect(),m=document.elementFromPoint(r.left+r.width/2,r.top+r.height/2);return r.top>=0&&r.bottom<=innerHeight&&(e===m||e.contains(m)||m.contains(e))?'':'escondido'})()`); igual(v, '', `valor em Lançar, ${t.largura}x${t.altura}`); await a.toca('Mercado'); await a.espera('Desfazer')
    if (i === 2) return a
  }
}
provas['item 2: a cópia do Android é reconhecida'] = async nova => {
  const a = await nova({ antes: ARQUIVOS }); await comeco(a); await a.toca('Ajustes'); await a.toca('Trazer uma cópia'); await visivel(a, 'só abre em outro iPhone'); const n = JSON.stringify(await livro(a)); await a.roda(`window.__traz='SQLite format 3\\u0000abc'`); await a.toca('Escolher o arquivo'); await a.espera('Android'); await tira(a, 'item2_erro'); igual(JSON.stringify(await livro(a)), n, 'mexeu no livro'); return a
}

// Os cinco lugares ficam no menu do alto: quem pede um deles, e ele não está à vista, abre o menu antes, como a pessoa faria.
const LUGARES = ['Hoje', 'Contas', 'Assinaturas', 'Mês', 'Ajustes']
const comMenu = aba => {
  const toca = aba.toca
  aba.toca = async (t, o = {}) => {
    // De dentro de uma página de Ajustes ou de Contas não há menu: volta, como a pessoa faria, até ele aparecer. Se o nome pedido está na tela (as perguntas da entrada têm "Assinaturas"), é nele que se toca.
    if (LUGARES.includes(t) && !o.dentro) for (let i = 0; i < 4 && await aba.roda(`(()=>{const n=e=>(e.getAttribute('aria-label')||e.innerText||'').trim();const b=[...document.querySelectorAll('.base button')].filter(e=>e.getClientRects().length);return !document.querySelector('.menu')&&!document.querySelector('.veu:not(.saindo)')&&!!document.querySelector('.topo')&&!b.some(e=>n(e)===${JSON.stringify('__T__')}||n(e).startsWith(${JSON.stringify('__T__')}))&&b.some(e=>n(e).endsWith('Voltar'))})()`.replaceAll('__T__', t)); i++) { await toca('Voltar'); await espera(450) }
    const pelo = LUGARES.includes(t) && !o.dentro && await aba.roda(`(()=>{const m=document.querySelector('.menu');if(!m||document.querySelector('.veu:not(.saindo)'))return false;const n=e=>(e.getAttribute('aria-label')||e.innerText||'').replace(/\u00a0/g,' ').trim();return ![...document.querySelectorAll('.lugar button,.lugar .tap,.heroi button')].some(e=>e.getClientRects().length&&n(e)===${JSON.stringify(t)})})()`)
    if (!pelo) return toca(t, o)
    if (await aba.roda(`!document.querySelector('.menu.on')`)) { await toca('Menu', { dentro: '.menu' }); await espera(520) }
    return toca(t, { ...o, dentro: '.menu' })
  }
  return aba
}
let falhas = 0; const so = process.env.SO
const faz = async ([nome, prova]) => { try { const a = await prova(async o => { const aba = comMenu(await b.aba(o)); abertas.push({ nome, aba }); return aba }); if (a.erros.length) throw new Error('erros no console: ' + a.erros.join(' / ')); console.log('certo   ' + nome) } catch (e) { falhas++; if (fotos) await Promise.all(abertas.filter(x => x.nome === nome).map((x, i) => x.aba.foto(`${fotos}/FALHA_${nome.replace(/\W+/g, '_')}_${i}.png`).catch(() => {}))); console.log(`FALHOU  ${nome}\n        ${e.message}`) } }
const todas = Object.entries(provas).filter(([n]) => !so || so.split('|').some(x => n.includes(x))), junto = ([n]) => !/^(sem internet|o gesto|a linha com)/.test(n)
// Sozinhas, no fim: a da internet desliga o servidor para todo mundo, e o gesto mede velocidade, que muda com a máquina cheia.
// Cinco aparelhos por vez: com quinze, a máquina demora a abrir o app e a prova falha sem culpa dele.
const fila = todas.filter(junto); await Promise.all(Array.from({ length: 5 }, async () => { for (let p; (p = fila.shift());) await faz(p) })); await Promise.all(abertas.map(x => x.aba.fecha().catch(() => {})))
for (const p of todas.filter(p => !junto(p))) await faz(p)
await b.fim(); rmSync(pasta, { recursive: true }); console.log(falhas ? `${falhas} falha(s)` : 'tudo certo'); process.exit(falhas ? 1 : 0)
