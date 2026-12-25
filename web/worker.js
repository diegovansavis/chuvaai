/* ChuvaAí — Worker: só /api/inmet roda aqui; o resto é asset.
   Busca os avisos ativos do INMET, filtra pelo ponto (lat/lon) e devolve
   só o necessário, com cache de 10 minutos. Sem inventar dado: se o INMET
   falhar, responde erro honesto. */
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

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    if (url.pathname !== '/api/inmet') {
      return env.ASSETS.fetch(request);
    }
    const lat = parseFloat(url.searchParams.get('lat'));
    const lon = parseFloat(url.searchParams.get('lon'));
    if (isNaN(lat) || isNaN(lon)) {
      return Response.json({ erro: 'lat/lon obrigatórios' }, { status: 400 });
    }
    const cache = caches.default;
    const chave = new Request('https://chuvaai.cache/inmet-ativos');
    let bruto = null;
    const emCache = await cache.match(chave);
    if (emCache) bruto = await emCache.json();
    if (!bruto) {
      const r = await fetch('https://apiprevmet3.inmet.gov.br/avisos/ativos', {
        headers: { 'User-Agent': 'ChuvaAi/1.0 (app de clima do Diego)' },
      });
      if (!r.ok) return Response.json({ erro: 'INMET indisponível' }, { status: 502 });
      bruto = await r.json();
      ctx.waitUntil(cache.put(chave, Response.json(bruto, {
        headers: { 'Cache-Control': 'public, max-age=600' },
      })));
    }
    const avisos = [...(bruto.hoje || []), ...(bruto.futuro || [])]
      .filter(a => pontoNoPoligono(lon, lat, a.poligono))
      .map(a => ({
        descricao: a.descricao, severidade: a.severidade, cor: a.aviso_cor,
        inicio: a.inicio, fim: a.fim, riscos: (a.riscos || [])[0] || '',
      }))
      .sort((a, b) => String(a.inicio).localeCompare(String(b.inicio)));
    return Response.json({ avisos }, {
      headers: { 'Cache-Control': 'public, max-age=300' },
    });
  },
};
