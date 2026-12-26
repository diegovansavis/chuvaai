'use strict';
/* ChuvaAí — radar, previsão e veredito de guarda-chuva.
   Fontes grátis: Open-Meteo, RainViewer, INMET (via /api/inmet do Worker). */
const $ = id => document.getElementById(id);
const NATIVE = !!(window.ChuvaNative && window.ChuvaNative.isNative && window.ChuvaNative.isNative());
const PADRAO = { nome: 'Maringá, PR', lat: -23.42528, lon: -51.93861 };

/* ---------- Log de erros (rodapé, só neste aparelho) ----------
   Registra erro de script, rede e botão/intent que falha, com
   data/hora e versão. Sem dados pessoais nem localização exata:
   coordenadas e parâmetros de URL são apagados antes de guardar.
   Limite com rotação: guarda os 100 mais recentes. */
const LOG_CHAVE = 'chuvaai-log-erros';
const LOG_MAX = 100;
function versaoApp() {
  try { if (NATIVE && window.ChuvaNative.versionName) return window.ChuvaNative.versionName(); } catch (e) {}
  return '1.18-web';
}
function limparDadoSensivel(txt) {
  return String(txt == null ? '' : txt)
    .replace(/([?&](lat|lon|latitude|longitude)=)[^&\s]+/gi, '$1…')
    .replace(/-?\d{1,3}\.\d{4,}/g, '…') /* coordenada exata */
    .slice(0, 300);
}
function lerLog() {
  try { const v = JSON.parse(localStorage.getItem(LOG_CHAVE)); return Array.isArray(v) ? v : []; }
  catch (e) { return []; }
}
function registrarErro(tipo, mensagem) {
  try {
    const msg = limparDadoSensivel(mensagem);
    if (!msg) return;
    const log = lerLog();
    const ultimo = log[log.length - 1];
    if (ultimo && ultimo.tipo === tipo && ultimo.msg === msg) {
      ultimo.vezes = (ultimo.vezes || 1) + 1; /* repetido conta, não empilha */
    } else {
      log.push({ quando: new Date().toISOString(), versao: versaoApp(), tipo, msg });
    }
    while (log.length > LOG_MAX) log.shift();
    localStorage.setItem(LOG_CHAVE, JSON.stringify(log));
  } catch (e) {}
}
window.addEventListener('error', e => {
  registrarErro('script', (e.message || 'erro') + (e.filename ? ' @ ' + String(e.filename).split('/').pop() + ':' + e.lineno : ''));
});
window.addEventListener('unhandledrejection', e => {
  registrarErro('promessa', e.reason && e.reason.message ? e.reason.message : String(e.reason));
});
/* Rede: falha de fetch entra no log (só host+caminho, sem parâmetros). */
if (window.fetch) {
  const fetchOriginal = window.fetch.bind(window);
  window.fetch = function (entrada, opcoes) {
    return fetchOriginal(entrada, opcoes).then(r => {
      if (!r.ok) {
        try { const u = new URL(typeof entrada === 'string' ? entrada : entrada.url, location.href);
          registrarErro('rede', r.status + ' ' + u.host + u.pathname); } catch (e) {}
      }
      return r;
    }).catch(err => {
      try { const u = new URL(typeof entrada === 'string' ? entrada : entrada.url, location.href);
        registrarErro('rede', 'sem resposta de ' + u.host + u.pathname); } catch (e) {}
      throw err;
    });
  };
}
function textoLog() {
  const log = lerLog();
  if (!log.length) return 'ChuvaAí ' + versaoApp() + ' — nenhum erro registrado. 🎉';
  return 'Log de erros do ChuvaAí ' + versaoApp() + '\n' + log.map(e =>
    e.quando.replace('T', ' ').slice(0, 19) + ' [' + e.versao + '] ' + e.tipo + ': ' + e.msg
    + (e.vezes > 1 ? ' (x' + e.vezes + ')' : '')).join('\n');
}
async function copiarTexto(texto) {
  try { if (NATIVE && window.ChuvaNative.copyText && window.ChuvaNative.copyText(texto)) return true; } catch (e) {}
  try { await navigator.clipboard.writeText(texto); return true; } catch (e) { return false; }
}

let lugar = carregar('chuvaai-lugar', PADRAO);
let dados = null;
let radar = { frames: [], idx: 0, zoom: 7, tocando: true, timer: null, host: 'https://tilecache.rainviewer.com' };

function carregar(k, padrao) {
  try { const v = JSON.parse(localStorage.getItem(k)); return v && v.lat ? v : padrao; }
  catch (e) { return padrao; }
}
function salvar(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) {} }
function fmt(n, casas) {
  if (n === null || n === undefined || isNaN(n)) return '--';
  return Number(n).toFixed(casas || 0).replace('.', ',');
}
function horaDe(iso) { return iso ? iso.slice(11, 16) : '--:--'; }
function ehChuva(codigo) { return [51,53,55,56,57,61,63,65,66,67,80,81,82,95,96,99].includes(codigo); }
function ehTempestade(codigo) { return [95,96,99].includes(codigo); }
function iconeCodigo(c) {
  if (c === 0) return '☀️'; if (c <= 2) return '🌤️'; if (c === 3) return '☁️';
  if (c === 45 || c === 48) return '🌫️';
  if (c >= 51 && c <= 57) return '🌦️';
  if (c >= 61 && c <= 67) return '🌧️';
  if (c >= 71 && c <= 77) return '❄️';
  if (c >= 80 && c <= 82) return '🌦️';
  if (c >= 95) return '⛈️';
  return '🌡️';
}
function textoCodigo(c) {
  const mapa = {0:'Céu limpo',1:'Quase limpo',2:'Parcialmente nublado',3:'Nublado',
    45:'Neblina',48:'Neblina',51:'Garoa fraca',53:'Garoa',55:'Garoa forte',
    56:'Garoa gelada',57:'Garoa gelada',61:'Chuva fraca',63:'Chuva',65:'Chuva forte',
    66:'Chuva gelada',67:'Chuva gelada',71:'Neve fraca',73:'Neve',75:'Neve forte',
    77:'Granizo miúdo',80:'Pancadas fracas',81:'Pancadas de chuva',82:'Pancadas fortes',
    85:'Neve',86:'Neve',95:'Tempestade',96:'Tempestade com granizo',99:'Tempestade com granizo'};
  return mapa[c] || 'Tempo variável';
}

