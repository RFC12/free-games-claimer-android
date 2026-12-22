package com.rfc12.freegames.claim

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.rfc12.freegames.model.Account
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.WebMessageCompat
import android.net.Uri
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.FreeGame
import com.rfc12.freegames.model.Store
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Drives the store pages inside an Android WebView that holds the user's own sessions.
 * It only clicks the same buttons the user would click. It never solves or bypasses
 * captchas or verification challenges: those return NEEDS_USER so the user can act.
 */
class ClaimEngine(private val context: Context) {

    data class Outcome(val status: ClaimStatus, val detail: String = "")

    /** Creates a WebView bound to the account's own profile (isolated cookies). */
    fun newWebView(profile: String): WebView = WebView(context).apply {
        configure(this, profile)
        // Hidden WebViews are never laid out: give them a phone-sized viewport so pages render their buttons.
        val d = resources.displayMetrics
        layout(0, 0, d.widthPixels.coerceAtLeast(1080), d.heightPixels.coerceAtLeast(1920))
    }

    companion object {
        /** Isolated profiles per account need WebView MULTI_PROFILE (WebView 123+). */
        fun multiAccountSupported(): Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

        fun cookies(profile: String): CookieManager =
            if (profile != Account.DEFAULT_PROFILE && multiAccountSupported()) ProfileStore.getInstance().getOrCreateProfile(profile).cookieManager
            else CookieManager.getInstance()

        @SuppressLint("SetJavaScriptEnabled")
        fun configure(w: WebView, profile: String = Account.DEFAULT_PROFILE) {
            // Must be set before the first navigation.
            if (profile != Account.DEFAULT_PROFILE && multiAccountSupported()) {
                ProfileStore.getInstance().getOrCreateProfile(profile)
                WebViewCompat.setProfile(w, profile)
            }
            w.settings.javaScriptEnabled = true
            w.settings.domStorageEnabled = true
            w.settings.loadWithOverviewMode = true
            w.settings.useWideViewPort = true
            cookies(profile).setAcceptCookie(true)
            cookies(profile).setAcceptThirdPartyCookies(w, true)
        }

        // Each script returns one token: LOGIN, CAPTCHA, AGE, OWNED, DONE, CLICKED, NONE, WAIT.
        /**
         * Epic: the checkout only renders inside the product page (iframe #webPurchaseContainer,
         * same origin), so we open the product page, press Get, then Place Order inside that frame.
         * Also works when the purchase page is the top document.
         */
        val EPIC_SCRIPT = """
(function(){
 if(location.href.indexOf('/id/login')>=0) return 'LOGIN';
 var T=document.body?document.body.innerText:'';
 function vis(x){return x && (x.offsetParent!==null || getComputedStyle(x).position=='fixed');}
 function btns(d){return [].slice.call(d.querySelectorAll('button,a[role="button"]')).filter(function(x){return !x.disabled && x.getAttribute('aria-disabled')!='true' && vis(x)});}
 function find(d,re){return btns(d).find(function(x){return re.test((x.innerText||'').trim())});}
 function clk(x){x.dispatchEvent(new MouseEvent('mousedown',{bubbles:true}));x.dispatchEvent(new MouseEvent('mouseup',{bubbles:true}));x.click();}
 var ADDLIB=/^(add to (my |your )?library|agregar a (la|mi|tu) biblioteca|añadir a (la|mi|tu) biblioteca|adicionar à (minha |sua )?biblioteca|ajouter à (la|ma|votre) bibliothèque|ライブラリに追加)$/i;
 var THANKS=/thanks for your order|it'?s all yours|gracias por tu (pedido|compra)|es todo tuyo|obrigado pel[oa] (seu pedido|compra)|(é|e) todo seu|merci pour (votre|ta) commande|tout est à (vous|toi)|ご注文ありがとう/i;
 var PROC=/your payment is (processing|being processed)|tu pago está en proceso|seu pagamento está (em processamento|sendo processado)|votre paiement est en cours|支払い.*処理中/i;
 if(THANKS.test(T)) return 'DONE';
 if(PROC.test(T)) return 'PROCESSING';
 // Epic refused the automated order (its own anti-bot check). Stop clicking and hand over to the user.
 var EERR=/se ha producido un error al intentar procesar|an error (has )?occurred while (trying to )?process|ocorreu um erro ao (tentar )?processar|une erreur (s'est produite|est survenue) lors du traitement|リクエストの処理中にエラー/i;
 if(EERR.test(T) || window.__fgcStop){ window.__fgcStop=true; return 'CONFIRM'; }
 // 1) Checkout frame (same origin) or purchase page as top document.
 var fr=document.querySelector('#webPurchaseContainer iframe') || [].slice.call(document.querySelectorAll('iframe')).find(function(f){var s=(f.src||'').toLowerCase(); return s.indexOf('captcha')<0 && /purchase|checkout|payment/.test(s);}), d=null;
 try{ d=fr?(fr.contentDocument||fr.contentWindow.document):(location.pathname.indexOf('/purchase')>=0?document:null);}catch(e){d=null;}
 if(d && d.body && (d.body.innerText||'').trim().length>0){
   var t=d.body.innerText||'';
   if(THANKS.test(t)) return 'DONE';
   if(PROC.test(t)) return 'PROCESSING';
   if(EERR.test(t)){ window.__fgcStop=true; return 'CONFIRM'; }
   if(/unavailable in your region|no disponible en tu región|indisponível na sua região|indisponible dans votre région/i.test(t)) return 'REGION';
   if(d.querySelector('.payment-pin-code')) return 'PIN';
   var acc=find(d,/^(i accept|i agree|acepto|aceptar|estoy de acuerdo|aceito|concordo|j'accepte|同意する)$/i); if(acc){clk(acc);return 'CLICKED';}
   var po=btns(d).find(function(x){return /place order|realizar pedido|hacer pedido|finalizar pedido|fazer pedido|passer la commande|注文する|add to library|añadir a (la|tu) biblioteca|agregar a (la|tu) biblioteca|adicionar à biblioteca|ajouter à la bibliothèque|ライブラリに追加/i.test(x.innerText) && !x.querySelector('.payment-loading--loading')});
   if(po && (!window.__fgcPO || Date.now()-window.__fgcPO>=8000)){ window.__fgcPO=Date.now(); clk(po); return 'CLICKED'; }
   // Only after pressing the button: a real challenge that is actually on screen.
   if(window.__fgcPO && visibleChallenge(d)) return 'CAPTCHA';
   return 'WAIT';
 }
 // 2) End User License Agreement (first time only).
 var agree=document.querySelector('input#agree');
 if(agree && vis(agree)){ if(!agree.checked) clk(agree); var ac=find(document,/^(accept|aceptar|aceitar|accepter|同意する)$/i); if(ac){clk(ac);} return 'CLICKED'; }
 // 3) Dialogs: date of birth, mature-content notice, edition warning, device notice.
 var dlg=[].slice.call(document.querySelectorAll('[role="dialog"],[aria-modal="true"]')).find(vis);
 if(dlg){
   var ql=find(dlg,ADDLIB);
   if(ql){ if(!window.__fgcQL || Date.now()-window.__fgcQL>=8000){ window.__fgcQL=Date.now(); clk(ql); return 'CLICKED'; } return 'WAIT'; }
   var dacc=find(dlg,/^(i accept|i agree|accept|acepto|aceptar|aceito|aceitar|j'accepte|accepter|同意する)$/i); if(dacc){clk(dacc);return 'CLICKED';}
   var cbs=[].slice.call(dlg.querySelectorAll('[role="combobox"]'));
   if(cbs.length>=3){
     if(!DOB) return 'AGE';
     var parts=DOB.split('-'); // yyyy-mm-dd
     for(var i=0;i<cbs.length;i++){
       var cb=cbs[i], ph=cb.querySelector('[data-placeholder="true"]');
       if(!ph) continue; // already filled
       var p=(ph.innerText||'').trim().toUpperCase();
       var want = /^D|^J|^日/.test(p) ? parts[2] : (/^M|^月/.test(p) ? parts[1] : parts[0]);
       var opts=[].slice.call(document.querySelectorAll('[role="option"]'));
       if(cb.getAttribute('aria-expanded')=='true' && opts.length){
         var o=opts.find(function(x){var v=(x.innerText||'').trim();return v==want||v==String(parseInt(want,10))||v.padStart(2,'0')==want;});
         if(!o && /^M/.test(p)) o=opts[parseInt(parts[1],10)-1];
         if(o){clk(o);return 'CLICKED';}
         return 'AGE';
       }
       clk(cb); return 'CLICKED';
     }
     var cont=find(dlg,/^(continue|continuar|continuer|prosseguir|続行|続ける)$/i);
     if(cont){clk(cont);return 'CLICKED';}
     return 'WAIT';
   }
   var dt=dlg.innerText||'';
   var yes=find(dlg,/^(yes, buy now|sí, comprar ahora|sim, comprar agora|oui, acheter maintenant)$/i); if(yes){clk(yes);return 'CLICKED';}
   var go=find(dlg,/^(continue|continuar|continuer|prosseguir|続行|続ける)$/i);
   if(go){
     if(/mature|madur|adult|\b1[68]\b|edad|idade|âge|年齢/i.test(dt) && !ADULT) return 'AGE';
     clk(go); return 'CLICKED';
   }
 }
 // 4) Cookie banner: keep only essential cookies.
 var ck=find(document,/^(reject (all|optional).*|rechazar.*|recusar.*|refuser.*|tout refuser|拒否.*|only (essential|necessary).*|solo (esenciales|necesarias).*)$/i);
 if(ck && /cookie/i.test(T)){clk(ck);return 'CLICKED';}
 // 5) Product page: owned / signed out / Get.
 var all=btns(document);
 if(all.some(function(x){return /^(in library|en la biblioteca|na biblioteca|dans la bibliothèque|ライブラリにあり.*|owned|en propiedad)$/i.test((x.innerText||'').trim())})) return 'OWNED';
 // Add-on whose base game is not in the library: the store replaces "Get" with a (usually disabled) notice.
 if([].slice.call(document.querySelectorAll('button')).some(function(x){return x.offsetParent!==null && /^(requires? .*base game|(requiere|necesitas) .*juego base|requer .*jogo base|(nécessite|requiert) .*jeu de base|ベースゲームが必要.*)$/i.test((x.innerText||'').trim())})) return 'NEEDBASE';
 var nav=document.querySelector('egs-navigation');
 var get=all.find(function(x){return /^(get|obtener|conseguir|obter|obtenir|入手する|入手)$/i.test((x.innerText||'').trim())}) || document.querySelector('button[data-testid="purchase-cta-button"]');
 if(get){
   if(nav && nav.getAttribute('isloggedin')!=='true') return 'LOGIN';
   if(window.__fgcGet && Date.now()-window.__fgcGet<15000) return 'WAIT';
   window.__fgcGet=Date.now(); clk(get); return 'CLICKED';
 }
 if(visibleChallenge(document)) return 'CAPTCHA';
 return 'WAIT';
})()""".trimIndent()

        /**
         * True only when a captcha CHALLENGE is visible on screen. Stores load an invisible
         * captcha on every checkout that usually passes on its own; that must not stop the flow.
         */
        private val VISIBLE_CHALLENGE = """
function visibleChallenge(doc){
 var d=doc||document, w=(d.defaultView||window);
 var fs=[].slice.call(d.querySelectorAll('iframe'));
 for(var i=0;i<fs.length;i++){
  var f=fs[i], s=((f.src||'')+' '+(f.title||'')).toLowerCase();
  if(s.indexOf('captcha')<0) continue;
  if(s.indexOf('frame=checkbox-invisible')>=0) continue;
  var r=f.getBoundingClientRect();
  // A shown challenge is large and inside the viewport; the preloaded one is tiny or parked off-screen.
  if(r.width<200 || r.height<250) continue;
  if(r.bottom<=0 || r.right<=0 || r.top>=w.innerHeight || r.left>=w.innerWidth) continue;
  var hidden=false, e=f;
  while(e && e.nodeType===1){ var cs=w.getComputedStyle(e); if(cs.visibility=='hidden'||cs.display=='none'||parseFloat(cs.opacity||'1')<0.1){hidden=true;break;} e=e.parentElement; }
  if(!hidden) return true;
 }
 return false;
}"""

        /**
         * Steam: uses the store's own free-license request (the same one its AddFreeLicense() makes: a POST to
         * /freelicense/addfreelicense/<subid> with the page's session id), then confirms ownership through
         * /dynamicstore/userdata. No page navigation, so it finishes in a few seconds. Paid items are never touched:
         * only subs whose form posts to /freelicense/ or that the page itself offers via AddFreeLicense.
         */
        val STEAM_SCRIPT = """
(function(){
 var W=window;
 if(location.href.indexOf('/login')>=0) return 'LOGIN';
 if(document.querySelector('#agecheck_form,.agegate_birthday_selector,#app_agegate')) return 'AGE';
 if(W.__fgcRes) return W.__fgcRes;
 if(W.__fgcBusy) return W.__fgcBusy;
 if(document.querySelector('.game_area_already_owned')) return 'OWNED';
 var logged=(typeof g_AccountID!=='undefined') ? g_AccountID>0 : !!document.querySelector('#account_pulldown');
 var sub=null;
 [].slice.call(document.querySelectorAll('a,button')).some(function(a){
   var h=(a.getAttribute('href')||'')+' '+(a.getAttribute('onclick')||'');
   var m=/AddFreeLicense\(\s*(\d+)/i.exec(h); if(m){sub=m[1];return true;}
   m=/addToCart\(\s*(\d+)/.exec(h);
   if(m){var f=document.querySelector('form[name="add_to_cart_'+m[1]+'"]'); if(f && (f.getAttribute('action')||'').indexOf('/freelicense/')>=0){ var i=f.querySelector('input[name=subid]'); sub=i?i.value:m[1]; return true; }}
   return false;
 });
 if(!sub){ return logged ? (location.pathname.indexOf('/app/')<0 ? 'OFFPAGE' : 'WAIT') : 'LOGIN'; }
 if(!logged) return 'LOGIN';
 var app=(/\/app\/(\d+)/.exec(location.pathname)||[])[1];
 function owned(){ return fetch('/dynamicstore/userdata/?t='+Date.now(),{credentials:'include'}).then(function(r){return r.json();}).then(function(u){
   return (u.rgOwnedPackages||[]).indexOf(+sub)>=0 || (app && (u.rgOwnedApps||[]).indexOf(+app)>=0); }); }
 var hasBase=true;
 function data(){ return fetch('/dynamicstore/userdata/?t='+Date.now(),{credentials:'include'}).then(function(r){return r.json();}); }
 function add(id){ return fetch('/freelicense/addfreelicense/'+id,{method:'POST',credentials:'include',headers:{'Content-Type':'application/x-www-form-urlencoded; charset=UTF-8'},body:'ajax=true&sessionid='+encodeURIComponent(W.g_sessionID||'')}); }
 function wait(ms){ return new Promise(function(r){setTimeout(r,ms);}); }
 // Add-ons: make sure the base game is in the library first, adding it when it is free too.
 function base(){
  if(!BASE) return Promise.resolve();
  return data().then(function(u){
   if((u.rgOwnedApps||[]).indexOf(+BASE)>=0) return;
   hasBase=false;
   if(!BASEFREE) return;
   W.__fgcBusy='BASE';
   return fetch('/app/'+BASE+'/',{credentials:'include'}).then(function(r){return r.text();}).then(function(h){
    var m=/AddFreeLicense\(\s*(\d+)/i.exec(h), id=m&&m[1];
    if(!id){ var d=new DOMParser().parseFromString(h,'text/html'), f=[].slice.call(d.querySelectorAll('form[name^="add_to_cart_"]')).find(function(x){return (x.getAttribute('action')||'').indexOf('/freelicense/')>=0;}), i=f&&f.querySelector('input[name=subid]'); id=i&&i.value; }
    if(!id) return;
    return add(id).then(function(){return wait(1200);}).then(data).then(function(v){ hasBase=(v.rgOwnedApps||[]).indexOf(+BASE)>=0; if(hasBase) W.__fgcBase=1; });
   });
  }).catch(function(){});
 }
 W.__fgcBusy='ADDING';
 owned().then(function(o){
   if(o){ W.__fgcRes='OWNED'; return; }
   return base().then(function(){ W.__fgcBusy='ADDING'; return add(sub); })
    .then(function(){ W.__fgcBusy='VERIFY'; var n=0;
      return new Promise(function(res){ (function chk(){ owned().then(function(o){ if(o||++n>=6) res(o); else setTimeout(chk,1200); }).catch(function(){ if(++n>=6) res(false); else setTimeout(chk,1200); }); })(); }); })
    .then(function(o){ W.__fgcRes = o ? (W.__fgcBase ? 'DONEBASE' : 'DONE') : (hasBase ? 'UNCONFIRMED' : 'NEEDBASE'); });
 }).catch(function(e){ W.__fgcRes='ERR:'+(e&&e.message||e); });
 return 'CLICKED';
})()""".trimIndent()

        val GOG_SCRIPT = """
(function(){
 if(/login\.gog\.com|openlogin/.test(location.href)||document.querySelector('iframe[src*="login.gog.com"]')) return 'LOGIN';
 var g=document.querySelector('[class*="giveaway" i],[id*="giveaway" i],giveaway');
 if(!g) return 'NONE';
 var t=g.innerText||'';
 if(/already in your library|ya está en tu biblioteca|já está na sua biblioteca|déjà dans votre bibliothèque|ライブラリにあります/i.test(t)) return 'OWNED';
 if(/added to your library|añadido a tu biblioteca|success|adicionado à sua biblioteca|ajouté à votre bibliothèque/i.test(t)) return 'DONE';
 var b=[].slice.call(g.querySelectorAll('button,a')).find(function(x){return /claim|add to library|get (it )?free|reclamar|consíguelo|obtener|resgatar|réclamer|入手/i.test(x.innerText)});
 if(b){b.click();return 'CLICKED';}
 return 'WAIT';
})()""".trimIndent()

        val NAME_SCRIPT = """
(function(){
 var n=document.querySelector('egs-navigation'); if(n&&n.getAttribute('isloggedin')=='true'&&n.getAttribute('displayname')) return n.getAttribute('displayname');
 var s=document.querySelector('#account_pulldown'); if(s) return s.innerText.trim();
 var g=document.querySelector('[hook-test="menuUsername"],.menu-username,.menu-header__username'); if(g) return g.innerText.trim();
 var e=document.querySelector('[data-testid="display-name"],#displayName,input[name="displayName"]'); if(e) return (e.value||e.innerText||'').trim();
 return '';
})()""".trimIndent()

        /** Profile picture of the signed-in account, when the store shows one. Read-only. */
        val AVATAR_SCRIPT = """
(function(){
 var sel=['#global_actions .user_avatar img','.user_avatar img','.responsive_menu_user_persona img','.playerAvatar img','.menu-avatar img','[hook-test="menuAvatar"] img','egs-navigation'];
 for(var i=0;i<sel.length;i++){ var e=document.querySelector(sel[i]); if(!e) continue;
   var u=e.tagName=='EGS-NAVIGATION'?(e.getAttribute('avatarurl')||e.getAttribute('avatar')||''):(e.currentSrc||e.src||'');
   if(/^https:/.test(u)) return u; }
 var im=[].slice.call(document.images).find(function(x){return /avatar/i.test(x.src) && /^https:/.test(x.src) && x.naturalWidth<=256;});
 return im?im.src:'';
})()""".trimIndent()

        /** Store country of the signed-in account, from the data the store itself puts in its pages. */
        val COUNTRY_SCRIPT = """
(function(){
 var c=document.querySelector('#application_config'), ok=/^[A-Z][A-Z]$/;
 if(c){
  try{ var u=JSON.parse(c.getAttribute('data-userinfo')||'{}'); if(ok.test(u.country_code||'')) return u.country_code; }catch(e){}
  try{ var k=JSON.parse(c.getAttribute('data-config')||'{}'); if(ok.test(k.COUNTRY||'')) return k.COUNTRY; }catch(e){}
 }
 var n=document.querySelector('egs-navigation'), v=n?(n.getAttribute('country')||''):'';
 return ok.test(v)?v:'';
})()""".trimIndent()

        /** Country saved by the store in its own cookies ("steamCountry=CO%7C…", "gog_lc=CO_USD_en-US"). Pure, unit tested. */
        fun countryFromCookies(cookies: String?): String =
            Regex("""(?:^|;\s*)(?:steamCountry|gog_lc|EPIC_COUNTRY)=([A-Z]{2})(?![A-Za-z])""").find(cookies ?: "")?.groupValues?.get(1) ?: ""

        /** Steam store language that matches the app language, so pages and confirmations are readable. */
        fun steamLanguage(): String = com.rfc12.freegames.data.Lang.current().steam
        /**
         * Runs inside Epic's checkout iframe, which can be cross-origin (evaluateJavascript only reaches
         * the top frame). It presses the same buttons a user would (accept terms, add to library / place order)
         * and reports its state through the fgcBridge web-message listener. Never touches challenges.
         */
        val EPIC_FRAME_SCRIPT = """
(function(){
 if(window===window.top) return;
 var THANKS=/thanks for your order|it'?s all yours|gracias por tu (pedido|compra)|es todo tuyo|obrigado pel[oa] (seu pedido|compra)|(é|e) todo seu|merci pour (votre|ta) commande|tout est à (vous|toi)|ご注文ありがとう/i;
 var PROC=/your payment is (processing|being processed)|tu pago está en proceso|seu pagamento está (em processamento|sendo processado)|votre paiement est en cours|支払い.*処理中/i;
 var ORDER=/^(place order|realizar pedido|hacer pedido|finalizar pedido|fazer pedido|passer la commande|注文する|add to (my |your )?library|agregar a (la|mi|tu) biblioteca|añadir a (la|mi|tu) biblioteca|adicionar à (minha |sua )?biblioteca|ajouter à (la|ma|votre) bibliothèque|ライブラリに追加)$/i;
 var ACC=/^(i accept|i agree|acepto|aceptar|estoy de acuerdo|aceito|concordo|j'accepte|同意する)$/i;
 function vis(x){return x && (x.offsetParent!==null || getComputedStyle(x).position=='fixed');}
 function btns(){return [].slice.call(document.querySelectorAll('button,a[role="button"]')).filter(function(x){return !x.disabled && x.getAttribute('aria-disabled')!='true' && vis(x)});}
 function clk(x){x.dispatchEvent(new MouseEvent('mousedown',{bubbles:true}));x.dispatchEvent(new MouseEvent('mouseup',{bubbles:true}));x.click();}
 function send(t){ try{ if(window.fgcBridge) fgcBridge.postMessage(t); }catch(e){} }
 var EERR=/se ha producido un error al intentar procesar|an error (has )?occurred while (trying to )?process|ocorreu um erro ao (tentar )?processar|une erreur (s'est produite|est survenue) lors du traitement|リクエストの処理中にエラー/i;
 var last='', clicked=0, n=0, stopped=false;
 var timer=setInterval(function(){
  if(++n>200){clearInterval(timer);return;}
  if(!document.body) return;
  var T=document.body.innerText||'';
  var tok='WAIT';
  if(THANKS.test(T)) tok='DONE';
  else if(PROC.test(T)) tok='PROCESSING';
  else if(stopped || EERR.test(T)){ stopped=true; tok='CONFIRM'; }
  else if(/unavailable in your region|no disponible en tu región|indisponível na sua região|indisponible dans votre région/i.test(T)) tok='REGION';
  else if(document.querySelector('.payment-pin-code')) tok='PIN';
  else {
    var b=btns(), a=b.find(function(x){return ACC.test((x.innerText||'').trim())});
    if(a){ clk(a); tok='CLICKED'; }
    else {
      var po=b.find(function(x){return ORDER.test((x.innerText||'').trim()) && !x.querySelector('.payment-loading--loading')});
      // Safety net: never confirm an order that shows an amount to pay.
      var tot=null, re=/(?:^|[^a-z])total[^0-9]{0,20}([0-9][0-9.,]*)/ig, m; while((m=re.exec(T))) tot=m[1];
      if(po && tot && /[1-9]/.test(tot)) tok='PAID';
      else if(po && Date.now()-clicked>=8000){ clicked=Date.now(); clk(po); tok='CLICKED'; }
      else if(clicked) tok='ORDERED';
    }
  }
  if(tok!=last || tok=='CLICKED'){ last=tok; send(tok); }
 },1500);
})();
"""

        /** Epic checkout frames live on these origins. */
        val EPIC_ORIGINS = setOf("https://store.epicgames.com", "https://www.epicgames.com", "https://*.epicgames.com")

        const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        /** Epic: product page (checkout opens inside it). Others: the claim URL. */
        fun startUrl(g: FreeGame): String = when {
            g.store == Store.EPIC && "/p/" in g.pageUrl -> g.pageUrl
            g.store == Store.STEAM -> g.claimUrl.substringBefore('?') + "?l=" + steamLanguage()
            else -> g.claimUrl
        }

        /** Runs [body] (an IIFE) and turns any exception into "ERR:<message>" instead of a silent null. */
        fun guarded(body: String) = "(function(){try{return " + body.trim() + ";}catch(e){return 'ERR:'+(e&&e.message||e);}})()"

        fun scriptFor(store: Store, adult: Boolean = false, birthDate: String = "", game: FreeGame? = null) = guarded(scriptBody(store, adult, birthDate, game))

        private fun scriptBody(store: Store, adult: Boolean, birthDate: String, game: FreeGame?) = when (store) {
            Store.EPIC -> EPIC_SCRIPT.replaceFirst("(function(){", "(function(){var ADULT=$adult;var DOB='${birthDate.filter { it.isDigit() || it == '-' }}';" + VISIBLE_CHALLENGE)
            Store.STEAM -> STEAM_SCRIPT.replaceFirst("(function(){", "(function(){var BASE='${game?.baseId.orEmpty().filter { it.isDigit() }}';var BASEFREE=${game?.baseFree == true};")
            Store.GOG -> GOG_SCRIPT
        }

        val OWNED_SCRIPT = """
(function(){
 var u=location.href;
 if(u.indexOf('/id/login')>=0||u.indexOf('/login')>=0||u.indexOf('login.gog.com')>=0) return 'LOGIN';
 if(document.querySelector('.game_area_already_owned')) return 'OWNED';
 var texts=[].slice.call(document.querySelectorAll('button,a,[role="button"]')).map(function(x){return (x.innerText||'').trim()});
 if(texts.some(function(t){return /^(in library|en la biblioteca|na biblioteca|dans la bibliothèque|ライブラリにあり.*|owned|en propiedad|ver en la biblioteca|view in library|in your library|en tu biblioteca)$/i.test(t)})) return 'OWNED';
 var nav=document.querySelector('egs-navigation');
 if(nav && nav.getAttribute('isloggedin')==='false') return 'LOGIN';
 if(/store\.steampowered\.com/.test(u) && !((typeof g_AccountID!=='undefined') ? g_AccountID>0 : !!document.querySelector('#account_pulldown'))) return 'LOGIN';
 if(texts.some(function(t){return /^(get|obtener|conseguir|obter|obtenir|入手する|入手|add to account|añadir a la cuenta|agregar a la cuenta|adicionar à conta|ajouter au compte)$/i.test(t)})) return 'NOT_OWNED';
 if(texts.some(function(t){return /^(buy now|comprar( ahora| agora)?|acheter( maintenant)?|今すぐ購入|add to cart|añadir al (carro|carrito)|agregar al carrito|adicionar ao carrinho|ajouter au panier|カートに入れる)$/i.test(t)})) return 'PAID';
 return 'WAIT';
})()""".trimIndent()

        /**
         * Epic game page, read-only: "state¦final price¦discount¦image¦title". The price is the one the store shows
         * to this account, so it already is in its region's currency.
         */
        val BASE_SCRIPT = """
(function(){
 function vis(x){return x.offsetParent!==null;}
 var bs=[].slice.call(document.querySelectorAll('button,a[role="button"]')).filter(vis), st='WAIT', price='', off='';
 function has(re){return bs.find(function(x){return re.test((x.innerText||'').trim())});}
 if(has(/^(in library|en la biblioteca|na biblioteca|dans la bibliothèque|ライブラリにあり.*|owned|en propiedad)$/i)) st='OWNED';
 else if(has(/^(get|obtener|conseguir|obter|obtenir|入手する|入手)$/i)) st='FREE';
 else { var b=has(/^(buy now|comprar ahora|comprar agora|acheter( maintenant)?|今すぐ購入|pre-?purchase|reservar|precompra.*|pré-?(venda|achat|commander).*|予約購入)$/i);
  for(var e=b,k=0;e&&k<8&&!price;k++,e=e.parentElement){
   var l=(e.innerText||'').split('\n').map(function(x){return x.trim()}), p=l.filter(function(x){return x.length<24 && /\d/.test(x) && !/[*%]${'$'}/.test(x) && /^([^\d\s]{1,4}\s?\d[\d.,\s]*|\d[\d.,\s]*[^\d\s:]{1,4})${'$'}/.test(x)});
   if(p.length){ price=p[p.length-1]; var d=l.map(function(x){return /^-\s?(\d+)\s?%${'$'}/.exec(x)}).find(Boolean); off=d?d[1]:''; st='PAID'; }
  } }
 var og=document.querySelector('meta[property="og:image"]');
 return [st,price,off,og?og.content:'',document.title.split(' | ')[0]].join('¦');
})()""".trimIndent()

        data class BaseInfo(val state: String, val price: String, val discount: Int, val image: String, val title: String)

        fun parseBase(s: String): BaseInfo? = s.split('¦').takeIf { it.size == 5 }?.let { BaseInfo(it[0], it[1], it[2].toIntOrNull() ?: 0, it[3].takeIf { u -> u.startsWith("https://") }.orEmpty(), it[4].trim()) }

        /** Adds what the base game's page said to an add-on, for one country. */
        fun withBase(g: FreeGame, i: BaseInfo, country: String, now: Long): FreeGame = g.copy(
            baseFree = if (i.state == "OWNED") g.baseFree else i.state == "FREE",
            baseTitle = i.title.ifBlank { g.baseTitle.orEmpty() }, baseImage = i.image.ifBlank { null } ?: g.baseImage,
            basePrices = if (i.price.isBlank()) g.basePrices - country else g.basePrices + (country to i.price),
            baseDiscounts = if (i.discount == 0) g.baseDiscounts - country else g.baseDiscounts + (country to i.discount),
            baseReadAt = g.baseReadAt + (country to now),
        )

        val DIAG_SCRIPT = """
(function(){
 function lab(d){return [].slice.call(d.querySelectorAll('button,a[role="button"]')).filter(function(x){return x.offsetParent!==null}).slice(0,25).map(function(x){return (x.innerText||'').trim().slice(0,30)+(x.disabled?'(off)':'')}).filter(Boolean).join(' | ');}
 var o=['url: '+location.origin+location.pathname,'buttons: '+lab(document)];
 var c=document.querySelector('[data-testid="purchase-cta-button"]'); o.push('cta: '+(c?((c.innerText||'').trim()+(c.disabled?' (off)':'')):'none'));
 [].slice.call(document.querySelectorAll('[role="dialog"],[aria-modal="true"]')).slice(0,3).forEach(function(d){o.push('dialog: '+(d.innerText||'').trim().slice(0,140).replace(/\s+/g,' '));});
 [].slice.call(document.querySelectorAll('iframe')).slice(0,6).forEach(function(f){var r=f.getBoundingClientRect(),inner='';try{var d=f.contentDocument;if(d&&d.body)inner=' buttons: '+lab(d)+' text: '+(d.body.innerText||'').trim().slice(0,120).replace(/\s+/g,' ');}catch(e){inner=' (cross-origin)';}o.push('iframe '+(f.id||'')+' '+(f.src||'').split('?')[0]+' '+Math.round(r.width)+'x'+Math.round(r.height)+inner);});
 return o.join('\n');
})()""".trimIndent()

        /** Maps a sequence of script tokens to a final status. Pure, unit tested. */
        fun interpret(tokens: List<String>, timedOut: Boolean): Outcome {
            val last = tokens.lastOrNull() ?: return Outcome(ClaimStatus.FAILED, "no_page")
            return when {
                "DONEBASE" in tokens -> Outcome(ClaimStatus.CLAIMED, "with_base")
                "DONE" in tokens -> Outcome(ClaimStatus.CLAIMED)
                last == "NEEDBASE" -> Outcome(ClaimStatus.NEEDS_BASE, "needs_base")
                last == "PAID" -> Outcome(ClaimStatus.FAILED, "not_free")
                last == "OWNED" -> Outcome(if ("CLICKED" in tokens) ClaimStatus.CLAIMED else ClaimStatus.ALREADY_OWNED)
                last == "LOGIN" -> Outcome(ClaimStatus.NEEDS_LOGIN)
                last == "CAPTCHA" -> Outcome(ClaimStatus.NEEDS_USER, "captcha")
                last == "AGE" -> Outcome(ClaimStatus.NEEDS_USER, "age")
                last == "PIN" -> Outcome(ClaimStatus.NEEDS_USER, "pin")
                last == "CONFIRM" -> Outcome(ClaimStatus.NEEDS_USER, "confirm")
                last == "NONE" -> Outcome(ClaimStatus.FAILED, "no_giveaway")
                timedOut && "CLICKED" in tokens -> Outcome(ClaimStatus.NEEDS_USER, "unconfirmed")
                else -> Outcome(ClaimStatus.FAILED, "timeout")
            }
        }
    }

