'use strict';
// Detection with public, anonymous endpoints only. Same rules as the Android Sources.kt.
const { lang } = require('./model');
const URLS = {
  EPIC: (l, c) => `https://store-site-backend-static.ak.epicgames.com/freeGamesPromotions?locale=${l.epic}&country=${c}&allowCountries=${c}`,
  STEAM: (l, c) => `https://store.steampowered.com/search/results/?query&start=0&count=100&maxprice=free&specials=1&infinite=1&cc=${c.toLowerCase()}&l=${l.steam}`,
  GOG: (l, c) => `https://catalog.gog.com/v1/catalog?limit=48&price=between:0,0&discounted=eq:true&productType=in:game,pack,dlc&order=desc:trending&countryCode=${c}&locale=en-US&currencyCode=USD`,
};
const ADD_ON = new Set(['DLC', 'ADD_ON', 'CONSUMABLE', 'UNLOCKABLE', 'VIRTUAL_CURRENCY', 'EDITION_UPGRADE']);
const parse = b => { try { return JSON.parse(b); } catch { return null; } };
const time = s => { const t = Date.parse(s); return Number.isNaN(t) ? null : t; };
const decode = s => s.replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&').trim();

function titleFromSlug(slug) {
  let w = slug.split('/')[0].split('-').filter(Boolean); const last = w.at(-1) || '';
  if (w.length > 1 && /^[0-9a-f]{6}$/.test(last) && /\d/.test(last)) w = w.slice(0, -1);
  return w.map(x => x[0].toUpperCase() + x.slice(1)).join(' ');
}

function parseEpic(body, now = Date.now(), locale = 'es-ES') {
  const els = parse(body)?.data?.Catalog?.searchStore?.elements; if (!Array.isArray(els)) return [];
  const out = [];
  for (const o of els) {
    if (!o?.title || !o.id || !o.namespace) continue;
    const offers = k => (o.promotions?.[k] || []).flatMap(x => x?.promotionalOffers || []).filter(x => x?.discountSetting?.discountPercentage === 0);
    const current = offers('promotionalOffers').find(x => (time(x.startDate) ?? 0) <= now && now < (time(x.endDate) ?? Infinity));
    const promo = current || offers('upcomingPromotionalOffers')[0]; if (!promo) continue;
    const isDlc = ADD_ON.has(o.offerType), maps = [...(o.offerMappings || []), ...(o.catalogNs?.mappings || [])];
    const home = maps.find(m => m?.pageType === 'productHome')?.pageSlug || (o.productSlug && o.productSlug !== '[]' ? o.productSlug.replace(/\/home$/, '') : null);
    const own = isDlc ? (o.offerMappings || []).map(m => m?.pageSlug).find(x => x && x !== home) : null;
    const slug = own || home, base = isDlc && home && home !== slug ? home : null, imgs = o.keyImages || [];
    out.push({
      key: `EPIC:${o.id}`, store: 'EPIC', title: o.title, pageUrl: `https://store.epicgames.com/${locale}/` + (slug ? `p/${slug}` : 'free-games'),
      claimUrl: `https://store.epicgames.com/purchase?offers=1-${o.namespace}-${o.id}`,
      image: (imgs.find(i => i.type === 'OfferImageWide') || imgs.find(i => i.type === 'DieselStoreFrontWide') || imgs[0])?.url || null,
      startsAt: time(promo.startDate), endsAt: time(promo.endDate), upcoming: !current, isDlc,
      baseId: base, baseTitle: base && titleFromSlug(base), baseUrl: base && `https://store.epicgames.com/${locale}/p/${base}`, baseFree: null,
    });
  }
  return out;
}

function parseSteam(body) {
  const html = parse(body)?.results_html; if (typeof html !== 'string') return [];
  const out = new Map();
  for (const [, url, type, id, inner] of html.matchAll(/<a[^>]+href="(https:\/\/store\.steampowered\.com\/(app|sub|bundle)\/(\d+)[^"]*)"[^>]*class="search_result_row[^"]*"[^>]*>([\s\S]*?)<\/a>/g)) {
    if (+(/data-discount="(\d+)"/.exec(inner)?.[1] || 0) < 100) continue;
    const title = /<span class="title">([\s\S]*?)<\/span>/.exec(inner)?.[1]; if (!title) continue;
    const page = url.split('?')[0], key = `STEAM:${type}:${id}`;
    out.set(key, { key, store: 'STEAM', title: decode(title), pageUrl: page, claimUrl: page, image: /<img src="([^"]+)"/.exec(inner)?.[1] || null, isDlc: /\b(dlc|pack|soundtrack|skin|bundle)\b/i.test(title), upcoming: false });
  }
  return [...out.values()];
}

