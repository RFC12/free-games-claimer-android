package com.rfc12.freegames

import com.rfc12.freegames.claim.ClaimEngine
import com.rfc12.freegames.data.Repo
import com.rfc12.freegames.data.Settings
import com.rfc12.freegames.data.isAdult
import com.rfc12.freegames.data.State
import com.rfc12.freegames.data.UpdateChecker
import com.rfc12.freegames.model.Account
import com.rfc12.freegames.model.ClaimRecord
import com.rfc12.freegames.model.recordKey
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.GameKind
import com.rfc12.freegames.model.Store
import com.rfc12.freegames.sources.Sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourcesTest {
    private val epic = """
{"data":{"Catalog":{"searchStore":{"elements":[
 {"title":"Mystery Game 2","id":"b5d4","namespace":"d524","productSlug":"[]","offerType":"OTHERS","offerMappings":[],"catalogNs":{"mappings":[]},
  "keyImages":[{"type":"OfferImageWide","url":"https://img/w.jpg"}],
  "promotions":{"promotionalOffers":[],"upcomingPromotionalOffers":[{"promotionalOffers":[{"startDate":"2026-12-17T16:00:00.000Z","endDate":"2026-12-18T16:00:00.000Z","discountSetting":{"discountType":"PERCENTAGE","discountPercentage":0}}]}]}},
 {"title":"Skull and Bones Deluxe Edition","id":"6415","namespace":"d524","productSlug":"skull-and-bones--deluxe-edition","offerType":"BASE_GAME","offerMappings":[],"catalogNs":{"mappings":[{"pageSlug":"skull-and-bones","pageType":"productHome"}]},
  "keyImages":[{"type":"Thumbnail","url":"https://img/t.jpg"},{"type":"OfferImageWide","url":"https://img/sb.jpg"}],
  "promotions":{"promotionalOffers":[{"promotionalOffers":[{"startDate":"2026-12-10T16:00:00.000Z","endDate":"2026-12-17T16:00:00.000Z","discountSetting":{"discountType":"PERCENTAGE","discountPercentage":0}}]}],"upcomingPromotionalOffers":[]}},
 {"title":"Discounted, not free","id":"9","namespace":"x","productSlug":"paid","promotions":{"promotionalOffers":[{"promotionalOffers":[{"startDate":"2026-12-10T16:00:00.000Z","endDate":"2026-12-17T16:00:00.000Z","discountSetting":{"discountPercentage":50}}]}]}},
 {"title":"No promo","id":"10","namespace":"y","promotions":null}
]}}}}""".trimIndent()

    private val now = java.time.Instant.parse("2026-12-13T12:00:00Z").toEpochMilli()

    @Test fun epicCurrentAndUpcoming() {
        val g = Sources.parseEpic(epic, now, "es-ES")
        assertEquals(2, g.size)
        val cur = g.first { it.kind == GameKind.FREE_TO_KEEP }
        assertEquals("Skull and Bones Deluxe Edition", cur.title)
        assertEquals("https://store.epicgames.com/es-ES/p/skull-and-bones", cur.pageUrl)
        assertEquals("https://store.epicgames.com/purchase?offers=1-d524-6415", cur.claimUrl)
        assertEquals("https://img/sb.jpg", cur.imageUrl)
        assertTrue(cur.endsAt!! > now)
        val up = g.first { it.kind == GameKind.UPCOMING }
        assertTrue(up.pageUrl.endsWith("/free-games"))
    }

    @Test fun epicAfterPromoEndsIsNotCurrent() {
        val later = java.time.Instant.parse("2026-12-20T00:00:00Z").toEpochMilli()
        assertTrue(Sources.parseEpic(epic, later).none { it.title.startsWith("Skull") && it.kind == GameKind.FREE_TO_KEEP })
    }

    @Test fun epicBadInput() = assertTrue(Sources.parseEpic("{oops").isEmpty())

    private val steam = """{"success":1,"results_html":"<a href=\"https://store.steampowered.com/app/844890/World_of_Warships/?snr=1\" data-ds-appid=\"844890\" class=\"search_result_row ds_collapse_flag\"><div class=\"search_capsule\"><img src=\"https://cdn/844890.jpg\"></div><div class=\"search_name ellipsis\"><span class=\"title\">World of Warships &amp; Starter Pack</span></div><div class=\"discount_block search_discount_block\" data-discount=\"100\"><div class=\"discount_pct\">-100%</div></div></a><a href=\"https://store.steampowered.com/app/111/Half_Off/\" data-ds-appid=\"111\" class=\"search_result_row\"><span class=\"title\">Half Off</span><div class=\"discount_block\" data-discount=\"50\"></div></a>","total_count":2}"""

    @Test fun steamOnlyFullDiscount() {
        val g = Sources.parseSteam(steam)
        assertEquals(1, g.size)
        assertEquals("STEAM:app:844890", g[0].key)
        assertEquals("World of Warships & Starter Pack", g[0].title)
        assertEquals("https://store.steampowered.com/app/844890/World_of_Warships/", g[0].pageUrl)
        assertEquals("https://cdn/844890.jpg", g[0].imageUrl)
        assertTrue(g[0].isDlc)
    }

    @Test fun gogGiveawayOnly() {
        val body = """{"productCount":2,"products":[
          {"id":"1","title":"Giveaway Game","storeLink":"https://www.gog.com/en/game/gg","price":{"discount":"-100%"},"coverHorizontal":"https://i/g.jpg","productType":"game"},
          {"id":"2","title":"Half","storeLink":"https://www.gog.com/en/game/h","price":{"discount":"-50%"}}]}"""
        val g = Sources.parseGog(body)
        assertEquals(listOf("Giveaway Game"), g.map { it.title })
        assertEquals(Store.GOG, g[0].store)
        assertTrue(Sources.parseGog("""{"productCount":0,"products":[]}""").isEmpty())
    }
}

