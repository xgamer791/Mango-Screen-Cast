// The TV app's Moonlight page on a desk: serves tv-dashboard/ and answers what the page
// asks of its host, as goat/MoonlightActivity.kt does on the TV. Open http://localhost:8911/ in a browser (arrows,
// Enter, Esc; add ?tv to see it as the TV draws it, ?theme=light, ?screen=library|gamepass|steam|settings).
//
//   node tools/moonlight-page/serve.mjs [folder GOAT publishes its library to] [port]
//
// The folder defaults to Sunshine's on this computer (GOAT itself); anywhere else, copy library.json and its pictures
// from https://GOAT:47990/assets/goat-library/ and name that folder.
import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const PAGE = path.resolve(here, '../../tv-dashboard');
const FONTS = path.resolve(here, '../../android-tv/app/src/main/res/font');
const GOAT = process.argv[2] || path.join(process.env.LOCALAPPDATA || '', 'Programs/Sunshine/Sunshine/assets/web/assets/goat-library');
const PORT = Number(process.argv[3] || 8911);
const TYPES = { '.html': 'text/html; charset=utf-8', '.css': 'text/css', '.js': 'text/javascript', '.json': 'application/json', '.jpg': 'image/jpeg', '.png': 'image/png', '.ttf': 'font/ttf' };
// The same hosts the TV app fetches for the page (MoonlightActivity.LISTS and PICTURES).
const LISTS = ['catalog.gamepass.com', 'displaycatalog.mp.microsoft.com', 'store.steampowered.com', 'api.steampowered.com'];
const PICTURES = ['store-images.s-microsoft.com', 'shared.akamai.steamstatic.com', 'shared.cloudflare.steamstatic.com', 'shared.fastly.steamstatic.com'];

const send = (res, code, type, body) => { res.writeHead(code, { 'Content-Type': type, 'Cache-Control': 'no-store' }); res.end(body); };
const file = async (res, f) => {
  try { send(res, 200, TYPES[path.extname(f)] || 'application/octet-stream', await readFile(f)); } catch { send(res, 404, 'text/plain', 'not here'); }
};
const name = s => /^[A-Za-z0-9._-]+$/.test(s) && !s.startsWith('.') ? s : null;

createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  const p = url.pathname;
  if (p === '/goat/library.json' || p === '/goat/refresh') return file(res, path.join(GOAT, 'library.json'));
  if (p === '/goat/played.json') return send(res, 200, TYPES['.json'], '{}');
  if (p.startsWith('/goat/art/')) return name(p.slice(10)) ? file(res, path.join(GOAT, p.slice(10))) : send(res, 404, 'text/plain', 'no');
  if (p.endsWith('.ttf')) return name(path.basename(p)) ? file(res, path.join(FONTS, path.basename(p))) : send(res, 404, 'text/plain', 'no');
  if (p === '/proxy' || p === '/img') {
    let target;
    try { target = new URL(url.searchParams.get('u')); } catch { return send(res, 400, 'text/plain', 'no address'); }
    if (target.protocol !== 'https:' || !(p === '/proxy' ? LISTS : PICTURES).includes(target.hostname)) return send(res, 403, 'text/plain', 'not a store');
    try {
      const r = await fetch(target, { headers: { 'User-Agent': 'Mozilla/5.0', 'Accept-Language': 'en-US' } });
      return send(res, r.status, r.headers.get('content-type') || 'application/octet-stream', Buffer.from(await r.arrayBuffer()));
    } catch { return send(res, 502, 'text/plain', 'no answer'); }
  }
  const f = path.resolve(PAGE, '.' + (p === '/' ? '/index.html' : p));
  return f.startsWith(PAGE) ? file(res, f) : send(res, 404, 'text/plain', 'no');
}).listen(PORT, '127.0.0.1', () => console.log(`the Moonlight page: http://localhost:${PORT}/   (GOAT's games from ${GOAT})`));
