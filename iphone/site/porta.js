/* A porta de entrada: no iPhone, só abre o app instalado na Tela de Início. Fora dela, o Safari apaga os dados de uma
   página parada há sete dias, e quem lançasse ali perderia tudo. Também guarda o app para funcionar sem internet. */
(function () {
  var u = navigator.userAgent, ios = /iPhone|iPad|iPod/.test(u) || /Macintosh/.test(u) && navigator.maxTouchPoints > 1;
  var dentro = navigator.standalone === true || matchMedia('(display-mode: standalone)').matches;
  if (!dentro && (ios || !/[?&]navegador/.test(location.search))) { location.replace('instalar.html'); return; }
  // A marca já vem na página. Na primeira vez deste aparelho ela se desenha, mas só quando o app está pronto embaixo; nas outras, sai na hora.
  var raiz = document.documentElement, vista = true;
  try { vista = !!localStorage.getItem('abertura'); } catch (e) {}
  window.volta = vista;
  // A aparência que a pessoa escolheu em Ajustes vale mais que a do celular: as regras de claro e escuro do app.css passam a valer sempre, ou nunca.
  window.tema = function (t) {
    var olha = function (regras) {
      for (var i = 0; i < regras.length; i++) {
        var r = regras[i];
        if (r.media && r.cssRules) {
          if (r.__m === undefined) r.__m = r.media.mediaText;
          if (/prefers-color-scheme/.test(r.__m)) r.media.mediaText = t === 'claro' || t === 'escuro' ? (/dark/.test(r.__m) === (t === 'escuro') ? 'all' : 'not all') : r.__m;
        }
        if (r.cssRules) olha(r.cssRules);
      }
    };
    for (var s = 0; s < document.styleSheets.length; s++) { try { olha(document.styleSheets[s].cssRules); } catch (e) {} }
    raiz.style.colorScheme = t === 'claro' ? 'light' : t === 'escuro' ? 'dark' : '';
  };
  try { var tema = localStorage.getItem('tema'); if (tema) window.tema(tema); } catch (e) {}
  if (!vista) raiz.classList.add('estreia');
  window.abertura = function () {
    var a = document.getElementById('abertura'), sai = function () { a.remove(); };
    if (!a) return;
    if (vista) return sai();
    try { localStorage.setItem('abertura', '1'); } catch (e) {}
    a.addEventListener('pointerdown', function (e) { e.preventDefault(); setTimeout(sai, 60); });
    if (matchMedia('(prefers-reduced-motion:reduce)').matches) return setTimeout(sai, 600);
    a.classList.add('anima'); setTimeout(sai, 2500);
  };
  if ('serviceWorker' in navigator) {
    var sw = navigator.serviceWorker, tinha = !!sw.controller;
    sw.register('sw.js').then(function (r) {
      var avisa = function () { if (r.waiting && tinha) faixa(r.waiting); };
      avisa();
      r.addEventListener('updatefound', function () { var n = r.installing; n && n.addEventListener('statechange', function () { if (n.state === 'installed') avisa(); }); });
      document.addEventListener('visibilitychange', function () { if (!document.hidden) r.update().catch(function () {}); });
    }).catch(function () {});
    sw.addEventListener('controllerchange', function () { if (tinha) location.reload(); });
  }
  // A troca de versão espera o toque: nunca recarrega no meio de um lançamento.
  function faixa(novo) {
    if (document.getElementById('versao')) return;
    var b = document.createElement('button'); b.id = 'versao'; b.type = 'button'; b.textContent = 'Versão nova. Tocar para atualizar';
    b.onclick = function () { b.textContent = 'Atualizando...'; novo.postMessage('trocar'); };
    document.body.appendChild(b);
  }
  var s = document.createElement('script'); s.type = 'module'; s.src = 'codigo/app.mjs'; document.head.appendChild(s);
})();
