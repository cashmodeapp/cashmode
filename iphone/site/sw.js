/* Guarda o app no aparelho. iphone/montar.py troca a linha abaixo por {arquivo: hash}. Cada arquivo é guardado com o hash:
   uma versão nova baixa só o que mudou, e a versão em uso continua inteira até a pessoa tocar em Atualizar. */
const ARQ = {}/*ARQ*/;
const CACHE = 'app-financeiro', raiz = self.registration.scope, chave = p => raiz + p + '?h=' + ARQ[p];
const hash = async b => [...new Uint8Array(await crypto.subtle.digest('SHA-256', b))].slice(0, 8).map(x => x.toString(16).padStart(2, '0')).join('');

/* Só guarda se o conteúdo for exatamente o desta versão (o servidor pode estar no meio de uma troca). */
async function baixa(p) {
  const r = await fetch(raiz + p, { cache: 'no-cache' }); if (!r.ok) return { r, certo: false };
  const certo = await hash(await r.clone().arrayBuffer()) === ARQ[p];
  if (certo) await (await caches.open(CACHE)).put(chave(p), r.clone());
  return { r, certo };
}
self.addEventListener('install', e => e.waitUntil((async () => {
  const c = await caches.open(CACHE);
  await Promise.all(Object.keys(ARQ).map(async p => { if (!await c.match(chave(p)) && !(await baixa(p)).certo) throw new Error('não baixei ' + p); }));
})()));
self.addEventListener('activate', e => e.waitUntil((async () => {
  const c = await caches.open(CACHE), vale = new Set(Object.keys(ARQ).map(chave));
  for (const k of await c.keys()) if (!vale.has(k.url)) await c.delete(k);
  await self.clients.claim();
})()));
self.addEventListener('fetch', e => {
  const u = new URL(e.request.url); if (e.request.method !== 'GET' || !u.href.startsWith(raiz)) return;
  const p = decodeURIComponent((u.origin + u.pathname).slice(raiz.length)) || 'index.html'; if (!(p in ARQ)) return;
  e.respondWith(caches.open(CACHE).then(c => c.match(chave(p))).then(r => r || baixa(p).then(x => x.r)));
});
self.addEventListener('message', e => {
  if (e.data === 'trocar') self.skipWaiting();
});
