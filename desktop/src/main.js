'use strict';
const { app, BrowserWindow, Tray, Menu, Notification, ipcMain, nativeImage, shell, powerMonitor } = require('electron');
const fs = require('node:fs'), path = require('node:path'), crypto = require('node:crypto');
const M = require('./model'), { fetchAll, detectCountry, withBase, keepBase } = require('./sources'), E = require('./engine');
const TEXT = require('../ui/strings.json');

const SMOKE = process.argv.includes('--smoke'), HIDDEN = process.argv.includes('--hidden');
if (SMOKE) app.setPath('userData', fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'fgc-')));
if (!app.requestSingleInstanceLock()) app.quit();
app.setAppUserModelId('com.rfc12.freegames.desktop');

// ------------------------------------------------------------------ state
const file = () => path.join(app.getPath('userData'), 'state.json');
let state = M.defaults(), win = null, tray = null, quitting = false, hinted = false;
let claimUi = null, busy = { refresh: false, sync: false }, update = { status: 'idle' }, stop = false;

function loadState() {
  try { const s = JSON.parse(fs.readFileSync(file(), 'utf8')), d = M.defaults(); state = { ...d, ...s, settings: { ...d.settings, ...s.settings } }; } catch { /* first run */ }
  const [l, c] = app.getLocale().split('-');
  if (!state.settings.language) { state.settings.language = M.LANGS.some(x => x.code === l) ? l : 'en'; state.settings.country = (app.getLocaleCountryCode() || c || 'US').toUpperCase(); }
  for (const [k, r] of Object.entries(state.records)) if (r.status === 'CLAIMING') delete state.records[k];
}
let timer = null;
function save() {
  send('state', view());
  clearTimeout(timer);
  timer = setTimeout(flush, 300);
}
function flush() { const t = file() + '.tmp'; fs.writeFileSync(t, JSON.stringify(state)); fs.renameSync(t, file()); }
const send = (ch, d) => { if (win && !win.isDestroyed()) win.webContents.send(ch, d); };
const view = () => ({ ...state, version: app.getVersion(), busy, update, claim: claimUi, todo: M.toClaim(state).map(j => [j.account.id, j.game.key]), visible: M.pendingGames(state).filter(g => { const a = state.accounts.filter(x => x.store === g.store && x.connected); return !a.length || a.some(x => M.availableIn(g, M.countryOf(state, x))); }).map(g => g.key) });
const t = (k, ...a) => (TEXT[state.settings.language] || TEXT.en)[k].replace(/%(\d)\$[sd]/g, (_, i) => a[i - 1]);
const plural = (k, n) => { const p = (TEXT[state.settings.language] || TEXT.en)[k]; return ((n === 1 && p.one) || p.other).replace(/%1\$[sd]/, n); };

function record(a, g, status, detail = '') {
  const k = M.recordKey(a, g), r = { key: k, title: g.title, store: g.store, account: a.name || '', status, detail, at: Date.now() };
  state.records[k] = r;
  if (status !== 'CLAIMING') state.history = [r, ...state.history].slice(0, 300);
  save();
}
const editAccount = (id, x) => { state.accounts = state.accounts.map(a => a.id === id ? { ...a, ...x } : a); save(); };
function notify(title, body) { if (state.settings.notify && Notification.isSupported()) { const n = new Notification({ title, body, icon: icon() }); n.on('click', showWindow); n.show(); } }

// ------------------------------------------------------------------ jobs
async function refresh() {
  if (busy.refresh) return [];
  busy.refresh = true; save();
  try {
    if (state.settings.countryAuto) { const c = await detectCountry(); if (c) state.settings.country = c; }
    const r = await fetchAll(state, M.countries(state)), kept = state.games.filter(g => r.failed.includes(g.store));
    state.games = [...keepBase(r.games, state.games), ...kept]; state.lastErrors = r.failed;
    if (r.games.length || !r.failed.length) state.lastCheck = Date.now();
    const fresh = M.pendingGames(state).filter(g => !state.seen.includes(g.key));
    state.seen = [...new Set([...state.seen, ...fresh.map(g => g.key)])].slice(-2000);
    return fresh;
  } finally { busy.refresh = false; save(); }
}