/* ---------- Veredito ---------- */
function analisar(d) {
  const agora = new Date(d.current.time);
  const m = d.minutely_15;
  const blocos = [];
  for (let i = 0; i < m.time.length; i++) {
    const t = new Date(m.time[i]);
    if (t >= new Date(agora.getTime() - 15 * 60000) && t <= new Date(agora.getTime() + 3 * 3600000)) {
      blocos.push({ t, mm: m.precipitation[i] || 0, chance: m.precipitation_probability[i] || 0, codigo: m.weather_code[i] });
    }
  }
  const chovendoAgora = (d.current.precipitation || 0) > 0 || ehChuva(d.current.weather_code);
  const total3h = blocos.reduce((s, b) => s + b.mm, 0);
  const chanceMax = blocos.reduce((s, b) => Math.max(s, b.chance), 0);
  const primeiro = blocos.find(b => b.mm >= 0.1 || (b.chance >= 60 && ehChuva(b.codigo)));
  const tempestade = blocos.some(b => ehTempestade(b.codigo)) || ehTempestade(d.current.weather_code);
  // quando para: primeiro bloco seco depois de chover
  let para = null;
  if (chovendoAgora || primeiro) {
    const inicio = primeiro ? blocos.indexOf(primeiro) : 0;
    for (let i = inicio; i < blocos.length; i++) {
      if (blocos[i].mm < 0.05 && blocos[i].chance < 40) { para = blocos[i]; break; }
    }
  }
  let titulo, detalhe, capa, capaClasse;
  if (tempestade && (chovendoAgora || (primeiro && primeiro.t - agora <= 3600000))) {
    titulo = '⛈️ Tempestade na área!';
    detalhe = chovendoAgora
      ? 'Está chovendo com trovoadas agora. Cuidado com pista molhada, vento e descargas elétricas.'
      : 'Tempestade prevista para perto das ' + horaDe(primeiro.t.toISOString()) + '. Se der, espera passar.';
    capa = '☂️ Levar guarda-chuva — e muita atenção'; capaClasse = 'levar';
  } else if (chovendoAgora) {
    titulo = '🌧️ Está chovendo agora';
    detalhe = 'Chuva de ' + fmt(d.current.precipitation, 1) + ' mm no momento'
      + (para ? ', deve parar por volta das ' + horaDe(para.t.toISOString()) + '.' : ' e continua nas próximas horas.')
      + ' Total previsto nas próximas 3h: ' + fmt(total3h, 1) + ' mm.';
    capa = '☂️ Levar guarda-chuva ou capa'; capaClasse = 'levar';
  } else if (primeiro && primeiro.t - agora <= 3 * 3600000) {
    const minutos = Math.max(0, Math.round((primeiro.t - agora) / 60000));
    titulo = '🌦️ Chuva chegando';
    detalhe = 'Deve começar por volta das ' + horaDe(primeiro.t.toISOString())
      + (minutos <= 90 ? ' (daqui a uns ' + minutos + ' min)' : '')
      + (para ? ' e parar perto das ' + horaDe(para.t.toISOString()) : '')
      + '. Total nas próximas 3h: ' + fmt(total3h, 1) + ' mm, chance de até ' + fmt(chanceMax) + '%.';
    capa = '☂️ Levar guarda-chuva ou capa'; capaClasse = 'levar';
  } else if (chanceMax >= 30 || total3h >= 0.2) {
    titulo = '🌤️ Sem chuva por enquanto';
    detalhe = 'Nas próximas 3 horas a chance chega a ' + fmt(chanceMax)
      + '%. Pode cair uma pancada isolada, mas nada certo.';
    capa = '☂️ Guarda-chuva na bolsa, por precaução'; capaClasse = 'bau';
  } else {
    titulo = '☀️ Sem chuva nas próximas horas';
    detalhe = 'Chance de chuva de no máximo ' + fmt(chanceMax) + '% nas próximas 3 horas. Pode sair tranquilo.';
    capa = '✅ Sem guarda-chuva'; capaClasse = 'sem';
  }
  return { titulo, detalhe, capa, capaClasse, blocos: blocos.slice(0, 8) };
}

/* ---------- Aviso de sol forte (índice UV) ---------- */
function analisarSol(d) {
  const c = d.current;
  if (!c || c.is_day === 0) return null;
  if ((c.precipitation || 0) > 0 || ehChuva(c.weather_code) || c.weather_code === 3) return null;
  const h = d.hourly;
  if (!h || !h.uv_index) return null;
  const agora = new Date(c.time);
  const hoje = c.time.slice(0, 10);
  let pico = null, atual = null;
  for (let i = 0; i < h.time.length; i++) {
    if (!h.time[i].startsWith(hoje)) continue;
    const uv = h.uv_index[i];
    if (uv == null) continue;
    const t = new Date(h.time[i]);
    if (t <= agora) atual = { uv, hora: h.time[i] };
    if (t >= new Date(agora.getTime() - 3600000) && (!pico || uv > pico.uv)) pico = { uv, hora: h.time[i] };
  }
  if (!pico || pico.uv < 6) return null;
  const nivel = pico.uv >= 11 ? 'extremo' : pico.uv >= 8 ? 'muito alto' : 'alto';
  const jaPassou = new Date(pico.hora) < new Date(agora.getTime() - 3600000);
  const quando = jaPassou || (atual && atual.uv >= 6)
    ? 'agora' : 'por volta das ' + horaDe(pico.hora);
  return '☀️ Sol forte hoje: índice UV ' + nivel + ' (' + fmt(pico.uv) + ') ' + quando +
    '. Passa protetor e procura sombra.';
}

/* ---------- Tema: claro e clean e o padrao; escuro opcional ---------- */
function aplicarTema() {
  const escuro = localStorage.getItem('chuvaai-tema') === 'escuro';
  document.body.classList.toggle('escuro', escuro);
  const t = $('toggleTemaEscuro'); if (t) t.checked = escuro;
}
$('toggleTemaEscuro').addEventListener('change', () => {
  localStorage.setItem('chuvaai-tema', $('toggleTemaEscuro').checked ? 'escuro' : 'claro');
  aplicarTema();
});
aplicarTema();

/* Nuvenzinha fofa animada em SVG (desenho nosso): nuvem branca
   balancando, pingos caindo e raio amarelo piscando. */
function svgTempo(cod, dia) {
  /* Desenho nosso, caprichado: nuvem branca fofa com sombra suave,
     pingos em cascata, raio amarelo e solzinho com raios girando.
     Animacao CSS na GPU (transform/opacity), fluida de verdade. */
  const nuvem = (cor) => '<g class="svg-nuvem">'
    + '<g fill="rgba(38,65,82,.28)" transform="translate(0,3)">'
    + '<circle cx="30" cy="35" r="13"/><circle cx="47" cy="27" r="17"/>'
    + '<circle cx="63" cy="35" r="13"/><rect x="23" y="33" width="48" height="14" rx="7"/></g>'
    + '<g fill="' + cor + '">'
    + '<circle cx="30" cy="34" r="13"/><circle cx="47" cy="26" r="17"/>'
    + '<circle cx="63" cy="34" r="13"/><rect x="23" y="32" width="48" height="14" rx="7"/></g>'
    + '<circle cx="41" cy="21" r="9" fill="rgba(255,255,255,.55)"/></g>';
  const pingos = '<g stroke="#29b6f6" stroke-width="3.6" stroke-linecap="round">'
    + [27, 37, 47, 57, 67].map((x, i) =>
        '<line class="svg-pingo p' + (i + 1) + '" x1="' + x + '" y1="50" x2="'
        + (x - 2.5) + '" y2="58"/>').join('') + '</g>';
  const raio = '<polygon class="svg-raio" fill="#ffd600" stroke="#f59e0b" stroke-width="1.2" '
    + 'stroke-linejoin="round" points="51,43 39,61 47,61 41,74 60,54 51,54 58,43"/>';
  const raiosSol = [0,45,90,135,180,225,270,315].map(a => {
      const r = a * Math.PI / 180;
      return '<line x1="' + (47 + Math.cos(r) * 21).toFixed(1) + '" y1="'
        + (36 + Math.sin(r) * 21).toFixed(1) + '" x2="'
        + (47 + Math.cos(r) * 30).toFixed(1) + '" y2="'
        + (36 + Math.sin(r) * 30).toFixed(1) + '"/>';
    }).join('');
  const sol = '<circle class="svg-halo" cx="47" cy="36" r="27" fill="rgba(255,196,0,.22)"/>'
    + '<g class="svg-sol" stroke="#ffb300" stroke-width="4.4" stroke-linecap="round">'
    + raiosSol + '</g>'
    + '<circle class="svg-sol-centro" cx="47" cy="36" r="16.5" fill="#ffc400"/>'
    + '<circle cx="41" cy="30" r="9" fill="#ffd54f"/>'
    + '<circle cx="38" cy="27" r="4.5" fill="#ffecb3"/>';
  const solPequeno = '<g class="svg-sol" stroke="#ffb300" stroke-width="3.6" stroke-linecap="round">'
    + [0,60,120,180,240,300].map(a => {
        const r = a * Math.PI / 180;
        return '<line x1="' + (28 + Math.cos(r) * 14).toFixed(1) + '" y1="'
          + (22 + Math.sin(r) * 14).toFixed(1) + '" x2="'
          + (28 + Math.cos(r) * 19).toFixed(1) + '" y2="'
          + (22 + Math.sin(r) * 19).toFixed(1) + '"/>';
      }).join('') + '</g><circle cx="28" cy="22" r="11" fill="#ffc400"/>'
    + '<circle cx="24" cy="18" r="5.5" fill="#ffd54f"/>';
  const lua = '<g class="svg-lua"><path d="M58 10a25 25 0 1 0 15 36A28 28 0 0 1 58 10z" fill="#ffe082"/></g>'
    + '<circle class="svg-estrela" cx="76" cy="15" r="3" fill="#f9a825"/>'
    + '<circle class="svg-estrela p2" cx="85" cy="31" r="2.4" fill="#f9a825"/>'
    + '<circle class="svg-estrela p3" cx="70" cy="42" r="2" fill="#f9a825"/>';
  let cena;
  if (ehTempestade(cod)) cena = nuvem('#607d8b') + pingos + raio;
  else if (ehChuva(cod)) cena = nuvem('#78909c') + pingos;
  else if (cod === 3 || cod === 45 || cod === 48)
    cena = '<g transform="translate(6,-4) scale(.92)">' + nuvem('#546e7a') + '</g>' + nuvem('#78909c');
  else if (cod >= 71 && cod <= 77) cena = nuvem('#78909c') + [27,47,67].map((x,i)=>'<circle class="svg-estrela p'+(i+1)+'" cx="'+x+'" cy="60" r="3" fill="#4fc3f7"/>').join('');
  else if (cod >= 1 && cod <= 2) cena = (dia ? solPequeno : lua) + nuvem('#78909c');
  else cena = dia ? sol : lua;
  return '<svg viewBox="0 0 94 78" aria-hidden="true">' + cena + '</svg>';
}