function parseSteamDetails(body, id) {
  const d = parse(body)?.[id]?.data; if (!d) return null;
  return { type: d.type || '', isFree: d.is_free === true || d.price_overview?.discount_percent === 100, image: d.header_image || null, baseId: d.fullgame?.appid ? String(d.fullgame.appid) : null, baseTitle: d.fullgame?.name || null, price: d.price_overview?.final_formatted || null, discount: d.price_overview?.discount_percent || 0 };
}
const enrich = (g, d, base) => ({ ...g, isDlc: d.type ? d.type !== 'game' : g.isDlc, image: d.image || g.image, baseId: d.baseId, baseTitle: d.baseTitle, baseUrl: d.baseId && `https://store.steampowered.com/app/${d.baseId}/`, baseFree: base ? base.isFree : null, baseImage: base?.image || null });

function parseGog(body) {
  return (parse(body)?.products || []).flatMap(o => {
    if (!o?.id || !o.title || (o.price?.discount != null && !String(o.price.discount).includes('100'))) return [];
    const link = o.storeLink || (o.slug && `https://www.gog.com/game/${o.slug}`); if (!link) return [];
    return [{ key: `GOG:${o.id}`, store: 'GOG', title: o.title, pageUrl: link, claimUrl: 'https://www.gog.com/', image: o.coverHorizontal || o.coverVertical || null, isDlc: o.productType === 'dlc', upcoming: false }];
  });
}

/** Adds what an Epic base game's page said to its add-on, for one country. */
const withBase = (g, i, c, now) => {
  const x = { ...g, baseFree: i.state === 'OWNED' ? g.baseFree : i.state === 'FREE', baseTitle: i.title || g.baseTitle, baseImage: i.image || g.baseImage, basePrices: { ...g.basePrices }, baseDiscounts: { ...g.baseDiscounts }, baseReadAt: { ...g.baseReadAt, [c]: now } };
  if (i.price) x.basePrices[c] = i.price; else delete x.basePrices[c];
  if (i.discount) x.baseDiscounts[c] = i.discount; else delete x.baseDiscounts[c];
  return x;
};
/** A new list from the store does not carry what was read on those pages: keep it. */
const keepBase = (fresh, old) => fresh.map(g => { const o = old.find(x => x.key === g.key && x.baseReadAt); return o && g.baseUrl ? { ...g, baseFree: o.baseFree, baseTitle: o.baseTitle, baseImage: o.baseImage, basePrices: o.basePrices, baseDiscounts: o.baseDiscounts, baseReadAt: o.baseReadAt } : g; });

const merge = games => { const m = new Map(); for (const g of games) { const x = m.get(g.key); if (x) x.countries = [...new Set([...x.countries, ...g.countries])]; else m.set(g.key, { ...g }); } return [...m.values()]; };

/** Country of the connection, as Steam's own page reports it (no other service involved). */
async function detectCountry(fetcher = fetch) {
  try { const r = await fetcher('https://store.steampowered.com/about/', { signal: AbortSignal.timeout(8000) }); return r.headers.getSetCookie().map(c => /^steamCountry=([A-Z]{2})(?![A-Za-z])/.exec(c)?.[1]).find(Boolean) || null; } catch { return null; }
}

async function fetchAll(state, byStore, fetcher = fetch) {
  const l = lang(state), games = [], failed = [];
  const get = async u => { try { const r = await fetcher(u, { headers: { 'Accept-Language': `${l.code},en;q=0.8` }, signal: AbortSignal.timeout(20000) }); return r.ok ? await r.text() : null; } catch { return null; } };
  for (const [store, list] of Object.entries(byStore)) {
    let found = [];
    for (const cc of list) {
      const body = await get(URLS[store](l, cc));
      if (body == null) { found = null; failed.push(store); break; }
      found.push(...(store === 'EPIC' ? parseEpic(body, Date.now(), l.epic) : store === 'STEAM' ? parseSteam(body) : parseGog(body)).map(g => ({ ...g, countries: [cc] })));
    }
    if (!found) continue;
    for (let g of merge(found)) {
      if (g.key.startsWith('STEAM:app:')) {
        const cc = g.countries[0].toLowerCase(), det = async (id, c = cc) => { const b = await get(`https://store.steampowered.com/api/appdetails?appids=${id}&cc=${c.toLowerCase()}&l=${l.steam}&filters=basic,price_overview`); return b && parseSteamDetails(b, id); };
        const d = await det(g.key.split(':')[2]); const base = d?.baseId ? await det(d.baseId) : null;
        if (d) g = enrich(g, d, base);
        if (base && !base.isFree) { // paid game: its price in the country of each account
          g.basePrices = {}; g.baseDiscounts = {};
          for (const [i, c] of g.countries.entries()) { const x = i ? await det(d.baseId, c) : base; if (x?.price) g.basePrices[c] = x.price; if (x?.discount) g.baseDiscounts[c] = x.discount; }
        }
      }
      games.push(g);
    }
  }
  return { games, failed };
}
module.exports = { parseEpic, parseSteam, parseSteamDetails, enrich, parseGog, merge, titleFromSlug, detectCountry, withBase, keepBase, fetchAll };
