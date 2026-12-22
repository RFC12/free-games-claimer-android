// Invented accounts, games and artwork, only for screenshots and the film (not shipped in the app).
(() => {
  const art = (a, b, shape) => 'data:image/svg+xml,' + encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 460 215"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop stop-color="${a}"/><stop offset="1" stop-color="${b}"/></linearGradient></defs><rect width="460" height="215" fill="url(#g)"/>${shape}</svg>`);
  const stars = Array.from({ length: 40 }, (_, i) => `<circle cx="${(i * 97) % 460}" cy="${(i * 53) % 215}" r="${1 + i % 3 * .6}" fill="#fff" opacity=".${3 + i % 6}"/>`).join('');
  const A = {
    space: art('#1b1147', '#c2417b', stars + '<circle cx="345" cy="78" r="52" fill="#ffb36b"/><ellipse cx="345" cy="84" rx="92" ry="15" fill="none" stroke="#ffe3c2" stroke-width="7" transform="rotate(-16 345 84)"/><path d="M0 215L90 130l60 52 70-82 96 115z" fill="#150c36"/><path d="M150 96l26 10-26 10 6-10z" fill="#7cf29c"/>'),
    sea: art('#0b4a6b', '#071c33', '<circle cx="360" cy="62" r="30" fill="#ffe9b0"/><path d="M150 128h170l-22 40H176z" fill="#d9e4ee"/><path d="M196 128V92h70v36zM226 92V54h12v38z" fill="#9fb4c7"/><path d="M0 168q38-18 76 0t77 0 77 0 77 0 77 0 76 0v47H0z" fill="#0f6d8f"/><path d="M0 186q38-14 76 0t77 0 77 0 77 0 77 0 76 0v29H0z" fill="#0a4b68"/>'),
    race: art('#ff7a3d', '#5c1a5b', '<path d="M0 120h460v95H0z" fill="#241126"/><path d="M190 120h80l120 95H70z" fill="#3a2140"/><path d="M226 128h8l6 22h-20zM217 160h26l9 34h-44z" fill="#fff"/><circle cx="230" cy="92" r="42" fill="#ffd25e"/><path d="M120 190q4-34 34-38h52q24 4 30 38z" fill="#5cc8ff"/><circle cx="146" cy="192" r="13" fill="#0a0d14"/><circle cx="214" cy="192" r="13" fill="#0a0d14"/>'),
    wood: art('#0d5b45', '#0a1f2c', '<circle cx="110" cy="54" r="26" fill="#eafff2"/>' + [40, 120, 210, 300, 380, 440].map((x, i) => `<path d="M${x} ${60 + i % 3 * 20}l46 ${155 - i % 3 * 20}h-92z" fill="${i % 2 ? '#0b3a33' : '#12594a'}"/>`).join('') + '<path d="M236 215v-34a22 22 0 0 1 44 0v34z" fill="#ffcf6b"/>'),
  };
  const now0 = Date.UTC(2026, 11, 22, 18, 0), H = 36e5; let clock = now0;
  Date.now = () => clock;
  const a = [['e1', 'EPIC', 'Luna', 'CO'], ['s1', 'STEAM', 'Hades', 'CO'], ['s2', 'STEAM', 'Pixel', 'MX'], ['g1', 'GOG', 'Nova', 'ES']].map(([id, store, name, country]) => ({ id, store, name, country, connected: true, autoClaim: true }));
  const g = [['EPIC:1', 'Órbita perdida', 'space'], ['STEAM:2', 'Flota del norte: paquete inicial', 'sea', 'Flota del norte', true], ['STEAM:3', 'Asfalto rojo: coche clásico', 'race', 'Asfalto rojo', false], ['GOG:4', 'El bosque de cristal', 'wood']]
    .map(([key, title, x, baseTitle, baseFree], i) => ({ key, store: key.split(':')[0], title, image: A[x], pageUrl: '#', claimUrl: '#', isDlc: !!baseTitle, baseTitle, baseFree, baseUrl: '#', baseImage: A[x], basePrices: { CO: 'COL$ 83.999', MX: 'Mex$ 389.99' }, baseDiscounts: { MX: 20 }, endsAt: now0 + (29 + i * 31) * H }));
  const up = { key: 'EPIC:9', store: 'EPIC', title: 'Mystery Game', image: A.space, upcoming: true, startsAt: now0 + 21 * H };
  const jobs = [['e1', 0], ['s1', 1], ['s1', 2], ['s2', 1], ['s2', 2], ['g1', 3]].map(([x, i]) => ({ id: x + '|' + g[i].key, account: x, game: g[i].key }));
  const state = { settings: { stores: ['EPIC', 'STEAM', 'GOG'], autoClaim: true, intervalHours: 6, notify: true, includeDlc: true, birthDate: '', country: 'CO', language: 'es', autostart: true, autoUpdate: true, countryAuto: true, setupNever: false }, setupDone: true, games: [...g, up], records: {}, history: [], accounts: a, lastCheck: now0, lastErrors: [], lastBackground: now0 - 3 * H, lastBackgroundClaimed: 2, version: '0.8.0', busy: {}, update: { status: 'latest' }, claim: null, todo: jobs.map(j => [j.account, j.game]), visible: g.map(x => x.key) };
  const f = {};
  window.demoApi = { now: () => clock, on: (c, x) => { f[c] = x; }, call: async (k, x) => { if (k === 'texts') return window.TEXTS; if (k === 'state') return state; if (k === 'settings') { Object.assign(state.settings, x); f.state(state); } } };
  // film clock: seconds since the queue started
  const per = { EPIC: ['LOAD', 'CLICKED', 'CONFIRM', 'PROCESSING'], STEAM: ['LOAD', 'ADDING', 'VERIFY'], GOG: ['LOAD', 'CLICKED', 'VERIFY'] };
  let shown = '';
  window.demoClaim = s => {
    const D = 1.35, i = Math.min(jobs.length, Math.floor(s / D)), j = jobs[i]; clock = now0 + s * 1000;
    const p = j ? per[a.find(x => x.id === j.account).store] : [], token = j ? p[Math.min(p.length - 1, Math.floor((s % D) / D * p.length))].replace('CONFIRM', 'CLICKED') : '';
    const key = i + token; if (key === shown) return; shown = key;
    const results = Object.fromEntries(jobs.slice(0, i).map(x => [x.id, 'CLAIMED']));
    f.claim({ jobs, results, later: [], current: j?.id ?? null, token, since: now0 + i * D * 1000, finished: !j });
  };
  window.demoLive = () => f.claim({ jobs, results: { [jobs[0].id]: 'CLAIMED' }, later: [], current: jobs[1].id, token: 'ADDING', since: now0, background: true });
  window.demoState = x => { Object.assign(state, x); f.state(state); };
})();
