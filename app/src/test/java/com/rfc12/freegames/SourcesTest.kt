package com.rfc12.freegames

import com.rfc12.freegames.claim.ClaimEngine
import com.rfc12.freegames.data.Repo
import com.rfc12.freegames.data.Settings
import com.rfc12.freegames.data.State
import com.rfc12.freegames.data.UpdateChecker
import com.rfc12.freegames.model.ClaimRecord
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

    @Test fun pendingSkipsClaimedDisabledAndUpcoming() {
        val games = Sources.parseSteam("""{"results_html":"<a href=\"https://store.steampowered.com/app/1/A/\" class=\"search_result_row\"><span class=\"title\">A</span><div data-discount=\"100\"></div></a><a href=\"https://store.steampowered.com/app/2/B/\" class=\"search_result_row\"><span class=\"title\">B</span><div data-discount=\"100\"></div></a>"}""")
        val s = State(games = games, records = mapOf("STEAM:app:1" to ClaimRecord("STEAM:app:1", "A", Store.STEAM, ClaimStatus.CLAIMED, 0)))
        assertEquals(listOf("B"), Repo.pending(s).map { it.title })
        assertTrue(Repo.pending(s.copy(settings = Settings(enabledStores = setOf(Store.EPIC)))).isEmpty())
        assertTrue(Repo.pending(s.copy(games = games.map { it.copy(kind = GameKind.UPCOMING) })).isEmpty())
    }

    @Test fun versionCompare() {
        assertTrue(UpdateChecker.isNewer("v0.2.0", "0.1.0"))
        assertFalse(UpdateChecker.isNewer("v0.1.0", "0.1.0"))
    }
}
