// Interface. Runs with the real app through window.api, or alone with demo.js (invented data) for screenshots and the film.
(async () => {
const demo = !window.api, api = window.api || window.demoApi;
const TEXT = await api.call('texts');
const LANGS = { es: ['ES', 'Español'], en: ['US', 'English'], pt: ['BR', 'Português'], fr: ['FR', 'Français'], ja: ['JP', '日本語'] };
const COUNTRIES = ['CO', 'MX', 'AR', 'CL', 'PE', 'EC', 'VE', 'UY', 'CR', 'ES', 'US', 'BR', 'PT', 'FR', 'DE', 'GB', 'JP'];
const LABEL = { EPIC: 'Epic Games', STEAM: 'Steam', GOG: 'GOG' };
const STEPS = { STEAM: ['st_open', 'st_license', 'st_library'], EPIC: ['st_open', 'st_get', 'st_checkout', 'st_library'], GOG: ['st_open', 'st_claim', 'st_library'] };
const calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
let snoozed = false, entering = true, burst = null, live = null;
let S = await api.call('state'), claim = S.claim, page = 'home', filter = 'ALL', step = 0, modal = null;

const $ = q => document.querySelector(q), L = () => S.settings.language || 'en';
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`);
const t = (k, ...a) => esc((TEXT[L()]?.[k] ?? k).replace(/%(\d)\$[sd]/g, (_, i) => a[i - 1]));
const n = (k, x) => { const p = TEXT[L()][k]; return esc(((x === 1 && p.one) || p.other).replace(/%1\$[sd]/, x)); };
const date = x => esc(new Intl.DateTimeFormat(L(), { dateStyle: 'short', timeStyle: 'short' }).format(x));
const cname = c => { try { return new Intl.DisplayNames([L()], { type: 'region' }).of(c); } catch { return c; } };
const flag = c => /^[A-Z]{2}$/.test(c) && [...COUNTRIES].includes(c) ? `<img class="flag" src="flags/${c}.svg" alt="${c}">` : `<small>${esc(c)}</small>`;
const I = { home: 'M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z', history: 'M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5M12 7v5l3 2', settings: 'M4 7h10M18 7h2M4 17h2M10 17h10M16 5v4M8 15v4', refresh: 'M20 11a8 8 0 1 0-2 6M20 4v7h-7', add: 'M12 5v14M5 12h14', link: 'M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5' };
const icon = k => `<svg class="i" viewBox="0 0 24 24" aria-hidden="true"><path d="${I[k]}"/></svg>`;
const acc = id => S.accounts.find(a => a.id === id), game = k => S.games.find(g => g.key === k);
const name = a => a.name || LABEL[a.store], country = a => a.country || S.settings.country;
const av = (a, size = 40) => `<span class="av" style="--c:var(--${a.store});--n:${size}px">${a.avatar ? `<img src="${esc(a.avatar)}" alt="">` : esc(name(a)[0].toUpperCase())}<i>${a.store[0]}</i></span>`;
const pic = g => `<div class="pic" style="--c:var(--${g?.store})">${g?.image ? `<img src="${esc(g.image)}" alt="" loading="lazy">` : ''}`;
const STAT = { NEW: ['st_new', '--blue'], CLAIMING: ['st_claiming', '--warn'], CLAIMED: ['st_claimed', '--ok'], ALREADY_OWNED: ['st_owned', '--ok'], NEEDS_USER: ['st_needs_user', '--warn'], NEEDS_LOGIN: ['st_needs_login', '--warn'], NEEDS_BASE: ['st_needs_base', '--warn'], FAILED: ['st_failed', '--err'] };
const stat = s => `<span class="pill t" style="--p:var(${STAT[s][1]})">${t(STAT[s][0])}</span>`;
const left = g => { if (!g.endsAt) return ''; const h = Math.max(1, Math.floor((g.endsAt - Date.now()) / 36e5)), d = Math.floor(h / 24); return d ? t('ends_in_dh', d, h % 24) : t('ends_in_h', h); };

// ------------------------------------------------------------------ side bar
function side() {
  $('nav').innerHTML = [['home', 'tab_launcher'], ['history', 'tab_history'], ['settings', 'tab_settings']].map(([p, k]) => `<button class="${page === p && !claim ? 'on' : ''}" data-page="${p}">${icon(p)}${t(k)}</button>`).join('');
  $('#side').innerHTML = `<div class="cap">${t('accounts')}</div>` + S.accounts.map(a => {
    const p = S.todo.filter(x => x[0] === a.id).length;
    return `<button class="acc" data-acc="${esc(a.id)}">${av(a)}<span class="clip"><span class="clip">${esc(name(a))}</span><small class="${a.connected ? p ? 'blue' : 'ok' : 'err'}">${flag(country(a))} ${a.connected ? p ? n('n_pending', p) : t('up_to_date_short') : t('session_expired')}</small></span></button>`;
  }).join('') + `<button class="acc" data-do="add"><span class="av" style="--c:var(--ok)">${icon('add')}</span><span>${t('add_account')}</span></button>`;
  const u = S.update || {};
  $('#foot').innerHTML = (u.status === 'ready' ? `<button class="btn" data-do="install">${t('update_install')}</button><small>${t('up_ready', u.version)}</small>` : u.status === 'downloading' ? `<small>${t('up_down', u.version)} · ${u.percent}%</small>` : '') +
    `<div class="row"><button class="lang" data-do="lang" aria-label="${t('language')}">${flag(LANGS[L()][0])}${LANGS[L()][1]}</button><small>v${esc(S.version)}</small></div>`;
}

// ------------------------------------------------------------------ pages
function liveCard() {
  const j = live?.jobs.find(x => x.id === live.current); if (!j) return '';
  const a = acc(j.account), g = game(j.game); if (!a || !g) return '';
  const st = STEPS[a.store], r = live.token === 'BASE' ? 1 : reach(a.store, live.token), k = Object.keys(live.results).length;
  return `<section class="livec aurora" style="--c:var(--${a.store})"><span class="halo">${av(a, 54)}</span><div><b class="ok">${t('live_title', k + 1, live.jobs.length)}</b><h2 class="clip">${esc(g.title)}</h2><small>${esc(name(a))}</small><div class="steps">${st.map((x, i) => `<div class="${i < r ? 'd' : i === r ? 'c' : ''}">${t(x)}</div>`).join('')}</div></div>${pic(g)}</div></section>`;
}
function home() {
  const has = S.accounts.some(a => a.connected), games = S.visible.map(game).filter(Boolean), up = S.games.filter(g => g.upcoming && S.settings.stores.includes(g.store)).sort((a, b) => a.startsAt - b.startsAt);
  const next = up.find(g => g.startsAt > Date.now()), todo = S.todo.length, bg = S.settings.autoClaim;
  const shown = games.filter(g => filter === 'ALL' || g.store === filter || (filter === 'DLC' && g.isDlc));
  const chip = (id, label, c) => c ? `<button class="chip ${filter === id ? 'on' : ''}" data-filter="${id}">${label}&ensp;${c}</button>` : '';
  return `${liveCard()}<section class="hero aurora">${todo ? `<div class="n" data-count="${todo}">${todo}</div>` : '<span></span>'}<div><h1>${t(!has ? 'start_title' : todo ? 'waiting_title' : 'all_done_title')}</h1>
    ${!has ? `<p>${t('start_body')}</p>` : next ? `<p>${t('next_gift_x', '\u0001').replace('\u0001', date(next.startsAt))}</p>` : ''}
    <div class="st"><span class="dot ${bg ? '' : 'off'}"></span>${bg ? S.lastBackground ? t('bg_on_last', '\u0001', S.lastBackgroundClaimed).replace('\u0001', date(S.lastBackground)) : t('bg_on') : t('bg_off')}</div></div>
    ${!has ? `<button class="btn" data-do="add">${t('add_account')}</button>` : todo && !live ? `<button class="btn" data-claim="">${t('claim_everything')}</button>` : ''}</section>
    <div class="head"><h2>${t('free_now')}</h2>${chip('ALL', t('all'), games.length)}${['EPIC', 'STEAM', 'GOG'].map(s => chip(s, LABEL[s], games.filter(g => g.store === s).length)).join('')}${chip('DLC', t('addons'), games.filter(g => g.isDlc).length)}
    <button class="link" data-do="refresh" ${S.busy.refresh || S.busy.sync ? 'disabled' : ''}>${S.busy.sync ? t('syncing_short') : S.busy.refresh ? t('checking') : t('check_now')}</button></div>
    ${S.lastErrors.length ? `<p class="warn">${t('source_error', S.lastErrors.map(s => LABEL[s]).join(', '))}</p>` : ''}
    ${shown.length ? `<div class="grid ${entering ? 'in' : ''}">${shown.map(card).join('')}</div>` : `<div class="box"><b>${t('no_free_title')}</b><small>${t('no_free_body')}</small></div>`}
    ${up.length ? `<div class="head"><h2>${t('upcoming')}</h2></div><div class="list">${up.map(g => `<div class="li">${pic(g)}</div><div><b>${esc(g.title)}</b><br><small>${LABEL[g.store]} · ${t('starts_x', '\u0001').replace('\u0001', date(g.startsAt))}</small></div></div>`).join('')}</div>` : ''}`;
}
/** Paid game an add-on needs, with its price in the store country of each account. Opens the store; never buys. */
const paid = (g, cs) => `<button class="paid" data-open="${esc(g.baseUrl)}"><span class="pic" style="--c:var(--${g.store})">${g.baseImage ? `<img src="${esc(g.baseImage)}" alt="">` : ''}</span><span><small class="warn">${t('needs_game')}</small><b>${esc(g.baseTitle)}</b>${cs.filter(c => g.basePrices?.[c]).map(c => `<span class="price">${flag(c)} ${esc(g.basePrices[c])}${g.baseDiscounts?.[c] ? ` <span class="pill t" style="--p:var(--ok)">-${g.baseDiscounts[c]}%</span>` : ''}</span>`).join('')}</span>${icon('link')}</button>`;
function card(g) {
  const who = S.accounts.filter(a => a.connected && a.store === g.store && (!g.countries?.length || g.countries.includes(country(a)))), st = a => S.records[a.id + '|' + g.key]?.status || 'NEW';
  const open = who.some(a => !['CLAIMED', 'ALREADY_OWNED'].includes(st(a)));
  return `<article class="card">${pic(g)}<div class="tags"><span class="tag" style="--c:var(--${g.store})">${LABEL[g.store]}</span>${g.isDlc ? `<span class="tag" style="--c:var(--warn)">${t('addon')}</span>` : ''}</div></div><div class="body"><h3>${esc(g.title)}</h3>
    ${left(g) ? `<small>${left(g)}</small>` : ''}${g.baseTitle && g.baseFree === false ? (!who.length || open ? paid(g, [...new Set(who.length ? who.filter(a => !['CLAIMED', 'ALREADY_OWNED'].includes(st(a))).map(country) : g.countries || [])]) : '') : g.baseTitle ? `<small class="blue">${t(g.baseFree ? 'base_free_x' : 'base_unknown_x', g.baseTitle)}</small>` : ''}
    <div class="who">${who.map(a => `<span class="pill" style="--p:var(${STAT[st(a)][1]})">${av(a, 22)}${esc(name(a).slice(0, 16))} · ${t(STAT[st(a)][0])}</span>`).join('')}</div>
    <div class="act">${open ? `<button class="btn" data-claim="${esc(g.key)}">${t('claim')}</button>` : ''}<button class="ghost" data-open="${esc(g.pageUrl)}" aria-label="${t('open')}">${icon('link')}</button></div></div></article>`;
}
const history = () => `<div class="head" style="margin-top:0"><h1 style="margin-right:auto">${t('tab_history')}</h1>${S.history.length ? `<button class="link" data-do="clear">${t('clear')}</button>` : ''}</div>${S.history.length ? '' : `<small>${t('no_history')}</small>`}
  <div class="list">${S.history.map(r => `<div class="li"><span class="av" style="--c:var(--${r.store})">${r.store[0]}</span><div style="flex:1;min-width:0"><b>${esc(r.title)}</b><br><small>${esc(r.account)} · ${date(r.at)}</small></div>${stat(r.status)}</div>`).join('')}</div>`;

const sw = (k, v, label, sub) => `<div class="set"><div>${t(label)}${sub ? `<small>${t(sub)}</small>` : ''}</div><button class="sw" role="switch" aria-checked="${!!v}" aria-label="${t(label)}" data-set="${k}"></button></div>`;
function settings() {
  const c = S.settings, u = S.update || {};
  return `<h1>${t('tab_settings')}</h1>
  <div class="box"><h2 class="ok">${t('background')}</h2>${sw('autoClaim', c.autoClaim, 'auto_account', 'auto_account_sub')}${sw('autostart', c.autostart, 'autostart', 'autostart_sub')}${sw('notify', c.notify, 'notifications')}
    <div class="set"><div>${t('interval')}</div><select data-sel="intervalHours">${[3, 6, 12, 24].map(h => `<option value="${h}" ${c.intervalHours === h ? 'selected' : ''}>${t('every_n_hours', h)}</option>`).join('')}</select></div></div>
  <div class="box"><h2 class="ok">${t('stores')}</h2>${['EPIC', 'STEAM', 'GOG'].map(s => `<div class="set"><div>${LABEL[s]}</div><button class="sw" role="switch" aria-label="${LABEL[s]}" aria-checked="${c.stores.includes(s)}" data-store="${s}"></button></div>`).join('')}${sw('includeDlc', c.includeDlc, 'include_dlc')}
    <div class="set"><div>${t('birth_date')}<small>${t('birth_date_sub')}</small></div><input type="date" data-sel="birthDate" value="${esc(c.birthDate)}" max="${new Date().toISOString().slice(0, 10)}"></div></div>
  <div class="box"><h2 class="ok">${t('region')}</h2><div class="set"><div><small>${t('region_sub')}</small></div><select data-sel="country"><option value="" ${c.countryAuto ? 'selected' : ''}>${t('auto')}${c.countryAuto ? ' · ' + esc(cname(c.country)) : ''}</option>${[...new Set([...COUNTRIES, c.country])].map(x => `<option value="${x}" ${!c.countryAuto && c.country === x ? 'selected' : ''}>${esc(cname(x))}</option>`).join('')}</select></div></div>
  <div class="box"><h2 class="ok">${t('updates')}</h2>${sw('autoUpdate', c.autoUpdate, 'up_auto', 'up_auto_sub')}<div class="set"><div>v${esc(S.version)}<small class="${u.status === 'error' ? 'err' : ''}">${{ checking: t('up_checking'), latest: t('up_to_date'), downloading: t('up_down', u.version) + ` · ${u.percent}%`, ready: t('up_ready', u.version), error: t('update_failed', u.reason) }[u.status] || ''}</small></div>${u.status === 'ready' ? `<button class="btn" data-do="install">${t('update_install')}</button>` : `<button class="ghost" data-do="check">${t('check_now')}</button>`}</div></div>
  <div class="box"><h2 class="ok">${t('about')}</h2><small style="white-space:pre-line">${t('about_body')}</small><div style="display:flex;gap:10px"><button class="ghost" data-open="https://github.com/vogler/free-games-claimer">vogler · PC</button><button class="ghost" data-open="https://github.com/RFC12/free-games-claimer-android">RFC12</button></div></div>`;
}

// ------------------------------------------------------------------ claim
const reach = (st, k) => { const m = STEPS[st].length; return /^(DONE|DONEBASE|OWNED)$/.test(k) ? m : /^(VERIFY|PROCESSING|ORDERED)$/.test(k) ? m - 1 : k === 'CONFIRM' ? (st === 'EPIC' ? 2 : 1) : /^(ADDING|CLICKED|BASE)$/.test(k) ? 1 : 0; };
const TK = { FALLBACK: 'tk_fallback', VERIFY: 'tk_verify', ADDING: 'tk_adding', CLICKED: 'tk_clicked', PROCESSING: 'tk_clicked', LOGIN: 'tk_login', CAPTCHA: 'tk_captcha', CONFIRM: 'tk_confirm', OWNED: 'tk_owned', DONE: 'tk_done', DONEBASE: 'tk_done', AGE: 'tk_age', NEEDBASE: 'st_needs_base', NONE: 'tk_none' };
let drawn = null;
function claimPage() {
  const jobs = claim.jobs, done = j => j.id in claim.results, ids = [...new Set(jobs.map(j => j.account))].filter(acc), cur = jobs.find(j => j.id === claim.current), count = Object.keys(claim.results).length;
  const part = cur ? Math.min(.95, step / STEPS[acc(cur.account).store].length) : 0;
  const groups = `<div class="cols">${ids.map(id => { const a = acc(id), m = jobs.filter(j => j.account === id); return `<div class="grp"><div class="set">${av(a, 36)}<div><b>${esc(name(a))}</b><small>${LABEL[a.store]}</small></div><b class="${m.every(done) ? 'ok' : ''}">${m.filter(done).length}/${m.length}</b></div>${m.map(j => `<div class="job">${pic(game(j.game))}</div><span class="clip">${esc(game(j.game)?.title)}</span>${done(j) ? stat(claim.results[j.id]) : j.id === claim.current ? stat('CLAIMING') : `<span class="pill t" style="--p:var(${claim.later.includes(j.id) ? '--warn' : '--mut'})">${t(claim.later.includes(j.id) ? 'at_the_end' : 'queued')}</span>`}</div>${claim.results[j.id] === 'NEEDS_BASE' && game(j.game)?.baseFree === false ? paid(game(j.game), [country(a)]) : ''}`).join('')}</div>`; }).join('')}</div>`;
  if (claim.finished) {
    const ok = Object.values(claim.results).filter(x => /CLAIMED|OWNED/.test(x)).length, rest = jobs.length - ok;
    return `<div class="fin"><div class="tick ${ok ? '' : 'none'}">${ok ? '✓' : '!'}</div><h1>${ok ? n('in_library', ok) : t('nothing_added')}</h1>${rest ? `<p class="warn">${n('not_claimed', rest)}</p>` : ''}<p><button class="btn" data-do="end">${t('done')}</button></p></div>${groups}`;
  }
  const rail = ids.length > 1 ? `<div class="rail">${ids.map(id => { const a = acc(id), m = jobs.filter(j => j.account === id), d = m.filter(done).length, on = cur?.account === id; return `<div class="ra ${on ? 'on' : ''} ${d === m.length ? 'done' : ''}"><div class="ring ${on ? 'halo' : ''}" style="--rc:var(${d === m.length ? '--ok' : '--' + a.store});--v:${Math.min(100, (d + (on ? part : 0)) / m.length * 100)}">${av(a, 60)}${d === m.length ? '<u>✓</u>' : ''}</div><div class="clip" style="margin-top:8px">${esc(name(a))}</div><small>${d}/${m.length}</small></div>`; }).join('')}</div>` : '';
  let now = '';
  if (cur) {
    const a = acc(cur.account), g = game(cur.game);
    now = `<section class="now" style="--c:var(--${a.store})${drawn === cur.id ? ';animation:none' : ''}">${pic(g)}<div class="tags"><span class="tag">${LABEL[a.store]}</span>${g.isDlc ? `<span class="tag" style="--c:var(--warn)">${t('addon')}</span>` : ''}</div></div><div class="in"><h2>${esc(g.title)}</h2><div class="set" style="gap:10px">${av(a, 30)}<div>${t('for_account_x', name(a))}</div><small id="sec"></small></div>
      <div class="steps">${STEPS[a.store].map((k, i) => `<div class="${i < step ? 'd' : i === step ? 'c' : ''}">${t(k)}</div>`).join('')}</div><small>${claim.token === 'BASE' ? t('tk_base', g.baseTitle || '') : claim.token.startsWith('ERR:') ? t('tk_error', claim.token.slice(4)) : t(TK[claim.token] || 'tk_wait')}</small></div></section>`;
    drawn = cur.id;
  }
  return `<div class="head" style="margin:0"><h1 style="margin-right:auto">${t('done_x_of_y', count, jobs.length)}</h1><button class="ghost" data-do="stop">${t('stop')}</button></div><div class="total"><b style="width:${(count + part) / jobs.length * 100}%"></b></div>${rail}${now}<div class="head"><h2>${t('queue')}</h2></div>${groups}`;
}
const tick = () => { const e = $('#sec'); if (e && claim) e.textContent = Math.max(0, Math.round(((demo ? api.now() : Date.now()) - claim.since) / 1000)) + ' s'; };

// ------------------------------------------------------------------ dialogs
function dialog() {
  const m = $('#modal'); m.hidden = !modal; if (!modal) return;
  const a = modal.acc && acc(modal.acc); if (modal.acc && !a) { modal = null; m.hidden = true; return; }
  m.innerHTML = `<div class="dlg" role="dialog" aria-modal="true">` + (modal.kind === 'setup' ? `<h2>${t('setup_title')}</h2>${modal.rows.map(([k, l, s]) => sw(k, S.settings[k], l, s)).join('')}<button class="btn" data-do="setupOk">${t('done')}</button><div class="set" style="justify-content:space-between"><button class="link" data-do="later">${t('setup_later')}</button><button class="link" style="color:var(--mut)" data-do="never">${t('setup_never')}</button></div>`
    : modal.kind === 'lang' ? `<h2>${t('language')}</h2>${Object.entries(LANGS).map(([k, [c, l]]) => `<button class="opt ${k === L() ? 'on' : ''}" data-lang="${k}">${flag(c)}${l}</button>`).join('')}`
    : modal.kind === 'add' ? `<h2>${t('add_account')}</h2>${S.settings.stores.map(s => `<button class="opt" data-login="${s}"><span class="av" style="--c:var(--${s})">${s[0]}</span>${LABEL[s]}</button>`).join('')}`
    : `<div class="set">${av(a, 56)}<div><h2>${esc(name(a))}</h2><small class="${a.connected ? 'ok' : 'err'}">${LABEL[a.store]} · ${t(a.connected ? 'connected' : 'session_expired')}</small></div></div>
      <div class="set"><div>${t('auto_account')}<small>${t('auto_account_sub')}</small></div><button class="sw" role="switch" aria-label="${t('auto_account')}" aria-checked="${a.autoClaim !== false}" data-auto="${esc(a.id)}"></button></div>
      <div class="set"><div>${t('region')}<small>${t(a.countryManual ? 'region_manual' : a.country ? 'region_detected' : 'region_default')}</small></div><select data-country="${esc(a.id)}"><option value="">${t('auto')}${a.country && !a.countryManual ? ' · ' + esc(cname(a.country)) : ''}</option>${COUNTRIES.map(c => `<option value="${c}" ${a.countryManual && a.country === c ? 'selected' : ''}>${esc(cname(c))}</option>`).join('')}</select></div>
      <button class="btn" data-login="${a.store}" data-id="${esc(a.id)}">${t(a.connected ? 'open_account' : 'sign_in_again')}</button><button class="link err" data-remove="${esc(a.id)}">${t(modal.sure ? 'sign_out_body' : 'remove', name(a))}</button>`) + (modal.kind === 'setup' ? '' : `<button class="ghost" data-do="close">${t('close')}</button>`) + '</div>';
}

function setup() {
  const c = S.settings, rows = [['autoClaim', 'auto_account', 'setup_auto'], ['autostart', 'autostart', 'autostart_sub'], ['notify', 'notifications', 'setup_notif_d'], ['autoUpdate', 'up_auto', 'up_auto_sub']];
  const missing = rows.some(([k]) => !c[k]); if (snoozed || c.setupNever || modal || claim || (S.setupDone && !missing)) return;
  modal = { kind: 'setup', rows };
}
/** New version: a strip on top of any page; it downloads by itself and needs one click at most. */
function bar() {
  const u = S.update || {}, e = $('#bar'), on = ['downloading', 'ready'].includes(u.status); if (e.hidden === on) e.hidden = !on; if (!on) return;
  e.innerHTML = u.status === 'ready' ? `<span>🚀</span><b>${t('up_ready', u.version)}</b><button class="btn" data-do="install">${t('up_restart')}</button>` : `<span>🚀</span><b>${t('up_down', u.version)}</b><div class="total"><b style="width:${u.percent || 0}%"></b></div>`;
}
/** Confetti, drawn once when a claim ends. */
function confetti() {
  if (calm) return; const c = $('#fx'), x = c.getContext('2d'), W = c.width = innerWidth, H = c.height = innerHeight, col = ['#7cf29c', '#5cc8ff', '#ffb547', '#c07be8', '#fff'];
  const p = Array.from({ length: 170 }, (_, i) => ({ x: W * .58, y: 140, vx: (Math.random() - .5) * 26, vy: -Math.random() * 15 - 3, r: Math.random() * 7, s: (Math.random() - .5) * .4, w: 6 + Math.random() * 9, c: col[i % 5] })), t0 = performance.now();
  (function f(now) { const k = (now - t0) / 2800; x.clearRect(0, 0, W, H); if (k >= 1) return; for (const b of p) { b.vy += .42; b.vx *= .985; b.x += b.vx; b.y += b.vy; b.r += b.s; x.save(); x.globalAlpha = Math.min(1, (1 - k) * 2); x.translate(b.x, b.y); x.rotate(b.r); x.fillStyle = b.c; x.fillRect(-b.w / 2, -b.w / 4, b.w, b.w / 2); x.restore(); } requestAnimationFrame(f); })(t0);
}
function countUp() { const e = $('[data-count]'); if (!e || calm || !entering) return; const to = +e.dataset.count, t0 = performance.now(); (function f(n) { const k = Math.min(1, (n - t0) / 900); e.textContent = Math.round(to * (1 - (1 - k) ** 3)); if (k < 1 && e.isConnected) requestAnimationFrame(f); })(t0); }

function draw() {
  document.documentElement.lang = L();
  const y = $('main').scrollTop; side();
  $('#main').innerHTML = claim ? claimPage() : page === 'home' ? home() : page === 'history' ? history() : settings();
  $('main').scrollTop = y; tick(); setup(); dialog(); bar(); if (!demo) countUp(); entering = false;
  if (claim?.finished && burst !== claim.jobs[0]?.id + claim.since) { burst = claim.jobs[0]?.id + claim.since; if (Object.values(claim.results).some(x => /CLAIMED|OWNED/.test(x))) confetti(); }
}
const toast = x => { const e = $('#toast'); e.textContent = x; e.classList.add('on'); clearTimeout(toast.t); toast.t = setTimeout(() => e.classList.remove('on'), 5000); };

const doing = { later: () => { snoozed = true; modal = null; }, never: () => { snoozed = true; modal = null; api.call('settings', { setupNever: true }); }, setupOk: () => { snoozed = true; modal = null; api.call('setupDone'); }, add: () => { modal = { kind: 'add' }; }, lang: () => { modal = { kind: 'lang' }; }, close: () => { modal = null; }, refresh: () => api.call('refresh'), install: () => api.call('installUpdate'), check: () => api.call('checkUpdates'), clear: () => api.call('clearHistory'), stop: () => api.call('stop'), end: () => { claim = null; page = 'home'; } };
document.addEventListener('click', e => {
  if (e.target.id === 'modal') { if (modal?.kind === 'setup') snoozed = true; modal = null; draw(); return; }
  const b = e.target.closest('button'); if (!b) return; const d = b.dataset;
  if (d.page) { if (claim?.finished || !claim) claim = null; page = d.page; entering = true; $('main').scrollTop = 0; }
  else if (d.do) doing[d.do]?.();
  else if (d.filter) { filter = d.filter; entering = true; }
  else if ('claim' in d) api.call('claim', d.claim || null);
  else if (d.open) api.call('open', d.open);
  else if (d.acc) modal = { acc: d.acc };
  else if (d.lang) { modal = null; api.call('settings', { language: d.lang }); }
  else if (d.login) { modal = null; api.call('login', d.login, d.id); }
  else if (d.auto) api.call('account', d.auto, { autoClaim: b.getAttribute('aria-checked') !== 'true' });
  else if (d.remove) { if (modal.sure) { api.call('remove', d.remove); modal = null; } else modal.sure = true; }
  else if (d.set) api.call('settings', { [d.set]: b.getAttribute('aria-checked') !== 'true' });
  else if (d.store) { const l = S.settings.stores; api.call('settings', { stores: l.includes(d.store) ? l.filter(x => x !== d.store) : [...l, d.store] }); }
  draw();
});
document.addEventListener('change', e => { const d = e.target.dataset; if (d.sel === 'country' && !e.target.value) api.call('autoRegion'); else if (d.sel) api.call('settings', { [d.sel]: d.sel === 'intervalHours' ? +e.target.value : e.target.value }); else if (d.country) api.call('account', d.country, { country: e.target.value }); });
document.addEventListener('keydown', e => { if (e.key === 'Escape' && modal) { if (modal.kind === 'setup') snoozed = true; modal = null; draw(); } });
api.on('state', s => { S = s; if (!document.activeElement?.matches('select,input')) draw(); else side(); });
api.on('claim', c => { if (c.current !== claim?.current) step = 0; live = c.background && !c.finished ? c : null; if (c.background) { draw(); return; } claim = c; const j = c.jobs.find(x => x.id === c.current); if (j) step = c.token === 'BASE' ? 1 : Math.max(step, reach(acc(j.account).store, c.token)); draw(); });
api.on('toast', toast);
setInterval(tick, 500); draw();
if (demo) window.redraw = draw;
})();
