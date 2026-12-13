package com.rfc12.freegames.claim

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.rfc12.freegames.model.Account
import androidx.webkit.ProfileStore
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
    fun newWebView(profile: String): WebView = WebView(context).apply { configure(this, profile) }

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
        val EPIC_SCRIPT = """
(function(){
 var t=document.body?document.body.innerText:'';
 if(location.href.indexOf('/id/login')>=0) return 'LOGIN';
 if(/thanks for your order|gracias por tu pedido|obrigado pelo seu pedido|merci pour votre commande|ご注文ありがとう/i.test(t)) return 'DONE';
 if(/already own|ya (lo )?tienes|ya posees|você já possui|vous possédez déjà|所有済み|in library|en la biblioteca/i.test(t)) return 'OWNED';
 var bs=[].slice.call(document.querySelectorAll('button'));
 var b=bs.find(function(x){return !x.disabled && /place order|realizar pedido|hacer pedido|finalizar pedido|fazer pedido|passer la commande|注文する/i.test(x.innerText)});
 if(b){b.click();return 'CLICKED';}
 var a=bs.find(function(x){return !x.disabled && /^(i agree|acepto|aceptar|concordo|j'accepte|同意する)$/i.test(x.innerText.trim())});
 if(a){a.click();return 'CLICKED';}
 if(visibleChallenge()) return 'CAPTCHA';
 return 'WAIT';
})()""".trimIndent()

        /**
         * True only when a captcha CHALLENGE is visible on screen. Stores load an invisible
         * captcha on every checkout that usually passes on its own; that must not stop the flow.
         */
        private val VISIBLE_CHALLENGE = """
function visibleChallenge(){
 var fs=[].slice.call(document.querySelectorAll('iframe'));
 for(var i=0;i<fs.length;i++){
  var f=fs[i], s=((f.src||'')+' '+(f.title||'')).toLowerCase();
  if(s.indexOf('captcha')<0) continue;
  var r=f.getBoundingClientRect(), cs=getComputedStyle(f);
  if(r.width>=150 && r.height>=150 && cs.visibility!='hidden' && cs.display!='none' && parseFloat(cs.opacity||'1')>0.1) return true;
 }
 return false;
}"""

        val STEAM_SCRIPT = """
(function(){
 var t=document.body?document.body.innerText:'';
 if(location.href.indexOf('/login')>=0) return 'LOGIN';
 if(document.querySelector('#agecheck_form,.agegate_birthday_selector,#app_agegate')) return 'AGE';
 if(/has been added to your account|ha sido añadido a tu cuenta|se ha añadido a tu cuenta|foi adicionado à sua conta|a été ajouté à votre compte|アカウントに追加されました/i.test(t)) return 'DONE';
 if(document.querySelector('.game_area_already_owned')) return 'OWNED';
 var logged=!!document.querySelector('#account_pulldown');
 var as=[].slice.call(document.querySelectorAll('a,button'));
 var b=as.find(function(a){var s=(a.getAttribute('href')||'')+(a.getAttribute('onclick')||'');return /AddFreeLicense|addfreelicense/i.test(s)});
 if(b){ if(!logged) return 'LOGIN'; b.click(); return 'CLICKED'; }
 if(!logged) return 'LOGIN';
 return 'WAIT';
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
 var s=document.querySelector('#account_pulldown'); if(s) return s.innerText.trim();
 var g=document.querySelector('[hook-test="menuUsername"],.menu-username,.menu-header__username'); if(g) return g.innerText.trim();
 var e=document.querySelector('[data-testid="display-name"],#displayName,input[name="displayName"]'); if(e) return (e.value||e.innerText||'').trim();
 return '';
})()""".trimIndent()

        fun scriptFor(store: Store) = when (store) {
            Store.EPIC -> EPIC_SCRIPT.replaceFirst("(function(){", "(function(){" + VISIBLE_CHALLENGE)
            Store.STEAM -> STEAM_SCRIPT
            Store.GOG -> GOG_SCRIPT
        }

        /** Maps a sequence of script tokens to a final status. Pure, unit tested. */
        fun interpret(tokens: List<String>, timedOut: Boolean): Outcome {
            val last = tokens.lastOrNull() ?: return Outcome(ClaimStatus.FAILED, "no_page")
            return when {
                "DONE" in tokens -> Outcome(ClaimStatus.CLAIMED)
                last == "OWNED" -> Outcome(if ("CLICKED" in tokens) ClaimStatus.CLAIMED else ClaimStatus.ALREADY_OWNED)
                last == "LOGIN" -> Outcome(ClaimStatus.NEEDS_LOGIN)
                last == "CAPTCHA" -> Outcome(ClaimStatus.NEEDS_USER, "captcha")
                last == "AGE" -> Outcome(ClaimStatus.NEEDS_USER, "age")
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
        web.evaluateJavascript(script) { v -> r.complete(v?.trim('"') ?: "") }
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
    suspend fun claim(web: WebView, game: FreeGame, timeoutMs: Long = 75_000, reload: Boolean = true, interactive: Boolean = false, userWaitMs: Long = 240_000, onProgress: (String) -> Unit = {}): Outcome {
        if (reload) load(web, game.claimUrl) ?: return Outcome(ClaimStatus.FAILED, "load")
        val tokens = mutableListOf<String>()
        val script = scriptFor(game.store)
        val start = System.currentTimeMillis()
        var clicks = 0
        var deadline = start + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            delay(1800)
            val tok = eval(web, script).ifBlank { "WAIT" }
            tokens += tok; onProgress(tok)
            when (tok) {
                "CAPTCHA", "LOGIN", "AGE" -> if (interactive) { deadline = maxOf(deadline, System.currentTimeMillis() + userWaitMs); continue } else return interpret(tokens, false)
                "DONE", "OWNED", "NONE" -> return interpret(tokens, false)
                "CLICKED" -> { clicks++; if (clicks > 6) break }
            }
        }
        return interpret(tokens, true)
    }

    /** Opens the store account page: a redirect to sign-in means there is no session. */
    suspend fun checkAccount(web: WebView, account: Account): Account {
        val store = account.store
        val finalUrl = load(web, store.accountUrl)
        delay(2500)
        val current = withContext(Dispatchers.Main) { web.url } ?: finalUrl ?: ""
        val connected = finalUrl != null && !store.isLoginUrl(current)
        val name = if (connected) eval(web, NAME_SCRIPT).replace("\\n", " ").take(40) else ""
        return account.copy(connected = connected, displayName = if (connected) name.ifBlank { account.displayName } else account.displayName, checkedAt = System.currentTimeMillis())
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
