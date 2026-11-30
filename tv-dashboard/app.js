// The Moonlight page: GOAT's games, opened by Home's Asus ROG tile (goat/MoonlightActivity.kt shows this in a WebView).
// The build takes this folder as the TV app's assets; GitHub Pages shows the same files as a sample (demo.json).
//
// A thin side bar (Home, Library, Game Pass, Steam; Settings at the foot), and a page beside it. OK on a game starts it
// on GOAT in Moonlight, straight into the stream; quitting the game comes back here. Back goes to the side bar, and
// from the side bar home.
//
// What the page asks its host for (MoonlightActivity answers on the TV; tools/moonlight-page/serve.mjs on a desk):
//   goat/library.json   GOAT's games as last fetched      goat/refresh   the same, asked of GOAT now
//   goat/played.json    when each was last started here   goat/art/<f>   a game's picture
//   proxy?u=<url>       a store's public list (Game Pass, Steam), fetched for the page; img?u=<url> a picture
// all beside the page, wherever it's served from. With no host answering, and not on the TV, it shows demo.json.
//   window.Mango         play(key), moonlight(), exit(), version(), width(), height(), log(text)
// and what the host calls: window.remote('left' | 'right' | 'up' | 'down' | 'ok' | 'back'), window.resumed(),
// window.fit(w, h) with the screen's pixels the page has.
(() => {
  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const stage = $('#stage');
  const TV = !!window.Mango;
  // A line in the TV's log (adb logcat -s MangoMoonlight): each press of the remote and where it left the focus.
  // On a desk with ?trace, the same lines are kept on the page (its html element's data-trace), for tests to read.
  const trace = text => {
    if (TV) { try { window.Mango.log(text); } catch { /* an older host */ } }
    else if (/[?&]trace(&|=|$)/.test(location.search)) document.documentElement.dataset.trace = (document.documentElement.dataset.trace || '') + ' | ' + text;
  };
  if (TV || /[?&]tv\b/.test(location.search)) document.documentElement.classList.add('tv');

  const saved = {
    get(k, d) { try { const v = localStorage.getItem('moonlight.' + k); return v == null ? d : JSON.parse(v); } catch { return d; } },
    set(k, v) { try { localStorage.setItem('moonlight.' + k, JSON.stringify(v)); } catch { /* not kept, that's all */ } },
  };
  const S = {
    screen: 'home', back: 'home', tab: 'video', filter: 'all', rail: false, game: null, note: '',
    shelf: { gamepass: 0, steam: 0 },
    sort: saved.get('sort', 'recent'), theme: saved.get('theme', 'dark'), tint: saved.get('tint', true), solid: saved.get('solid', false),
    goat: 'looking',          // 'ready', 'away' (not answering), or still 'looking'
    lib: null, played: {},
  };

  // ---- drawing helpers ----
  const icon = (name, size = 24, sw = 1.9, fill = false) => name.startsWith('brand-')
    ? `<svg class="ic" width="${size}" height="${size}" viewBox="0 0 24 24" fill="currentColor">${ICONS[name] || ''}</svg>`
    : `<svg class="ic" width="${size}" height="${size}" viewBox="0 0 24 24" fill="${fill ? 'currentColor' : 'none'}" stroke="currentColor" stroke-width="${sw}" stroke-linecap="round" stroke-linejoin="round">${ICONS[name] || ''}</svg>`;
  const esc = s => String(s == null ? '' : s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
  const STORE_ICON = { Steam: 'brand-steam', Xbox: 'brand-xbox', Ubisoft: 'brand-ubisoft' };
  const art = f => !f ? '' : /^https?:/.test(f) ? f : 'goat/art/' + f;
  const cap = w => w[0] + w.slice(1).toLowerCase();
  const KEEP = /^(NBA|NFL|NHL|MLB|WWE|UFC|PGA|GTA|RPG|MMO|FPS|RTS|DLC|USA|III|VII|VIII|XIII)$/;
  const pretty = n => {
    n = String(n || '').replace(/[™®©]/g, '').replace(/\s+[-–—:]\s+(Standard|Cross-Gen|Elite|Deluxe|Phantom|Ultimate|Premium|Gold).*$/i, '').replace(/\s+Standard Edition$/i, '')
      .replace(/\s+(for PC|PC)$/i, '').replace(/\s+\(PC\)$/i, '').replace(/\s*[-–—:]\s*$/, '').trim();
    return n === n.toUpperCase() ? n.replace(/[A-Z][A-Z']+/g, cap) : n.replace(/[A-Z][A-Z']{2,}/g, w => KEEP.test(w) ? w : cap(w));
  };

  // ---- GOAT's games ----
  let LIB = [], SORTED = [];
  // Not on the TV and with no host answering (this page's copy on the web): a sample, GOAT's games and the stores'
  // lists as they were when demo.json was made. Nothing in it starts anything.
  let DEMO = false;
  async function sample() {
    try {
      const d = await getJson('demo.json'), now = Math.floor(Date.now() / 1000);
      for (const g of d.library.games) if (g.lastPlayed) g.lastPlayed = now - g.lastPlayed * 3600;
      for (const k of Object.keys(d.stores)) d.stores[k].forEach((items, i) => { shelves[k + ':' + i] = { items: items.map(g => ({ shop: k, ...g })) }; });
      DEMO = true;
      setLibrary(d.library);
      S.goat = 'ready';
    } catch { /* no sample either: the page says GOAT isn't answering */ }
  }
  function setLibrary(j) {
    S.lib = j;
    LIB = (j && j.games || []).map(g => ({ ...g, last: Math.max(g.lastPlayed || 0, S.played[g.key] || 0) }));
    SORTED = [...LIB].sort((a, b) => b.last - a.last || a.name.localeCompare(b.name));
  }
  const day = d => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
  const played = g => {
    if (!g.last) return '';
    const when = new Date(g.last * 1000), d = Math.round((day(new Date()) - day(when)) / 864e5);
    if (d <= 0) return 'Played today';
    if (d === 1) return 'Played yesterday';
    if (d < 7) return `Played ${d} days ago`;
    return 'Played ' + when.toLocaleDateString('en-US', { month: 'long', day: 'numeric' });
  };
  const hours = g => g.minutes >= 90 ? `${Math.round(g.minutes / 60)} hours played` : g.minutes > 0 ? `${g.minutes} minutes played` : '';
  const owned = name => { const n = String(name).toLowerCase(); return LIB.find(g => g.name.toLowerCase() === n); };
  const getJson = async path => {
    const r = await fetch(path, { cache: 'no-store' });
    if (!r.ok) throw new Error(path + ': ' + r.status);
    return r.json();
  };

  // ---- pieces ----
  const posterCard = (img, name, meta, attrs = '') => `<div class="poster f" ${attrs}><div class="ph"><img src="${esc(img)}" alt=""></div><div class="cap"><div class="n">${esc(name)}</div><div class="m">${meta}</div></div></div>`;
  const libMeta = g => `${STORE_ICON[g.store] ? icon(STORE_ICON[g.store], 14) : ''}${esc(g.store)}${played(g) ? ' · ' + played(g) : ''}`;
  const seg = (name, options, value, cls = '', attrs = '') => `<div class="seg ${cls}" data-seg="${name}" ${attrs}>${options.map(([v, label, more]) =>
    `<div class="o ${String(v) === String(value) ? 'on' : ''}" data-v="${v}">${esc(label)}${more != null ? `<span class="c">${more}</span>` : ''}</div>`).join('')}</div>`;
  const tog = (key, on) => `<div class="tog ${on ? 'on' : ''}" data-tog="${key}"></div>`;
  const row = (label, sub, control, attrs = '') => `<div class="row f" ${attrs}><div class="l">${label}${sub ? `<small>${sub}</small>` : ''}</div>${control}</div>`;
  const val = (text, chevron = true) => `<div class="val">${text}${chevron ? icon('chevron-right', 22, 2) : ''}</div>`;
  const empty = (title, text, button = '') => `<div class="empty"><h1>${title}</h1><p>${text}</p>${button}</div>`;
  const noGames = () => S.goat === 'looking'
    ? empty('Looking for GOAT', 'Its games will be here in a moment.')
    : empty("GOAT isn't answering", "Wake it or turn it on, and its games show here. It has to be on this network, with Sunshine running.",
        `<div class="btn lg f" data-first data-id="again" data-act="refresh">${icon('refresh-cw', 22, 2.2)}Look again</div>`);

  // ---- the pages ----
  const VIEWS = {
    home() {
      if (!LIB.length) return noGames();
      const g = SORTED[0], rest = SORTED.slice(1, 6);
      const bits = [g.store, played(g), hours(g)].filter(Boolean);
      // Its picture is the page's own (the layer under every page), framed for this: the shade is for the words on it.
      return `<div class="shade"></div>
        <div class="copy"><div class="eyebrow">${g.last ? 'Continue playing' : 'Ready to play'}</div><h1>${esc(g.name)}</h1>
          <div class="meta">${STORE_ICON[g.store] ? icon(STORE_ICON[g.store], 20) : ''}${bits.map(esc).join('<i></i>')}</div>
          <div class="actions"><div class="btn lg f" data-first data-id="play" data-play="${g.key}" data-amb="${art(g.hero)}">${icon('play', 22, 2, true)}Play</div></div></div>
        ${rest.length ? `<div class="tray lg"><h2>Jump back in</h2><div class="rowx">${rest.map(x =>
          `<div class="wide f" data-id="w-${x.key}" data-play="${x.key}"><div class="ph"><img src="${art(x.wide || x.hero)}" alt=""></div><div class="cap"><div class="n">${esc(x.name)}</div><div class="m">${libMeta(x)}</div></div></div>`).join('')}</div></div>` : ''}`;
    },
    library() {
      if (!LIB.length) return noGames();
      const counts = { all: LIB.length };
      for (const g of LIB) counts[g.store] = (counts[g.store] || 0) + 1;
      const stores = Object.keys(counts).filter(k => k !== 'all').sort();
      if (S.filter !== 'all' && !counts[S.filter]) S.filter = 'all';
      const base = S.sort === 'name' ? [...LIB].sort((a, b) => a.name.localeCompare(b.name)) : SORTED;
      const list = base.filter(g => S.filter === 'all' || g.store === S.filter);
      return `<div class="page"><div class="scroll" data-scroll="y"><div class="title">Library</div>
        <div class="bar">${seg('filter', [['all', 'All', counts.all], ...stores.map(k => [k, k, counts[k]])], S.filter, 'lg f', 'data-id="filter"')}
          <div class="chip lg f" data-id="sort" data-act="sort">${icon('arrow-up-down', 20, 2)}<span>Sort</span>${S.sort === 'name' ? 'A to Z' : 'Recently played'}</div></div>
        <div class="grid">${list.map((g, i) => posterCard(art(g.cover), g.name, libMeta(g), `data-id="g-${g.key}" data-play="${g.key}" data-amb="${art(g.hero)}" ${i === 0 ? 'data-first' : ''}`)).join('')}</div></div></div>`;
    },
    launch() {
      const o = !S.game && S.opening, g = o ? null : LIB.find(x => x.key === S.game) || SORTED[0];
      if (!o && !g) return '';
      const pic = o ? o.pic : art(g.hero), cover = o ? o.poster : art(g.cover), name = o ? o.name : g.name, host = esc(S.lib && S.lib.host || 'GOAT');
      const doing = o ? (o.kind === 'xbox' ? 'Opening the Xbox app on ' + host : 'Opening Steam on ' + host) : 'Starting on ' + host;
      return `<img class="art" src="${esc(pic)}" alt=""><div class="dim"></div>
        <div class="center"><div class="poster"><div class="ph"><img src="${esc(cover)}" alt=""></div></div><h1>${esc(name)}</h1>
          <div class="starting lg on-dark">${S.note ? esc(S.note) : `<span class="spin"></span>${doing}`}</div></div>`;
    },
    gamepass() { return shop('gamepass'); },
    steam() { return shop('steam'); },
    settings() {
      const cats = [['video', 'monitor', 'Video', ''], ['goat', 'laptop', esc(S.lib && S.lib.host || 'GOAT'), S.goat === 'ready' ? 'Ready' : ''],
        ['appearance', 'sun-moon', 'Appearance', { dark: 'Dark', light: 'Light', auto: 'Automatic' }[S.theme]], ['about', 'info', 'About', '']];
      const status = { ready: 'Ready · on this network', away: 'Not answering', looking: 'Looking for it' }[S.goat];
      const D = {
        video: `<div class="label">The stream</div><div class="group lg card">
            ${row('Resolution, frame rate and bitrate', "They're Moonlight's own settings: the gear at its top left", val('Open Moonlight'), 'data-first data-id="ml" data-act="moonlight"')}</div>
          <div class="note">What you set there holds for every game started from here.</div>`,
        goat: `<div class="group lg card"><div class="host"><div class="big">${icon('laptop', 38, 1.8)}</div><div style="flex:1"><h2>${esc(S.lib && S.lib.host || 'GOAT')}</h2>
            <div class="sub"><span class="dot ${S.goat}" style="width:9px;height:9px;border-radius:50%;background:${S.goat === 'ready' ? 'var(--green)' : S.goat === 'away' ? '#ff9f0a' : 'var(--ink3)'}"></span>${status}</div></div></div></div>
          <div class="label" style="margin-top:30px">Library</div><div class="group lg card">
            ${row('Look for new games', `${LIB.length} ${LIB.length === 1 ? 'game' : 'games'} here now`, val(S.goat === 'looking' ? 'Looking' : 'Look now'), 'data-first data-id="look" data-act="refresh"')}</div>
          <div class="note">A game installed on ${esc(S.lib && S.lib.host || 'GOAT')} shows here once its library has been synced there.</div>`,
        appearance: `<div class="label">Theme</div><div class="group lg card"><div class="themes">${[['light', 'Light'], ['dark', 'Dark'], ['auto', 'Automatic']].map(([k, label]) =>
            `<div class="th f ${S.theme === k ? 'on' : ''}" data-id="th-${k}" data-theme-pick="${k}" ${S.theme === k ? 'data-first' : ''}><div class="pv">${preview(k)}</div>${label}</div>`).join('')}</div></div>
          <div class="note">Automatic is light by day and dark from seven in the evening.</div>
          <div class="label">Glass</div><div class="group lg card">
            ${row('Game art behind the page', 'The picture of the game in focus, behind everything', tog('tint', S.tint), 'data-id="tint"')}
            ${row('Reduce transparency', 'Makes the glass solid and easier to read', tog('solid', S.solid), 'data-id="solid"')}</div>`,
        about: `<div class="label">This page</div><div class="group lg card">
            ${row('Moonlight page', '', val(esc(S.version || ''), false), 'data-first data-id="ver"')}${TV ? row('Mango Screen Cast', '', val(esc(window.Mango.version()), false), 'data-id="mango"') : ''}${row('Streaming', '', val('Moonlight', false), 'data-id="by"')}${row('On ' + esc(S.lib && S.lib.host || 'GOAT'), '', val('Sunshine', false), 'data-id="on"')}</div>`,
      };
      return `<div class="page"><div class="title">Settings</div>
        <div class="cats lg card" data-zone>${cats.map(([id, ic, label, v]) => `<div class="cat f ${S.tab === id ? 'on' : ''}" data-id="cat-${id}" data-tab="${id}"><div class="tile">${icon(ic, 22, 2)}</div>${label}<div class="v">${v}</div></div>`).join('')}</div>
        <div class="detail" data-zone>${D[S.tab] || D.video}</div></div>`;
    },
  };

  // ---- the two stores: their own public lists, every one a row, to look through from the couch ----
  const proxy = url => getJson('proxy?u=' + encodeURIComponent(url));
  const SHOPS = {
    gamepass: { title: 'Game Pass', mark: 'brand-xbox', rows: [['Most popular', 'a884932a-f02b-40c8-a903-a008c23b1df1'], ['Recently added', '163cdff5-442e-4957-97f5-1050a3546511'],
      ['Coming soon', '4165f752-d702-49c8-886b-fb57936f6bae'], ['EA Play', '1d33fbb9-b895-4732-a8ca-a55c8b99fa2c'], ['Bethesda', '79fe89cf-f6a3-48d4-af6c-de4482cf4a51'],
      ['Leaving soon', '393f05bf-e596-4ef6-9487-6d4fa0eab987']] },
    steam: { title: 'Steam', mark: 'brand-steam', rows: [['Top sellers', 'topsellers'], ['Specials', 'specials'], ['Most played', 'played'], ['Free to play', 'free'],
      ['New releases', 'new_releases'], ['Coming soon', 'coming_soon']] },
  };
  const shelves = {};       // 'steam:0' → { items } | { error } | { loading }
  let pcGames = null;
  // A store's release year; a placeholder date (the Microsoft Store's 9998) is none.
  const year = t => { const d = t ? new Date(t) : null, y = d && !isNaN(d) ? d.getFullYear() : 0; return y > 1980 && y <= new Date().getFullYear() + 3 ? y : ''; };
  const words = (s, n) => { s = String(s || '').replace(/\s+/g, ' ').trim(); return s.length > n ? s.slice(0, s.lastIndexOf(' ', n)) + '…' : s; };

  async function gamepassRow(list) {
    const ids = async id => (await proxy(`https://catalog.gamepass.com/sigls/v2?id=${id}&language=en-us&market=US`)).filter(x => x.id).map(x => x.id);
    pcGames = pcGames || ids('fdd9e2a7-0fee-49f6-ad69-4354098401ff').then(a => new Set(a)).catch(() => new Set());
    const pc = await pcGames;
    let all = await ids(list);
    const onPc = all.filter(x => pc.has(x));
    if (onPc.length >= 6) all = onPc;
    all = all.slice(0, 14);
    if (!all.length) return [];
    const got = (await proxy(`https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=${all.join(',')}&market=US&languages=en-US`)).Products || [];
    const by = Object.fromEntries(got.map(p => [p.ProductId, p]));
    return all.map(id => by[id]).filter(Boolean).map(p => {
      const lp = p.LocalizedProperties && p.LocalizedProperties[0] || {}, mp = p.MarketProperties && p.MarketProperties[0] || {};
      const img = (purposes, w, h) => {
        for (const want of purposes) {
          const hit = (lp.Images || []).find(i => i.ImagePurpose === want);
          if (hit) return (hit.Uri.startsWith('//') ? 'https:' + hit.Uri : hit.Uri) + `?w=${w}&h=${h}&q=85`;
        }
        return '';
      };
      const category = p.Properties && p.Properties.Category || 'Game';
      return { shop: 'gamepass', id: p.ProductId, name: pretty(lp.ProductTitle), poster: img(['Poster', 'BoxArt'], 360, 540), hero: img(['SuperHeroArt', 'Hero', 'TitledHeroArt'], 1920, 1080),
        line: esc(category), lead: 'Included', sub: 'with Game Pass', dev: lp.DeveloperName || lp.PublisherName || '', kind: category,
        year: year(mp.OriginalReleaseDate), blurb: words(lp.ShortDescription || lp.ProductDescription, 300) };
    }).filter(i => i.poster);
  }

  // Steam's lists from its own charts and front page (its search page answers too few askings from one home).
  let featured = null, charts = null;
  async function steamRow(list) {
    let ids;
    if (list === 'topsellers') ids = ((await proxy('https://api.steampowered.com/IStoreTopSellersService/GetWeeklyTopSellers/v1/?input_json='
      + encodeURIComponent(JSON.stringify({ context: { language: 'english', country_code: 'US' }, page_count: 40 })))).response || {}).ranks || [];
    else if (list === 'played' || list === 'free') ids = ((await (charts = charts || proxy('https://api.steampowered.com/ISteamChartsService/GetMostPlayedGames/v1/'))).response || {}).ranks || [];
    else ids = (((await (featured = featured || proxy('https://store.steampowered.com/api/featuredcategories?cc=us&l=en')))[list] || {}).items || []).filter(x => x.type === 0);
    ids = [...new Set(ids.map(x => String(x.appid || x.id)))].slice(0, list === 'free' ? 60 : 24);
    if (!ids.length) return [];
    const got = [];
    for (let k = 0; k < ids.length; k += 30) {
      const input = { ids: ids.slice(k, k + 30).map(a => ({ appid: Number(a) })), context: { language: 'english', country_code: 'US', steam_realm: 1 },
        data_request: { include_assets: true, include_basic_info: true, include_release: true, include_reviews: true } };
      got.push(...(((await proxy('https://api.steampowered.com/IStoreBrowseService/GetItems/v1?input_json=' + encodeURIComponent(JSON.stringify(input)))).response || {}).store_items || []));
    }
    const by = Object.fromEntries(got.map(i => [String(i.appid), i]));
    const out = [];
    for (const id of ids) {
      const it = by[id], a = it && it.assets;
      if (!it || it.type !== 0 || it.is_adult_only || (it.content_descriptorids || []).some(d => d === 3 || d === 4)) continue;
      if (!a || !a.asset_url_format || !(a.library_capsule || a.library_capsule_2x)) continue;
      if (list === 'free' && !it.is_free) continue;
      const url = f => f ? 'https://shared.akamai.steamstatic.com/store_item_assets/' + a.asset_url_format.replace('${FILENAME}', f) : '';
      const buy = it.best_purchase_option || {}, off = buy.discount_pct || 0, rel = it.release || {};
      const soon = !!(it.is_coming_soon || rel.is_coming_soon);
      const info = it.basic_info || {};
      out.push({ shop: 'steam', id, name: pretty(it.name), poster: url(a.library_capsule || a.library_capsule_2x), hero: url(a.library_hero || a.library_hero_2x),
        line: off ? `${esc(buy.formatted_final_price)}<span class="off">−${off}%</span>` : it.is_free ? 'Free to play' : buy.formatted_final_price ? esc(buy.formatted_final_price) : soon ? 'Coming soon' : 'On Steam',
        lead: off ? `Save ${off}%` : it.is_free ? 'Free to play' : buy.formatted_final_price || (soon ? 'Coming soon' : ''), sub: off ? `Now ${buy.formatted_final_price}` : 'on Steam', deal: !!off,
        price: buy.formatted_final_price || '', was: off ? buy.formatted_original_price || '' : '', free: !!it.is_free, soon,
        dev: (info.developers && info.developers[0] && info.developers[0].name) || (info.publishers && info.publishers[0] && info.publishers[0].name) || '',
        year: rel.steam_release_date ? new Date(rel.steam_release_date * 1000).getFullYear() : '', blurb: words(info.short_description, 300),
        review: (label => /^No /.test(label) ? '' : label)(it.reviews && it.reviews.summary_filtered && it.reviews.summary_filtered.review_score_label || '') });
      if (out.length >= 14) break;
    }
    return out;
  }

  function loadShelf(id, i) {
    const key = id + ':' + i;
    if (shelves[key]) return;           // loading, here, or failed: "Try again" forgets a failure
    shelves[key] = { loading: true };
    (id === 'gamepass' ? gamepassRow : steamRow)(SHOPS[id].rows[i][1]).then(items => { shelves[key] = { items }; }, () => { shelves[key] = { error: true }; })
      .then(() => { if (S.screen === id) remount(); });
  }

  // What a store's game is to GOAT: already there (Play), in the Steam library or free (Install), or to be bought.
  const steamOwns = id => !!(S.lib && (S.lib.steamOwned || []).map(String).includes(String(id)));
  function verdict(g) {
    const host = S.lib && S.lib.host || 'GOAT', mine = owned(g.name);
    if (mine) return { act: 'play', key: mine.key, label: 'Play', note: 'On ' + host };
    if (g.shop === 'gamepass') return g.year && g.year > new Date().getFullYear() ? { act: 'store', kind: 'xbox', label: 'View on ' + host, note: 'Coming to Game Pass' }
      : { act: 'store', kind: 'xbox', label: 'Install on ' + host, note: 'Included with Game Pass' };
    if (steamOwns(g.id)) return { act: 'store', kind: 'steam-install', label: 'Install on ' + host, note: 'In your Steam library' };
    if (g.free) return { act: 'store', kind: 'steam-install', label: 'Install on ' + host, note: 'Free to play' };
    if (g.soon) return { act: 'store', kind: 'steam-store', label: 'View on ' + host, note: 'Coming soon' };
    return { act: 'store', kind: 'steam-store', label: 'Buy on ' + host, note: g.was ? g.price + ', was ' + g.was : g.price || 'On Steam' };
  }
  const gameAt = (shop, row, i) => ((shelves[shop + ':' + row] || {}).items || [])[i];

  function shop(id) {
    const def = SHOPS[id];
    setTimeout(() => def.rows.forEach((r, i) => loadShelf(id, i)), 0);
    const first = shelves[id + ':0'] || {};
    const fi = Math.max(0, (first.items || []).findIndex(i => i.hero)), f = (first.items || [])[fi];
    // The banner's picture comes through the host, so the page may read how bright it is (for the glass on it).
    const big = f && (DEMO ? f.hero || f.poster : 'img?u=' + encodeURIComponent(f.hero || f.poster));
    const v = f && verdict(f);
    const banner = f
      ? `<div class="feature f" data-first data-id="feat" data-open="${id}:0:${fi}" data-amb="${esc(big)}"><img src="${esc(big)}" alt="">
          <div class="foot lg tray" data-adapt=".feature > img|.01,.70,.99,.97"><div class="txt"><div class="eyebrow">${esc(def.rows[0][0])}${f.review ? ' · ' + esc(f.review) : ''}</div><h2>${esc(f.name)}</h2></div>
            <div class="deal"><b class="${f.deal ? 'off' : ''}">${esc(v.note)}</b>${esc(f.dev)}</div><div class="go">${esc(v.label)}${icon('chevron-right', 22, 2.2)}</div></div></div>`
      : `<div class="feature sk"></div>`;
    const host = esc(S.lib && S.lib.host || 'GOAT');
    const rows = def.rows.map(([title], r) => {
      const sh = shelves[id + ':' + r] || {};
      const cards = sh.items
        ? (sh.items.length ? sh.items.map((g, i) => posterCard(g.poster, g.name, owned(g.name) ? `${icon('check', 15, 2.6)}On ${host}` : g.line, `data-id="s-${r}-${g.id}" data-open="${id}:${r}:${i}" ${g.hero ? `data-amb="${esc(g.hero)}"` : ''}`)).join('')
          : `<div class="gone">Nothing on this list right now.</div>`)
        : sh.error ? `<div class="gone">${esc(def.title)} isn't answering. <span class="btn lg f" data-id="again-${r}" data-act="shelf-again" data-row="${r}">${icon('refresh-cw', 22, 2.2)}Try again</span></div>`
        : Array.from({ length: 8 }, () => `<div class="poster sk"></div>`).join('');
      return `<section class="srow"><h3>${esc(title)}</h3><div class="clip"><div class="rowx" data-scroll="x">${cards}</div></div></section>`;
    }).join('');
    return `<div class="page shop"><div class="scroll" data-scroll="y" data-top="150"><div class="title"><span class="brand">${icon(def.mark, 46)}</span>${def.title}</div>${banner}
      <div class="rows">${rows}</div></div></div>`;
  }

  // ---- a game's card, over the page: its picture, what it is, and the one thing to do with it ----
  function sheet() {
    const g = S.sheet && gameAt(S.sheet.shop, S.sheet.row, S.sheet.i);
    if (!g) return '';
    const v = verdict(g), host = S.lib && S.lib.host || 'GOAT';
    const pic = g.hero || g.poster;
    const bits = [g.shop === 'gamepass' ? 'Game Pass' : 'Steam', g.shop === 'gamepass' ? g.kind : g.review, g.dev, g.year].filter(Boolean);
    const how = v.act === 'play' ? `It starts on ${host} and streams here.`
      : v.kind === 'xbox' ? `Opens it in the Xbox app on ${host}, streamed here: press Install there with your controller. It keeps downloading after you leave.`
      : v.kind === 'steam-install' ? `Opens Steam's install on ${host}, streamed here: press Install there with your controller. It keeps downloading after you leave.`
      : `Opens its page in Steam on ${host}, streamed here, to buy it with your controller; it installs from there.`;
    const button = v.act === 'play'
      ? `<div class="btn f" data-first data-id="sheet-go" data-play="${v.key}">${icon('play', 22, 2, true)}Play</div>`
      : `<div class="btn f" data-first data-id="sheet-go" data-act="store" data-kind="${v.kind}" data-sid="${esc(g.id)}">${icon(v.label.startsWith('View') ? 'arrow-up-right' : 'download', 22, 2.2)}${esc(v.label)}</div>`;
    return `<div id="sheet"><div class="scrim"></div><div class="panel lg card">
      <div class="art"><img src="${esc(pic)}" alt=""></div>
      <div class="info"><div class="eyebrow">${bits.map(esc).join(' · ')}</div><h1>${esc(g.name)}</h1>
        ${g.blurb ? `<p>${esc(g.blurb)}</p>` : ''}
        ${S.note ? `<div class="say">${esc(S.note)}</div>` : ''}
        <div class="acts">${button}<div class="btn lg f" data-id="sheet-close" data-act="close">Close</div><div class="state"><b>${esc(v.note)}</b>${esc(how)}</div></div></div></div></div>`;
  }

  // Opens a store's game on GOAT, in a stream of GOAT's own store (its Store app in Sunshine).
  function storeOpen(kind, id) {
    const g = S.sheet && gameAt(S.sheet.shop, S.sheet.row, S.sheet.i);
    if (!g) return;
    let said;
    if (!TV) said = 'desk';
    else if (typeof window.Mango.store !== 'function') said = 'old';
    else said = window.Mango.store(kind, String(id), g.name);
    trace('store ' + kind + ' ' + id + ': ' + said);
    if (said === 'ok') {
      S.opening = { name: g.name, pic: g.hero || g.poster, poster: g.poster, kind };
      S.back = S.screen; S.screen = 'launch'; S.game = null; S.note = '';
      return mount();
    }
    S.note = { desk: 'On the TV this opens it on GOAT.', old: 'Mango needs its update for this; it comes by itself in a few minutes.',
      'no-store': "GOAT's store isn't set up for streaming yet.", 'no-moonlight': "Moonlight isn't on this TV." }[said] || "GOAT didn't take it: " + said;
    mount('[data-id="sheet-go"]');
  }

  // A little picture of the page for the theme picker.
  function preview(k) {
    const one = (dark, clip = '') => {
      const bg = dark ? 'linear-gradient(135deg,#1c3fc4,#0a1238 55%,#05060b)' : 'linear-gradient(135deg,#dfe9ff,#f3f4f8 55%,#ffe6ee)';
      const glass = 'rgba(12,14,22,.86)', ink = dark ? 'rgba(255,255,255,.75)' : 'rgba(20,24,40,.6)';
      return `<div style="position:absolute;inset:0;background:${bg};${clip}"><i style="left:10px;top:10px;bottom:10px;width:16px;border-radius:8px;background:${glass}"></i><i style="left:38px;top:16px;width:64px;height:8px;border-radius:4px;background:${ink}"></i>${
        ['#e2574c', '#3d9bff', '#f2b233', '#45d6c8', '#8583ff'].map((c, i) => `<i style="left:${38 + i * 50}px;top:38px;width:40px;height:60px;border-radius:7px;background:${c};opacity:.9"></i>`).join('')}<i style="left:38px;top:110px;width:150px;height:22px;border-radius:11px;background:${glass}"></i></div>`;
    };
    return k === 'auto' ? one(false) + one(true, 'clip-path:polygon(58% 0,100% 0,100% 100%,42% 100%)') : one(k === 'dark');
  }

  // ---- the frame ----
  const NAV = [['home', 'house', 'Home'], ['library', 'library-big', 'Library'], ['gamepass', 'brand-xbox', 'Game Pass'], ['steam', 'brand-steam', 'Steam']];
  const NAV2 = [['settings', 'settings', 'Settings']];
  function drawRail() {
    // Icons only, the bar always thin: the page that's open shows its own name.
    const item = ([id, ic, label]) => `<div class="ri f ${S.screen === id ? 'on' : ''}" data-id="nav-${id}" data-go="${id}" aria-label="${label}">${icon(ic, ic.startsWith('brand') ? 30 : 31, 1.8)}</div>`;
    $('#rail').innerHTML = `<div class="items">${NAV.map(item).join('')}</div><div class="spacer"></div><div class="items">${NAV2.map(item).join('')}</div>`;
  }
  function drawStatus() {
    const t = new Date().toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' }).replace(/\s?[AP]M/, '');
    const say = { ready: 'Ready', away: 'Not answering', looking: 'Looking' }[S.goat];
    // Over Home's picture, the pill and the time take their ink from the corner of it they sit on.
    const st = $('#status');
    if (S.screen === 'home' && LIB.length) st.dataset.adapt = '#ambient img.show|.80,.03,.97,.09';
    else { delete st.dataset.adapt; st.classList.remove('on-dark', 'on-bright'); }
    st.innerHTML = `<div class="pill lg"><div class="dot ${S.goat === 'ready' ? '' : S.goat}"></div>${esc(S.lib && S.lib.host || 'GOAT')}<span>${say}</span></div><div class="time">${t}</div>`;
    adaptAll();
  }
  setInterval(() => { const t = $('#status .time'); if (t) t.textContent = new Date().toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' }).replace(/\s?[AP]M/, ''); }, 20000);

  // The page behind: the game in focus, far out of focus. Changed a moment after the focus rests, not on every step.
  let ambOn = 0, ambWait = 0;
  // The page sits on the picture of the game in focus; with none (`src` empty), it shows its own color.
  function ambient(src, now) {
    clearTimeout(ambWait);
    ambWait = setTimeout(() => {
      const imgs = [$('#ambA'), $('#ambB')];
      stage.classList.toggle('plain', !src);
      if (!src) { for (const i of imgs) { i.classList.remove('show'); delete i.dataset.src; } return; }
      if (imgs[ambOn].dataset.src === src) return;
      ambOn = 1 - ambOn;
      const img = imgs[ambOn];
      img.dataset.src = src; img.src = src;
      img.classList.add('show'); imgs[1 - ambOn].classList.remove('show');
      img.decode().then(adaptAll, () => {});   // what's over it answers to the new picture
    }, now ? 0 : 260);
  }
  // Home is its game's picture; the other pages show one unless Settings' "Game art behind the page" is off.
  const pictured = () => S.tint || S.screen === 'home';

  // What's over a picture answers to the picture: glass over bright art is smoked deeper (its words are always white),
  // and in the light theme words straight on dark art turn white.
  async function adaptAll() {
    for (const el of $$('[data-adapt]')) {
      const [sel, box] = el.dataset.adapt.split('|'), img = $(sel), [x0, y0, x1, y1] = box.split(',').map(Number);
      if (!img) continue;
      try {
        await img.decode();
        const W = img.clientWidth, H = img.clientHeight, s = Math.max(W / img.naturalWidth, H / img.naturalHeight);
        const [px, py] = getComputedStyle(img).objectPosition.split(' ').map(v => parseFloat(v) / 100);
        const ox = (img.naturalWidth * s - W) * px, oy = (img.naturalHeight * s - H) * py;
        const c = document.createElement('canvas'); c.width = c.height = 24;
        const ctx = c.getContext('2d', { willReadFrequently: true });
        ctx.drawImage(img, (ox + x0 * W) / s, (oy + y0 * H) / s, (x1 - x0) * W / s, (y1 - y0) * H / s, 0, 0, 24, 24);
        const d = ctx.getImageData(0, 0, 24, 24).data;
        let sum = 0;
        for (let i = 0; i < d.length; i += 4) sum += (.299 * d[i] + .587 * d[i + 1] + .114 * d[i + 2]) / 255;
        const bright = sum / (d.length / 4) > .56, light = stage.dataset.theme === 'light';
        el.classList.toggle('on-dark', light && !bright);
        el.classList.toggle('on-bright', bright);
      } catch {
        // A picture that can't be read: the deeper glass and white words, which read over anything.
        el.classList.toggle('on-dark', stage.dataset.theme === 'light');
        el.classList.add('on-bright');
      }
    }
  }

  // A list longer than the screen moves so that what has the focus is on it.
  function reveal(el) {
    for (let sc = el.closest('[data-scroll]'); sc; sc = sc.parentElement && sc.parentElement.closest('[data-scroll]')) {
      let at = 0, shift = Number(sc.dataset.shift || 0);
      const x = sc.dataset.scroll === 'x';
      for (let n = el; n && n !== sc; n = n.offsetParent) at += x ? n.offsetLeft : n.offsetTop;
      if (x) {
        if (at + el.offsetWidth - shift > 1640) shift = at + el.offsetWidth - 1640;
        if (at - shift < 0) shift = at;
      } else {
        const room = el.classList.contains('poster') ? 100 : 24, top = Number(sc.dataset.top || 226);
        if (at + el.offsetHeight + room - shift > 1066) shift = at + el.offsetHeight + room - 1066;
        if (at - shift < 130) shift = Math.max(0, at - top);
      }
      sc.dataset.shift = shift;
      sc.classList.toggle('scrolled', shift > 0);
      sc.style.transform = x ? `translateX(${-shift}px)` : `translateY(${-shift}px)`;
    }
  }

  function setFocus(el) {
    if (!el) return;
    $$('.focus').forEach(x => x.classList.remove('focus'));
    el.classList.add('focus');
    const inRail = !!el.closest('#rail');
    S.rail = inRail;
    reveal(el);
    const amb = el.dataset.amb;
    if (amb && pictured()) ambient(amb);
  }

  const effective = () => S.theme === 'auto' ? ((h => h >= 19 || h < 7)(new Date().getHours()) ? 'dark' : 'light') : S.theme;
  function mount(keep) {
    stage.dataset.theme = effective();
    stage.dataset.screen = S.screen;
    stage.classList.toggle('solid', S.solid);
    const html = (VIEWS[S.screen] || VIEWS.home)();
    document.documentElement.classList.add('still');
    $('#screens').innerHTML = `<section class="screen show" id="${S.screen}">${html}</section>${S.sheet ? sheet() : ''}`;
    stage.classList.toggle('sheeted', !!S.sheet);
    drawRail(); drawStatus();
    const scr = $('#screens');
    let target = keep ? $(keep) : null;
    if (S.sheet && !(target && target.closest('#sheet'))) target = $('#sheet [data-first]') || $('#sheet .f');
    const own = $('[data-first]', scr) || $('.f', scr);
    // A page that had nothing to take the focus (GOAT still being looked for) left it on the side bar: now it has.
    if (S.fell && own) { target = own; S.rail = false; }
    S.fell = !own;
    if (!target && S.rail) target = $(`#rail .ri[data-go="${S.screen}"]`) || $('#rail .ri');
    target = target || own || $(`#rail .ri[data-go="${S.screen}"]`);
    // A page with no game of its own (Settings) sits on the last one played.
    const first = $('[data-amb]', scr), pic = first ? first.dataset.amb : SORTED[0] ? art(SORTED[0].hero) : '';
    ambient(pictured() ? pic : '', true);
    setFocus(target);
    requestAnimationFrame(() => requestAnimationFrame(() => document.documentElement.classList.remove('still')));
  }
  // The page drawn again where it is, the focus staying on the same thing.
  function remount() {
    const f = $('.focus'), id = f && f.dataset.id;
    mount(id ? `[data-id="${id}"]` : null);
  }

  // ---- GOAT ----
  let asking = false;
  async function refresh() {
    if (asking || DEMO) return;
    asking = true;
    if (S.goat !== 'ready') {
      const was = S.goat;
      S.goat = 'looking';
      drawStatus();
      if (was !== 'looking' && S.screen !== 'launch' && (!LIB.length || (S.screen === 'settings' && S.tab === 'goat'))) remount();
    }
    try {
      const j = await getJson('goat/refresh');
      const changed = JSON.stringify(j.games) !== JSON.stringify(S.lib && S.lib.games) || S.goat !== 'ready';
      S.goat = 'ready';
      if (changed) { setLibrary(j); if (S.screen !== 'launch') remount(); }
    } catch {
      const was = S.goat;
      S.goat = 'away';
      if (was !== 'away' && S.screen !== 'launch' && (!LIB.length || (S.screen === 'settings' && S.tab === 'goat'))) remount();
    }
    asking = false;
    drawStatus();
  }

  function play(key) {
    const g = LIB.find(x => x.key === key);
    if (!g) return;
    if (S.screen !== 'launch') S.back = S.screen;
    S.game = key; S.note = ''; S.screen = 'launch'; S.rail = false;
    mount();
    clearTimeout(S.starting);
    S.starting = setTimeout(() => {
      if (S.screen !== 'launch' || S.game !== key) return;
      const ok = TV ? window.Mango.play(key) : true;
      if (ok) {
        S.played[key] = Math.floor(Date.now() / 1000);
        setLibrary(S.lib);
        if (!TV) setTimeout(window.resumed, 2500);
      } else {
        S.note = "Moonlight isn't on this TV";
        mount();
        setTimeout(() => { if (S.screen === 'launch') { S.screen = S.back; mount(); } }, 2600);
      }
    }, 450);
  }
  // Back on this page after a game, or after anything else that covered it.
  window.resumed = () => {
    if (S.screen === 'launch') { S.screen = S.back || 'home'; S.opening = null; mount(S.game ? `[data-play="${S.game}"]` : null); }
    refresh();
  };

  // ---- the remote ----
  // What's next in a direction is what lies beyond that edge of the thing in focus: first what's in line with it
  // (the nearest), and for Up and Down, failing that, the nearest out of line (a row that ends short). Left with
  // nothing to the left goes to the side bar, which is the only way in besides Back; Up and Down never wander into
  // it, nor out of a column of Settings into the other.
  function move(dir) {
    const cur = $('.focus'), scr = $('#screens');
    if (S.sheet) {
      const btns = $$('#sheet .f'), i = btns.indexOf(cur);
      if (dir === 'left' && i > 0) setFocus(btns[i - 1]);
      else if (dir === 'right' && i >= 0 && i < btns.length - 1) setFocus(btns[i + 1]);
      else if (i < 0) setFocus(btns[0]);
      return;
    }
    const all = $$('#screens .f, #rail .f').filter(e => e.offsetParent !== null);
    if (!cur || !all.includes(cur)) return setFocus($('[data-first]', scr) || all[0]);
    const inRail = !!cur.closest('#rail'), vertical = dir === 'up' || dir === 'down';
    const here = $(`#rail .ri[data-go="${S.screen}"]`) || $('#rail .ri');
    // In the side bar: Up and Down along it, Right back to what had the focus on the page (or where the page starts).
    if (inRail && dir === 'left') return;
    if (inRail && dir === 'right') return setFocus((S.left && $(`[data-id="${S.left}"]`, scr)) || $('[data-first]', scr) || $('.f', scr) || cur);
    // Settings: Right from a category goes to the top of what it holds.
    if (dir === 'right' && cur.classList.contains('cat')) return setFocus($('.detail [data-first]') || $('.detail .f') || cur);
    if (!vertical && cur.classList.contains('seg')) {
      const os = $$('.o', cur), i = os.findIndex(o => o.classList.contains('on')), n = i + (dir === 'right' ? 1 : -1);
      if (n >= 0 && n < os.length) return pick(cur.dataset.seg, os[n].dataset.v);
    }
    const a = cur.getBoundingClientRect(), zone = vertical && cur.closest('[data-zone]');
    let best = null, score = Infinity, far = null, farScore = Infinity;
    for (const el of all) {
      if (el === cur || !!el.closest('#rail') !== inRail || (zone && !zone.contains(el))) continue;
      const b = el.getBoundingClientRect();
      const gap = dir === 'left' ? a.left - b.right : dir === 'right' ? b.left - a.right : dir === 'up' ? a.top - b.bottom : b.top - a.bottom;
      if (gap < -8) continue;                 // not beyond that edge (a focused thing is drawn a little larger)
      const aside = vertical ? Math.max(0, b.left - a.right, a.left - b.right) : Math.max(0, b.top - a.bottom, a.top - b.bottom);
      if (aside === 0) {
        const n = gap + (vertical ? Math.abs(b.left - a.left) : Math.abs(b.top - a.top)) * .05;
        if (n < score) { score = n; best = el; }
      } else if (vertical && gap + aside * 3 < farScore) { farScore = gap + aside * 3; far = el; }
    }
    best = best || far;
    if (!best && dir === 'left' && !inRail) {
      if (cur.closest('.detail') && $('.cat.on')) best = $('.cat.on');
      else { S.left = cur.dataset.id || ''; return setFocus(here); }
    }
    if (!best) return;
    if (dir === 'left' && best.classList.contains('cat')) best = $('.cat.on') || best;
    // The side bar shows each page as the focus passes over it; Right or OK then goes into the page.
    if (inRail && best.dataset.go && best.dataset.go !== S.screen) {
      S.screen = best.dataset.go; S.left = ''; S.rail = true;
      return mount(`#rail .ri[data-go="${S.screen}"]`);
    }
    setFocus(best);
    // Settings' categories show what they hold as the focus passes over them.
    if (best.classList.contains('cat') && S.tab !== best.dataset.tab) { S.tab = best.dataset.tab; mount(`.cat[data-tab="${S.tab}"]`); }
  }
  function pick(name, v) {
    if (name === 'filter') S.filter = v;
    else if (name === 'shelf') S.shelf[S.screen] = Number(v);
    mount(`.seg[data-seg="${name}"]`);
  }
  function press(el) {
    if (!el) return;
    const o = el.closest('.o'), sg = el.closest('.seg');
    if (o && sg) return pick(sg.dataset.seg, o.dataset.v);
    const go = el.closest('[data-go]');
    if (go) {
      const scr = $('#screens');
      if (go.dataset.go === S.screen && ($('[data-first]', scr) || $('.f', scr))) return setFocus((S.left && $(`[data-id="${S.left}"]`, scr)) || $('[data-first]', scr) || $('.f', scr));
      S.screen = go.dataset.go; S.rail = false; S.left = '';
      return mount();
    }
    const tab = el.closest('[data-tab]');
    if (tab) { S.tab = tab.dataset.tab; return mount(`.cat[data-tab="${S.tab}"]`); }
    const th = el.closest('[data-theme-pick]');
    if (th) { S.theme = th.dataset.themePick; saved.set('theme', S.theme); return mount(`[data-theme-pick="${S.theme}"]`); }
    const r = el.closest('.row'), t = r && $('.tog', r);
    if (t) { const k = t.dataset.tog; S[k] = !S[k]; saved.set(k, S[k]); return mount(`.row[data-id="${k}"]`); }
    const f = el.closest('.f');
    if (!f) return;
    if (!f.classList.contains('focus')) return setFocus(f);
    const act = f.dataset.act;
    if (act === 'sort') { S.sort = S.sort === 'name' ? 'recent' : 'name'; saved.set('sort', S.sort); return mount('[data-id="sort"]'); }
    if (act === 'refresh') return refresh();
    if (act === 'shelf-again') { delete shelves[S.screen + ':' + (f.dataset.row || 0)]; return mount(); }
    if (act === 'close') return back();
    if (act === 'store') return storeOpen(f.dataset.kind, f.dataset.sid);
    if (f.dataset.open) {
      const [shop, row, i] = f.dataset.open.split(':');
      S.sheet = { shop, row: Number(row), i: Number(i), from: f.dataset.id }; S.note = '';
      return mount();
    }
    if (act === 'moonlight') return TV ? window.Mango.moonlight() : undefined;
    if (f.dataset.play) { if (S.sheet) { S.sheet = null; } play(f.dataset.play); }
  }
  function back() {
    if (S.sheet) { const was = S.sheet.from; S.sheet = null; S.note = ''; return mount(was ? `[data-id="${was}"]` : null); }
    if (S.screen === 'launch') { clearTimeout(S.starting); S.screen = S.back || 'home'; S.opening = null; return mount(S.game ? `[data-play="${S.game}"]` : null); }
    const cur = $('.focus');
    if (!cur || !cur.closest('#rail')) {
      S.left = cur && cur.dataset.id || '';
      return setFocus($(`#rail .ri[data-go="${S.screen}"]`) || $('#rail .ri'));
    }
    if (TV) window.Mango.exit();
  }
  window.remote = key => {
    if (key === 'ok') press($('.focus'));
    else if (key === 'back') back();
    else if (S.screen !== 'launch') move(key);
    const f = $('.focus');
    trace(`${key}: ${S.screen}${S.screen === 'settings' ? '/' + S.tab : ''}, focus ${f ? f.dataset.id || f.className : 'none'}${f && f.closest('#rail') ? ' (side bar)' : ''}`);
  };
  addEventListener('keydown', e => {
    if (TV) return;                       // the TV sends its remote through window.remote
    const k = e.key;
    if (k.startsWith('Arrow')) { e.preventDefault(); window.remote(k.slice(5).toLowerCase()); }
    else if (k === 'Enter' || k === ' ') { e.preventDefault(); window.remote('ok'); }
    else if (k === 'Escape' || k === 'Backspace') { e.preventDefault(); window.remote('back'); }
  });
  addEventListener('click', e => { if (!TV) press(e.target); });

  // The stage is drawn at 1920x1080 and scaled to the screen. On the TV the host says how many of the screen's pixels
  // the page has (window.fit(w, h), or Mango.width() and height()): a WebView's own innerWidth there was the screen's
  // pixels, not the page's units, so the page came out twice the size, and it doesn't always say when it changes.
  // The page's own pixel ratio turns the host's pixels into its units. Anywhere else the window says.
  let given = null, said = '';
  function fit(w, h) {
    if (w > 0 && h > 0) given = [w, h];
    else if (TV && !given) {
      try {
        const mw = window.Mango.width(), mh = window.Mango.height();
        if (mw > 0 && mh > 0) given = [mw, mh];
      } catch { /* an older host: the window is asked */ }
    }
    const ratio = window.devicePixelRatio || 1, root = document.documentElement;
    const W = given ? given[0] / ratio : root.clientWidth || innerWidth, H = given ? given[1] / ratio : root.clientHeight || innerHeight;
    if (!W || !H) return requestAnimationFrame(() => fit());
    const s = Math.min(W / 1920, H / 1080);
    stage.style.transform = `scale(${s})`;
    stage.style.left = (W - 1920 * s) / 2 + 'px';
    stage.style.top = (H - 1080 * s) / 2 + 'px';
    // In the TV's log (adb logcat -s chromium), each time the fit changes: what it was worked out from.
    const now = `fit ${s.toFixed(4)} of ${W}x${H}; host ${given ? given.join('x') : 'none'}, ratio ${ratio}, window ${innerWidth}x${innerHeight}, root ${root.clientWidth}x${root.clientHeight}`;
    if (now !== said) trace(said = now);
  }
  window.fit = fit;
  addEventListener('resize', () => fit());
  if (window.ResizeObserver) new ResizeObserver(() => fit()).observe(document.documentElement);

  (async () => {
    fit();
    const q = new URLSearchParams(location.search);
    if (q.get('theme')) S.theme = q.get('theme');
    try { S.version = (await getJson('version.json')).version; } catch { /* unnumbered */ }
    try { S.played = await getJson('goat/played.json'); } catch { /* nothing started here yet */ }
    try { setLibrary(await getJson('goat/library.json')); S.goat = 'ready'; } catch { /* never fetched: GOAT is asked below */ }
    if (!TV && !S.lib) await sample();
    if (q.get('screen') && VIEWS[q.get('screen')]) S.screen = q.get('screen');
    if (q.get('tab')) S.tab = q.get('tab');
    mount();
    await refresh();
    if (q.get('wait')) await new Promise(r => setTimeout(r, Number(q.get('wait'))));   // tests: let the lists arrive first
    for (const k of (q.get('keys') || '').split(',').filter(Boolean)) { window.remote(k); await new Promise(r => setTimeout(r, 60)); }
  })();
})();
