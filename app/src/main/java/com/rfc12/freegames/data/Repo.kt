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
    val autoClaim: Boolean = false,
    val notify: Boolean = true,
    val includeDlc: Boolean = true,
    val browserPackage: String? = null,
    val country: String = Locale.getDefault().country.ifBlank { "US" },
    val checkUpdates: Boolean = true,
    val skippedVersion: String = "",
)

@Serializable
data class State(
    val settings: Settings = Settings(),
    val games: List<FreeGame> = emptyList(),
    val seen: Set<String> = emptySet(),
    val records: Map<String, ClaimRecord> = emptyMap(),
    val history: List<ClaimRecord> = emptyList(),
    val accounts: Map<Store, Account> = emptyMap(),
    val lastCheck: Long = 0,
    val lastErrors: Set<Store> = emptySet(),
)

/** Single JSON document in DataStore: small, atomic and cheap to read in the background. */
class Repo private constructor(private val context: Context) {
    private val key = stringPreferencesKey("state")

    val state: Flow<State> = context.store.data.map { p -> p[key]?.let { runCatching { AppJson.decodeFromString<State>(it) }.getOrNull() } ?: State() }

    suspend fun current(): State = state.first()

    suspend fun update(f: (State) -> State): State {
        var out = State()
        context.store.edit { p ->
            val cur = p[key]?.let { runCatching { AppJson.decodeFromString<State>(it) }.getOrNull() } ?: State()
            out = f(cur)
            p[key] = AppJson.encodeToString(out)
        }
        return out
    }

    suspend fun record(game: FreeGame, status: ClaimStatus, detail: String = "") = update { s ->
        val r = ClaimRecord(game.key, game.title, game.store, status, System.currentTimeMillis(), detail)
        s.copy(records = s.records + (game.key to r), history = (listOf(r) + s.history).take(300))
    }

    suspend fun setAccount(a: Account) = update { it.copy(accounts = it.accounts + (a.store to a)) }

    suspend fun clearAll() = context.store.edit { it.clear() }

    companion object {
        @Volatile private var instance: Repo? = null
        fun get(context: Context): Repo = instance ?: synchronized(this) { instance ?: Repo(context.applicationContext).also { instance = it } }

        /** Games that should be claimed now: current, enabled store, not yet resolved. */
        fun pending(s: State): List<FreeGame> = s.games.filter { g ->
            g.kind == com.rfc12.freegames.model.GameKind.FREE_TO_KEEP && g.store in s.settings.enabledStores &&
                (s.settings.includeDlc || !g.isDlc) &&
                s.records[g.key]?.status !in setOf(ClaimStatus.CLAIMED, ClaimStatus.ALREADY_OWNED)
        }
    }
}
