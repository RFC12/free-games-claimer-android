'use strict';
// Drives the store pages in windows that hold the user's own sessions (one isolated session per account).
// It presses the same buttons the user would. It never solves or bypasses captchas: it shows the window instead.
const { BrowserWindow, session } = require('electron');
const S = require('./scripts.json');
const { STORES, lang, isLoginUrl, isAdult, interpret } = require('./model');

const sleep = ms => new Promise(r => setTimeout(r, ms));
const ATTENTION = new Set(['CAPTCHA', 'LOGIN', 'AGE', 'PIN', 'CONFIRM']);
const guarded = b => `(function(){try{return ${b.trim()};}catch(e){return 'ERR:'+(e&&e.message||e);}})()`;
const partition = a => 'persist:' + a.id;

function openWindow(account, { show = false, title } = {}) {
  const w = new BrowserWindow({ show, width: 1120, height: 860, title, autoHideMenuBar: true, backgroundColor: '#0A0D14',
    webPreferences: { partition: partition(account), backgroundThrottling: false, contextIsolation: true, sandbox: true, nodeIntegration: false } });
  w.webContents.setAudioMuted(true);
  w.webContents.session.setPermissionRequestHandler((_, __, cb) => cb(false));
  // Store pages may only open more https windows (sign-in pop-ups), never other programs.
  w.webContents.setWindowOpenHandler(({ url }) => ({ action: url.startsWith('https://') || url === 'about:blank' ? 'allow' : 'deny' }));
  w.webContents.on('will-navigate', (e, url) => { if (!/^https:/.test(url)) e.preventDefault(); });
  return w;
}

const load = (w, url, ms = 30000) => Promise.race([w.loadURL(url).then(() => true, e => e.code === 'ERR_ABORTED'), sleep(ms).then(() => true)]);
const run = (w, js) => Promise.race([w.webContents.executeJavaScript(js).then(v => v == null ? '' : String(v), () => ''), sleep(10000).then(() => '')]);

/** Renews a store's expired short-lived pass, as its own site does, so the user is not signed out by mistake. */
async function restoreSession(w, account) {
  const s = account.store, ses = w.webContents.session;
  if (s === 'STEAM') {
    if (!(await ses.cookies.get({ url: 'https://login.steampowered.com' })).some(c => c.name === 'steamRefresh_steam')) return false;
    await load(w, 'https://login.steampowered.com/jwt/refresh?redir=https%3A%2F%2Fstore.steampowered.com%2Faccount%2F');
  } else if (s === 'EPIC') await load(w, 'https://www.epicgames.com/id/login?redirectUrl=https%3A%2F%2Fwww.epicgames.com%2Faccount%2Fpersonal');
  else return false;
  for (let i = 0; i < 8; i++) { await sleep(1000); if (w.isDestroyed()) return false; const u = w.webContents.getURL(); if (u.startsWith(new URL(STORES[s].account).origin) && !isLoginUrl(s, u)) return true; }
  return false;
}

/** Desktop windows forget "session" cookies on quit; keep the store sign-ins the user made in this app. */
async function keepSession(account) {
  const ck = session.fromPartition(partition(account)).cookies, expirationDate = Date.now() / 1000 + 180 * 86400;
  for (const c of await ck.get({ session: true })) {
    const host = c.domain.replace(/^\./, ''); if (!/(^|\.)(epicgames\.com|steampowered\.com|steamcommunity\.com|gog\.com)$/.test(host)) continue;
    await ck.set({ url: `https://${host}${c.path}`, name: c.name, value: c.value, path: c.path, secure: c.secure, httpOnly: c.httpOnly, sameSite: c.sameSite, expirationDate, ...(c.hostOnly ? {} : { domain: c.domain }) }).catch(() => {});
  }
  await ck.flushStore().catch(() => {});
}

function scriptFor(state, game) {
  const adult = isAdult(state.settings), dob = (state.settings.birthDate || '').replace(/[^\d-]/g, '');
  const pre = (s, x) => s.replace('(function(){', '(function(){' + x);
  if (game.store === 'EPIC') return guarded(pre(S.EPIC_SCRIPT, `var ADULT=${adult};var DOB='${dob}';${S.VISIBLE_CHALLENGE}`));
  if (game.store === 'STEAM') return guarded(pre(S.STEAM_SCRIPT, `var BASE='${String(game.baseId || '').replace(/\D/g, '')}';var BASEFREE=${game.baseFree === true};`));
  return guarded(S.GOG_SCRIPT);
}
const startUrl = (state, g) => g.store === 'EPIC' && g.pageUrl.includes('/p/') ? g.pageUrl : g.store === 'STEAM' ? g.claimUrl.split('?')[0] + '?l=' + lang(state).steam : g.claimUrl;