class ClaimLogicTest {
    @Test fun interpretTokens() {
        assertEquals(ClaimStatus.CLAIMED, ClaimEngine.interpret(listOf("WAIT", "CLICKED", "DONE"), false).status)
        assertEquals(ClaimStatus.ALREADY_OWNED, ClaimEngine.interpret(listOf("WAIT", "OWNED"), false).status)
        assertEquals(ClaimStatus.CLAIMED, ClaimEngine.interpret(listOf("CLICKED", "OWNED"), false).status)
        assertEquals(ClaimStatus.NEEDS_LOGIN, ClaimEngine.interpret(listOf("LOGIN"), false).status)
        val c = ClaimEngine.interpret(listOf("CLICKED", "CAPTCHA"), false)
        assertEquals(ClaimStatus.NEEDS_USER, c.status); assertEquals("captcha", c.detail)
        assertEquals(ClaimStatus.NEEDS_USER, ClaimEngine.interpret(listOf("CLICKED", "WAIT"), true).status)
        assertEquals(ClaimStatus.FAILED, ClaimEngine.interpret(listOf("WAIT", "WAIT"), true).status)
        assertEquals(ClaimStatus.FAILED, ClaimEngine.interpret(emptyList(), true).status)
    }

    @Test fun loginDetection() {
        assertTrue(Store.EPIC.isLoginUrl("https://www.epicgames.com/id/login?redirectUrl=x"))
        assertFalse(Store.EPIC.isLoginUrl("https://www.epicgames.com/account/personal"))
        assertTrue(Store.STEAM.isLoginUrl("https://store.steampowered.com/login/?redir=account"))
        assertTrue(Store.GOG.isLoginUrl("https://login.gog.com/auth?client_id=1"))
    }

