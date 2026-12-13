package com.rfc12.freegames.sources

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
    const val STEAM_URL = "https://store.steampowered.com/search/results/?query&start=0&count=50&maxprice=free&specials=1&infinite=1&cc=%s&l=%s"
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
            val slug = pageSlug(o)
            val page = if (slug != null) "https://store.epicgames.com/$locale/p/$slug" else "https://store.epicgames.com/$locale/free-games"
            val image = o["keyImages"].arr().orEmpty().mapNotNull { it.obj() }
                .let { imgs -> (imgs.firstOrNull { it["type"].str() == "OfferImageWide" } ?: imgs.firstOrNull { it["type"].str() == "DieselStoreFrontWide" } ?: imgs.firstOrNull())?.get("url").str() }
            val isAddOn = o["offerType"].str()?.let { it != "BASE_GAME" && it != "BUNDLE" && it != "OTHERS" } ?: false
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
            )
        }
        return out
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
        c.setRequestProperty("Accept-Language", "es,en;q=0.8")
        try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null } finally { c.disconnect() }
    }.getOrNull()

    data class FetchResult(val games: List<FreeGame>, val failedStores: Set<Store>)

    suspend fun fetchAll(country: String, enabled: Set<Store>): FetchResult = withContext(Dispatchers.IO) {
        val failed = mutableSetOf<Store>()
        val games = mutableListOf<FreeGame>()
        if (Store.EPIC in enabled) get(EPIC_URL.format("es-ES", country, country))?.let { games += parseEpic(it) } ?: failed.add(Store.EPIC)
        if (Store.STEAM in enabled) get(STEAM_URL.format(country.lowercase(), "spanish"))?.let { games += parseSteam(it) } ?: failed.add(Store.STEAM)
        if (Store.GOG in enabled) get(GOG_URL.format(country))?.let { games += parseGog(it) } ?: failed.add(Store.GOG)
        FetchResult(games, failed)
    }
}