async function syncLibraries() {
  if (busy.sync || claimUi) return;
  busy.sync = true; save();
  try {
    let found = false;
    for (const a of state.accounts.filter(x => x.connected && !x.country)) { const r = await E.checkAccount(a); editAccount(a.id, r); found ||= !!r.country; }
    if (found) await refresh();
    for (const a of state.accounts.filter(x => x.connected)) {
      const mine = M.pendingGames(state).filter(g => g.store === a.store && M.availableIn(g, M.countryOf(state, a))); if (!mine.length) continue;
      const w = E.openWindow(a);
      try {
        // Epic only shows the game an add-on needs, and its price, on that game's page.
        const cc = M.countryOf(state, a), now = Date.now();
        if (a.store === 'EPIC') for (const g of mine.filter(x => x.baseUrl && now - (x.baseReadAt?.[cc] || 0) > 12 * M.HOUR)) {
          const i = await E.readBase(w, g); if (i) { state.games = state.games.map(x => x.key === g.key ? withBase(x, i, cc, now) : x); save(); }
        }
        const quick = a.store === 'STEAM' ? await E.steamOwned(w, mine) : null;
        for (const g of mine) {
          const r = quick && !g.key.startsWith('STEAM:bundle') ? (quick.has(g.key) ? 'OWNED' : 'NOT_OWNED') : await E.checkOwned(w, state, g);
          if (r === 'LOGIN' && await E.restoreSession(w, a)) continue;
          if (r === 'LOGIN') { editAccount(a.id, { connected: false }); break; }
          if (r === 'OWNED' && !M.isDone(state, a, g)) record(a, g, 'CLAIMED', 'library');
          if (['NOT_OWNED', 'PAID'].includes(r) && M.isDone(state, a, g)) { delete state.records[M.recordKey(a, g)]; save(); }
        }
      } finally { if (!w.isDestroyed()) w.destroy(); }
    }
  } finally { busy.sync = false; save(); }
}

/** Claims a queue. Jobs that need the user go to the end, so the other accounts are not kept waiting. */
async function claimAll(jobs, { background = false } = {}) {
  if (claimUi || !jobs.length) return { claimed: [], need: [] };
  stop = false;
  const queue = jobs.map(j => ({ ...j, id: M.recordKey(j.account, j.game) })), later = new Set(), claimed = [], need = [];
  claimUi = { jobs: queue.map(j => ({ id: j.id, account: j.account.id, game: j.game.key })), results: {}, later: [], current: null, token: '', since: Date.now(), background };
  const wins = new Map();
  const push = x => { Object.assign(claimUi, x); send('claim', claimUi); };
  send('claim', claimUi);
  try {
    while (queue.length && !stop) {
      const j = queue[0], { account: a, game: g } = j, prev = state.records[j.id]?.status;
      let w = wins.get(a.id); if (!w || w.isDestroyed()) wins.set(a.id, w = E.openWindow(a, { title: t('window_needs_you', a.name || M.STORES[a.store].label) }));
      const interactive = !background && (later.has(j.id) || queue.length === 1);
      push({ current: j.id, token: '', since: Date.now() });
      record(a, g, 'CLAIMING');
      let out;
      try { out = await E.claimWithBase(w, state, a, g, { interactive, stopped: () => stop, onProgress: tok => push({ token: tok }) }); }
      catch (e) { out = { status: 'FAILED', detail: String(e.message || e).slice(0, 120) }; }
      if (!w.isDestroyed() && w.isVisible()) w.hide();
      record(a, g, out.status, out.detail);
      queue.shift();
      if (out.status === 'NEEDS_USER' && !background && !later.has(j.id) && !interactive && !stop) { later.add(j.id); queue.push(j); push({ later: [...later] }); continue; }
      if (out.status === 'NEEDS_LOGIN') editAccount(a.id, { connected: false });
      const label = `${g.title} (${a.name || M.STORES[a.store].label})`;
      if (out.status === 'CLAIMED') claimed.push(label); else if (/^NEEDS_(USER|LOGIN)$/.test(out.status) && prev !== out.status) need.push(label);
      push({ results: { ...claimUi.results, [j.id]: out.status } });
      await new Promise(r => setTimeout(r, 500));
    }
  } finally {
    for (const w of wins.values()) if (!w.isDestroyed()) w.destroy();
    const end = { ...claimUi, current: null, finished: true };
    claimUi = null; send('claim', end); save();
  }
  return { claimed, need };
}