/* Desenhinho animado pequeno pros cartoes de hora e dos dias
   (pedido de Diego 25/12/2026 18h35): mesmo desenho do cartao
   Agora, em miniatura — solzinho girando, nuvem balancando,
   pingos caindo e raio piscando. */
function iconeAnimado(cod, dia) {
  return '<span class="icone-anim">' + svgTempo(cod, dia) + '</span>';
}
/* Gotinha pingando ao lado da chance/mm. */
function gotinha() {
  return '<svg class="gotinha" viewBox="0 0 24 24" aria-hidden="true">'
    + '<path d="M12 2.5C12 2.5 5.5 10 5.5 14.5a6.5 6.5 0 0 0 13 0C18.5 10 12 2.5 12 2.5z" fill="#29b6f6"/>'
    + '<ellipse cx="9.5" cy="14.5" rx="1.8" ry="2.6" fill="rgba(255,255,255,.65)"/></svg>';
}

/* ---------- Render ---------- */
function renderizar(d, deCache) {
  dados = d;
  $('cidadeAtual').textContent = lugar.nome;
  const v = analisar(d);
  $('vereditoTitulo').textContent = v.titulo;
  $('vereditoDetalhe').textContent = v.detalhe;
  const capaEl = $('vereditoCapa');
  capaEl.hidden = false; capaEl.textContent = v.capa; capaEl.className = 'capa ' + v.capaClasse;
  const sol = analisarSol(d);
  const solEl = $('avisoSol');
  if (solEl) { solEl.hidden = !sol; solEl.textContent = sol || ''; }
  const c = d.current;
  $('tempAgora').textContent = fmt(c.temperature_2m) + '°';
  $('condicaoAgora').textContent = iconeCodigo(c.weather_code) + ' ' + textoCodigo(c.weather_code);
  const anim = $('animAgora');
  if (anim) {
    const cod = c.weather_code, dia = c.is_day !== 0;
    anim.innerHTML = svgTempo(cod, dia);
    anim.className = 'anim-tempo';
  }
  $('sensacao').textContent = fmt(c.apparent_temperature) + '°';
  if (d.daily && d.daily.temperature_2m_min && d.daily.temperature_2m_max)
    $('minMaxHoje').textContent = fmt(d.daily.temperature_2m_min[0]) + '° / ' + fmt(d.daily.temperature_2m_max[0]) + '°';
  $('umidade').textContent = fmt(c.relative_humidity_2m) + '%';
  $('vento').textContent = fmt(c.wind_speed_10m) + ' km/h';
  $('rajadas').textContent = fmt(c.wind_gusts_10m) + ' km/h';
  $('chuvaAgora').textContent = fmt(c.precipitation, 1) + ' mm';
  $('horaAtualizacao').textContent = horaDe(c.time);
  // nowcast
  const maxMm = Math.max(0.5, ...v.blocos.map(b => b.mm));
  $('nowcast').innerHTML = v.blocos.map(b =>
    '<div class="bloco' + (b.mm >= 1 ? ' forte' : '') + '">' +
    '<div class="barra-wrap"><div class="barra" style="height:' + Math.max(4, b.mm / maxMm * 100) + '%"></div></div>' +
    '<div class="chance">' + fmt(b.chance) + '%</div>' +
    '<div class="hora">' + horaDe(b.t.toISOString()) + '</div></div>').join('');
  // próximas 24h: faixa rolavel com a curva da temperatura
  // (topo do app, pedido de Diego 25/12/2026 18h46)
  const agora = new Date(c.time);
  const h = d.hourly; const pontos = [];
  for (let i = 0; i < h.time.length && pontos.length < 24; i++) {
    if (new Date(h.time[i]) < new Date(agora.getTime() - 3600000)) continue;
    pontos.push({ hora: horaDe(h.time[i]), horaNum: new Date(h.time[i]).getHours(),
      temp: h.temperature_2m[i], cod: h.weather_code[i],
      chance: h.precipitation_probability[i], mm: h.precipitation[i] });
  }
  if (pontos.length) {
    const COL = 74, ALT = 66, TOPO = 24;
    const temps = pontos.map(p => p.temp);
    let tMin = Math.min(...temps), tMax = Math.max(...temps);
    if (tMax - tMin < 4) { tMax += 2; tMin -= 2; }
    const xDe = i => i * COL + COL / 2;
    const yDe = t => TOPO + (tMax - t) / (tMax - tMin) * ALT;
    const largura = pontos.length * COL, alturaSvg = TOPO + ALT + 14;
    const linha = pontos.map((p, i) => xDe(i).toFixed(1) + ',' + yDe(p.temp).toFixed(1)).join(' ');
    const area = xDe(0).toFixed(1) + ',' + alturaSvg + ' ' + linha + ' ' +
      xDe(pontos.length - 1).toFixed(1) + ',' + alturaSvg;
    let html = '<div class="curva-inner" style="width:' + largura + 'px">' +
      '<svg class="curva-svg" width="' + largura + '" height="' + alturaSvg + '" aria-hidden="true">' +
      '<polygon class="curva-area" points="' + area + '"/>' +
      '<polyline class="curva-linha" points="' + linha + '"/>' +
      pontos.map((p, i) => '<circle class="curva-ponto" cx="' + xDe(i).toFixed(1) +
        '" cy="' + yDe(p.temp).toFixed(1) + '" r="4"/>').join('') + '</svg>';
    html += pontos.map((p, i) =>
      '<span class="curva-temp" style="left:' + xDe(i) + 'px;top:' + Math.max(0, yDe(p.temp) - 24) + 'px">' +
      fmt(p.temp) + '°</span>').join('');
    html += '<div class="curva-colunas" style="padding-top:' + alturaSvg + 'px">' +
      pontos.map(p => '<div class="curva-col">' +
        '<div class="icone">' + iconeAnimado(p.cod, p.horaNum >= 6 && p.horaNum < 18) + '</div>' +
        '<div class="h">' + p.hora + '</div>' +
        ((p.chance || 0) >= 10 || (p.mm || 0) > 0
          ? '<div class="c">' + gotinha() + ' ' + fmt(p.chance) + '%</div>' +
            ((p.mm || 0) > 0 ? '<div class="mm">' + fmt(p.mm, 1) + ' mm</div>' : '')
          : '<div class="c c-vazia">·</div>') +
        '</div>').join('') + '</div></div>';
    $('horas').innerHTML = html;
  }
  // 7 dias
  const diasSemana = ['domingo','segunda','terça','quarta','quinta','sexta','sábado'];
  $('dias').innerHTML = d.daily.time.map((dia, i) => {
    const dt = new Date(dia + 'T12:00:00');
    const nome = i === 0 ? 'Hoje' : i === 1 ? 'Amanhã' : diasSemana[dt.getDay()];
    return '<div class="dia"><div class="nome">' + iconeAnimado(d.daily.weather_code[i], true) + nome +
      '<small>' + textoCodigo(d.daily.weather_code[i]) + '</small></div>' +
      '<div class="temps">' + fmt(d.daily.temperature_2m_max[i]) + '° <small>/ ' + fmt(d.daily.temperature_2m_min[i]) + '°</small></div>' +
      '<div class="chuva-dia">' + gotinha() + ' ' + fmt(d.daily.precipitation_probability_max[i]) + '%<br>' +
      fmt(d.daily.precipitation_sum[i], 1) + ' mm</div></div>';
  }).join('');
  const off = $('avisoOffline');
  if (deCache) {
    off.hidden = false;
    $('avisoOfflineTexto').textContent = '⚠️ Sem internet agora — mostrando a última previsão baixada (' +
      horaDe(c.time) + ').';
  } else off.hidden = true;
}

