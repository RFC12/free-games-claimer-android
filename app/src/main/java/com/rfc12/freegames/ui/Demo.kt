package com.rfc12.freegames.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.rfc12.freegames.data.State
import com.rfc12.freegames.model.Account
import com.rfc12.freegames.model.ClaimRecord
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.FreeGame
import com.rfc12.freegames.model.GameKind
import com.rfc12.freegames.model.Store
import com.rfc12.freegames.model.recordKey

/** Debug builds only: invented accounts and games to check the design (adb … --es demo home|claim|end). */
@Composable
fun Demo(which: String) {
    val now = System.currentTimeMillis()
    val a = listOf(
        Account(Store.EPIC, true, "Luna", now, "e1", country = "CO"), Account(Store.STEAM, true, "Hades", now, "s1", "p", country = "CO"),
        Account(Store.STEAM, true, "Segunda cuenta", now, "s2", "p2", country = "MX"),
    )
    fun game(st: Store, id: String, t: String, dlc: Boolean = false, base: String? = null, free: Boolean? = null) =
        FreeGame("$st:$id", st, t, "https://x", "https://x", endsAt = now + 30 * 3_600_000L, isDlc = dlc, baseTitle = base, baseFree = free, basePrices = if (free == false) mapOf("CO" to "COL$ 83.999", "MX" to "Mex$ 389.99") else emptyMap(), baseDiscounts = if (free == false) mapOf("MX" to 20) else emptyMap())
    val g = listOf(game(Store.EPIC, "1", "Juego de demostración"), game(Store.STEAM, "2", "Paquete de inicio", true, "Barcos en línea", true),
        game(Store.STEAM, "3", "Traje clásico", true, "Aventura de pago", false), game(Store.STEAM, "4", "Carreras de prueba"))
    val up = game(Store.EPIC, "9", "Juego misterioso").copy(kind = GameKind.UPCOMING, startsAt = now + 20 * 3_600_000L)
    val rec = { x: Account, y: FreeGame, s: ClaimStatus -> recordKey(x.id, y.key).let { it to ClaimRecord(it, y.title, y.store, s, now) } }
    val s = State(games = g + up, accountList = a, lastCheck = now, lastBackground = now, lastBackgroundClaimed = 2,
        records = mapOf(rec(a[1], g[1], ClaimStatus.CLAIMED), rec(a[1], g[2], ClaimStatus.NEEDS_BASE)))
    val jobs = listOf(a[0] to g[0], a[1] to g[1], a[1] to g[3], a[2] to g[1], a[2] to g[2], a[2] to g[3])
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            when (which) {
                "claim" -> ClaimUi(jobs, jobs[2], mapOf(jobs[1].id() to ClaimStatus.CLAIMED), setOf(jobs[0].id()), "ADDING", 1, false, 3)
                    .let { ClaimTopBar(it, {}, {}); ClaimProgress(it, Modifier.fillMaxSize()) {} }
                "end" -> ClaimUi(jobs, null, jobs.associate { it.id() to if (it.second.key.endsWith("3")) ClaimStatus.NEEDS_BASE else ClaimStatus.CLAIMED })
                    .let { ClaimTopBar(it, {}, null); ClaimSummary(it) {} }
                "live" -> HomeContent(s, false, false, true, HomeActions(), com.rfc12.freegames.work.LiveClaim("s2", g[3].key, "ADDING", 1, 5))
                else -> HomeContent(s, false, false, false, HomeActions())
            }
        }
    }
}