/** Accounts shown as signed out: most only need their pass renewed, so try that before asking the user. */
async function reconnect() {
  for (const a of state.accounts.filter(x => !x.connected && Date.now() - (x.checkedAt || 0) > 30 * 60e3)) editAccount(a.id, { ...await E.checkAccount(a).catch(() => ({})), checkedAt: Date.now() });
}

/** Every minute: keeps region, sessions and games up to date and claims at once whatever is pending. */
let ticking = false;
async function tick() {
  if (ticking || running || claimUi || loginWin) return;
  ticking = true;
  try {
    const now = Date.now(), age = now - state.lastCheck, visible = win && !win.isDestroyed() && win.isVisible();
    const changed = state.games.some(g => (g.endsAt && g.endsAt < now && now - g.endsAt < 864e5) || (g.upcoming && g.startsAt && g.startsAt + 60e3 < now));
    if (M.due(state) || (visible && age > 10 * 60e3) || (age > 60e3 && (state.lastErrors.length || changed))) { await reconnect(); await background(true, true); }
    else if (state.settings.autoClaim && M.pending(state, { auto: true }).length) await background(true, true);
  } finally { ticking = false; }
  smartInstall();
}

let running = false;
async function background(force = false, quiet = false) {
  if (running || claimUi || (!force && !M.due(state))) return;
  running = true;
  try {
    const fresh = Date.now() - state.lastCheck > 60e3 || !quiet ? await refresh() : [];
    if (state.lastErrors.length && !state.games.length) return; // offline: try again at the next tick
    let n = 0;
    if (state.settings.autoClaim || !quiet) {
      const { claimed, need } = await claimAll(M.pending(state, { auto: quiet }), { background: true }); n = claimed.length;
      if (claimed.length) notify(t('notif_claimed'), claimed.join(' · '));
      if (need.length) notify(t('notif_need_user'), need.join(' · '));
    }
    if (fresh.length && !n && !(win && win.isFocused())) notify(plural('new_free_games', fresh.length), fresh.map(g => g.title).join(' · '));
    state.lastBackground = Date.now(); state.lastBackgroundClaimed = n; save();
  } finally { running = false; }
}

