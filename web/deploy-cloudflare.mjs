#!/usr/bin/env node
/* Publica o ChuvaAí no Worker `chuvaai` pela Cloudflare conectada.
   IMPORTANTE: cada arquivo sobe com Content-Type explícito. Sem isso a
   Cloudflare serve application/octet-stream e o navegador oferece baixar
   o index.html (12,64 KB) ao atualizar/arrastar a página.
   O hash inclui o Content-Type, então corrigir o tipo força re-upload. */
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { gzipSync } from 'node:zlib';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = dirname(fileURLToPath(import.meta.url));
const FILES = [
  ['index.html', 'text/html; charset=utf-8'],
  ['style.css', 'text/css; charset=utf-8'],
  ['app.js', 'text/javascript; charset=utf-8'],
  ['service-worker.js', 'text/javascript; charset=utf-8'],
  ['manifest.webmanifest', 'application/manifest+json'],
  ['icons/icon-192.png', 'image/png'],
  ['icons/icon-512.png', 'image/png'],
  ['icons/icon-maskable-512.png', 'image/png'],
  ['icons/apple-touch-icon.png', 'image/png'],
  ['version.json', 'application/json'],
  ['ChuvaAi.apk', 'application/vnd.android.package-archive'],
];

const assets = FILES.map(([path, type]) => {
  const bytes = readFileSync(join(root, path));
  const b64 = bytes.toString('base64');
  const ext = path.split('.').pop();
  const hash = createHash('sha256').update(b64 + ext + '|' + type).digest('hex').slice(0, 32);
  return { path: '/' + path, type, size: bytes.length, hash, gz: gzipSync(bytes, { level: 9 }).toString('base64') };
});

function runCloudflare(code){
  const r = spawnSync('/opt/hatch/bin/cloudflare', ['execute', '--arguments-json', JSON.stringify({ code })], {
    encoding: 'utf8', maxBuffer: 32 * 1024 * 1024,
  });
  if (r.error) throw new Error('spawn cloudflare: ' + r.error.message);
  process.stdout.write(r.stdout || '');
  process.stderr.write(r.stderr || '');
  if (r.status !== 0) throw new Error('cloudflare execute exit ' + r.status);
  const m = (r.stdout || '').match(/\{[\s\S]*\}/);
  const parsed = JSON.parse(m[0]);
  return JSON.parse(parsed.content[0].text);
}

// 1) Sessão de upload só com o manifesto (sem conteúdo) para não estourar
//    o limite de tamanho do argumento do processo.
const manifest = {};
for (const a of assets) manifest[a.path] = { hash: a.hash, size: a.size };
const sessionCode = `async () => {
  const session = await cloudflare.request({
    method: 'POST',
    path: '/accounts/' + accountId + '/workers/scripts/chuvaai/assets-upload-session',
    body: { manifest: ${JSON.stringify(manifest)} },
  });
  return { jwt: session.result.jwt, buckets: session.result.buckets || [] };
}`;
const session = runCloudflare(sessionCode);
const needed = new Set(session.buckets.flat());
const toUpload = assets.filter(a => needed.has(a.hash));

// 2) Upload só dos arquivos que faltam, em lotes pequenos.
let completionJwt = session.buckets.length ? null : session.jwt;
for (const a of toUpload) {
  const uploadCode = `async () => {
    const gz = ${JSON.stringify(a.gz)};
    const bin = atob(gz); const buf = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) buf[i] = bin.charCodeAt(i);
    const stream = new Blob([buf]).stream().pipeThrough(new DecompressionStream('gzip'));
    const raw = new Uint8Array(await new Response(stream).arrayBuffer());
    let out = ''; for (let i = 0; i < raw.length; i += 8192) out += String.fromCharCode(...raw.subarray(i, i + 8192));
    const form = new FormData();
    form.append(${JSON.stringify(a.hash)}, new Blob([btoa(out)], { type: ${JSON.stringify(a.type)} }), ${JSON.stringify(a.path.split('/').pop())});
    const up = await cloudflare.request({
      method: 'POST',
      path: '/accounts/' + accountId + '/workers/assets/upload',
      query: { base64: true },
      headers: { Authorization: 'Bearer ' + ${JSON.stringify(session.jwt)} },
      body: form,
    });
    return { jwt: up && up.result ? up.result.jwt : null };
  }`;
  const up = runCloudflare(uploadCode);
  if (up.jwt) completionJwt = up.jwt;
}
if (!completionJwt) throw new Error('upload sem completion jwt');

// 3) Publica o Worker (código em worker.js: avisos do INMET em
//    /api/inmet) com os assets. run_worker_first só para /api/*:
//    site, version.json e APK seguem direto dos assets.
const workerCode = readFileSync(join(root, 'worker.js'), 'utf8');
const putCode = `async () => {
  const form = new FormData();
  const metadata = {
    main_module: 'worker.js',
    assets: { jwt: ${JSON.stringify(completionJwt)}, config: { html_handling: 'auto-trailing-slash', run_worker_first: ['/api/*'] } },
    bindings: [
      { type: 'assets', name: 'ASSETS' },
    ],
    compatibility_date: '2026-12-24',
  };
  form.append('metadata', new Blob([JSON.stringify(metadata)], { type: 'application/json' }));
  form.append('worker.js', new Blob([${JSON.stringify(workerCode)}], { type: 'application/javascript+module' }), 'worker.js');
  const put = await cloudflare.request({
    method: 'PUT',
    path: '/accounts/' + accountId + '/workers/scripts/chuvaai',
    body: form,
  });
  return { ok: !!(put && put.success !== false), id: put && put.result ? put.result.id : null };
}`;
const put = runCloudflare(putCode);
console.log(JSON.stringify({ uploaded: toUpload.map(a => a.path), put }));

