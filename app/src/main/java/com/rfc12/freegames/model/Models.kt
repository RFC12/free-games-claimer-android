package com.rfc12.freegames.model

import kotlinx.serialization.Serializable

enum class Store(val home: String, val loginUrl: String, val accountUrl: String, val cookieDomain: String) {
    EPIC(
        home = "https://store.epicgames.com/",
        loginUrl = "https://www.epicgames.com/id/login",
        accountUrl = "https://www.epicgames.com/account/personal",
        cookieDomain = "https://www.epicgames.com",
    ),
    STEAM(
        home = "https://store.steampowered.com/",
        loginUrl = "https://store.steampowered.com/login/",
        accountUrl = "https://store.steampowered.com/account/",
        cookieDomain = "https://store.steampowered.com",
    ),
    GOG(
        home = "https://www.gog.com/",
        loginUrl = "https://www.gog.com/#openlogin",
        accountUrl = "https://www.gog.com/account",
        cookieDomain = "https://www.gog.com",
    );

    /** True when [url] looks like this store's sign-in page (used to detect a missing session). */
    fun isLoginUrl(url: String): Boolean = when (this) {
        EPIC -> "/id/login" in url || "/id/register" in url
        STEAM -> "/login" in url
        GOG -> "login.gog.com" in url || "#openlogin" in url || "/auth" in url
    }
}

/** FREE_TO_KEEP: free for a limited time and yours forever. UPCOMING: announced, not claimable yet. */
enum class GameKind { FREE_TO_KEEP, UPCOMING }

@Serializable
data class FreeGame(
    val key: String,              // store + id, unique
    val store: Store,
    val title: String,
    val pageUrl: String,
    val claimUrl: String,
    val imageUrl: String? = null,
    val startsAt: Long? = null,
    val endsAt: Long? = null,
    val kind: GameKind = GameKind.FREE_TO_KEEP,
    val isDlc: Boolean = false,
    /** Add-ons: the game they belong to. */
    val baseId: String? = null,
    val baseTitle: String? = null,
    val baseUrl: String? = null,
    /** True when the base game costs nothing right now (so the app can add it first); null when unknown. */
    val baseFree: Boolean? = null,
    val baseImage: String? = null,
    /** Price of a paid base game by store country, already formatted by the store ("COL$ 83.999"), and its discount. */
    val basePrices: Map<String, String> = emptyMap(),
    val baseDiscounts: Map<String, Int> = emptyMap(),
    /** When the base game's page was read, by country (Epic shows its price only there). */
    val baseReadAt: Map<String, Long> = emptyMap(),
    /** Store countries where this offer was seen. Empty = everywhere (data saved by older versions). */
    val countries: Set<String> = emptySet(),
) {
    fun availableIn(country: String) = countries.isEmpty() || country in countries
}

enum class ClaimStatus { NEW, CLAIMING, CLAIMED, ALREADY_OWNED, NEEDS_USER, NEEDS_LOGIN, FAILED, NEEDS_BASE }

@Serializable
data class ClaimRecord(
    val key: String,
    val title: String,
    val store: Store,
    val status: ClaimStatus,
    val at: Long,
    val detail: String = "",
)

/**
 * One signed-in store account. Each account has its own isolated WebView profile
 * (cookies and storage), so several accounts of the same store can coexist.
 */
@Serializable
data class Account(
    val store: Store,
    val connected: Boolean = false,
    val displayName: String = "",
    val checkedAt: Long = 0,
    val id: String = "",
    val profile: String = DEFAULT_PROFILE,
    val autoClaim: Boolean = true,
    val avatarUrl: String = "",
    /** Store country of this account (ISO code): detected from the store, or chosen by the user. */
    val country: String = "",
    val countryManual: Boolean = false,
) {
    fun title(): String = displayName.ifBlank { store.name.lowercase().replaceFirstChar { it.uppercase() } }
    companion object { const val DEFAULT_PROFILE = "Default" }
}

fun recordKey(accountId: String, gameKey: String) = "$accountId|$gameKey"