// ------------------------------------------------------------------ accounts
let loginWin = null;
/** A page of the store itself, past its sign-in screens (not a social-login or verification step). */
const signedInPage = (store, u) => ({ EPIC: /^https:\/\/(www|store)\.epicgames\.com\/(?!id\/)/, STEAM: /^https:\/\/store\.steampowered\.com\/(?!login)/, GOG: /^https:\/\/www\.gog\.com\// })[store].test(u) && !M.isLoginUrl(store, u);
async function login(store, id) {
  if (loginWin && !loginWin.isDestroyed()) { loginWin.focus(); return; }
  const old = state.accounts.find(a => a.id === id), a = old || { id: `${store.toLowerCase()}-${crypto.randomUUID().slice(0, 8)}`, store, name: '', avatar: '', country: '', countryManual: false, autoClaim: true, connected: false };
  const w = loginWin = E.openWindow(a, { show: true, title: M.STORES[store].label });
  w.webContents.setAudioMuted(false);
  send('toast', t('login_wait', M.STORES[store].label));
  let checking = false, done = false, debounce;
  const check = async () => {
    if (checking || done) return; checking = true;
    const r = await E.checkAccount(a).catch(() => a); checking = false;
    if (!r.connected || done) return;
    done = true;
    state.accounts = state.accounts.some(x => x.id === a.id) ? state.accounts.map(x => x.id === a.id ? { ...x, ...r } : x) : [...state.accounts, r];
    save(); send('toast', t('login_ok') + (r.name ? ': ' + r.name : ''));
    if (!w.isDestroyed() && !old?.connected) w.close();
    await refresh(); await syncLibraries(); tick();
  };
  const moved = () => { clearTimeout(debounce); if (!w.isDestroyed() && !old?.connected && signedInPage(store, w.webContents.getURL())) debounce = setTimeout(check, 2500); };
  w.webContents.on('did-navigate', moved); w.webContents.on('did-navigate-in-page', moved);
  const poll = store === 'GOG' ? setInterval(() => { if (!w.isDestroyed()) w.webContents.executeJavaScript(`fetch('/userData.json',{credentials:'include'}).then(r=>r.json()).then(d=>!!d.isLoggedIn).catch(()=>false)`).then(ok => ok && !old?.connected && check(), () => {}); }, 3000) : 0;
  w.on('closed', async () => { clearTimeout(debounce); clearInterval(poll); loginWin = null; if (!done) { await check(); if (!done) send('toast', t('login_no')); } });
  E.load(w, old?.connected ? M.STORES[store].account : M.STORES[store].login);
}

// ------------------------------------------------------------------ autostart, tray, window
function applyAutostart() {
  if (!app.isPackaged) return;
  const on = state.settings.autostart;
  if (process.platform === 'win32') return app.setLoginItemSettings({ openAtLogin: on, args: ['--hidden'] });
  if (process.platform !== 'linux') return;
  const dir = path.join(app.getPath('appData'), 'autostart'), f = path.join(dir, 'free-games-claimer.desktop');
  if (!on) { fs.rmSync(f, { force: true }); return; }
  fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(f, `[Desktop Entry]\nType=Application\nName=Free Games Claimer\nExec="${process.env.APPIMAGE || process.execPath}" --hidden\nX-GNOME-Autostart-enabled=true\n`);
}
const icon = () => path.join(__dirname, '../ui/icon.png');
function buildTray() {
  if (!tray) { tray = new Tray(nativeImage.createFromPath(icon()).resize({ width: 32, height: 32 })); tray.on('click', showWindow); }
  tray.setToolTip('Free Games Claimer');
  tray.setContextMenu(Menu.buildFromTemplate([
    { label: t('tray_open'), click: showWindow }, { label: t('tray_check'), click: () => background(true) },
    ...(update.status === 'ready' ? [{ label: t('update_install'), click: installUpdate }] : []),
    { type: 'separator' }, { label: t('tray_quit'), click: () => { quitting = true; app.quit(); } }]));
}
function showWindow() {
  if (win && !win.isDestroyed()) { win.show(); win.focus(); return; }
  win = new BrowserWindow({ width: 1240, height: 820, minWidth: 900, minHeight: 600, show: false, autoHideMenuBar: true, backgroundColor: '#0A0D14', icon: icon(), title: 'Free Games Claimer',
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false } });
  win.once('ready-to-show', () => win.show());
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  win.webContents.on('will-navigate', e => e.preventDefault());
  win.on('close', e => { if (quitting) return; e.preventDefault(); win.hide(); if (!hinted) { hinted = true; if (tray) notify('Free Games Claimer', t('tray_hint')); } });
  win.loadFile(path.join(__dirname, '../ui/index.html'));
}

// ------------------------------------------------------------------ updates (GitHub Releases)
let updater = null;
function setUpdate(u) { update = u; save(); if (tray) buildTray(); }
function setupUpdates() {
  if (!app.isPackaged) return;
  updater = require('electron-updater').autoUpdater; // checks the SHA-512 published with each release
  updater.autoDownload = true; updater.autoInstallOnAppQuit = true;
  updater.on('checking-for-update', () => setUpdate({ status: 'checking' }));
  updater.on('update-available', i => setUpdate({ status: 'downloading', version: i.version, percent: 0 }));
  updater.on('download-progress', p => { update = { ...update, percent: Math.round(p.percent) }; send('state', view()); });
  updater.on('update-not-available', () => setUpdate({ status: 'latest' }));
  updater.on('update-downloaded', i => { setUpdate({ status: 'ready', version: i.version }); notify(t('up_ready', i.version), t('update_install')); });
  updater.on('error', e => setUpdate({ status: 'error', reason: String(e.message || e).split('\n')[0].slice(0, 160) }));
}
const checkUpdates = () => updater ? updater.checkForUpdates().catch(() => {}) : setUpdate({ status: 'latest' });
function installUpdate() { if (update.status !== 'ready') return; quitting = true; flush(); updater.quitAndInstall(true, true); }
/** Installs by itself when nobody is looking and nothing is being claimed; comes back hidden in the tray. */
const silent = process.platform === 'win32' || !!process.env.APPIMAGE; // a .deb asks for the password, so it waits for a click
function smartInstall() {
  if (update.status !== 'ready' || !silent || !state.settings.autoUpdate || claimUi || running || loginWin || (win && !win.isDestroyed() && win.isVisible())) return;
  state.quietStart = true; installUpdate();
}

// ------------------------------------------------------------------ calls from the window
const actions = {
  state: () => view(), texts: () => TEXT,
  refresh: async () => { await refresh(); syncLibraries(); },
  sync: () => syncLibraries(),
  claim: key => claimAll(key ? M.pending(state).filter(j => j.game.key === key) : M.toClaim(state)).then(() => {}),
  stop: () => { stop = true; },
  login: (store, id) => { if (M.STORES[store]) login(store, id); },
  account: (id, x) => { const p = {}; if (typeof x.autoClaim === 'boolean') p.autoClaim = x.autoClaim; if ('country' in x) { p.country = /^[A-Z]{2}$/.test(x.country) ? x.country : ''; p.countryManual = !!p.country; } editAccount(id, p); if ('country' in p) refresh().then(syncLibraries); },
  remove: async id => { const a = state.accounts.find(x => x.id === id); if (!a) return; await E.signOut(a); state.accounts = state.accounts.filter(x => x.id !== id); for (const k of Object.keys(state.records)) if (k.startsWith(id + '|')) delete state.records[k]; save(); },
  settings: x => {
    const d = M.defaults().settings, old = state.settings;
    if ('country' in x) x = { ...x, countryAuto: false };
    for (const k of Object.keys(x)) if (k in d && typeof x[k] === typeof d[k]) state.settings = { ...state.settings, [k]: x[k] };
    save(); applyAutostart(); buildTraySafe();
    if (old.language !== state.settings.language || old.country !== state.settings.country || old.stores.join() !== state.settings.stores.join()) refresh();
  },
  open: url => { if (/^https:\/\/([\w-]+\.)*(epicgames\.com|steampowered\.com|gog\.com|github\.com)\//.test(url)) shell.openExternal(url); },
  clearHistory: () => { state.history = []; save(); },
  checkUpdates: () => checkUpdates(), installUpdate: () => installUpdate(),
  setupDone: () => { state.setupDone = true; save(); },
  autoRegion: () => { state.settings = { ...state.settings, countryAuto: true }; refresh(); },
};
ipcMain.handle('call', (e, name, ...args) => { if (win && e.sender === win.webContents && Object.hasOwn(actions, name)) return actions[name](...args); });

function buildTraySafe() { try { buildTray(); } catch { tray = null; } }
app.on('second-instance', showWindow);
app.on('activate', showWindow);
app.on('window-all-closed', () => { /* stays in the tray */ });
app.on('before-quit', () => { quitting = true; stop = true; flush(); });
let kept = false;
app.on('will-quit', e => { if (kept || SMOKE) return; kept = true; e.preventDefault(); Promise.race([Promise.all(state.accounts.map(E.keepSession)), new Promise(r => setTimeout(r, 2500))]).catch(() => {}).finally(() => app.quit()); });
app.whenReady().then(async () => {
  Menu.setApplicationMenu(null);
  loadState();
  if (SMOKE) {
    showWindow();
    await new Promise(r => win.webContents.once('did-finish-load', r)); await new Promise(r => setTimeout(r, 1500));
    const ok = await win.webContents.executeJavaScript('document.querySelectorAll("nav button").length>=3 && !!document.querySelector("#main").innerText.trim()');
    console.log(ok ? 'SMOKE OK' : 'SMOKE FAILED'); app.exit(ok ? 0 : 1); return;
  }
  buildTraySafe(); applyAutostart(); setupUpdates();
  const quiet = HIDDEN || state.quietStart; state.quietStart = false;
  if (!quiet) showWindow();
  checkUpdates();
  setTimeout(tick, quiet ? 30e3 : 1500);
  setInterval(tick, 60e3);
  setInterval(() => { if (['idle', 'latest', 'error'].includes(update.status)) checkUpdates(); }, 10 * 60e3);
  powerMonitor.on('resume', () => setTimeout(tick, 20e3));
});
