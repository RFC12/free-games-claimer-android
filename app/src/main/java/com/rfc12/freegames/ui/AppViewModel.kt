package com.rfc12.freegames.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
    val syncing = MutableStateFlow(false)
    private var autoSynced = false
    /** True once the saved state has been read (before that the defaults would look like missing settings). */
    val loaded = MutableStateFlow(false)
    var setupSnoozed by mutableStateOf(false)
    private var lastUpdateCheck = 0L

    /**
     * Runs every minute while the app is on screen, and at once when it comes back: keeps region, sessions, games and
     * version up to date and starts the automatic claim, so nothing has to be pressed.
     */
    suspend fun tick() {
        val now = System.currentTimeMillis()
        val s = repo.current()
        if (s.settings.checkUpdates && now - lastUpdateCheck > 10 * 60_000L) { lastUpdateCheck = now; viewModelScope.launch { com.rfc12.freegames.data.AppUpdater.autoUpdate(getApplication()) } }
        val stale = now - s.lastCheck > 10 * 60_000L || s.lastErrors.isNotEmpty() || s.games.any { g -> (g.endsAt ?: Long.MAX_VALUE) < now || (g.kind == com.rfc12.freegames.model.GameKind.UPCOMING && (g.startsAt ?: Long.MAX_VALUE) < now) }
        if (stale) {
            com.rfc12.freegames.work.Library.updateRegion(repo, getApplication())
            refresh().join()
        }
        if (com.rfc12.freegames.work.ClaimLock.live.value == null && !com.rfc12.freegames.work.ClaimLock.screenActive) {
            if (s.accountList.any { !it.connected }) runCatching { com.rfc12.freegames.work.Library.reconnect(repo, com.rfc12.freegames.claim.ClaimEngine(getApplication())) }
            claimIfNeeded()
        }
    }

    suspend fun claimIfNeeded() {
        val s = repo.current()
        if (s.settings.autoClaim && Repo.pending(s, onlyAuto = true).isNotEmpty()) Scheduler.claimNow(getApplication())
    }

    /** A sign-in just finished: show its games, see what it owns and claim the rest. */
    fun signedIn(a: Account) = viewModelScope.launch {
        repo.setAccount(a)
        refresh().join()
        syncLibraries().join()
        claimIfNeeded()
    }

    /** Updates accounts (country, picture) and marks what each one already owns. Read-only, hidden WebViews. */
    fun syncLibraries(auto: Boolean = false) = viewModelScope.launch {
        if (syncing.value || (auto && autoSynced)) return@launch
        autoSynced = true
        syncing.value = true
        try {
            val engine = com.rfc12.freegames.claim.ClaimEngine(getApplication())
            if (com.rfc12.freegames.work.Library.completeAccounts(repo, engine, everyMs = if (auto) 6 * 3_600_000L else 0)) refresh().join()
            com.rfc12.freegames.work.Library.sync(repo, engine)
        } finally { syncing.value = false }
    }

    val update = MutableStateFlow<UpdateResult?>(null)
    private var autoUpdateChecked = false

    /** Foreground refresh: same public sources as the background job. */
    init { viewModelScope.launch { if (com.rfc12.freegames.work.ClaimLock.live.value == null) repo.update { Repo.clearStale(it) }; loaded.value = true } }

    fun refresh() = viewModelScope.launch {
        if (refreshing.value) return@launch
        refreshing.value = true
        val res = Sources.fetchAll(Repo.countries(repo.current()))
        val now = repo.update { st ->
            val kept = st.games.filter { it.store in res.failedStores }
            st.copy(games = Sources.keepBase(res.games, st.games) + kept, lastCheck = System.currentTimeMillis(), lastErrors = res.failedStores, seen = st.seen + res.games.filter { it.kind == com.rfc12.freegames.model.GameKind.FREE_TO_KEEP }.map { it.key })
        }
        Scheduler.atNextGiveaway(getApplication(), now)
        refreshing.value = false
    }

    fun settings(f: (Settings) -> Settings) = viewModelScope.launch {
        val s = repo.update { it.copy(settings = f(it.settings)) }.settings
        Scheduler.apply(getApplication(), s)
    }

    fun setAccount(a: Account) = viewModelScope.launch { repo.setAccount(a) }
    fun editAccount(id: String, f: (Account) -> Account) = viewModelScope.launch { repo.editAccount(id, f) }

    /** Country chosen by hand for one account ("" goes back to the detected one). */
    fun setCountry(a: Account, country: String) = viewModelScope.launch {
        repo.editAccount(a.id) { it.copy(country = country, countryManual = country.isNotBlank(), checkedAt = if (country.isBlank()) 0 else it.checkedAt) }
        refresh()
    }

    fun autoRegion() = viewModelScope.launch {
        repo.update { it.copy(settings = it.settings.copy(countryAuto = true)) }
        com.rfc12.freegames.work.Library.updateRegion(repo, getApplication())
        refresh()
    }

    /** Changes the app language everywhere: screens, store pages, game list and notifications. */
    fun setLanguage(code: String) = viewModelScope.launch {
        com.rfc12.freegames.data.Lang.code = code
        repo.update { it.copy(settings = it.settings.copy(language = code)) }
        androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags(code))
        refresh()
    }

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

    fun clearStale() = viewModelScope.launch { repo.update { Repo.clearStale(it) } }

    fun wipe() = viewModelScope.launch { repo.clearAll(); Scheduler.apply(getApplication(), repo.current().settings) }

    fun storeEnabled(s: Store, on: Boolean) = settings { it.copy(enabledStores = if (on) it.enabledStores + s else it.enabledStores - s) }
}
