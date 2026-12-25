'use strict';
/* ChuvaAí — radar, previsão e veredito de guarda-chuva.
   Fontes grátis: Open-Meteo, RainViewer, INMET (via /api/inmet do Worker). */
const $ = id => document.getElementById(id);
const NATIVE = !!(window.ChuvaNative && window.ChuvaNative.isNative && window.ChuvaNative.isNative());
const PADRAO = { nome: 'Maringá, PR', lat: -23.42528, lon: -51.93861 };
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

/* ---------- Render ---------- */
function renderizar(d, deCache) {
  dados = d;
  $('cidadeAtual').textContent = lugar.nome;
  const v = analisar(d);
  $('vereditoTitulo').textContent = v.titulo;
  $('vereditoDetalhe').textContent = v.detalhe;
  const capaEl = $('vereditoCapa');
  capaEl.hidden = false; capaEl.textContent = v.capa; capaEl.className = 'capa ' + v.capaClasse;
  const c = d.current;
  $('tempAgora').textContent = fmt(c.temperature_2m) + '°';
  $('condicaoAgora').textContent = iconeCodigo(c.weather_code) + ' ' + textoCodigo(c.weather_code);
  const anim = $('animAgora');
  if (anim) {
    const cod = c.weather_code, dia = c.is_day !== 0;
    anim.textContent = !dia && cod <= 2 ? '🌙' : iconeCodigo(cod);
    anim.className = 'anim-tempo ' + (ehTempestade(cod) ? 'anim-raio'
      : ehChuva(cod) ? 'anim-chuva' : cod === 0 && dia ? 'anim-sol' : 'anim-nuvem');
  }
  $('sensacao').textContent = fmt(c.apparent_temperature) + '°';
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
  // próximas 24h
  const agora = new Date(c.time);
  const h = d.hourly; let horasHtml = '', cont = 0;
  for (let i = 0; i < h.time.length && cont < 24; i++) {
    if (new Date(h.time[i]) < new Date(agora.getTime() - 3600000)) continue;
    cont++;
    horasHtml += '<div class="hora-card"><div class="h">' + horaDe(h.time[i]) + '</div>' +
      '<div class="icone">' + iconeCodigo(h.weather_code[i]) + '</div>' +
      '<div class="t">' + fmt(h.temperature_2m[i]) + '°</div>' +
      '<div class="c">💧 ' + fmt(h.precipitation_probability[i]) + '%</div>' +
      '<div class="mm">' + fmt(h.precipitation[i], 1) + ' mm</div></div>';
  }
  $('horas').innerHTML = horasHtml;
  // 7 dias
  const diasSemana = ['domingo','segunda','terça','quarta','quinta','sexta','sábado'];
  $('dias').innerHTML = d.daily.time.map((dia, i) => {
    const dt = new Date(dia + 'T12:00:00');
    const nome = i === 0 ? 'Hoje' : i === 1 ? 'Amanhã' : diasSemana[dt.getDay()];
    return '<div class="dia"><div class="nome">' + iconeCodigo(d.daily.weather_code[i]) + ' ' + nome +
      '<small>' + textoCodigo(d.daily.weather_code[i]) + '</small></div>' +
      '<div class="temps">' + fmt(d.daily.temperature_2m_max[i]) + '° <small>/ ' + fmt(d.daily.temperature_2m_min[i]) + '°</small></div>' +
      '<div class="chuva-dia">💧 ' + fmt(d.daily.precipitation_probability_max[i]) + '%<br>' +
      fmt(d.daily.precipitation_sum[i], 1) + ' mm</div></div>';
  }).join('');
  const off = $('avisoOffline');
  if (deCache) {
    off.hidden = false;
    off.textContent = '⚠️ Sem internet agora — mostrando a última previsão baixada (' +
      horaDe(c.time) + '). Atualiza sozinho quando a rede voltar.';
  } else off.hidden = true;
}

