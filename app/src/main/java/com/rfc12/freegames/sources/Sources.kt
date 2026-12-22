package com.rfc12.freegames.sources

import com.rfc12.freegames.data.Lang
import com.rfc12.freegames.model.FreeGame
import com.rfc12.freegames.model.GameKind
import com.rfc12.freegames.model.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/**
 * Detection uses only public, anonymous endpoints (no login, no personal data).
 * Parsing functions are pure so they can be unit tested with saved responses.
 */
object Sources {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    const val EPIC_URL = "https://store-site-backend-static.ak.epicgames.com/freeGamesPromotions?locale=%s&country=%s&allowCountries=%s"
    const val STEAM_URL = "https://store.steampowered.com/search/results/?query&start=0&count=100&maxprice=free&specials=1&infinite=1&cc=%s&l=%s"
    const val STEAM_DETAILS_URL = "https://store.steampowered.com/api/appdetails?appids=%s&cc=%s&l=%s&filters=basic,price_overview"
    const val GOG_URL = "https://catalog.gog.com/v1/catalog?limit=48&price=between:0,0&discounted=eq:true&productType=in:game,pack,dlc&order=desc:trending&countryCode=%s&locale=en-US&currencyCode=USD"

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.path(vararg keys: String): JsonElement? {
        var cur: JsonElement? = this
        for (k in keys) cur = cur.obj()?.get(k) ?: return null
        return cur
    }
    private fun time(s: String?): Long? = s?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    // ---------------------------------------------------------------- Epic
    fun parseEpic(body: String, now: Long = System.currentTimeMillis(), locale: String = "es-ES"): List<FreeGame> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val elements = root.path("data", "Catalog", "searchStore", "elements").arr() ?: return emptyList()
        val out = mutableListOf<FreeGame>()
        for (e in elements) {
            val o = e.obj() ?: continue
            val title = o["title"].str() ?: continue
            val id = o["id"].str() ?: continue
            val ns = o["namespace"].str() ?: continue
            val promos = o["promotions"].obj()
            fun offers(key: String) = promos?.get(key).arr().orEmpty()
                .flatMap { it.obj()?.get("promotionalOffers").arr().orEmpty() }
                .mapNotNull { it.obj() }
                .filter { (it.path("discountSetting", "discountPercentage").str()?.toIntOrNull() ?: -1) == 0 }
            val current = offers("promotionalOffers").firstOrNull { (time(it["startDate"].str()) ?: 0) <= now && now < (time(it["endDate"].str()) ?: Long.MAX_VALUE) }
            val upcoming = offers("upcomingPromotionalOffers").firstOrNull()
            val promo = current ?: upcoming ?: continue
            // Mystery games have no real page yet: only listed as upcoming with a placeholder title.
            val isAddOn = o["offerType"].str() in ADD_ON_TYPES
            val home = pageSlug(o)
            // Add-ons have their own page; the namespace's "productHome" page is their base game.
            val own = if (isAddOn) o["offerMappings"].arr().orEmpty().mapNotNull { it.obj()?.get("pageSlug").str() }.firstOrNull { it != home } else null
            val slug = own ?: home
            val base = if (isAddOn) home?.takeIf { it != slug } else null
            val page = if (slug != null) "https://store.epicgames.com/$locale/p/$slug" else "https://store.epicgames.com/$locale/free-games"
            val image = o["keyImages"].arr().orEmpty().mapNotNull { it.obj() }
                .let { imgs -> (imgs.firstOrNull { it["type"].str() == "OfferImageWide" } ?: imgs.firstOrNull { it["type"].str() == "DieselStoreFrontWide" } ?: imgs.firstOrNull())?.get("url").str() }
            out += FreeGame(
                key = "EPIC:$id",
                store = Store.EPIC,
                title = title,
                pageUrl = page,
                claimUrl = "https://store.epicgames.com/purchase?offers=1-$ns-$id",
                imageUrl = image,
                startsAt = time(promo["startDate"].str()),
                endsAt = time(promo["endDate"].str()),
                kind = if (current != null) GameKind.FREE_TO_KEEP else GameKind.UPCOMING,
                isDlc = isAddOn,
                baseId = base,
                baseTitle = base?.let(::titleFromSlug),
                baseUrl = base?.let { "https://store.epicgames.com/$locale/p/$it" },
            )
        }
        return out
    }

    private val ADD_ON_TYPES = setOf("DLC", "ADD_ON", "CONSUMABLE", "UNLOCKABLE", "VIRTUAL_CURRENCY", "EDITION_UPGRADE")

    /** "dead-by-daylight-3f2a1b" becomes "Dead By Daylight" (the promotions feed has no base-game title). */
    fun titleFromSlug(slug: String): String {
        val words = slug.substringBefore('/').split('-').filter { it.isNotBlank() }
        val last = words.lastOrNull().orEmpty()
        val hash = words.size > 1 && last.length == 6 && last.all { it in '0'..'9' || it in 'a'..'f' } && last.any { it.isDigit() }
        return (if (hash) words.dropLast(1) else words).joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
    }

    private fun pageSlug(o: JsonObject): String? {
        val fromMappings = (o["offerMappings"].arr().orEmpty() + o.path("catalogNs", "mappings").arr().orEmpty())
            .mapNotNull { it.obj() }
            .firstOrNull { it["pageType"].str() == "productHome" }?.get("pageSlug").str()
        return fromMappings ?: o["productSlug"].str()?.takeIf { it.isNotBlank() && it != "[]" }?.removeSuffix("/home")
    }

    // ---------------------------------------------------------------- Steam
    private val steamRow = Regex("""<a[^>]+href="(https://store\.steampowered\.com/(app|sub|bundle)/(\d+)[^"]*)"[^>]*class="search_result_row[^"]*"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
    private val steamTitle = Regex("""<span class="title">(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
    private val steamDiscount = Regex("""data-discount="(\d+)"""")
    private val steamImg = Regex("""<img src="([^"]+)"""")

    fun parseSteam(body: String): List<FreeGame> {
        val html = runCatching { json.parseToJsonElement(body).jsonObject["results_html"].str() }.getOrNull() ?: return emptyList()
        return steamRow.findAll(html).mapNotNull { m ->
            val (url, type, id, inner) = m.destructured
            val discount = steamDiscount.find(inner)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (discount < 100) return@mapNotNull null
            val title = steamTitle.find(inner)?.groupValues?.get(1)?.let(::decodeHtml) ?: return@mapNotNull null
            val clean = url.substringBefore('?')
            FreeGame(
                key = "STEAM:$type:$id",
                store = Store.STEAM,
                title = title,
                pageUrl = clean,
                claimUrl = clean,
                imageUrl = steamImg.find(inner)?.groupValues?.get(1),
                isDlc = Regex("(?i)\\b(dlc|pack|soundtrack|skin|bundle)\\b").containsMatchIn(title),
            )
        }.distinctBy { it.key }.toList()
    }

    /** One app from Steam's public details: real type, better image and, for add-ons, their base game. */
    data class SteamDetails(val type: String, val isFree: Boolean, val image: String?, val baseId: String?, val baseTitle: String?, val price: String? = null, val discount: Int = 0)

    fun parseSteamDetails(body: String, appId: String): SteamDetails? {
        val app = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()?.get(appId).obj() ?: return null
        val d = app["data"].obj() ?: return null
        val full = d["fullgame"].obj()
        return SteamDetails(
            type = d["type"].str() ?: "",
            isFree = d["is_free"].str() == "true" || d.path("price_overview", "discount_percent").str() == "100",
            image = d["header_image"].str(),
            baseId = full?.get("appid").str(), baseTitle = full?.get("name").str(),
            price = d.path("price_overview", "final_formatted").str()?.takeIf { it.isNotBlank() },
            discount = d.path("price_overview", "discount_percent").str()?.toIntOrNull() ?: 0,
        )
    }

    /** Applies [d] (the item) and [base] (its base game, if any) to a game found by the search. */
    fun enrich(g: FreeGame, d: SteamDetails, base: SteamDetails?): FreeGame = g.copy(
        isDlc = if (d.type.isBlank()) g.isDlc else d.type != "game",
        imageUrl = d.image ?: g.imageUrl,
        baseId = d.baseId, baseTitle = d.baseTitle,
        baseUrl = d.baseId?.let { "https://store.steampowered.com/app/$it/" },
        baseFree = base?.isFree, baseImage = base?.image,
    )

    /** A new list from the store does not carry what was read on Epic's base-game pages: keep it. */
    fun keepBase(fresh: List<FreeGame>, old: List<FreeGame>): List<FreeGame> {
        val by = old.filter { it.baseReadAt.isNotEmpty() }.associateBy { it.key }
        return fresh.map { g -> by[g.key]?.takeIf { it.baseUrl != null && g.baseUrl != null }?.let { o -> g.copy(baseFree = o.baseFree, baseTitle = o.baseTitle, baseImage = o.baseImage, basePrices = o.basePrices, baseDiscounts = o.baseDiscounts, baseReadAt = o.baseReadAt) } ?: g }
    }

    /** Same offer seen from several countries: one entry with all of them. */
    fun merge(games: List<FreeGame>): List<FreeGame> =
        games.groupBy { it.key }.values.map { same -> same.first().copy(countries = same.flatMap { it.countries }.toSet()) }

    // ---------------------------------------------------------------- GOG
    fun parseGog(body: String): List<FreeGame> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        return root["products"].arr().orEmpty().mapNotNull { p ->
            val o = p.obj() ?: return@mapNotNull null
            val id = o["id"].str() ?: return@mapNotNull null
            val title = o["title"].str() ?: return@mapNotNull null
            val discount = o.path("price", "discount").str()
            // Only real giveaways (100 % off a paid product), not permanently free titles.
            if (discount != null && !discount.contains("100")) return@mapNotNull null
            val link = o["storeLink"].str() ?: o["slug"].str()?.let { "https://www.gog.com/game/$it" } ?: return@mapNotNull null
            FreeGame(
                key = "GOG:$id", store = Store.GOG, title = title, pageUrl = link,
                claimUrl = "https://www.gog.com/",
                imageUrl = o["coverHorizontal"].str() ?: o["coverVertical"].str(),
                isDlc = o["productType"].str() == "dlc",
            )
        }
    }

    fun decodeHtml(s: String): String = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").trim()

    // ---------------------------------------------------------------- Network
    private fun get(url: String): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) FreeGamesClaimerAndroid")
        c.setRequestProperty("Accept-Language", "${Lang.current().code},en;q=0.8")
        try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null } finally { c.disconnect() }
    }.getOrNull()

    data class FetchResult(val games: List<FreeGame>, val failedStores: Set<Store>)

    /**
     * Free games per store, asked once for each country in [countries] (the countries of the user's accounts),
     * with texts in the app language. A store fails when any of its countries did not answer, so its old list is kept.
     */
    suspend fun fetchAll(countries: Map<Store, Set<String>>): FetchResult = withContext(Dispatchers.IO) {
        val lang = Lang.current()
        val failed = mutableSetOf<Store>()
        val games = mutableListOf<FreeGame>()
        for ((store, list) in countries) {
            val found = mutableListOf<FreeGame>()
            for (cc in list) {
                val url = when (store) {
                    Store.EPIC -> EPIC_URL.format(lang.epic, cc, cc)
                    Store.STEAM -> STEAM_URL.format(cc.lowercase(), lang.steam)
                    Store.GOG -> GOG_URL.format(cc)
                }
                val body = get(url)
                if (body == null) { failed += store; break }
                found += when (store) {
                    Store.EPIC -> parseEpic(body, locale = lang.epic)
                    Store.STEAM -> parseSteam(body)
                    Store.GOG -> parseGog(body)
                }.map { it.copy(countries = setOf(cc)) }
            }
            if (store !in failed) games += merge(found).map { if (store == Store.STEAM) steamDetails(it, lang.steam) else it }
        }
        FetchResult(games, failed)
    }

    private fun steamDetails(g: FreeGame, steamLang: String): FreeGame {
        if (!g.key.startsWith("STEAM:app:")) return g
        val id = g.key.removePrefix("STEAM:app:")
        val cc = g.countries.firstOrNull()?.lowercase() ?: "us"
        fun details(app: String, country: String = cc) = get(STEAM_DETAILS_URL.format(app, country.lowercase(), steamLang))?.let { parseSteamDetails(it, app) }
        val d = details(id) ?: return g
        val base = d.baseId?.let { details(it) }
        val e = enrich(g, d, base)
        if (base == null || base.isFree) return e
        // Paid game: its price in the country of each account.
        val first = g.countries.firstOrNull()
        val per = g.countries.mapNotNull { c -> (if (c == first) base else details(d.baseId, c))?.let { c to it } }
        return e.copy(basePrices = per.mapNotNull { (c, x) -> x.price?.let { c to it } }.toMap(), baseDiscounts = per.filter { it.second.discount > 0 }.associate { it.first to it.second.discount })
    }
}