    /** Loads [url] and resolves when the main frame finishes (or after [timeoutMs]). Returns the final URL. */
    private suspend fun load(web: WebView, url: String, timeoutMs: Long = 30_000): String? = withContext(Dispatchers.Main) {
        val done = CompletableDeferred<String>()
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, u: String, favicon: Bitmap?) {}
            override fun onPageFinished(view: WebView, u: String) { if (!done.isCompleted) done.complete(u) }
        }
        web.loadUrl(url)
        withTimeoutOrNull(timeoutMs) { done.await() }
    }

    private suspend fun eval(web: WebView, script: String): String = withContext(Dispatchers.Main) {
        val r = CompletableDeferred<String>()
        web.evaluateJavascript(script) { v -> r.complete(if (v == null || v == "null") "" else v.trim('"')) }
        withTimeoutOrNull(10_000) { r.await() } ?: ""
    }

    /**
     * Claims one game. [onProgress] receives the latest token for UI feedback.
     * When [interactive] the caller shows the WebView so the user can solve challenges.
     */
    /**
     * [interactive]: the page is on screen, so when a visible challenge or sign-in appears the
     * engine keeps waiting (up to [userWaitMs]) for the user to complete it, then continues alone.
     */
    suspend fun claim(web: WebView, game: FreeGame, timeoutMs: Long = 75_000, reload: Boolean = true, interactive: Boolean = false, userWaitMs: Long = 240_000, adult: Boolean = false, birthDate: String = "", profile: String = Account.DEFAULT_PROFILE, onProgress: (String) -> Unit = {}): Outcome {
        if (reload) {
            withContext(Dispatchers.Main) {
                web.settings.userAgentString = null
                // Same cookie Epic stores after an adult answers its age check; only for users whose saved birth date is 18+.
                if (game.store == Store.STEAM) {
                    cookies(profile).setCookie("https://store.steampowered.com", "Steam_Language=${steamLanguage()}; Path=/; Max-Age=31536000")
                    // The answer Steam stores after its age check, with the user's own birth date (18+ only).
                    val born = runCatching { java.time.LocalDate.parse(birthDate).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond() }.getOrNull()
                    if (adult && born != null) {
                        cookies(profile).setCookie("https://store.steampowered.com", "birthtime=$born; Path=/; Max-Age=31536000")
                        cookies(profile).setCookie("https://store.steampowered.com", "wants_mature_content=1; Path=/; Max-Age=31536000")
                    }
                    cookies(profile).flush()
                }
                if (game.store == Store.EPIC && adult) {
                    cookies(profile).setCookie("https://store.epicgames.com", "HasAcceptedAgeGates=USK:9007199254740991,general:18,EPIC SUGGESTED RATING:18; Path=/; Max-Age=31536000")
                    cookies(profile).flush()
                }
            }
            onProgress("LOAD")
            load(web, startUrl(game)) // heavy pages may keep loading; polling decides the outcome
        }
        val tokens = mutableListOf<String>()
        val script = scriptFor(game.store, adult, birthDate, game)
        val frame = if (game.store == Store.EPIC) withContext(Dispatchers.Main) { FrameBridge.attach(web) } else null
        try {
        return claimLoop(web, game, timeoutMs, interactive, userWaitMs, script, tokens, frame, profile, onProgress)
        } finally { if (frame != null) withContext(Dispatchers.Main) { frame.detach() } }
    }

    private suspend fun claimLoop(web: WebView, game: FreeGame, timeoutMs: Long, interactive: Boolean, userWaitMs: Long, script: String, tokens: MutableList<String>, frame: FrameBridge?, profile: String, onProgress: (String) -> Unit): Outcome {
        var lastActive = System.currentTimeMillis(); var usedFallback = false; var lastError = ""
        var lastClick = 0L; var verified = false; var renewed = false
        val start = System.currentTimeMillis()
        var clicks = 0
        var deadline = start + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            delay(if (game.store == Store.STEAM) 700 else 1000)
            var tok = eval(web, script).ifBlank { "WAIT" }.let { if (it.startsWith("ERR:")) { lastError = it; "WAIT" } else it }
            // The checkout frame reports by itself (it may be cross-origin).
            frame?.take()?.let { ft -> if (tok == "WAIT" || tok == "CLICKED" || ft == "DONE") tok = if (ft == "ORDERED") "PROCESSING" else ft }
            if (tok == "LOGIN" && !renewed) {
                renewed = true; onProgress("LOAD")
                if (restoreSession(web, game.store, profile)) { deadline = maxOf(deadline, System.currentTimeMillis() + timeoutMs); load(web, startUrl(game)); continue }
                load(web, startUrl(game))
            }
            tokens += tok; onProgress(if (lastError.isNotEmpty() && tok == "WAIT") lastError else tok)
            when (tok) {
                "REGION" -> return Outcome(ClaimStatus.FAILED, "region")
                "CAPTCHA", "LOGIN", "AGE", "PIN", "CONFIRM" -> if (interactive) { deadline = maxOf(deadline, System.currentTimeMillis() + userWaitMs); continue } else return interpret(tokens, false)
                "DONE", "DONEBASE", "OWNED", "NONE", "NEEDBASE", "PAID" -> return interpret(tokens, false)
                "CLICKED" -> { clicks++; lastClick = System.currentTimeMillis(); lastActive = lastClick; if (clicks > 12) break }
                // Epic "Your payment is processing": never click again, just give it time.
                "PROCESSING" -> { lastActive = System.currentTimeMillis(); deadline = maxOf(deadline, System.currentTimeMillis() + 45_000) }
                "UNCONFIRMED", "OFFPAGE" -> if (!verified) { verified = true; onProgress("VERIFY"); load(web, startUrl(game)) } else return Outcome(ClaimStatus.NEEDS_USER, "unconfirmed")
                "VERIFY", "ADDING", "BASE" -> { if (lastClick == 0L) lastClick = System.currentTimeMillis(); lastActive = System.currentTimeMillis() }
                "WAIT" -> if (game.store != Store.EPIC && lastClick > 0 && "ADDING" !in tokens.takeLast(3) && "VERIFY" !in tokens.takeLast(3) && !verified && System.currentTimeMillis() - lastClick > 8_000) {
                    // Steam/GOG may not show a confirmation: reload the page, which shows "in library" when it worked.
                    verified = true; onProgress("VERIFY"); load(web, startUrl(game))
                } else if (game.store == Store.EPIC && !usedFallback && System.currentTimeMillis() - lastActive > 25_000 ) {
                    // Checkout never appeared: reload the product page once (the bare /purchase page fails in the new store).
                    usedFallback = true; lastActive = System.currentTimeMillis(); onProgress("FALLBACK")
                    load(web, startUrl(game))
                }
            }
        }
        return interpret(tokens, true).let { if (lastError.isNotEmpty() && it.status == ClaimStatus.FAILED) it.copy(detail = lastError.take(120)) else it }
    }

    /**
     * [claim] plus the add-on rule: when Epic asks for a base game that is not in the library and that game is
     * free right now, adds it first and then claims the add-on. Steam does the same inside its own script.
     */
    suspend fun claimWithBase(web: WebView, game: FreeGame, interactive: Boolean = false, adult: Boolean = false, birthDate: String = "", profile: String = Account.DEFAULT_PROFILE, reload: Boolean = true, onProgress: (String) -> Unit = {}): Outcome {
        suspend fun run(g: FreeGame, load: Boolean = true) = claim(web, g, reload = load, interactive = interactive, adult = adult, birthDate = birthDate, profile = profile, onProgress = onProgress)
        val first = run(game, reload)
        val baseUrl = game.baseUrl
        if (first.status != ClaimStatus.NEEDS_BASE || game.store != Store.EPIC || baseUrl == null) return first
        onProgress("BASE")
        val base = game.copy(key = "EPIC:base:${game.baseId}", title = game.baseTitle ?: game.title, pageUrl = baseUrl, claimUrl = baseUrl, isDlc = false, baseId = null, baseUrl = null)
        if (checkOwned(web, base) != "NOT_OWNED") return first // paid, or not readable: nothing to add
        val added = run(base)
        if (added.status == ClaimStatus.NEEDS_USER) return added
        if (added.status != ClaimStatus.CLAIMED && added.status != ClaimStatus.ALREADY_OWNED) return first
        val second = run(game)
        return if (second.status == ClaimStatus.CLAIMED) second.copy(detail = "with_base") else second
    }

    /** Opens the page of an add-on's base game with this account's session and reads its state and price. */
    suspend fun readBase(web: WebView, game: FreeGame): BaseInfo? {
        load(web, game.baseUrl ?: return null)
        repeat(12) {
            delay(1200)
            val i = parseBase(eval(web, BASE_SCRIPT).replace("\\/", "/"))
            if (i != null && i.state != "WAIT") return i
        }
        return null
    }

    /** Whole Steam library in one request: which of [games] the account already owns. Null when it could not be read. */
    suspend fun steamOwned(web: WebView, games: List<FreeGame>): Set<String>? {
        load(web, Store.STEAM.accountUrl) ?: return null
        val ids = games.map { it.key.removePrefix("STEAM:") }.filter { it.startsWith("app:") || it.startsWith("sub:") }
        eval(web, "(function(){window.__fgcOwn='';var ids='${ids.joinToString(",")}'.split(',');" +
            "fetch('/dynamicstore/userdata/?t='+Date.now(),{credentials:'include'}).then(function(r){return r.json();}).then(function(u){" +
            "var a=u.rgOwnedApps||[],p=u.rgOwnedPackages||[];window.__fgcOwn=(a.length+p.length)?'OK|'+ids.filter(function(i){var k=i.split(':');return (k[0]=='app'?a:p).indexOf(+k[1])>=0;}).join(','):'EMPTY';" +
            "}).catch(function(){window.__fgcOwn='EMPTY';});return 'x';})()")
        repeat(20) {
            delay(400)
            val r = eval(web, "window.__fgcOwn||''")
            if (r == "EMPTY") return null
            if (r.startsWith("OK|")) return r.removePrefix("OK|").split(",").filter { it.isNotBlank() }.map { "STEAM:$it" }.toSet()
        }
        return null
    }

    /**
     * Read-only library check: opens the game page with this account's session and reads whether the
     * store shows it as owned. Never clicks anything. Returns OWNED, NOT_OWNED, LOGIN or UNKNOWN.
     */
    suspend fun checkOwned(web: WebView, game: FreeGame, timeoutMs: Long = 25_000): String {
        withContext(Dispatchers.Main) { web.settings.userAgentString = null }
        load(web, if (game.store == Store.GOG) game.pageUrl else startUrl(game))
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            delay(1500)
            when (val t = eval(web, guarded(OWNED_SCRIPT))) { "OWNED", "NOT_OWNED", "PAID", "LOGIN" -> return t }
        }
        return "UNKNOWN"
    }

    /** Short, shareable page report (button labels, dialogs, frames) for debugging a stuck claim. No passwords or cookies. */
    suspend fun diagnose(web: WebView, store: Store = Store.EPIC): String = eval(web, guarded(DIAG_SCRIPT)).replace("\\n", "\n").replace("\\\"", "\"")

    /**
     * A store's short-lived pass can expire while the sign-in itself is still valid. This asks the store to renew it,
     * the same way its own site does, so the user is not signed out by mistake. False when there is nothing to renew.
     */
    suspend fun restoreSession(web: WebView, store: Store, profile: String): Boolean {
        when (store) {
            Store.STEAM -> {
                val has = withContext(Dispatchers.Main) { cookies(profile).getCookie("https://login.steampowered.com")?.contains("steamRefresh_steam") == true }
                if (!has) return false
                load(web, "https://login.steampowered.com/jwt/refresh?redir=https%3A%2F%2Fstore.steampowered.com%2Faccount%2F")
            }
            Store.EPIC -> load(web, "https://www.epicgames.com/id/login?redirectUrl=https%3A%2F%2Fwww.epicgames.com%2Faccount%2Fpersonal")
            Store.GOG -> return false
        }
        repeat(8) {
            delay(1000)
            val u = withContext(Dispatchers.Main) { web.url }.orEmpty()
            if (u.startsWith("https://") && Uri.parse(u).host == Uri.parse(store.accountUrl).host && !store.isLoginUrl(u)) { withContext(Dispatchers.Main) { cookies(profile).flush() }; return true }
        }
        return false
    }

    /** True when the page on screen already belongs to a signed-in user (used to finish the sign-in by itself). */
    suspend fun looksSignedIn(web: WebView, store: Store): Boolean {
        val u = withContext(Dispatchers.Main) { web.url }.orEmpty()
        return when (store) {
            Store.EPIC -> Regex("https://(www|store)\\.epicgames\\.com/(?!id/).*").matches(u)
            Store.STEAM -> u.startsWith("https://store.steampowered.com/") && "/login" !in u && eval(web, "(function(){return (typeof g_AccountID!=='undefined'&&g_AccountID>0)||!!document.querySelector('#account_pulldown')?'1':'0'})()") == "1"
            Store.GOG -> {
                if (!u.startsWith("https://www.gog.com/")) return false
                eval(web, "(function(){if(!window.__fgcAsk){window.__fgcAsk=1;fetch('/userData.json',{credentials:'include'}).then(function(r){return r.json()}).then(function(d){window.__fgcIn=d&&d.isLoggedIn?'1':'0';window.__fgcAsk=0}).catch(function(){window.__fgcAsk=0})}return window.__fgcIn||'0'})()") == "1"
            }
        }
    }

    /** Opens the store account page: a redirect to sign-in means there is no session. */
    suspend fun checkAccount(web: WebView, account: Account): Account {
        val store = account.store
        val finalUrl = load(web, store.accountUrl) ?: return account // no answer (offline): keep what we knew
        delay(2500)
        val current = withContext(Dispatchers.Main) { web.url } ?: finalUrl
        val connected = !store.isLoginUrl(current) || restoreSession(web, store, account.profile)
        if (connected) withContext(Dispatchers.Main) { cookies(account.profile).flush() }
        val name = if (connected) eval(web, NAME_SCRIPT).replace("\\n", " ").take(40) else ""
        val avatar = if (connected) eval(web, guarded(AVATAR_SCRIPT)).replace("\\/", "/").takeIf { it.startsWith("https://") } ?: "" else ""
        val country = if (!connected) "" else eval(web, guarded(COUNTRY_SCRIPT)).takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }
            ?: withContext(Dispatchers.Main) { countryFromCookies(cookies(account.profile).getCookie(store.home)) }
        return account.copy(connected = connected, displayName = if (connected) name.ifBlank { account.displayName } else account.displayName,
            country = if (account.countryManual) account.country else country.ifBlank { account.country },
            avatarUrl = avatar.ifBlank { account.avatarUrl }, checkedAt = System.currentTimeMillis())
    }

    /** Removes the cookies of one store in one profile. */
    fun signOut(store: Store, profile: String = Account.DEFAULT_PROFILE) {
        val cm = cookies(profile)
        val domains = when (store) {
            Store.EPIC -> listOf("https://www.epicgames.com", "https://store.epicgames.com", "https://epicgames.com")
            Store.STEAM -> listOf("https://store.steampowered.com", "https://steamcommunity.com", "https://login.steampowered.com", "https://help.steampowered.com")
            Store.GOG -> listOf("https://www.gog.com", "https://login.gog.com", "https://gog.com")
        }
        domains.forEach { d ->
            cm.getCookie(d)?.split(";")?.map { it.substringBefore("=").trim() }?.filter { it.isNotBlank() }?.forEach { name ->
                cm.setCookie(d, "$name=; Max-Age=0; Path=/")
                cm.setCookie(d, "$name=; Max-Age=0; Path=/; Domain=${d.removePrefix("https://").removePrefix("www.")}")
            }
        }
        cm.flush()
    }
}