async function buscarPrevisao() {
  const btn = $('btnAtualizar'); btn.classList.add('girando');
  const url = 'https://api.open-meteo.com/v1/forecast?latitude=' + lugar.lat + '&longitude=' + lugar.lon +
    '&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,is_day,wind_speed_10m,wind_gusts_10m' +
    '&minutely_15=precipitation,precipitation_probability,weather_code' +
    '&hourly=temperature_2m,precipitation_probability,precipitation,weather_code' +
    '&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max' +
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
      $('vereditoDetalhe').textContent = 'Confere sua internet e toca no botão de atualizar. Não vou inventar dado de clima.';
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
function usarGps(silencioso) {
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
$('btnBateria').addEventListener('click', () => { if (NATIVE) window.ChuvaNative.requestBattery(); });

/* ---------- Tutorial ---------- */
const PASSOS = [
  ['🌦️ ChuvaAí', 'Olá! Sou seu vigia do céu. Te digo direto se vai chover na sua rota, que horas e quanto — sem textão.'],
  ['☂️ Levar guarda-chuva ou não', 'A primeira tela já responde: chuva chegando, que horas começa e para, e se é para levar guarda-chuva, deixar na bolsa ou sair sem.'],
  ['📡 Radar ao vivo', 'Veja a nuvem de chuva chegando na sua cidade no mapa, com animação dos últimos minutos. O ponto amarelo é você.'],
  ['🔔 Alerta antes da chuva', 'Ligue o alerta e o celular avisa cerca de 10 a 15 minutos antes de chover onde você está. Deixe a bateria do app sem restrições para não atrasar.'],
  ['📌 Widget na tela inicial', 'Temperatura, bairro e veredito de chuva direto na tela inicial, sem abrir o aplicativo. Toque em "Adicionar o widget" no cartão aqui do app, ou segure na tela inicial → Widgets → ChuvaAí → arraste.'],
];
let passoTutorial = 0;
function mostrarTutorial() {
  passoTutorial = 0; $('tutorial').hidden = false; pintarPasso();
}
function pintarPasso() {
  $('tutorialTitulo').textContent = PASSOS[passoTutorial][0];
  $('tutorialTexto').textContent = PASSOS[passoTutorial][1];
  $('tutorialPontos').innerHTML = PASSOS.map((_, i) =>
    '<i class="' + (i === passoTutorial ? 'ativo' : '') + '"></i>').join('');
  $('tutorialProximo').textContent = passoTutorial === PASSOS.length - 1 ? 'Entendi, bora!' : 'Próximo';
}
function fecharTutorial() {
  $('tutorial').hidden = true;
  localStorage.setItem('chuvaai-tutorial-visto', '1');
}
$('tutorialProximo').addEventListener('click', () => {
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
  if (NATIVE && window.ChuvaNative.pinWidget && window.ChuvaNative.pinWidget()) return;
  alert('Neste aparelho é na mão, rapidinho:\n\n1. Segure o dedo num espaço vazio da tela inicial\n2. Toque em Widgets\n3. Procure ChuvaAí\n4. Segure o widget e arraste para a tela');
});
$('toggleWidgetFundo').addEventListener('change', () => {
  const transparente = $('toggleWidgetFundo').checked;
  localStorage.setItem('chuvaai-widget-transparente', transparente ? '1' : '0');
  if (NATIVE && window.ChuvaNative.setWidgetTransparent) window.ChuvaNative.setWidgetTransparent(transparente);
});

/* ---------- Início ---------- */
$('btnAtualizar').addEventListener('click', () => { buscarPrevisao(); buscarInmet(); iniciarRadar(); });
$('radarPlay').addEventListener('click', () => {
  radar.tocando = !radar.tocando;
  $('radarPlay').textContent = radar.tocando ? '⏸' : '▶';
});
$('radarZoomMais').addEventListener('click', () => { radar.zoom = Math.min(10, radar.zoom + 1); desenharRadar(); });
$('radarZoomMenos').addEventListener('click', () => { radar.zoom = Math.max(4, radar.zoom - 1); desenharRadar(); });
document.addEventListener('visibilitychange', () => { if (!document.hidden) { buscarPrevisao(); pintarAlerta(); pintarWidget(); } });
window.addEventListener('online', () => buscarPrevisao());

if (!NATIVE) $('baixarApk').hidden = false;
$('toggleSom').checked = localStorage.getItem('chuvaai-alerta-som') !== '0';
pintarAlerta();
if (lugar.gps) usarGps(true);
buscarPrevisao(); buscarInmet(); iniciarRadar();
setInterval(() => { if (!document.hidden) { buscarPrevisao(); buscarInmet(); } }, 10 * 60000);
if (!localStorage.getItem('chuvaai-tutorial-visto')) mostrarTutorial();
if ('serviceWorker' in navigator && !NATIVE) navigator.serviceWorker.register('service-worker.js').catch(() => {});
