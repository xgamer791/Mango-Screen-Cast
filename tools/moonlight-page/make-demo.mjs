// Makes tv-dashboard/demo.json: what the Moonlight page shows where there's no TV and no GOAT behind it (its copy on
// GitHub Pages, or the files opened from a web server). The games' names and stores as GOAT publishes them, with
// pictures straight from Steam's and the Microsoft Store's own servers, and the stores' lists as they are right now.
// Nothing that names GOAT's Sunshine (no IDs, no addresses) goes in.
//
//   node tools/moonlight-page/make-demo.mjs [folder GOAT publishes its library to]
import { readFileSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const GOAT = process.argv[2] || path.join(process.env.LOCALAPPDATA || '', 'Programs/Sunshine/Sunshine/assets/web/assets/goat-library');
const OUT = path.resolve(here, '../../tv-dashboard/demo.json');
const STEAM_ART = 'https://shared.akamai.steamstatic.com/store_item_assets/';
const ART_AS = { 'ubisoft-635': '359550' };          // Rainbow Six Siege's pictures are on Steam

const get = async url => {
  for (let i = 0; i < 3; i++) {
    try {
      const r = await fetch(url, { headers: { 'User-Agent': 'Mozilla/5.0', 'Accept-Language': 'en-US' } });
      if (r.ok) return await r.json();
    } catch { /* again */ }
  }
  throw new Error('no answer from ' + new URL(url).hostname);
};
const cap = w => w[0] + w.slice(1).toLowerCase();
const KEEP = /^(NBA|NFL|NHL|MLB|WWE|UFC|PGA|GTA|RPG|MMO|FPS|RTS|DLC|USA|III|VII|VIII|XIII)$/;
const pretty = n => {
  n = String(n || '').replace(/[™®©]/g, '').replace(/\s+-\s+(Standard|Cross-Gen|Elite|Deluxe).*$/i, '').replace(/\s+Standard Edition$/i, '')
    .replace(/\s+(for PC|PC)$/i, '').replace(/\s+\(PC\)$/i, '').trim();
  return n === n.toUpperCase() ? n.replace(/[A-Z][A-Z']+/g, cap) : n.replace(/[A-Z][A-Z']{2,}/g, w => KEEP.test(w) ? w : cap(w));
};

async function steamItems(ids) {
  if (!ids.length) return {};
  const input = { ids: ids.map(a => ({ appid: Number(a) })), context: { language: 'english', country_code: 'US', steam_realm: 1 },
    data_request: { include_assets: true, include_basic_info: true, include_release: true, include_reviews: true } };
  const got = (await get('https://api.steampowered.com/IStoreBrowseService/GetItems/v1?input_json=' + encodeURIComponent(JSON.stringify(input)))).response?.store_items || [];
  return Object.fromEntries(got.map(i => [String(i.appid), i]));
}
const steamUrl = (it, f) => f && it?.assets?.asset_url_format ? STEAM_ART + it.assets.asset_url_format.replace('${FILENAME}', f) : '';
async function msProducts(ids) {
  if (!ids.length) return {};
  const got = (await get(`https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=${ids.join(',')}&market=US&languages=en-US`)).Products || [];
  return Object.fromEntries(got.map(p => [p.ProductId, p]));
}
const msImage = (p, purposes, w, h) => {
  for (const want of purposes) {
    const hit = (p?.LocalizedProperties?.[0]?.Images || []).find(i => i.ImagePurpose === want);
    if (hit) return (hit.Uri.startsWith('//') ? 'https:' + hit.Uri : hit.Uri) + `?w=${w}&h=${h}&q=85`;
  }
  return '';
};

// ---- GOAT's games: names and stores from what it publishes, pictures from the stores ----
const lib = JSON.parse(readFileSync(path.join(GOAT, 'library.json'), 'utf8'));
const idOf = key => ART_AS[key] || key.slice(key.indexOf('-') + 1);
const onSteam = await steamItems(lib.games.filter(g => g.key.startsWith('steam-') || ART_AS[g.key]).map(g => idOf(g.key)));
const onXbox = await msProducts(lib.games.filter(g => g.key.startsWith('xbox-')).map(g => idOf(g.key)));
const order = [...lib.games].sort((a, b) => b.lastPlayed - a.lastPlayed);
const games = lib.games.map(g => {
  const x = g.key.startsWith('xbox-'), it = x ? onXbox[idOf(g.key)] : onSteam[idOf(g.key)], a = it?.assets || {};
  const cover = x ? msImage(it, ['Poster', 'BoxArt'], 400, 600) : steamUrl(it, a.library_capsule || a.library_capsule_2x);
  const hero = x ? msImage(it, ['SuperHeroArt', 'Hero'], 1920, 1080) : steamUrl(it, a.library_hero || a.library_hero_2x);
  // When it was last played, as hours ago by its place in the order (0 = never): the page turns that into a time.
  return { key: g.key, name: g.name, store: g.store, lastPlayed: g.lastPlayed ? 1 + order.indexOf(g) * 2 : 0, minutes: 0, cover, hero: hero || cover, amb: cover };
}).filter(g => g.cover);

// ---- the stores' lists, as tv-dashboard/app.js reads them on the TV ----
const sigl = async id => (await get(`https://catalog.gamepass.com/sigls/v2?id=${id}&language=en-us&market=US`)).filter(x => x.id).map(x => x.id);
const pc = new Set(await sigl('fdd9e2a7-0fee-49f6-ad69-4354098401ff'));
async function gamepassRow(list) {
  let all = await sigl(list);
  const onPc = all.filter(x => pc.has(x));
  if (onPc.length >= 6) all = onPc;
  all = all.slice(0, 12);
  const by = await msProducts(all);
  return all.map(id => by[id]).filter(Boolean).map(p => ({ id: p.ProductId, name: pretty(p.LocalizedProperties?.[0]?.ProductTitle),
    poster: msImage(p, ['Poster', 'BoxArt'], 360, 540), hero: msImage(p, ['SuperHeroArt', 'Hero'], 1920, 1080),
    line: (p.Properties?.Category || 'Game').replace(/&/g, '&amp;'), lead: 'Included', sub: 'with Game Pass' })).filter(i => i.poster);
}
async function steamRow(list) {
  let ids;
  if (list === 'specials') ids = ((await get('https://store.steampowered.com/api/featuredcategories?cc=us&l=en')).specials?.items || []).filter(x => x.type === 0).map(x => String(x.id));
  else ids = [...((await get(`https://store.steampowered.com/search/results/?query&start=0&count=30&filter=${list}&category1=998&infinite=1&cc=us&l=english`)).results_html || '').matchAll(/data-ds-appid="(\d+)"/g)].map(m => m[1]);
  ids = [...new Set(ids)].slice(0, 18);
  const by = await steamItems(ids), out = [];
  for (const id of ids) {
    const it = by[id], a = it?.assets;
    if (!it || it.type !== 0 || it.is_adult_only || (it.content_descriptorids || []).some(d => d === 3 || d === 4)) continue;
    if (!a?.asset_url_format || !(a.library_capsule || a.library_capsule_2x)) continue;
    const buy = it.best_purchase_option || {}, off = buy.discount_pct || 0, soon = it.is_coming_soon || it.release?.is_coming_soon;
    const label = it.reviews?.summary_filtered?.review_score_label || '';
    out.push({ id, name: pretty(it.name), poster: steamUrl(it, a.library_capsule || a.library_capsule_2x), hero: steamUrl(it, a.library_hero || a.library_hero_2x),
      line: off ? `${buy.formatted_final_price}<span class="off">−${off}%</span>` : it.is_free ? 'Free to play' : buy.formatted_final_price || (soon ? 'Coming soon' : 'On Steam'),
      lead: off ? `Save ${off}%` : it.is_free ? 'Free to play' : buy.formatted_final_price || (soon ? 'Coming soon' : ''), sub: off ? `Now ${buy.formatted_final_price}` : 'on Steam', deal: !!off,
      review: /^No /.test(label) ? '' : label });
    if (out.length >= 12) break;
  }
  return out;
}
const stores = {
  gamepass: await Promise.all(['a884932a-f02b-40c8-a903-a008c23b1df1', '163cdff5-442e-4957-97f5-1050a3546511', '4165f752-d702-49c8-886b-fb57936f6bae', '393f05bf-e596-4ef6-9487-6d4fa0eab987'].map(gamepassRow)),
  steam: await Promise.all(['topsellers', 'specials', 'popularnew', 'popularcomingsoon'].map(steamRow)),
};

writeFileSync(OUT, JSON.stringify({ made: new Date().toISOString().slice(0, 10), library: { host: lib.host, games }, stores }));
console.log('demo.json:', games.length, 'games;', Object.entries(stores).map(([k, rows]) => `${k} ${rows.map(r => r.length).join('/')}`).join('; '));
