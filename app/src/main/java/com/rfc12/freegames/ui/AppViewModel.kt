package com.rfc12.freegames.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rfc12.freegames.BuildConfig
import com.rfc12.freegames.data.Repo
import com.rfc12.freegames.data.Settings
import com.rfc12.freegames.data.State
import com.rfc12.freegames.data.UpdateChecker
import com.rfc12.freegames.data.UpdateResult
import com.rfc12.freegames.model.Account
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.FreeGame
import com.rfc12.freegames.model.Store
import com.rfc12.freegames.sources.Sources
import com.rfc12.freegames.work.Scheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val repo = Repo.get(app)
    val state: StateFlow<State> = repo.state.stateIn(viewModelScope, SharingStarted.Eagerly, State())
    val refreshing = MutableStateFlow(false)
    val update = MutableStateFlow<UpdateResult?>(null)
    private var autoUpdateChecked = false

    /** Foreground refresh: same public sources as the background job. */
    fun refresh() = viewModelScope.launch {
        if (refreshing.value) return@launch
        refreshing.value = true
        val s = repo.current().settings
        val res = Sources.fetchAll(s.country, s.enabledStores)
        repo.update { st ->
            val kept = st.games.filter { it.store in res.failedStores }
            st.copy(games = res.games + kept, lastCheck = System.currentTimeMillis(), lastErrors = res.failedStores, seen = st.seen + res.games.map { it.key })
        }
        refreshing.value = false
    }

    fun settings(f: (Settings) -> Settings) = viewModelScope.launch {
        val s = repo.update { it.copy(settings = f(it.settings)) }.settings
        Scheduler.apply(getApplication(), s)
    }

    fun setAccount(a: Account) = viewModelScope.launch { repo.setAccount(a) }
    fun removeAccount(a: Account) = viewModelScope.launch {
        com.rfc12.freegames.claim.ClaimEngine(getApplication()).signOut(a.store, a.profile)
        repo.removeAccount(a.id)
    }

    /** New account with its own isolated browser profile (or the default one if unsupported). */
    fun newAccount(store: Store): Account {
        val id = store.name.lowercase() + "-" + java.util.UUID.randomUUID().toString().take(8)
        val multi = com.rfc12.freegames.claim.ClaimEngine.multiAccountSupported()
        return Account(store = store, id = id, profile = if (multi) "acc_$id" else Account.DEFAULT_PROFILE)
    }
    fun clearHistory() = viewModelScope.launch { repo.update { it.copy(history = emptyList()) } }

    fun checkForUpdates(manual: Boolean) = viewModelScope.launch {
        val s = repo.current().settings
        if (!manual && (!s.checkUpdates || autoUpdateChecked)) return@launch
        autoUpdateChecked = true
        val r = UpdateChecker.check(BuildConfig.VERSION_NAME)
        if (!manual && (r !is UpdateResult.Available || r.info.version == s.skippedVersion)) return@launch
        update.value = r
    }

    fun skipVersion(v: String) { settings { it.copy(skippedVersion = v) }; update.value = null }

    fun wipe() = viewModelScope.launch { repo.clearAll(); Scheduler.apply(getApplication(), repo.current().settings) }

    fun storeEnabled(s: Store, on: Boolean) = settings { it.copy(enabledStores = if (on) it.enabledStores + s else it.enabledStores - s) }
}