    @Test fun pendingPerAccount() {
        val games = Sources.parseSteam("""{"results_html":"<a href=\"https://store.steampowered.com/app/1/A/\" class=\"search_result_row\"><span class=\"title\">A</span><div data-discount=\"100\"></div></a><a href=\"https://store.steampowered.com/app/2/B/\" class=\"search_result_row\"><span class=\"title\">B</span><div data-discount=\"100\"></div></a>"}""")
        val a1 = Account(Store.STEAM, connected = true, id = "s1", profile = "p1")
        val a2 = Account(Store.STEAM, connected = true, id = "s2", profile = "p2", autoClaim = false)
        val off = Account(Store.STEAM, connected = false, id = "s3")
        val s = State(games = games, accountList = listOf(a1, a2, off),
            records = mapOf(recordKey("s1", "STEAM:app:1") to ClaimRecord(recordKey("s1", "STEAM:app:1"), "A", Store.STEAM, ClaimStatus.CLAIMED, 0)))
        val p = Repo.pending(s).map { it.first.id + ":" + it.second.title }
        assertEquals(listOf("s1:B", "s2:A", "s2:B"), p)
        assertEquals(listOf("s1:B"), Repo.pending(s, onlyAuto = true).map { it.first.id + ":" + it.second.title })
        assertTrue(Repo.pending(s.copy(settings = Settings(enabledStores = setOf(Store.EPIC)))).isEmpty())
        assertTrue(Repo.pending(s.copy(games = games.map { it.copy(kind = GameKind.UPCOMING) })).isEmpty())
    }

    @Test fun migratesSingleAccountFromV01() {
        val old = State(accounts = mapOf(Store.EPIC to Account(Store.EPIC, connected = true, displayName = "Luna")),
            records = mapOf("EPIC:x" to ClaimRecord("EPIC:x", "X", Store.EPIC, ClaimStatus.CLAIMED, 0)))
        val m = Repo.migrate(old)
        assertEquals(1, m.accountList.size)
        assertEquals(Account.DEFAULT_PROFILE, m.accountList[0].profile)
        assertTrue(m.records.containsKey(recordKey(m.accountList[0].id, "EPIC:x")))
        assertTrue(m.accounts.isEmpty())
    }

    @Test fun waitsForUserOnlyWhenInteractive() {
        assertEquals(ClaimStatus.NEEDS_USER, ClaimEngine.interpret(listOf("CLICKED", "CAPTCHA"), false).status)
        assertEquals(ClaimStatus.CLAIMED, ClaimEngine.interpret(listOf("CLICKED", "CAPTCHA", "WAIT", "DONE"), false).status)
    }

    @Test fun adultFromBirthDate() {
        val today = java.time.LocalDate.of(2026, 12, 13)
        assertTrue(Settings(birthDate = "1999-05-01").isAdult(today))
        assertFalse(Settings(birthDate = "2010-01-01").isAdult(today))
        assertTrue(Settings(birthDate = "2008-12-13").isAdult(today))
        assertFalse(Settings(birthDate = "2008-12-14").isAdult(today))
        assertFalse(Settings().isAdult(today))
    }

    @Test fun interruptedClaimsAreCleared() {
        val s = State(records = mapOf(
            "a|x" to ClaimRecord("a|x", "X", Store.EPIC, ClaimStatus.CLAIMING, 0),
            "a|y" to ClaimRecord("a|y", "Y", Store.EPIC, ClaimStatus.CLAIMED, 0)))
        assertEquals(setOf("a|y"), Repo.clearStale(s).records.keys)
    }

    @Test fun versionCompare() {
        assertTrue(UpdateChecker.isNewer("v0.2.0", "0.1.0"))
        assertFalse(UpdateChecker.isNewer("v0.1.0", "0.1.0"))
    }