async function buscarPrevisao() {
  const btn = $('btnAtualizar'); btn.classList.add('girando');
  const url = 'https://api.open-meteo.com/v1/forecast?latitude=' + lugar.lat + '&longitude=' + lugar.lon +
    '&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,is_day,wind_speed_10m,wind_gusts_10m' +
    '&minutely_15=precipitation,precipitation_probability,weather_code' +
    '&hourly=temperature_2m,precipitation_probability,precipitation,weather_code,uv_index' +
    '&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max,uv_index_max' +
    '&timezone=auto&forecast_days=7';
  try {
    const r = await fetch(url);
    if (!r.ok) throw new Error('HTTP ' + r.status);
    const d = await r.json();
    salvar('chuvaai-cache', { lugar, dados: d, quando: Date.now() });
    renderizar(d, false);
  } catch (e) {
    const cache = (() => { try { return JSON.parse(localStorage.getItem('chuvaai-cache')); } catch (x) { return null; } })();
    if (cache && cache.dados) { lugar = cache.lugar || lugar; renderizar(cache.dados, true); }
    else {
      $('vereditoTitulo').textContent = '⚠️ Não consegui buscar a previsão';
      $('vereditoDetalhe').textContent = 'Confere sua internet e toca em Tentar de novo. Não vou inventar dado de clima.';
      $('avisoOffline').hidden = false;
      $('avisoOfflineTexto').textContent = '⚠️ Sem previsão por enquanto.';
    }
  } finally { btn.classList.remove('girando'); }
}

/* ---------- INMET ---------- */
async function buscarInmet() {
  try {
    let avisos = null;
    try {
      const r = await fetch('/api/inmet?lat=' + lugar.lat + '&lon=' + lugar.lon);
      if (r.ok) avisos = (await r.json()).avisos;
    } catch (e) {}
    if (!avisos) { // fora do Worker (teste local): direto no INMET
      const r = await fetch('https://apiprevmet3.inmet.gov.br/avisos/ativos');
      const d = await r.json();
      avisos = [...(d.hoje || []), ...(d.futuro || [])]
        .filter(a => pontoNoPoligono(lugar.lon, lugar.lat, a.poligono))
        .map(a => ({ descricao: a.descricao, severidade: a.severidade, cor: a.aviso_cor,
          inicio: a.inicio, fim: a.fim, riscos: (a.riscos || [])[0] || '' }));
    }
    const sec = $('avisosInmet');
    if (!avisos.length) { sec.hidden = true; return; }
    sec.hidden = false;
    $('listaInmet').innerHTML = avisos.map(a => {
      const cor = a.cor || '#FFFE00';
      return '<div class="inmet" style="border-color:' + cor + ';background:' + cor + '22">' +
        '<h4>⚠️ ' + a.descricao + ' — ' + a.severidade + '</h4>' +
        '<p class="validade">Vale de ' + formatarDataHora(a.inicio) + ' até ' + formatarDataHora(a.fim) + '</p>' +
        (a.riscos ? '<p>' + a.riscos + '</p>' : '') + '</div>';
    }).join('');
  } catch (e) { $('avisosInmet').hidden = true; }
}
function formatarDataHora(s) {
  if (!s) return '';
  const m = s.match(/(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})/);
  return m ? m[3] + '/' + m[2] + ' às ' + m[4] + ':' + m[5] : s;
}
function pontoNoPoligono(x, y, poligonoJson) {
  try {
    const poly = JSON.parse(poligonoJson).coordinates[0];
    let dentro = false;
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
      const xi = poly[i][0], yi = poly[i][1], xj = poly[j][0], yj = poly[j][1];
      if (((yi > y) !== (yj > y)) && (x < (xj - xi) * (y - yi) / (yj - yi) + xi)) dentro = !dentro;
    }
    return dentro;
  } catch (e) { return false; }
}

