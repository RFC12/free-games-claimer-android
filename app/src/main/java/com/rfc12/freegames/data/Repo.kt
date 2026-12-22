package com.rfc12.freegames.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rfc12.freegames.model.Account
import com.rfc12.freegames.model.ClaimRecord
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.FreeGame
import com.rfc12.freegames.model.Store
import com.rfc12.freegames.model.recordKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

private val Context.store: DataStore<Preferences> by preferencesDataStore("fgc")
val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Serializable
data class Settings(
    val enabledStores: Set<Store> = Store.entries.toSet(),
    val autoCheck: Boolean = true,
    val intervalHours: Int = 12,
    val wifiOnly: Boolean = false,
    val autoClaim: Boolean = true,
    val notify: Boolean = true,
    val includeDlc: Boolean = true,
    /** User confirmed being an adult: content-rating notices are continued automatically. */
    val adultConfirmed: Boolean = false,
    /** User's own date of birth (yyyy-mm-dd), stored only on this device; used to answer store age checks. */
    val birthDate: String = "",
    val browserPackage: String? = null,
    val country: String = Locale.getDefault().country.ifBlank { "US" },
    val checkUpdates: Boolean = true,
    val skippedVersion: String = "",
    /** App language, kept here so background work uses it too. */
    val language: String = "",
    /** The region follows the connection ([Region]) until the user picks one. */
    val countryAuto: Boolean = true,
    /** Set-up window: the user chose not to see it again / already opened the phone's autostart list. */
    val setupNever: Boolean = false,
    val autostartSeen: Boolean = false,
)

/** Adult when a saved birth date is 18+ years ago (or the user confirmed it explicitly). */
fun Settings.isAdult(today: java.time.LocalDate = java.time.LocalDate.now()): Boolean =
    adultConfirmed || runCatching { java.time.Period.between(java.time.LocalDate.parse(birthDate), today).years >= 18 }.getOrDefault(false)

@Serializable
data class State(
    val settings: Settings = Settings(),
    val games: List<FreeGame> = emptyList(),
    val seen: Set<String> = emptySet(),
    val records: Map<String, ClaimRecord> = emptyMap(),
    val history: List<ClaimRecord> = emptyList(),
    /** Legacy (v0.1.0): one account per store, migrated to [accountList]. */
    val accounts: Map<Store, Account> = emptyMap(),
    val accountList: List<Account> = emptyList(),
    val lastCheck: Long = 0,
    val lastErrors: Set<Store> = emptySet(),
    /** Last finished background run and how many games it claimed. */
    val lastBackground: Long = 0,
    val lastBackgroundClaimed: Int = 0,
)

/** Single JSON document in DataStore: small, atomic and cheap to read in the background. */
class Repo private constructor(private val context: Context) {
    private val key = stringPreferencesKey("state")

    val state: Flow<State> = context.store.data.map { p -> migrate(p[key]?.let { runCatching { AppJson.decodeFromString<State>(it) }.getOrNull() } ?: State()) }

    suspend fun current(): State = state.first()

    suspend fun update(f: (State) -> State): State {
        var out = State()
        context.store.edit { p ->
            val cur = migrate(p[key]?.let { runCatching { AppJson.decodeFromString<State>(it) }.getOrNull() } ?: State())
            out = f(cur)
            p[key] = AppJson.encodeToString(out)
        }
        return out
    }

    suspend fun record(account: Account, game: FreeGame, status: ClaimStatus, detail: String = "") = update { s ->
        val k = recordKey(account.id, game.key)
        val r = ClaimRecord(k, game.title, game.store, status, System.currentTimeMillis(), if (detail.isBlank()) account.title() else "$detail · ${account.title()}")
        s.copy(records = s.records + (k to r), history = (listOf(r) + s.history).take(300))
    }

    /** Inserts or replaces an account by id. */
    suspend fun setAccount(a: Account) = update { s -> s.copy(accountList = if (s.accountList.any { it.id == a.id }) s.accountList.map { if (it.id == a.id) a else it } else s.accountList + a) }

