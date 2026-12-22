package com.rfc12.freegames.work

import com.rfc12.freegames.claim.ClaimEngine
import com.rfc12.freegames.data.Repo
import com.rfc12.freegames.model.Account
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.FreeGame
import com.rfc12.freegames.model.Store
import com.rfc12.freegames.model.recordKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Read-only account and library checks, shared by the app and the background job. */
object Library {
    private suspend fun <T> withWeb(engine: ClaimEngine, a: Account, block: suspend (android.webkit.WebView) -> T): T {
        val web = withContext(Dispatchers.Main) { engine.newWebView(a.profile) }
        try { return block(web) } finally { withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) { web.destroy() } }
    }

    /** Reads country and picture of accounts that still lack a country. Returns true when a country was found. */
    suspend fun completeAccounts(repo: Repo, engine: ClaimEngine, everyMs: Long = 12 * 3_600_000L): Boolean {
        var changed = false
        val now = System.currentTimeMillis()
        for (a in repo.current().accountList.filter { it.connected && it.country.isBlank() && now - it.checkedAt > everyMs }) {
            val r = withWeb(engine, a) { engine.checkAccount(it, a) }
            repo.editAccount(a.id) { it.copy(connected = r.connected, displayName = r.displayName, avatarUrl = r.avatarUrl, checkedAt = r.checkedAt, country = if (it.countryManual) it.country else r.country) }
            if (r.country.isNotBlank()) changed = true
        }
        return changed
    }

    /** Marks as claimed what each account already owns. Steam answers with the whole library in one request. */
    suspend fun sync(repo: Repo, engine: ClaimEngine) {
        val s = repo.current()
        for (a in s.accountList.filter { it.connected }) {
            val mine = Repo.pendingGames(s).filter { it.store == a.store && it.availableIn(Repo.countryOf(s, a)) }
            if (mine.isEmpty()) continue
            withWeb(engine, a) { web ->
                val quick = if (a.store == Store.STEAM) engine.steamOwned(web, mine) else null
                for (g in mine) {
                    val state = if (quick != null && !g.key.startsWith("STEAM:bundle:")) (if (g.key in quick) "OWNED" else "NOT_OWNED") else engine.checkOwned(web, g)
                    if (!apply(repo, a, g, state)) break
                }
            }
        }
    }

    private suspend fun apply(repo: Repo, a: Account, g: FreeGame, state: String): Boolean {
        val done = Repo.isDone(repo.current(), a, g)
        when (state) {
            "OWNED" -> if (!done) repo.record(a, g, ClaimStatus.CLAIMED, "library")
            "NOT_OWNED", "PAID" -> if (done) repo.update { st -> st.copy(records = st.records - recordKey(a.id, g.key)) }
            "LOGIN" -> { repo.editAccount(a.id) { it.copy(connected = false) }; return false }
        }
        return true
    }
}