    @Test fun epicAddOnKeepsItsPageAndKnowsItsBaseGame() {
        val body = """{"data":{"Catalog":{"searchStore":{"elements":[{"title":"Free Skin","id":"7","namespace":"ns","productSlug":null,"offerType":"ADD_ON",
          "offerMappings":[{"pageSlug":"some-game-free-skin-1a2b3c","pageType":"addon--cms-hybrid"}],"catalogNs":{"mappings":[{"pageSlug":"some-game-4d5e6f","pageType":"productHome"}]},
          "promotions":{"promotionalOffers":[{"promotionalOffers":[{"startDate":"2026-12-10T16:00:00.000Z","endDate":"2026-12-17T16:00:00.000Z","discountSetting":{"discountPercentage":0}}]}],"upcomingPromotionalOffers":[]}}]}}}}"""
        val g = Sources.parseEpic(body, java.time.Instant.parse("2026-12-13T12:00:00Z").toEpochMilli(), "es-ES").single()
        assertTrue(g.isDlc)
        assertEquals("https://store.epicgames.com/es-ES/p/some-game-free-skin-1a2b3c", g.pageUrl)
        assertEquals("https://store.epicgames.com/es-ES/p/some-game-4d5e6f", g.baseUrl)
        assertEquals("Some Game", g.baseTitle)
    }

    @Test fun steamAddOnDetails() {
        val g = Sources.parseSteam("""{"results_html":"<a href=\"https://store.steampowered.com/app/3896600/X/\" class=\"search_result_row\"><span class=\"title\">Legacy Costumes</span><div data-discount=\"100\"></div></a>"}""").single()
        val d = Sources.parseSteamDetails("""{"3896600":{"success":true,"data":{"type":"dlc","name":"X","is_free":true,"header_image":"https://i/h.jpg","fullgame":{"appid":"2738170","name":"Edge of Memories"},"price_overview":{"discount_percent":100}}}}""", "3896600")!!
        val paid = Sources.parseSteamDetails("""{"2738170":{"success":true,"data":{"type":"game","is_free":false,"header_image":"https://i/b.jpg","price_overview":{"discount_percent":20,"final_formatted":"COL$ 83.999"}}}}""", "2738170")!!
        val e = Sources.enrich(g, d, paid)
        assertTrue(e.isDlc); assertEquals("2738170", e.baseId); assertEquals("Edge of Memories", e.baseTitle); assertEquals(false, e.baseFree)
        assertEquals("COL$ 83.999", paid.price); assertEquals(20, paid.discount); assertEquals("https://i/b.jpg", e.baseImage)
        assertEquals(true, Sources.enrich(g, d, paid.copy(isFree = true)).baseFree)
        assertEquals(null, Sources.parseSteamDetails("""{"1":{"success":false}}""", "1"))
        val js = ClaimEngine.scriptFor(Store.STEAM, game = e.copy(baseFree = true))
        assertTrue(js.contains("var BASE='2738170';var BASEFREE=true;"))
    }

    @Test fun eachAccountOnlyGetsGamesOfItsCountry() {
        val base = Sources.parseSteam("""{"results_html":"<a href=\"https://store.steampowered.com/app/1/A/\" class=\"search_result_row\"><span class=\"title\">A</span><div data-discount=\"100\"></div></a><a href=\"https://store.steampowered.com/app/2/B/\" class=\"search_result_row\"><span class=\"title\">B</span><div data-discount=\"100\"></div></a>"}""")
        val games = Sources.merge(listOf(base[0].copy(countries = setOf("CO")), base[0].copy(countries = setOf("MX")), base[1].copy(countries = setOf("MX"))))
        assertEquals(setOf("CO", "MX"), games[0].countries)
        val co = Account(Store.STEAM, connected = true, id = "co", country = "CO")
        val mx = Account(Store.STEAM, connected = true, id = "mx", country = "MX")
        val auto = Account(Store.STEAM, connected = true, id = "df")
        val s = State(settings = Settings(country = "CO"), games = games, accountList = listOf(co, mx, auto))
        assertEquals(listOf("co:A", "mx:A", "mx:B", "df:A"), Repo.pending(s).map { it.first.id + ":" + it.second.title })
        assertEquals(setOf("CO", "MX"), Repo.countries(s)[Store.STEAM])
        assertEquals(setOf("CO"), Repo.countries(s)[Store.EPIC])
    }