async function prepare(state, account, game) {
  const ck = session.fromPartition(partition(account)).cookies, adult = isAdult(state.settings), expirationDate = Date.now() / 1000 + 31536000;
  const set = (url, name, value) => ck.set({ url, name, value, path: '/', expirationDate }).catch(() => {});
  if (game.store === 'STEAM') {
    await set(STORES.STEAM.home, 'Steam_Language', lang(state).steam);
    // What Steam stores after its age check, with the user's own birth date (18+ only).
    if (adult) { await set(STORES.STEAM.home, 'birthtime', String(Date.parse(state.settings.birthDate) / 1000)); await set(STORES.STEAM.home, 'wants_mature_content', '1'); }
  }
  if (game.store === 'EPIC' && adult) await set(STORES.EPIC.home, 'HasAcceptedAgeGates', 'USK:9007199254740991,general:18,EPIC SUGGESTED RATING:18');
}

/** The Epic checkout is a frame of its own: run its script there and read what it reports. */
async function frameToken(w) {
  let tok = null;
  for (const f of w.webContents.mainFrame.framesInSubtree) {
    if (f === w.webContents.mainFrame || !/^https:\/\/([\w-]+\.)*epicgames\.com\//.test(f.url)) continue;
    const t = await Promise.race([f.executeJavaScript(`(function(){if(!window.fgcBridge){window.fgcBridge={postMessage:function(t){window.__fgcTok=t;}};${S.EPIC_FRAME_SCRIPT}}var t=window.__fgcTok;window.__fgcTok='';return t||'';})()`).catch(() => ''), sleep(4000).then(() => '')]);
    if (t && t !== 'WAIT') tok = t;
  }
  return tok;
}

/** Claims one game. [ctx]: interactive (may show the window), onProgress(token), stopped(). */
async function claim(w, state, account, game, ctx) {
  await prepare(state, account, game);
  ctx.onProgress('LOAD');
  await load(w, startUrl(state, game));
  const js = scriptFor(state, game), tokens = [];
  let deadline = Date.now() + 75000, lastActive = Date.now(), lastClick = 0, clicks = 0, verified = false, reloaded = false, renewed = false, err = '';
  while (Date.now() < deadline) {
    await sleep(game.store === 'STEAM' ? 700 : 1000);
    if (w.isDestroyed() || ctx.stopped()) return { status: 'NEEDS_USER', detail: 'closed' };
    let tok = await run(w, js) || 'WAIT';
    if (tok.startsWith('ERR:')) { err = tok; tok = 'WAIT'; }
    if (game.store === 'EPIC' && !w.isDestroyed()) { const f = await frameToken(w); if (f && (tok === 'WAIT' || tok === 'CLICKED' || f === 'DONE')) tok = f === 'ORDERED' ? 'PROCESSING' : f; }
    if (tok === 'LOGIN' && !renewed) {
      renewed = true; ctx.onProgress('LOAD');
      const ok = await restoreSession(w, account); await load(w, startUrl(state, game));
      if (ok) { deadline = Math.max(deadline, Date.now() + 75000); continue; }
    }
    tokens.push(tok); ctx.onProgress(tok);
    const now = Date.now();
    if (tok === 'REGION') return { status: 'FAILED', detail: 'region' };
    if (['DONE', 'DONEBASE', 'OWNED', 'NONE', 'NEEDBASE', 'PAID'].includes(tok)) return interpret(tokens, false);
    if (ATTENTION.has(tok)) {
      if (!ctx.interactive) return interpret(tokens, false);
      if (!w.isVisible()) { w.show(); w.focus(); deadline = now + 300000; }
      continue;
    }
    if (tok === 'CLICKED') { lastClick = lastActive = now; if (++clicks > 12) break; }
    else if (tok === 'PROCESSING') { lastActive = now; deadline = Math.max(deadline, now + 45000); }
    else if (['VERIFY', 'ADDING', 'BASE'].includes(tok)) { lastClick ||= now; lastActive = now; }
    else if (tok === 'UNCONFIRMED' || tok === 'OFFPAGE') { if (verified) return { status: 'NEEDS_USER', detail: 'unconfirmed' }; verified = true; await load(w, startUrl(state, game)); }
    else if (tok === 'WAIT') {
      const busy = tokens.slice(-3).some(t => ['ADDING', 'VERIFY', 'BASE'].includes(t));
      if (game.store !== 'EPIC' && lastClick && !busy && !verified && now - lastClick > 8000) { verified = true; ctx.onProgress('VERIFY'); await load(w, startUrl(state, game)); }
      else if (game.store === 'EPIC' && !reloaded && now - lastActive > 25000) { reloaded = true; lastActive = now; ctx.onProgress('FALLBACK'); await load(w, startUrl(state, game)); }
    }
  }
  const out = interpret(tokens, true);
  return out.status === 'FAILED' && err ? { ...out, detail: err.slice(0, 120) } : out;
}

/** Adds a missing base game first when Epic asks for it and it is free (Steam does it inside its script). */
async function claimWithBase(w, state, account, game, ctx) {
  const first = await claim(w, state, account, game, ctx);
  if (first.status !== 'NEEDS_BASE' || game.store !== 'EPIC' || !game.baseUrl) return first;
  ctx.onProgress('BASE');
  const base = { ...game, key: 'EPIC:base:' + game.baseId, title: game.baseTitle, pageUrl: game.baseUrl, claimUrl: game.baseUrl, baseUrl: null, baseId: null, isDlc: false };
  if (await checkOwned(w, state, base) !== 'NOT_OWNED') return first;
  const added = await claim(w, state, account, base, ctx);
  if (added.status === 'NEEDS_USER') return added;
  if (!['CLAIMED', 'ALREADY_OWNED'].includes(added.status)) return first;
  const second = await claim(w, state, account, game, ctx);
  return second.status === 'CLAIMED' ? { ...second, detail: 'with_base' } : second;
}

async function checkOwned(w, state, game) {
  await load(w, game.store === 'GOG' ? game.pageUrl : startUrl(state, game));
  for (const end = Date.now() + 25000; Date.now() < end;) { await sleep(1200); const t = await run(w, guarded(S.OWNED_SCRIPT)); if (['OWNED', 'NOT_OWNED', 'PAID', 'LOGIN'].includes(t)) return t; }
  return 'UNKNOWN';
}

/** Opens the page of an add-on's base game with this account's session and reads its state and price. */
async function readBase(w, game) {
  await load(w, game.baseUrl);
  for (let i = 0; i < 12; i++) {
    await sleep(1200); const [state, price, off, image, title] = (await run(w, S.BASE_SCRIPT)).split('¦');
    if (title !== undefined && state !== 'WAIT') return { state, price, discount: +off || 0, image: /^https:/.test(image) ? image : null, title };
  }
  return null;
}

/** Whole Steam library in one request; null when it could not be read. */
async function steamOwned(w, games) {
  if (!await load(w, STORES.STEAM.account)) return null;
  const ids = games.map(g => g.key.slice(6)).filter(k => /^(app|sub):\d+$/.test(k));
  const r = await run(w, `fetch('/dynamicstore/userdata/?t='+Date.now(),{credentials:'include'}).then(r=>r.json()).then(u=>{const a=u.rgOwnedApps||[],p=u.rgOwnedPackages||[];return a.length+p.length?'OK|'+${JSON.stringify(ids)}.filter(i=>{const k=i.split(':');return (k[0]=='app'?a:p).includes(+k[1])}).join(','):''})`);
  return r.startsWith('OK|') ? new Set(r.slice(3).split(',').filter(Boolean).map(i => 'STEAM:' + i)) : null;
}

/** Opens the store's account page: being sent to sign-in means there is no session. */
async function checkAccount(account) {
  const w = openWindow(account), store = STORES[account.store];
  try {
    if (!await load(w, store.account)) return account; // offline: keep what we knew
    await sleep(2500);
    if (isLoginUrl(account.store, w.webContents.getURL()) && !await restoreSession(w, account)) return { ...account, connected: false, checkedAt: Date.now() };
    await keepSession(account);
    const name = (await run(w, S.NAME_SCRIPT)).replace(/\s+/g, ' ').trim().slice(0, 40), avatar = await run(w, guarded(S.AVATAR_SCRIPT));
    let country = await run(w, guarded(S.COUNTRY_SCRIPT));
    if (!/^[A-Z]{2}$/.test(country)) {
      const c = await w.webContents.session.cookies.get({ url: store.home });
      country = c.filter(x => ['steamCountry', 'gog_lc', 'EPIC_COUNTRY'].includes(x.name)).map(x => /^([A-Z]{2})(?![A-Za-z])/.exec(x.value)?.[1]).find(Boolean) || '';
    }
    return { ...account, connected: true, name: name || account.name, avatar: /^https:/.test(avatar) ? avatar : account.avatar, country: account.countryManual ? account.country : country || account.country, checkedAt: Date.now() };
  } finally { if (!w.isDestroyed()) w.destroy(); }
}

const signOut = account => session.fromPartition(partition(account)).clearStorageData();
module.exports = { ATTENTION, openWindow, load, claimWithBase, checkOwned, readBase, steamOwned, checkAccount, restoreSession, keepSession, signOut, scriptFor };