/** Bridge for the checkout iframe script: injected at document start in every Epic frame of one claim WebView. */
class FrameBridge private constructor(private val web: WebView, private val handler: ScriptHandler) {
    @Volatile private var pending: String? = null

    /** Latest meaningful state reported by the checkout frame, consumed once. */
    fun take(): String? { val p = pending; pending = null; return p }

    fun detach() {
        runCatching { handler.remove() }
        runCatching { WebViewCompat.removeWebMessageListener(web, NAME) }
    }

    companion object {
        private const val NAME = "fgcBridge"

        fun supported() = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)

        /** Must run on the main thread, before the page loads the checkout frame. */
        fun attach(web: WebView): FrameBridge? {
            if (!supported()) return null
            runCatching { WebViewCompat.removeWebMessageListener(web, NAME) }
            var bridge: FrameBridge? = null
            WebViewCompat.addWebMessageListener(web, NAME, ClaimEngine.EPIC_ORIGINS) { _: WebView, msg: WebMessageCompat, _: Uri, _: Boolean, _: JavaScriptReplyProxy ->
                val t = msg.data ?: return@addWebMessageListener
                if (t != "WAIT") bridge?.pending = t
            }
            val h = WebViewCompat.addDocumentStartJavaScript(web, ClaimEngine.EPIC_FRAME_SCRIPT, ClaimEngine.EPIC_ORIGINS)
            bridge = FrameBridge(web, h)
            return bridge
        }
    }
}