    @Test fun backgroundDoesNotRepeatBlockedClaims() {
        val g = com.rfc12.freegames.model.FreeGame("STEAM:app:1", Store.STEAM, "A", "u", "u")
        val a = Account(Store.STEAM, connected = true, id = "a")
        val now = 100_000_000_000L
        fun st(status: ClaimStatus, at: Long) = State(games = listOf(g), accountList = listOf(a), records = mapOf(recordKey("a", g.key) to ClaimRecord("k", "A", Store.STEAM, status, at)))
        assertTrue(Repo.pending(st(ClaimStatus.NEEDS_BASE, now - 1000), true, now).isEmpty())
        assertEquals(1, Repo.pending(st(ClaimStatus.NEEDS_BASE, now - 1000), false, now).size)
        assertEquals(1, Repo.pending(st(ClaimStatus.NEEDS_USER, now - Repo.RETRY_MS - 1), true, now).size)
        assertTrue(Repo.pending(State(games = listOf(g.copy(endsAt = now - 1)), accountList = listOf(a)), false, now).isEmpty())
    }

    @Test fun nextGiveawayDate() {
        val now = 1_000_000L
        val u = com.rfc12.freegames.model.FreeGame("EPIC:1", Store.EPIC, "?", "u", "u", kind = GameKind.UPCOMING, startsAt = now + 5000)
        val s = State(games = listOf(u.copy(key = "EPIC:2", startsAt = now + 9000), u, u.copy(key = "EPIC:3", startsAt = now - 1)))
        assertEquals(now + 5000, com.rfc12.freegames.work.Scheduler.nextStart(s, now))
        assertEquals(null, com.rfc12.freegames.work.Scheduler.nextStart(State(), now))
    }

    @Test fun countryAndFlags() {
        assertEquals("CO", ClaimEngine.countryFromCookies("a=1; steamCountry=CO%7Cabc; b=2"))
        assertEquals("MX", ClaimEngine.countryFromCookies("gog_lc=MX_USD_en-US"))
        assertEquals("", ClaimEngine.countryFromCookies(null))
        assertEquals("\uD83C\uDDE8\uD83C\uDDF4", com.rfc12.freegames.data.flagOf("CO"))
        assertEquals("", com.rfc12.freegames.data.flagOf("x"))
    }

    @Test fun updateNotesShowOnlyTheNewestVersion() {
        assertEquals("• New thing\n• Other", UpdateChecker.latestNotes("# Changelog\n\n## v2 — x\n- **New** thing\n- Other\n\n## v1\n- Old"))
    }

    @Test fun addOnOutcomes() {
        assertEquals(ClaimStatus.NEEDS_BASE, ClaimEngine.interpret(listOf("CLICKED", "NEEDBASE"), false).status)
        assertEquals("with_base", ClaimEngine.interpret(listOf("CLICKED", "BASE", "DONEBASE"), false).detail)
        assertEquals(ClaimStatus.FAILED, ClaimEngine.interpret(listOf("CLICKED", "PAID"), false).status)
    }

    @Test fun regionFromTheStoreAnswer() {
        assertEquals("CO", com.rfc12.freegames.data.Region.fromHeaders(listOf("a=1", "steamCountry=CO%7Cae11; path=/; secure")))
        assertEquals(null, com.rfc12.freegames.data.Region.fromHeaders(listOf("other=XX")))
    }

    @Test fun epicBaseGamePriceIsKept() {
        val g = com.rfc12.freegames.model.FreeGame("EPIC:7", Store.EPIC, "Skin", "u", "u", isDlc = true, baseUrl = "https://b", baseTitle = "Slug")
        val i = ClaimEngine.parseBase("PAID¦59.950 COP¦50¦https://img/a¦Real Name")!!
        val w = ClaimEngine.withBase(g, i, "CO", 9L)
        assertEquals(false, w.baseFree); assertEquals("59.950 COP", w.basePrices["CO"]); assertEquals(50, w.baseDiscounts["CO"]); assertEquals("Real Name", w.baseTitle)
        assertEquals("59.950 COP", Sources.keepBase(listOf(g), listOf(w)).single().basePrices["CO"])
        assertEquals(null, ClaimEngine.parseBase("x"))
    }
}