/* ---------- Radar (tiles OSM + RainViewer) ---------- */
function lonParaTileX(lon, z) { return (lon + 180) / 360 * Math.pow(2, z); }
function latParaTileY(lat, z) {
  const rad = lat * Math.PI / 180;
  return (1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2 * Math.pow(2, z);
}
const tileCache = {};
function pegarTile(url) {
  if (tileCache[url]) return tileCache[url];
  const img = new Image(); img.crossOrigin = 'anonymous';
  const p = new Promise(res => { img.onload = () => res(img); img.onerror = () => res(null); img.src = url; });
  tileCache[url] = p; return p;
}
async function desenharRadar() {
  const canvas = $('radar'), ctx = canvas.getContext('2d');
  const W = canvas.width, H = canvas.height, z = radar.zoom, tile = 256;
  const cx = lonParaTileX(lugar.lon, z) * tile, cy = latParaTileY(lugar.lat, z) * tile;
  const frame = radar.frames[radar.idx];
  ctx.fillStyle = '#0a141f'; ctx.fillRect(0, 0, W, H);
  const x0 = Math.floor((cx - W / 2) / tile), x1 = Math.floor((cx + W / 2) / tile);
  const y0 = Math.floor((cy - H / 2) / tile), y1 = Math.floor((cy + H / 2) / tile);
  const desenhos = [];
  for (let tx = x0; tx <= x1; tx++) for (let ty = y0; ty <= y1; ty++) {
    const px = tx * tile - (cx - W / 2), py = ty * tile - (cy - H / 2);
    const n = Math.pow(2, z), txx = ((tx % n) + n) % n;
    desenhos.push(pegarTile('https://tile.openstreetmap.org/' + z + '/' + txx + '/' + ty + '.png')
      .then(img => { if (img) { ctx.globalAlpha = 0.75; ctx.drawImage(img, px, py, tile, tile); ctx.globalAlpha = 1; } }));
  }
  await Promise.all(desenhos);
  if (frame) {
    const sobre = [];
    for (let tx = x0; tx <= x1; tx++) for (let ty = y0; ty <= y1; ty++) {
      const px = tx * tile - (cx - W / 2), py = ty * tile - (cy - H / 2);
      const n = Math.pow(2, z), txx = ((tx % n) + n) % n;
      sobre.push(pegarTile(radar.host + frame.path + '/256/' + z + '/' + txx + '/' + ty + '/2/1_1.png')
        .then(img => { if (img) ctx.drawImage(img, px, py, tile, tile); }));
    }
    await Promise.all(sobre);
    const quando = new Date(frame.time * 1000);
    $('radarHora').textContent = '🕐 ' + quando.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
  }
  // marcador de onde a pessoa está
  ctx.beginPath(); ctx.arc(W / 2, H / 2, 11, 0, 7);
  ctx.fillStyle = '#ffc400'; ctx.fill();
  ctx.lineWidth = 4; ctx.strokeStyle = '#0b0f14'; ctx.stroke();
  ctx.beginPath(); ctx.arc(W / 2, H / 2, 4, 0, 7); ctx.fillStyle = '#0b0f14'; ctx.fill();
}
async function iniciarRadar() {
  try {
    const r = await fetch('https://api.rainviewer.com/public/weather-maps.json');
    const d = await r.json();
    radar.host = d.host || radar.host;
    radar.frames = (d.radar && d.radar.past || []).slice(-8);
    radar.idx = radar.frames.length - 1;
    if (!radar.frames.length) throw new Error('sem frames');
    await desenharRadar();
    clearInterval(radar.timer);
    radar.timer = setInterval(async () => {
      if (!radar.tocando || document.hidden) return;
      radar.idx = (radar.idx + 1) % radar.frames.length;
      await desenharRadar();
    }, 900);
  } catch (e) {
    $('radarHora').textContent = '⚠️ Radar indisponível agora';
    desenharRadar();
  }
}

/* ---------- Cidade / GPS ---------- */
function trocarLugar(novo) {
  lugar = novo; salvar('chuvaai-lugar', lugar);
  pintarBannerBairro();
  $('resultadosCidade').innerHTML = '';
  if (NATIVE && alertaLigado()) window.ChuvaNative.setAlertPlace(lugar.lat, lugar.lon, lugar.nome);
  if (NATIVE && window.ChuvaNative.setWidgetPlace) window.ChuvaNative.setWidgetPlace(lugar.lat, lugar.lon, lugar.nome);
  buscarPrevisao(); buscarInmet(); iniciarRadar();
}
async function enderecoExato(lat, lon) {
  // Nominatim/OpenStreetMap: rua, numero aproximado e bairro de verdade.
  // Cache por coordenada arredondada para respeitar uso razoavel da fonte.
  const chave = 'chuvaai-endereco-' + lat.toFixed(3) + ',' + lon.toFixed(3);
  try { const c = JSON.parse(localStorage.getItem(chave)); if (c) return c; } catch (e) {}
  const r = await fetch('https://nominatim.openstreetmap.org/reverse?lat=' + lat +
    '&lon=' + lon + '&format=jsonv2&zoom=18&addressdetails=1',
    { headers: { 'Accept-Language': 'pt-BR' } });
  if (!r.ok) throw new Error('HTTP ' + r.status);
  const d = await r.json(); const a = d.address || {};
  const rua = a.road || a.pedestrian || a.footway || '';
  const numero = a.house_number ? ', ' + a.house_number : '';
  const bairro = a.suburb || a.neighbourhood || a.quarter || '';
  const cidade = a.city || a.town || a.village || a.municipality || '';
  const uf = (a['ISO3166-2-lvl4'] || '').split('-').pop();
  const rotulo = [rua + numero, bairro, cidade + (uf ? ', ' + uf : '')].filter(Boolean).join(' — ');
  const resultado = { rotulo: rotulo || 'Minha localização', bairro, cidade };
  try { localStorage.setItem(chave, JSON.stringify(resultado)); } catch (e) {}
  return resultado;
}
function temBairro() { return lugar.nome.includes('—'); }
function pintarBannerBairro() {
  const cartao = $('cartaoBairro'); if (!cartao) return;
  cartao.hidden = !(NATIVE && !temBairro()
    && !localStorage.getItem('chuvaai-bairro-dispensado'));
}
/* Ponte nativa 1.29: o Android pega a localização e entrega aqui.
   A WebView não reflete a permissão do app em navigator.permissions,
   por isso o GPS silencioso da 1.28 nunca disparava no POCO. */
window.__chuvaLocalizacao = async (lat, lon) => {
  $('btnGps').textContent = 'Usar minha localização';
  let nome = 'Minha localização';
  try { nome = (await enderecoExato(lat, lon)).rotulo; } catch (e) {}
  trocarLugar({ nome, lat, lon, gps: true });
};
window.__chuvaLocalizacaoErro = motivo => {
  $('btnGps').textContent = 'Usar minha localização';
  if (motivo === 'negada' || motivo === 'sem-permissao') {
    localStorage.removeItem('chuvaai-bairro-dispensado');
    pintarBannerBairro();
  }
};
function usarGps(silencioso) {
  if (NATIVE && window.ChuvaNative.requestLocation) {
    if (!silencioso) $('btnGps').textContent = '📍 Localizando…';
    window.ChuvaNative.requestLocation(!!silencioso);
    return;
  }
  if (!navigator.geolocation) {
    if (!silencioso) alert('Este aparelho não liberou localização. Busca a cidade pelo nome.');
    return;
  }
  if (!silencioso) $('btnGps').textContent = '📍 Localizando…';
  navigator.geolocation.getCurrentPosition(async pos => {
    $('btnGps').textContent = 'Usar minha localização';
    const lat = pos.coords.latitude, lon = pos.coords.longitude;
    let nome = 'Minha localização';
    try { nome = (await enderecoExato(lat, lon)).rotulo; } catch (e) {}
    trocarLugar({ nome, lat, lon, gps: true });
  }, () => {
    $('btnGps').textContent = 'Usar minha localização';
    if (!silencioso) alert('Não consegui pegar sua localização. Confere se a permissão de localização está liberada, ou busca a cidade pelo nome.');
  }, { timeout: 12000, maximumAge: 120000 });
}
$('btnGps').addEventListener('click', () => usarGps(false));
$('btnBairro').addEventListener('click', () => usarGps(false));
$('btnBairroFechar').addEventListener('click', () => {
  localStorage.setItem('chuvaai-bairro-dispensado', '1'); pintarBannerBairro();
});
async function buscarCidade() {
  const q = $('inputCidade').value.trim();
  if (q.length < 2) return;
  $('resultadosCidade').innerHTML = '<p class="legenda">Buscando…</p>';
  try {
    const r = await fetch('https://geocoding-api.open-meteo.com/v1/search?name=' +
      encodeURIComponent(q) + '&count=6&language=pt&format=json');
    const d = await r.json();
    const lista = (d.results || []).filter(x => x.country_code === 'BR');
    const usar = lista.length ? lista : (d.results || []);
    if (!usar.length) { $('resultadosCidade').innerHTML = '<p class="legenda">Não achei essa cidade. Confere o nome.</p>'; return; }
    $('resultadosCidade').innerHTML = '';
    usar.forEach(c => {
      const b = document.createElement('button');
      b.className = 'resultado-cidade';
      b.innerHTML = c.name + '<small>' + [c.admin1, c.country].filter(Boolean).join(' · ') + '</small>';
      b.addEventListener('click', () => trocarLugar({
        nome: c.name + (c.admin1 ? ', ' + c.admin1 : ''), lat: c.latitude, lon: c.longitude }));
      $('resultadosCidade').appendChild(b);
    });
  } catch (e) {
    $('resultadosCidade').innerHTML = '<p class="legenda">⚠️ Busca falhou. Confere a internet.</p>';
  }
}
$('btnBuscar').addEventListener('click', buscarCidade);
$('inputCidade').addEventListener('keydown', e => { if (e.key === 'Enter') buscarCidade(); });

/* ---------- Alerta de chuva ---------- */
function alertaLigado() { return localStorage.getItem('chuvaai-alerta') === '1'; }
function pintarAlerta() {
  const btn = $('btnAlerta'), ligado = alertaLigado();
  btn.textContent = ligado ? '✅ Alerta ligado — tocar para desligar' : 'Ligar o alerta';
  btn.classList.toggle('ligado', ligado);
  $('alertaStatus').textContent = !NATIVE
    ? 'No navegador o alerta só funciona com esta página aberta. No aplicativo Android ele avisa com a tela bloqueada.'
    : ligado
      ? 'Vigiando o céu de ' + lugar.nome + ' a cada 10 minutos. Para não atrasar, deixe a bateria do app sem restrições.'
      : 'Desligado. Ligue para o celular avisar antes de a chuva chegar.';
  $('btnBateria').hidden = !(NATIVE && ligado && window.ChuvaNative.batteryRestricted && window.ChuvaNative.batteryRestricted());
}
$('btnAlerta').addEventListener('click', () => {
  const ligar = !alertaLigado();
  localStorage.setItem('chuvaai-alerta', ligar ? '1' : '0');
  if (NATIVE) {
    window.ChuvaNative.setAlertEnabled(ligar, lugar.lat, lugar.lon, lugar.nome);
    window.ChuvaNative.setAlertSound($('toggleSom').checked);
  } else if (ligar && 'Notification' in window) {
    Notification.requestPermission();
  }
  pintarAlerta(); pintarWidget();
});
$('toggleSom').addEventListener('change', () => {
  localStorage.setItem('chuvaai-alerta-som', $('toggleSom').checked ? '1' : '0');
  if (NATIVE) window.ChuvaNative.setAlertSound($('toggleSom').checked);
});
$('btnBateria').addEventListener('click', () => {
  try {
    if (NATIVE && window.ChuvaNative.requestBattery) { window.ChuvaNative.requestBattery(); return; }
  } catch (e) {}
  alert('Abra Configurações → Apps → ChuvaAí → Bateria e marque "Sem restrições".');
});

/* ---------- Tutorial guiado (pedido de Diego, 25/12/2026) ----------
   Um passo por vez, botão grande abrindo direto a tela certa do
   Android: notificações, alerta, bateria sem restrições, avisos do
   Google e widget (opcional, com Pular claro — sem precisar rolar a
   tela principal até embaixo pra achar o botão do widget).
   Marca o que já está feito quando dá pra detectar e não repete
   depois de concluído/pulado; fica acessível no rodapé. */
/* Pacote por marca (pedido de Diego, 25/12/2026): os caminhos foram
   pensados no POCO dele, mas Samsung, Motorola e outros têm telas e
   nomes diferentes, e a versão do Android muda os lugares. Os
   atalhos oficiais do Android abrem a tela certa em qualquer marca;
   quando a marca esconde/desvia a tela, entra a dica com os nomes
   exatos daquela marca. */
function classificarMarca(info) {
  const t = String(info || '').toLowerCase();
  if (t.includes('samsung')) return 'samsung';
  if (t.includes('motorola') || t.includes('moto')) return 'motorola';
  if (t.includes('xiaomi') || t.includes('redmi') || t.includes('poco')) return 'xiaomi';
  return 'generico';
}
let marcaCache = null;
function marcaAparelho() {
  if (marcaCache) return marcaCache;
  let info = '';
  try { if (NATIVE && window.ChuvaNative.deviceInfo) info = window.ChuvaNative.deviceInfo(); } catch (e) {}
  marcaCache = classificarMarca(info);
  return marcaCache;
}
const DICAS_MARCA = {
  notificacoes: {
    samsung: 'No Samsung, se as categorias não aparecerem: Configurações → Notificações → Configurações avançadas → ligue "Gerenciar categorias de notificação de cada app".',
    motorola: 'No Motorola: Configurações → Apps → ChuvaAí → Notificações → ligue "Mostrar notificações".',
    xiaomi: 'No Xiaomi/POCO/Redmi: Configurações → Apps → ChuvaAí → Notificações → ligue "Mostrar notificações".',
    generico: 'Se precisar: Configurações → Apps → ChuvaAí → Notificações → ligue as notificações.',
  },
  bateria: {
    samsung: 'No Samsung: se o diálogo não abrir, Configurações → Aplicativos → ChuvaAí → Bateria → "Sem restrições". Se o alerta atrasar, tire o ChuvaAí de "Aplicativos em suspensão" em Configurações → Assistência do aparelho e bateria → Bateria → Limites de uso em segundo plano.',
    motorola: 'No Motorola: se precisar, Configurações → Apps → ChuvaAí → Bateria → "Sem restrições" (em alguns modelos, "Não otimizar").',
    xiaomi: 'No Xiaomi/POCO/Redmi: marque "Nenhuma restrição". Se o alerta atrasar, ligue também "Início automático" em Configurações → Apps → ChuvaAí.',
    generico: 'Se o diálogo não abrir: Configurações → Apps → ChuvaAí → Bateria → "Sem restrições".',
  },
  google: {
    samsung: 'No Samsung, as categorias ficam em Configurações → Apps → Google → Notificações → "Categorias de notificação" (se não aparecer, ligue "Gerenciar categorias de notificação de cada app" em Configurações → Notificações → Configurações avançadas).',
    xiaomi: 'No Xiaomi/POCO/Redmi, a tela se chama "Previsão do tempo": desligue "Mostrar notificações" nela.',
    motorola: 'No Motorola, procure "Condições climáticas atuais" ou "Previsão do tempo" e desligue "Mostrar notificações".',
    generico: 'Procure "Previsão do tempo" ou "Condições climáticas atuais" e desligue "Mostrar notificações".',
  },
  widget: {
    samsung: 'No Samsung: segure o dedo num espaço vazio da tela inicial → Widgets → ChuvaAí → Adicionar.',
    motorola: 'No Motorola: segure o dedo num espaço vazio da tela inicial → Widgets → ChuvaAí → segure e arraste para a tela.',
    xiaomi: 'No Xiaomi/POCO/Redmi: segure o dedo num espaço vazio da tela inicial → Widgets → ChuvaAí → toque no widget para adicionar.',
    generico: 'Segure o dedo num espaço vazio da tela inicial → Widgets → ChuvaAí → segure e arraste para a tela.',
  },
};
function dicaMarca(chave) {
  const porMarca = DICAS_MARCA[chave];
  if (!porMarca) return '';
  return porMarca[marcaAparelho()] || porMarca.generico || '';
}
function passoFeito(chave) {
  if (!NATIVE) return false;
  try {
    if (chave === 'notificacoes') return !!(window.ChuvaNative.notificationsEnabled && window.ChuvaNative.notificationsEnabled());
    if (chave === 'alerta') return alertaLigado();
    if (chave === 'bateria') return !(window.ChuvaNative.batteryRestricted && window.ChuvaNative.batteryRestricted());
    if (chave === 'google') return localStorage.getItem('chuvaai-google-tempo') === 'feito';
    if (chave === 'widget') return !!(window.ChuvaNative.widgetAdded && window.ChuvaNative.widgetAdded());
  } catch (e) {}
  return false;
}
const PASSOS = [
  { titulo: '🌦️ ChuvaAí', sempre: true,
    texto: 'Olá! Digo direto se vai chover e se é pra levar guarda-chuva. Vamos ligar rapidinho o que o seu Android pede.',
    acao: 'Vamos começar',
    fazer: () => { if (passoTutorial < PASSOS.length - 1) { passoTutorial++; pintarPasso(); } } },
  { chave: 'notificacoes', titulo: '🔔 Permitir notificações',
    texto: 'É assim que o ChuvaAí avisa da chuva chegando e de versão nova do aplicativo.',
    acao: 'Permitir notificações',
    fazer: () => {
      try {
        if (NATIVE && window.ChuvaNative.requestNotifications) { window.ChuvaNative.requestNotifications(); return; }
      } catch (e) {}
      alert('Abra Configurações → Apps → ChuvaAí → Notificações e ligue as notificações.');
    } },
  { chave: 'alerta', titulo: '🌧️ Alerta antes da chuva',
    texto: 'Ligue o alerta e o celular avisa cerca de 10 a 15 minutos antes de chover onde você está, mesmo com a tela bloqueada.',
    acao: 'Ligar o alerta',
    fazer: () => { if (!alertaLigado()) $('btnAlerta').click(); } },
  { chave: 'bateria', titulo: '🔋 Bateria sem restrições',
    texto: 'Sem isso o Android pode atrasar o alerta de chuva. Toque no botão e permita o uso sem restrições.',
    acao: 'Liberar bateria sem restrições',
    fazer: () => {
      try {
        if (NATIVE && window.ChuvaNative.requestBattery) { window.ChuvaNative.requestBattery(); return; }
      } catch (e) {}
      alert('Abra Configurações → Apps → ChuvaAí → Bateria e marque "Sem restrições".'
        + (dicaMarca('bateria') ? '\n\n' + dicaMarca('bateria') : ''));
    } },
  { chave: 'google', titulo: '🔕 Só o ChuvaAí avisando',
    texto: 'Para não receber aviso de tempo duplicado, desative os avisos do Google: na tela que abrir ("Previsão do tempo" ou "Condições climáticas atuais"), desligue "Mostrar notificações". Depois volte aqui e toque em "Já desativei".',
    acao: 'Desativar avisos do Google',
    fazer: () => $('btnGoogleTempo').click() },
  { chave: 'widget', opcional: true, titulo: '📌 Widget na tela inicial',
    texto: 'Opcional: relógio com segundos, temperatura, bairro e veredito de chuva direto na tela inicial, sem abrir o aplicativo. Se não quiser, é só pular.',
    acao: 'Adicionar o widget',
    fazer: () => $('btnWidget').click() },
];
let passoTutorial = 0;
let aguardandoPasso = null; /* passo cuja ação foi tocada; ao voltar, reconhece e avança sozinho */
function mostrarTutorial() {
  passoTutorial = 0; aguardandoPasso = null; $('tutorial').hidden = false; pintarPasso();
}
/* Pedido de Diego (25/12/2026): clicou em "Nenhuma restrição" na tela
   de bateria e voltou, o app reconhece, dá o verdinho ✅ e continua o
   tutorial sozinho. Vale pros outros passos detectáveis também. O
   Android não deixa fechar a tela de Configurações pelo app: o retorno
   é o toque em voltar da pessoa; daí pra frente é automático. */
function verificarRetornoTutorial() {
  if ($('tutorial').hidden || aguardandoPasso === null) return;
  if (aguardandoPasso !== passoTutorial) { aguardandoPasso = null; return; }
  const passo = PASSOS[passoTutorial];
  if (!passo.chave || !passoFeito(passo.chave)) { pintarPasso(); return; }
  aguardandoPasso = null;
  pintarPasso(); /* mostra o ✅ verdinho */
  const passoConcluido = passoTutorial;
  setTimeout(() => {
    if ($('tutorial').hidden || passoTutorial !== passoConcluido) return;
    if (passoTutorial < PASSOS.length - 1) { passoTutorial++; pintarPasso(); }
    else fecharTutorial();
  }, 1100);
}
function pintarPasso() {
  const passo = PASSOS[passoTutorial];
  const feito = passo.chave ? passoFeito(passo.chave) : false;
  $('tutorialTitulo').textContent = passo.titulo;
  const dica = passo.chave ? dicaMarca(passo.chave) : '';
  $('tutorialTexto').textContent = passo.texto + (dica ? ' ' + dica : '');
  const estado = $('tutorialEstado');
  estado.hidden = !feito;
  estado.textContent = feito ? '✅ Feito! Ligado.' : '';
  const btnAcao = $('tutorialAcao');
  /* Botão amarelo nunca aparece vazio: ou tem texto da ação, ou some.
     O passo de boas-vindas (sempre) mostra "Vamos começar" também no
     navegador; os passos de permissão só no aplicativo. */
  btnAcao.textContent = passo.acao || '';
  btnAcao.hidden = !(passo.acao && (NATIVE || passo.sempre) && !feito);
  /* Passo do Google: o Android não deixa ler se o canal de outro
     aplicativo foi desligado, então a confirmação é da pessoa, com
     botão grande ao voltar da tela do Google — sem fingir detecção
     automática. */
  const btnConfirmar = $('tutorialConfirmar');
  btnConfirmar.hidden = !(passo.chave === 'google' && !feito
    && aguardandoPasso === passoTutorial);
  $('tutorialPontos').innerHTML = PASSOS.map((_, i) =>
    '<i class="' + (i === passoTutorial ? 'ativo' : '') + '"></i>').join('');
  const ultimo = passoTutorial === PASSOS.length - 1;
  $('tutorialProximo').textContent = ultimo
    ? (feito || !passo.opcional ? 'Entendi, bora!' : 'Pular o widget e terminar')
    : 'Próximo';
  $('tutorialPular').textContent = 'Pular o tutorial';
}
function fecharTutorial() {
  $('tutorial').hidden = true;
  localStorage.setItem('chuvaai-tutorial-guiado-v1', '1');
  localStorage.setItem('chuvaai-tutorial-visto', '1');
}
$('tutorialAcao').addEventListener('click', () => {
  const passo = PASSOS[passoTutorial];
  if (passo && passo.chave && !passoFeito(passo.chave)) aguardandoPasso = passoTutorial;
  try { if (passo && passo.fazer) passo.fazer(); }
  catch (e) { alert('Não consegui abrir essa tela neste aparelho. Toque em Próximo e tente de novo depois.'); }
  setTimeout(verificarRetornoTutorial, 700);
  setTimeout(verificarRetornoTutorial, 1800);
});
$('tutorialConfirmar').addEventListener('click', () => {
  localStorage.setItem('chuvaai-google-tempo', 'feito');
  pintarGoogleTempo();
  verificarRetornoTutorial(); /* verdinho ✅ e avança sozinho */
});
$('tutorialProximo').addEventListener('click', () => {
  aguardandoPasso = null;
  if (passoTutorial < PASSOS.length - 1) { passoTutorial++; pintarPasso(); }
  else fecharTutorial();
});
$('tutorialPular').addEventListener('click', fecharTutorial);
$('btnTutorial').addEventListener('click', mostrarTutorial);

/* ---------- Widget na tela inicial ---------- */
function pintarWidget() {
  const jaTem = NATIVE && window.ChuvaNative.widgetAdded && window.ChuvaNative.widgetAdded();
  $('widgetTexto').textContent = jaTem
    ? '✅ O widget já está na sua tela inicial. Temperatura, bairro e veredito de chuva sem abrir o aplicativo.'
    : 'Quer a temperatura e o veredito de chuva direto na tela inicial do celular, sem abrir o aplicativo?';
  $('btnWidget').textContent = jaTem ? 'Adicionar outro widget' : 'Adicionar o widget';
  $('toggleWidgetFundo').checked = localStorage.getItem('chuvaai-widget-transparente') !== '0';
}
$('btnWidget').addEventListener('click', () => {
  try {
    if (NATIVE && window.ChuvaNative.pinWidget && window.ChuvaNative.pinWidget()) return;
  } catch (e) {}
  alert('Neste aparelho é na mão, rapidinho:\n\n' + (dicaMarca('widget')
    || 'Segure o dedo num espaço vazio da tela inicial → Widgets → ChuvaAí → segure e arraste para a tela.'));
});
$('toggleWidgetFundo').addEventListener('change', () => {
  const transparente = $('toggleWidgetFundo').checked;
  localStorage.setItem('chuvaai-widget-transparente', transparente ? '1' : '0');
  if (NATIVE && window.ChuvaNative.setWidgetTransparent) window.ChuvaNative.setWidgetTransparent(transparente);
});

/* Versão do APK instalado (a interface web atualiza sozinha e pode
   ser mais nova que o APK). APK antigo tinha o botão do Google morto
   no HyperOS: nele, mostra o passo a passo manual em vez de chamar
   o atalho que falhava em silêncio. Botão morto, nunca. */
function apkMenorQue(maior, menor) {
  try {
    const v = String(window.ChuvaNative.versionName() || '').split('.');
    const a = parseInt(v[0], 10) || 0, b = parseInt(v[1], 10) || 0;
    return a < maior || (a === maior && b < menor);
  } catch (e) { return false; }
}
function manualGoogleTempo() {
  alert('Neste aparelho é na mão, rapidinho:\n\n1. Abra Configurações\n2. Toque em Apps → Google\n3. Toque em Notificações\n4. Procure "Previsão do tempo" ou "Condições climáticas atuais"\n5. Desligue "Mostrar notificações"\n6. Volte aqui e toque em "Já desativei"'
    + (dicaMarca('google') ? '\n\n' + dicaMarca('google') : ''));
}

/* ---------- Desativar avisos de tempo do Google ---------- */
function pintarGoogleTempo() {
  const cartao = $('cartaoGoogleTempo');
  if (!NATIVE) { cartao.hidden = true; return; }
  cartao.hidden = false;
  const estado = localStorage.getItem('chuvaai-google-tempo');
  const feito = estado === 'feito';
  $('googleTempoTexto').textContent = feito
    ? '✅ Avisos de tempo do Google desativados. Quem avisa do clima agora é só o ChuvaAí.'
    : 'Desative os avisos de tempo do Google para não receber aviso duplicado. Fica só o ChuvaAí cuidando do clima.';
  $('btnGoogleTempo').textContent = feito
    ? 'Abrir configurações do Google'
    : 'Desativar avisos do Google';
  $('btnGoogleTempo').classList.toggle('ligado', feito);
  $('btnGoogleTempoFeito').hidden = feito;
  $('btnGoogleTempoDepois').hidden = !!estado;
}
$('btnGoogleTempo').addEventListener('click', () => {
  /* Cascata: canal direto → lista do Google → detalhes → manual.
     APK anterior à 1.16 falhava em silêncio no HyperOS, então nele
     vai direto pro passo a passo manual, visível na tela. */
  try {
    if (NATIVE && !apkMenorQue(1, 16)
        && window.ChuvaNative.openGoogleWeatherNotifications
        && window.ChuvaNative.openGoogleWeatherNotifications()) return;
  } catch (e) {}
  manualGoogleTempo();
});
$('btnGoogleTempoFeito').addEventListener('click', () => {
  localStorage.setItem('chuvaai-google-tempo', 'feito');
  pintarGoogleTempo();
});
$('btnGoogleTempoDepois').addEventListener('click', () => {
  localStorage.setItem('chuvaai-google-tempo', 'depois');
  pintarGoogleTempo();
});

/* ---------- Compartilhar e tentar de novo ---------- */
$('btnCompartilhar').addEventListener('click', async () => {
  const texto = '🌦️ Instala o ChuvaAí! Ele avisa antes de chover onde você está, '
    + 'mostra radar ao vivo e diz direto se é pra levar guarda-chuva. '
    + 'Baixa aqui: https://chuvaai.diegovansaviscabal.workers.dev/ChuvaAi.apk';
  /* No aplicativo: intent nativo abre o WhatsApp de verdade.
     (Antes caía no wa.me, que redireciona pra whatsapp:// e a
     WebView mostrava ERR_UNKNOWN_URL_SCHEME.) */
  if (NATIVE && window.ChuvaNative.shareWhatsApp) {
    try { if (window.ChuvaNative.shareWhatsApp(texto)) return; } catch (e) {}
    registrarErro('botao', 'compartilhar no WhatsApp não abriu');
    mostrarConviteManual(texto);
    return;
  }
  if (navigator.share) {
    try { await navigator.share({ title: 'ChuvaAí', text: texto }); return; }
    catch (e) { if (e && e.name === 'AbortError') return; registrarErro('botao', 'compartilhar falhou: ' + e.message); }
  }
  const janela = window.open('https://wa.me/?text=' + encodeURIComponent(texto), '_blank');
  if (!janela) mostrarConviteManual(texto);
});
function mostrarConviteManual(texto) {
  $('compartilharTexto').value = texto;
  $('compartilharManual').hidden = false;
  $('compartilharTexto').select();
}
$('btnCopiarConvite').addEventListener('click', async () => {
  const ok = await copiarTexto($('compartilharTexto').value);
  $('btnCopiarConvite').textContent = ok ? '✅ Copiado!' : 'Selecione e copie o texto acima';
});

/* ---------- Log de erros no rodapé ---------- */
$('btnLogErros').addEventListener('click', () => {
  const painel = $('painelLog');
  painel.hidden = !painel.hidden;
  if (!painel.hidden) $('logTexto').value = textoLog();
});
$('btnCopiarLog').addEventListener('click', async () => {
  const ok = await copiarTexto(textoLog());
  $('btnCopiarLog').textContent = ok ? '✅ Log copiado!' : 'Selecione e copie o log acima';
  if (!ok) $('logTexto').select();
});
$('btnCompartilharLog').addEventListener('click', async () => {
  const texto = textoLog();
  if (NATIVE && window.ChuvaNative.shareText) {
    try { if (window.ChuvaNative.shareText(texto)) return; } catch (e) {}
  }
  if (navigator.share) {
    try { await navigator.share({ title: 'Log de erros do ChuvaAí', text: texto }); return; }
    catch (e) { if (e && e.name === 'AbortError') return; }
  }
  const ok = await copiarTexto(texto);
  $('btnCompartilharLog').textContent = ok ? '✅ Log copiado!' : 'Copie o log acima';
});
$('btnLimparLog').addEventListener('click', () => {
  try { localStorage.removeItem(LOG_CHAVE); } catch (e) {}
  $('logTexto').value = textoLog();
});
$('btnTentarDeNovo').addEventListener('click', () => { buscarPrevisao(); buscarInmet(); iniciarRadar(); });

/* ---------- Início ---------- */
$('btnAtualizar').addEventListener('click', () => { buscarPrevisao(); buscarInmet(); iniciarRadar(); });
$('radarPlay').addEventListener('click', () => {
  radar.tocando = !radar.tocando;
  $('radarPlay').textContent = radar.tocando ? '⏸' : '▶';
});
$('radarZoomMais').addEventListener('click', () => { radar.zoom = Math.min(10, radar.zoom + 1); desenharRadar(); });
$('radarZoomMenos').addEventListener('click', () => { radar.zoom = Math.max(4, radar.zoom - 1); desenharRadar(); });
document.addEventListener('visibilitychange', () => { if (!document.hidden) { buscarPrevisao(); pintarAlerta(); pintarWidget(); pintarGoogleTempo(); if (!$('tutorial').hidden) { pintarPasso(); setTimeout(verificarRetornoTutorial, 350); } } });
window.addEventListener('focus', () => { if (!$('tutorial').hidden) setTimeout(verificarRetornoTutorial, 350); });
/* Enquanto espera o retorno de um passo, confere a cada segundo:
   pega diálogo de permissão, alerta ligado na hora e widget pinado. */
setInterval(() => { if (!document.hidden && aguardandoPasso !== null) verificarRetornoTutorial(); }, 1000);
window.addEventListener('online', () => buscarPrevisao());

if (!NATIVE) $('baixarApk').hidden = false;
$('toggleSom').checked = localStorage.getItem('chuvaai-alerta-som') !== '0';
pintarAlerta();
pintarGoogleTempo();
/* Abertura instantânea: mostra a última previsão guardada na hora,
   enquanto a nova baixa por trás. */
try {
  const cacheInicial = JSON.parse(localStorage.getItem('chuvaai-cache'));
  if (cacheInicial && cacheInicial.dados
      && cacheInicial.lugar && cacheInicial.lugar.nome === lugar.nome) {
    renderizar(cacheInicial.dados, true);
  }
} catch (e) {}
/* Bairro de volta (1.29): se a localização já está liberada no
   Android, busca em silêncio pela ponte nativa; se falta permissão,
   mostra o cartão com botão grande, sem loop de diálogo. */
pintarBannerBairro();
if (NATIVE && window.ChuvaNative.locationState) {
  if (window.ChuvaNative.locationState() === 'granted' && (lugar.gps || !temBairro()))
    usarGps(true);
} else if (lugar.gps) usarGps(true);
buscarPrevisao(); buscarInmet(); iniciarRadar();
setInterval(() => { if (!document.hidden) { buscarPrevisao(); buscarInmet(); } }, 10 * 60000);
if (!localStorage.getItem('chuvaai-tutorial-guiado-v1')) mostrarTutorial();
if ('serviceWorker' in navigator && !NATIVE) navigator.serviceWorker.register('service-worker.js').catch(() => {});
