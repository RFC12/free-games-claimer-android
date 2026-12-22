'use strict';
// Plain data rules shared by the main process and the tests (no Electron here). Mirrors the Android app.
const STORES = {
  EPIC: { label: 'Epic Games', home: 'https://store.epicgames.com/', login: 'https://www.epicgames.com/id/login', account: 'https://www.epicgames.com/account/personal' },
  STEAM: { label: 'Steam', home: 'https://store.steampowered.com/', login: 'https://store.steampowered.com/login/', account: 'https://store.steampowered.com/account/' },
  GOG: { label: 'GOG', home: 'https://www.gog.com/', login: 'https://www.gog.com/#openlogin', account: 'https://www.gog.com/account' },
};
const COUNTRIES = ['CO', 'MX', 'AR', 'CL', 'PE', 'EC', 'VE', 'UY', 'CR', 'ES', 'US', 'BR', 'PT', 'FR', 'DE', 'GB', 'JP'];
const LANGS = [
  { code: 'es', country: 'ES', label: 'Español', epic: 'es-ES', steam: 'spanish' },
  { code: 'en', country: 'US', label: 'English', epic: 'en-US', steam: 'english' },
  { code: 'pt', country: 'BR', label: 'Português', epic: 'pt-BR', steam: 'brazilian' },
  { code: 'fr', country: 'FR', label: 'Français', epic: 'fr', steam: 'french' },
  { code: 'ja', country: 'JP', label: '日本語', epic: 'ja', steam: 'japanese' },
];
const HOUR = 3600e3, RETRY = 20 * HOUR;

const defaults = () => ({
  settings: { stores: ['EPIC', 'STEAM', 'GOG'], autoClaim: true, intervalHours: 6, notify: true, includeDlc: true, birthDate: '', country: 'US', countryAuto: true, language: '', autostart: true, autoUpdate: true, setupNever: false },
  setupDone: false, quietStart: false, games: [], seen: [], records: {}, history: [], accounts: [], lastCheck: 0, lastErrors: [], lastBackground: 0, lastBackgroundClaimed: 0,
});

const lang = s => LANGS.find(l => l.code === s.settings.language) || LANGS[1];
const recordKey = (a, g) => `${a.id}|${g.key}`;
const isLoginUrl = (store, u) => store === 'EPIC' ? /\/id\/(login|register)/.test(u) : store === 'STEAM' ? u.includes('/login') : /login\.gog\.com|#openlogin|\/auth/.test(u);
const countryOf = (s, a) => a.country || s.settings.country;
const availableIn = (g, c) => !g.countries?.length || g.countries.includes(c);
const isDone = (s, a, g) => ['CLAIMED', 'ALREADY_OWNED'].includes(s.records[recordKey(a, g)]?.status);
const isAdult = (st, today = new Date()) => {
  const m = /^(\d{4})-(\d\d)-(\d\d)$/.exec(st.birthDate || ''); if (!m) return false;
  return new Date(Date.UTC(+m[1] + 18, m[2] - 1, +m[3])) <= today;
};
const pendingGames = (s, now = Date.now()) => s.games.filter(g => !g.upcoming && (!g.endsAt || g.endsAt > now) && s.settings.stores.includes(g.store) && (s.settings.includeDlc || !g.isDlc));

/** Countries to ask each store about: those of the connected accounts, or the default region without accounts. */
function countries(s) {
  const out = {};
  for (const st of s.settings.stores) { const l = [...new Set(s.accounts.filter(a => a.store === st && a.connected).map(a => countryOf(s, a)))]; out[st] = l.length ? l : [s.settings.country]; }
  return out;
}

/** (account, game) pairs to claim. In the background, blocked attempts wait before being repeated. */
function pending(s, { auto = false, now = Date.now() } = {}) {
  const out = [];
  for (const a of s.accounts) {
    if (!a.connected || (auto && a.autoClaim === false)) continue;
    for (const g of pendingGames(s, now)) {
      if (g.store !== a.store || !availableIn(g, countryOf(s, a)) || isDone(s, a, g)) continue;
      const r = s.records[recordKey(a, g)];
      if (auto && r && now - r.at < (r.status === 'FAILED' ? HOUR : ['NEEDS_USER', 'NEEDS_BASE'].includes(r.status) ? RETRY : 0)) continue;
      out.push({ account: a, game: g });
    }
  }
  return out;
}
const toClaim = s => pending(s).filter(j => s.records[recordKey(j.account, j.game)]?.status !== 'NEEDS_BASE');

/** True when a background run is due: the interval passed, or an announced giveaway started since the last run. */
function due(s, now = Date.now()) {
  const last = s.lastBackground || 0;
  if (now - last >= s.settings.intervalHours * HOUR) return true;
  return s.games.some(g => g.upcoming && g.startsAt && g.startsAt + 3 * 60e3 <= now && g.startsAt + 3 * 60e3 > last);
}

function interpret(tokens, timedOut) {
  const last = tokens.at(-1), r = (status, detail = '') => ({ status, detail });
  if (!last) return r('FAILED', 'no_page');
  if (tokens.includes('DONEBASE')) return r('CLAIMED', 'with_base');
  if (tokens.includes('DONE')) return r('CLAIMED');
  if (last === 'NEEDBASE') return r('NEEDS_BASE', 'needs_base');
  if (last === 'PAID') return r('FAILED', 'not_free');
  if (last === 'OWNED') return r(tokens.includes('CLICKED') ? 'CLAIMED' : 'ALREADY_OWNED');
  if (last === 'LOGIN') return r('NEEDS_LOGIN');
  if (['CAPTCHA', 'AGE', 'PIN', 'CONFIRM'].includes(last)) return r('NEEDS_USER', last.toLowerCase());
  if (last === 'NONE') return r('FAILED', 'no_giveaway');
  if (timedOut && tokens.includes('CLICKED')) return r('NEEDS_USER', 'unconfirmed');
  return r('FAILED', 'timeout');
}

module.exports = { STORES, COUNTRIES, LANGS, HOUR, defaults, lang, recordKey, isLoginUrl, countryOf, availableIn, isDone, isAdult, pendingGames, countries, pending, toClaim, due, interpret };