    /** Changes one account in place, on top of its latest saved version. */
    suspend fun editAccount(id: String, f: (Account) -> Account) = update { s -> s.copy(accountList = s.accountList.map { if (it.id == id) f(it) else it }) }

    suspend fun removeAccount(id: String) = update { s -> s.copy(accountList = s.accountList.filter { it.id != id }, records = s.records.filterKeys { !it.startsWith("$id|") }) }

    suspend fun clearAll() = context.store.edit { it.clear() }

    companion object {
        @Volatile private var instance: Repo? = null
        fun get(context: Context): Repo = instance ?: synchronized(this) { instance ?: Repo(context.applicationContext).also { instance = it } }

        /** v0.1.0 kept one session in the default WebView profile: keep it as the first account. */
        fun migrate(s: State): State {
            if (s.accountList.isNotEmpty() || s.accounts.isEmpty()) return s
            val list = s.accounts.values.map { it.copy(id = "${it.store.name.lowercase()}-default", profile = Account.DEFAULT_PROFILE) }
            val recs = s.records.flatMap { (k, r) -> list.filter { it.store == r.store }.map { a -> recordKey(a.id, k) to r.copy(key = recordKey(a.id, k)) } }.toMap()
            return s.copy(accountList = list, accounts = emptyMap(), records = recs)
        }

        /** A claim interrupted mid-way (app closed / screen left) must not stay "Claiming" forever. */
        fun clearStale(s: State): State = s.copy(records = s.records.filterValues { it.status != ClaimStatus.CLAIMING })

        fun isDone(s: State, account: Account, game: FreeGame) =
            s.records[recordKey(account.id, game.key)]?.status in setOf(ClaimStatus.CLAIMED, ClaimStatus.ALREADY_OWNED)

        /** Free games still to claim, without the account dimension (for the game list). */
        fun pendingGames(s: State, now: Long = System.currentTimeMillis()): List<FreeGame> = s.games.filter { g ->
            g.kind == com.rfc12.freegames.model.GameKind.FREE_TO_KEEP && (g.endsAt == null || g.endsAt > now) && g.store in s.settings.enabledStores && (s.settings.includeDlc || !g.isDlc)
        }

        fun countryOf(s: State, a: Account): String = a.country.ifBlank { s.settings.country }

        /** Store countries to query: those of the connected accounts, or the default region without accounts. */
        fun countries(s: State): Map<Store, Set<String>> = s.settings.enabledStores.associateWith { st ->
            s.accountList.filter { it.store == st && it.connected }.map { countryOf(s, it) }.toSet().ifEmpty { setOf(s.settings.country) }
        }

        /** What "claim all" does: [pending] without add-ons already known to need a paid game the account lacks. */
        fun toClaim(s: State): List<Pair<Account, FreeGame>> = pending(s).filter { (a, g) -> s.records[recordKey(a.id, g.key)]?.status != ClaimStatus.NEEDS_BASE }

        const val RETRY_MS = 20 * 3_600_000L

        private fun recentlyBlocked(s: State, a: Account, g: FreeGame, now: Long): Boolean {
            val r = s.records[recordKey(a.id, g.key)] ?: return false
            return when (r.status) {
                ClaimStatus.NEEDS_USER, ClaimStatus.NEEDS_BASE -> now - r.at < RETRY_MS
                ClaimStatus.FAILED -> now - r.at < 3_600_000L
                else -> false
            }
        }

        /**
         * (account, game) pairs still to claim on connected accounts, only with games offered in each
         * account's country. In the background ([onlyAuto]) an attempt that needed the user or a paid
         * base game is not repeated until [RETRY_MS] has passed.
         */
        fun pending(s: State, onlyAuto: Boolean = false, now: Long = System.currentTimeMillis()): List<Pair<Account, FreeGame>> =
            s.accountList.filter { it.connected && (!onlyAuto || it.autoClaim) }.flatMap { a ->
                pendingGames(s, now).filter { it.store == a.store && it.availableIn(countryOf(s, a)) && !isDone(s, a, it) && !(onlyAuto && recentlyBlocked(s, a, it, now)) }.map { a to it }
            }
    }
}
