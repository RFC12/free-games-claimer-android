const { test } = require('node:test'), A = require('node:assert/strict');
const M = require('../src/model'), X = require('../src/sources');
const row = (id, t, d) => `<a href="https://store.steampowered.com/app/${id}/${t}/?x=1" class="search_result_row ds"><img src="https://i/${id}.jpg"><span class="title">${t} &amp; Co</span><div data-discount="${d}"></div></a>`;

test('steam keeps only 100 % discounts', () => {
  const g = X.parseSteam(JSON.stringify({ results_html: row(1, 'A', 100) + row(2, 'B', 50) }));
  A.deepEqual(g.map(x => [x.key, x.title, x.pageUrl]), [['STEAM:app:1', 'A & Co', 'https://store.steampowered.com/app/1/A/']]);
  A.deepEqual(X.parseSteam('{bad'), []);
});
test('add-ons know their base game', () => {
  const d = X.parseSteamDetails('{"9":{"data":{"price_overview":{"final_formatted":"COL$ 1","discount_percent":100},"type":"dlc","is_free":true,"fullgame":{"appid":"50","name":"Base"}}}}', '9');
  A.deepEqual([d.price, d.discount], ['COL$ 1', 100]);
  const g = X.enrich({ key: 'STEAM:app:9' }, d, { isFree: false });
  A.deepEqual([g.isDlc, g.baseId, g.baseTitle, g.baseFree], [true, '50', 'Base', false]);
  const promo = { promotionalOffers: [{ promotionalOffers: [{ startDate: '2026-12-10T16:00:00Z', endDate: '2026-12-17T16:00:00Z', discountSetting: { discountPercentage: 0 } }] }], upcomingPromotionalOffers: [] };
  const e = X.parseEpic(JSON.stringify({ data: { Catalog: { searchStore: { elements: [{ title: 'Skin', id: '7', namespace: 'n', offerType: 'ADD_ON', offerMappings: [{ pageSlug: 'some-game-skin-1a2b3c' }], catalogNs: { mappings: [{ pageSlug: 'some-game-4d5e6f', pageType: 'productHome' }] }, promotions: promo }] } } } }), Date.parse('2026-12-13'))[0];
  A.equal(e.baseTitle, 'Some Game'); A.ok(e.pageUrl.endsWith('/p/some-game-skin-1a2b3c'));
});
const st = (o = {}) => ({ ...M.defaults(), ...o });
test('each account only gets games of its country', () => {
  const games = X.merge([{ key: 'A', store: 'STEAM', countries: ['CO'] }, { key: 'A', store: 'STEAM', countries: ['MX'] }, { key: 'B', store: 'STEAM', countries: ['MX'] }]);
  const s = st({ games, accounts: [{ id: 'co', store: 'STEAM', connected: true, country: 'CO' }, { id: 'mx', store: 'STEAM', connected: true, country: 'MX' }] });
  A.deepEqual(M.pending(s).map(j => j.account.id + j.game.key), ['coA', 'mxA', 'mxB']);
  A.deepEqual(M.countries(s), { EPIC: ['US'], STEAM: ['CO', 'MX'], GOG: ['US'] });
});
test('background waits before repeating blocked claims and runs when a giveaway starts', () => {
  const now = 1e12, base = { games: [{ key: 'A', store: 'STEAM' }], accounts: [{ id: 'a', store: 'STEAM', connected: true }] };
  A.equal(M.pending(st({ ...base, records: { 'a|A': { status: 'NEEDS_BASE', at: now - 1 } } }), { auto: true, now }).length, 0);
  A.equal(M.toClaim(st({ ...base, records: { 'a|A': { status: 'NEEDS_BASE', at: now } } })).length, 0);
  A.equal(M.due(st({ lastBackground: now - 1000 }), now), false);
  A.equal(M.due(st({ lastBackground: now - 7 * M.HOUR }), now), true);
  A.equal(M.due(st({ lastBackground: now - M.HOUR, games: [{ upcoming: true, startsAt: now - 10 * 60e3 }] }), now), true);
});
test('outcomes and age', () => {
  A.equal(M.interpret(['CLICKED', 'DONE'], false).status, 'CLAIMED');
  A.equal(M.interpret(['CLICKED', 'NEEDBASE'], false).status, 'NEEDS_BASE');
  A.equal(M.interpret(['CLICKED', 'CONFIRM'], false).status, 'NEEDS_USER');
  A.equal(M.isAdult({ birthDate: '2008-12-13' }, new Date('2026-12-13')), true);
  A.equal(M.isAdult({ birthDate: '2008-12-14' }, new Date('2026-12-13')), false);
  A.equal(M.isAdult({ birthDate: '' }), false);
});
test('generated files cover every language', () => {
  const t = require('../ui/strings.json'), k = Object.keys(t.en).sort();
  for (const l of M.LANGS) A.deepEqual(Object.keys(t[l.code]).filter(x => x !== 'app_name').sort(), k.filter(x => x !== 'app_name'));
  A.ok(require('../src/scripts.json').STEAM_SCRIPT.includes('/freelicense/'));
});
test('region comes from the store answer', async () => {
  A.equal(await X.detectCountry(async () => new Response('', { headers: [['set-cookie', 'steamCountry=CO%7Cae11; path=/']] })), 'CO');
  A.equal(await X.detectCountry(async () => { throw new Error('offline'); }), null);
});
