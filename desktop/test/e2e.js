'use strict';
// End-to-end check of the claim engine inside Electron, against small stand-in store pages (no network, no real store).
const { app, session } = require('electron'), A = require('node:assert/strict');
const E = require('../src/engine'), M = require('../src/model');
const html = (b, code = 200) => new Response(b, { status: code, headers: { 'content-type': 'text/html; charset=utf-8' } });
const posts = [];
let pass = true; // Steam's short-lived pass
let owned = { rgOwnedApps: [1], rgOwnedPackages: [] }, epicOwned = false, total = '0,00';

function shop(req) {
  const u = new URL(req.url), p = u.pathname;
  if (u.host === 'login.steampowered.com') { pass = true; return Response.redirect(u.searchParams.get('redir'), 302); }
  if (u.host === 'store.steampowered.com') {
    if (!pass && p.startsWith('/account')) return Response.redirect('https://store.steampowered.com/login/?redir=account', 302);
    if (p.startsWith('/login')) return html('<p>Sign in</p>');
    if (p.startsWith('/dynamicstore/userdata')) return Response.json(owned);
    if (p.startsWith('/freelicense/addfreelicense/')) { const id = p.split('/').pop(); posts.push(id); if (id === '500') owned.rgOwnedApps.push(50); if (id === '900' && owned.rgOwnedApps.includes(50)) owned.rgOwnedApps.push(9); return html('{}'); }
    if (p.startsWith('/app/50')) return html(`<a href="javascript:AddFreeLicense( 500, 'Base' )">Add</a>`);
    if (p.startsWith('/account')) return html(`<div id="application_config" data-userinfo='{"logged_in":true,"country_code":"CO"}'></div><div id="account_pulldown">Hades</div><script>var g_AccountID=5</script>`);
    return html(`<script>var g_AccountID=5,g_sessionID='s'</script><form name="add_to_cart_900" action="https://store.steampowered.com/freelicense/addfreelicense/"><input name="subid" value="900"></form><a href="javascript:addToCart( 900);">Add to account</a>`);
  }
  if (p.endsWith('/p/base')) return html('<title>Base Game | Epic Games Store</title><meta property="og:image" content="https://cdn1.epicgames.com/a.png"><section><div>-50 %</div><div>119.900 COP*</div><div>59.950 COP</div><p>La oferta finaliza el 7/1/2027 a las 11:00 GMT-5</p><button>Comprar ahora</button></section>');
  if (u.host === 'store.epicgames.com') return html(epicOwned ? `<egs-navigation isloggedin="true"></egs-navigation><button>In library</button>` : `<egs-navigation isloggedin="true"></egs-navigation><button onclick="document.body.insertAdjacentHTML('beforeend','<iframe width=600 height=500 src=https://payment.epicgames.com/purchase></iframe>')">Get</button>`);
  if (u.host === 'payment.epicgames.com') return html(`<p>Total USD ${total}</p><button onclick="window.pressed=1;document.body.textContent='Thanks for your order'">Add to library</button>`);
  return html('', 404);
}
const state = { ...M.defaults(), accounts: [] }; state.settings.language = 'en';
const ctx = seen => ({ interactive: false, stopped: () => false, onProgress: t => { if (seen.at(-1) !== t) seen.push(t); } });

app.whenReady().then(async () => {
  try {
    const st = { id: 't-steam', store: 'STEAM' }, ep = { id: 't-epic', store: 'EPIC' };
    for (const a of [st, ep]) { await session.fromPartition('persist:' + a.id).clearStorageData(); session.fromPartition('persist:' + a.id).protocol.handle('https', shop); }
    const dlc = { key: 'STEAM:app:9', store: 'STEAM', title: 'DLC', pageUrl: 'https://store.steampowered.com/app/9/', claimUrl: 'https://store.steampowered.com/app/9/', baseId: '50', baseFree: true, isDlc: true };
    const acc = await E.checkAccount(st); A.deepEqual([acc.connected, acc.name, acc.country], [true, 'Hades', 'CO']);
    // Expired pass: signed out without a refresh cookie, renewed by itself with one.
    pass = false; A.equal((await E.checkAccount(st)).connected, false);
    const ck = session.fromPartition('persist:' + st.id).cookies;
    await ck.set({ url: 'https://login.steampowered.com', name: 'steamRefresh_steam', value: 'x', secure: true });
    A.equal((await E.checkAccount(st)).connected, true);
    A.ok((await ck.get({ name: 'steamRefresh_steam' }))[0].expirationDate > Date.now() / 1000, 'sign-in survives closing the app');
    let w = E.openWindow(st), seen = [];
    A.deepEqual(await E.claimWithBase(w, state, st, dlc, ctx(seen)), { status: 'CLAIMED', detail: 'with_base' });
    A.deepEqual(posts, ['500', '900']); A.ok(seen.includes('BASE'));
    A.deepEqual([...await E.steamOwned(w, [dlc, { ...dlc, key: 'STEAM:app:77' }])], ['STEAM:app:9']);
    owned = { rgOwnedApps: [1], rgOwnedPackages: [] };
    A.equal((await E.claimWithBase(w, state, st, { ...dlc, baseFree: false }, ctx([]))).status, 'NEEDS_BASE'); w.destroy();

    const game = { key: 'EPIC:1', store: 'EPIC', title: 'G', pageUrl: 'https://store.epicgames.com/en-US/p/g', claimUrl: 'https://store.epicgames.com/purchase' };
    w = E.openWindow(ep); A.equal((await E.claimWithBase(w, state, ep, game, ctx([]))).status, 'CLAIMED');
    A.deepEqual(await E.readBase(w, { baseUrl: 'https://store.epicgames.com/es-ES/p/base' }), { state: 'PAID', price: '59.950 COP', discount: 50, image: 'https://cdn1.epicgames.com/a.png', title: 'Base Game' });
    total = '19,99'; A.deepEqual(await E.claimWithBase(w, state, ep, game, ctx([])), { status: 'FAILED', detail: 'not_free' });
    epicOwned = true; A.equal((await E.claimWithBase(w, state, ep, game, ctx([]))).status, 'ALREADY_OWNED'); w.destroy();
    console.log('E2E OK'); app.exit(0);
  } catch (e) { console.log('E2E FAILED', e); app.exit(1); }
});
app.on('window-all-closed', () => {});
