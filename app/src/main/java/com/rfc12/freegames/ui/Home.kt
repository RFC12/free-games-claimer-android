package com.rfc12.freegames.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.rfc12.freegames.Palette
import com.rfc12.freegames.R
import com.rfc12.freegames.claim.ClaimEngine
import com.rfc12.freegames.data.Background
import com.rfc12.freegames.data.Browsers
import com.rfc12.freegames.data.Lang
import com.rfc12.freegames.data.Repo
import com.rfc12.freegames.data.State
import com.rfc12.freegames.data.countryName
import com.rfc12.freegames.data.flagOf
import com.rfc12.freegames.model.Account
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.FreeGame
import com.rfc12.freegames.model.GameKind
import com.rfc12.freegames.model.Store
import com.rfc12.freegames.model.recordKey
import java.text.DateFormat
import java.util.Date

val COUNTRIES = listOf("CO", "MX", "AR", "CL", "PE", "EC", "VE", "UY", "CR", "ES", "US", "BR", "PT", "FR", "DE", "GB", "JP")

fun shortDate(t: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(t))

/** Everything the home screen can do; the demo screen passes empty actions. */
class HomeActions(
    val refresh: () -> Unit = {}, val claim: (String?) -> Unit = {}, val sync: () -> Unit = {},
    val addAccount: (Store) -> Unit = {}, val openAccount: (Account) -> Unit = {}, val auto: (Account, Boolean) -> Unit = { _, _ -> },
    val country: (Account, String) -> Unit = { _, _ -> }, val language: (String) -> Unit = {}, val open: (FreeGame) -> Unit = {}, val openWith: (FreeGame) -> Unit = {},
    val allowBackground: () -> Unit = {},
)

@Composable
fun Launcher(nav: NavController, vm: AppViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val live by com.rfc12.freegames.work.ClaimLock.live.collectAsStateWithLifecycle()
    LaunchedEffect(s.games.size, s.accountList.count { it.connected }) { if (s.games.isNotEmpty() && s.accountList.any { it.connected }) vm.syncLibraries(auto = true) }
    val context = LocalContext.current
    var pickFor by remember { mutableStateOf<FreeGame?>(null) }
    var unrestricted by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) { unrestricted = Background.unrestricted(context); onPauseOrDispose { } }
    HomeContent(s, refreshing, syncing, unrestricted, HomeActions(
        refresh = { vm.refresh() },
        claim = { key -> nav.navigate(if (key == null) "claim" else "claim?key=" + Uri.encode(key)) },
        sync = { vm.syncLibraries() },
        addAccount = { nav.navigate("login/${it.name}") },
        openAccount = { nav.navigate("login/${it.store.name}?id=${it.id}") },
        auto = { a, on -> vm.editAccount(a.id) { it.copy(autoClaim = on) } },
        country = { a, c -> vm.setCountry(a, c) },
        language = { vm.setLanguage(it) },
        open = { Browsers.open(context, it.pageUrl, s.settings.browserPackage) },
        openWith = { pickFor = it },
        allowBackground = { Background.askUnrestricted(context) },
    ), live)
    pickFor?.let { g -> BrowserPicker(onDismiss = { pickFor = null }) { pkg -> Browsers.open(context, g.pageUrl, pkg); pickFor = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeContent(s: State, refreshing: Boolean, syncing: Boolean, unrestricted: Boolean, act: HomeActions, live: com.rfc12.freegames.work.LiveClaim? = null) {
    var filter by rememberSaveable { mutableStateOf("ALL") }
    var langOpen by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var sheetId by remember { mutableStateOf<String?>(null) }

    val connected = s.accountList.filter { it.connected }
    // A game is listed when it is offered in the country of at least one account of its store.
    fun offered(g: FreeGame): Boolean {
        val accs = connected.filter { it.store == g.store }
        return if (accs.isEmpty()) g.availableIn(s.settings.country) || g.countries.isNotEmpty() else accs.any { g.availableIn(Repo.countryOf(s, it)) }
    }
    val current = Repo.pendingGames(s).filter(::offered)
    val upcoming = s.games.filter { it.kind == GameKind.UPCOMING && it.store in s.settings.enabledStores }.sortedBy { it.startsAt ?: Long.MAX_VALUE }
    val pending = Repo.toClaim(s)
    val shown = current.filter { filter == "ALL" || (filter == "DLC" && it.isDlc) || it.store.name == filter }
        .sortedBy { g -> connected.none { it.store == g.store && !Repo.isDone(s, it, g) } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(key = "top") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Free Games Claimer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    Text(if (s.lastCheck == 0L) stringResource(R.string.never_checked) else stringResource(R.string.last_check_x, shortDate(s.lastCheck)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val langLabel = stringResource(R.string.language)
                Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface).clickable { langOpen = true }.semantics { contentDescription = langLabel }, contentAlignment = Alignment.Center) {
                    Text(Lang.current().flag, fontSize = 22.sp)
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                    if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else IconButton(act.refresh) { Icon(Icons.Default.Refresh, stringResource(R.string.check_now)) }
                }
            }
        }
        if (live != null) item(key = "live") { Box(Modifier.animateItem()) { LiveCard(live, s.accountList.firstOrNull { it.id == live.accountId }, s.games.firstOrNull { it.key == live.gameKey }) } }
        item(key = "summary") { Summary(s, pending.size, connected.isNotEmpty(), upcoming.firstOrNull { (it.startsAt ?: 0) > System.currentTimeMillis() }, unrestricted, onAdd = { adding = true }, act, busy = live != null) }

        item(key = "accounts") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.accounts), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (syncing) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Text("  " + stringResource(R.string.syncing_short), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    else if (connected.isNotEmpty()) TextButton(act.sync, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(stringResource(R.string.sync_libraries)) }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(s.accountList, key = { it.id }) { a -> AccountTile(a, Repo.countryOf(s, a), pending.count { it.first.id == a.id }) { sheetId = a.id } }
                    item(key = "add") { AddTile { adding = true } }
                }
                if (!ClaimEngine.multiAccountSupported()) Text(stringResource(R.string.multi_unsupported), style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
            }
        }

        item(key = "games") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.free_now), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (s.lastErrors.isNotEmpty()) Text(stringResource(R.string.source_error, s.lastErrors.joinToString { it.label() }), style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
                if (current.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val options = listOf(Triple("ALL", R.string.all, current.size))
                    items(options) { (id, l, n) -> FilterChip(filter == id, { filter = id }, label = { Text(stringResource(l) + "  $n") }) }
                    items(Store.entries.filter { st -> current.any { it.store == st } }) { st -> FilterChip(filter == st.name, { filter = if (filter == st.name) "ALL" else st.name }, label = { Text(st.label() + "  " + current.count { it.store == st }) }) }
                    if (current.any { it.isDlc }) item { FilterChip(filter == "DLC", { filter = if (filter == "DLC") "ALL" else "DLC" }, label = { Text(stringResource(R.string.addons) + "  " + current.count { it.isDlc }) }) }
                }
            }
        }
        if (shown.isEmpty()) item(key = "empty") {
            Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.no_free_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.no_free_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(shown.withIndex().toList(), key = { it.value.key }) { (order, g) ->
            val accs = connected.filter { it.store == g.store && g.availableIn(Repo.countryOf(s, it)) }
            GameCard(g, accs.map { it to (s.records[recordKey(it.id, g.key)]?.status ?: ClaimStatus.NEW) },
                onClaim = if (accs.any { !Repo.isDone(s, it, g) }) ({ act.claim(g.key) }) else null, onOpen = { act.open(g) }, onPick = { act.openWith(g) }, modifier = Modifier.animateItem().enter(order), onBase = { act.open(g.copy(pageUrl = g.baseUrl ?: g.pageUrl)) })
        }
        if (upcoming.isNotEmpty()) {
            item(key = "up") { Text(stringResource(R.string.upcoming), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(upcoming, key = { "up_" + it.key }) { g -> UpcomingRow(g) { act.open(g) } }
        }
        item(key = "note") { Text(stringResource(R.string.disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

    if (langOpen) LanguageDialog({ langOpen = false }) { act.language(it); langOpen = false }
    if (adding) ModalBottomSheet(onDismissRequest = { adding = false }, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.add_account), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Store.entries.filter { it in s.settings.enabledStores }.forEach { st ->
                val n = s.accountList.count { it.store == st }
                val can = n == 0 || ClaimEngine.multiAccountSupported()
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(enabled = can) { adding = false; act.addAccount(st) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    StoreBadge(st, 40); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(st.label(), style = MaterialTheme.typography.titleMedium)
                        Text(pluralStringResource(R.plurals.n_accounts, n, n), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (can) Icon(Icons.Default.Add, null, tint = Palette.Accent)
                }
            }
        }
    }
    s.accountList.firstOrNull { it.id == sheetId }?.let { a ->
        ModalBottomSheet(onDismissRequest = { sheetId = null }, containerColor = MaterialTheme.colorScheme.surface) { AccountSheet(a, Repo.countryOf(s, a), act) { sheetId = null } }
    }
}

/** What is waiting, one button for all of it, and whether it also works with the app closed. */
@Composable
private fun Summary(s: State, pending: Int, hasAccounts: Boolean, next: FreeGame?, unrestricted: Boolean, onAdd: () -> Unit, act: HomeActions, busy: Boolean) {
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(Color(0xFF12291F), Color(0xFF101D30)))).aurora().border(1.dp, Color.White.copy(alpha = .06f), shape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (pending > 0) { Text("${androidx.compose.animation.core.animateIntAsState(pending, androidx.compose.animation.core.tween(900), label = "n").value}", fontSize = 46.sp, fontWeight = FontWeight.Black, color = Palette.Accent); Spacer(Modifier.width(14.dp)) }
            Column(Modifier.weight(1f)) {
                Text(when { !hasAccounts -> stringResource(R.string.start_title); pending > 0 -> stringResource(R.string.waiting_title); else -> stringResource(R.string.all_done_title) }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                val sub = when {
                    !hasAccounts -> stringResource(R.string.start_body)
                    next?.startsAt != null -> stringResource(R.string.next_gift_x, shortDate(next.startsAt))
                    else -> null
                }
                if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .75f))
            }
        }
        if (!hasAccounts) Button(onAdd, Modifier.fillMaxWidth().clip(CircleShape).sheen()) { Text(stringResource(R.string.add_account)) }
        else if (pending > 0 && !busy) Button({ act.claim(null) }, Modifier.fillMaxWidth().clip(CircleShape).sheen()) { Text(stringResource(R.string.claim_everything), fontWeight = FontWeight.Bold) }
        val on = s.settings.autoCheck && s.settings.autoClaim
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (!on) Palette.Muted else if (unrestricted) Palette.Accent else Palette.Warn))
            Spacer(Modifier.width(8.dp))
            Text(when {
                !on -> stringResource(R.string.bg_off)
                s.lastBackground == 0L -> stringResource(R.string.bg_on)
                else -> stringResource(R.string.bg_on_last, shortDate(s.lastBackground), s.lastBackgroundClaimed)
            }, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .8f))
        }
        if (on && !unrestricted) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Warn.copy(alpha = .14f)).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.bg_limited), Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
            TextButton(act.allowBackground) { Text(stringResource(R.string.update_allow), color = Palette.Warn) }
        }
    }
}

@Composable
private fun AccountTile(a: Account, country: String, pending: Int, onClick: () -> Unit) {
    Column(Modifier.width(104.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AccountAvatar(a, 52)
        Text(a.title(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(when { !a.connected -> stringResource(R.string.session_expired); pending > 0 -> flagOf(country) + " " + pluralStringResource(R.plurals.n_pending, pending, pending); else -> flagOf(country) + " " + stringResource(R.string.up_to_date_short) },
            style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = when { !a.connected -> Palette.Error; pending > 0 -> Palette.Accent2; else -> Palette.Accent })
    }
}

@Composable
private fun AddTile(onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.width(104.dp).clip(shape).border(1.dp, MaterialTheme.colorScheme.outline, shape).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, null, tint = Palette.Accent) }
        Text(stringResource(R.string.add), style = MaterialTheme.typography.labelLarge)
        Text(Store.entries.joinToString(" · ") { it.name.take(1) + it.name.drop(1).lowercase() }.replace("Gog", "GOG"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountSheet(a: Account, country: String, act: HomeActions, close: () -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccountAvatar(a, 60); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(a.title(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(a.store.label() + " · " + stringResource(if (a.connected) R.string.connected else R.string.session_expired), color = if (a.connected) Palette.Accent else Palette.Error, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Toggle(stringResource(R.string.auto_account), a.autoClaim, stringResource(R.string.auto_account_sub)) { act.auto(a, it) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.region))
                Text(stringResource(if (a.countryManual) R.string.region_manual else if (a.country.isBlank()) R.string.region_default else R.string.region_detected), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton({ choosing = !choosing }) { Text(flagOf(country) + "  " + countryName(country)) }
        }
        if (choosing) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!a.countryManual, { act.country(a, ""); choosing = false }, label = { Text(stringResource(R.string.auto)) })
            (COUNTRIES + country).distinct().forEach { c -> FilterChip(a.countryManual && country == c, { act.country(a, c); choosing = false }, label = { Text(flagOf(c) + " " + c) }) }
        }
        Button({ close(); act.openAccount(a) }, Modifier.fillMaxWidth()) { Text(stringResource(if (a.connected) R.string.open_account else R.string.sign_in_again)) }
    }
}

private data class Mark(val icon: ImageVector, val color: Color)

private fun ClaimStatus.mark(): Mark = when (this) {
    ClaimStatus.CLAIMED, ClaimStatus.ALREADY_OWNED -> Mark(Icons.Default.Check, Palette.Accent)
    ClaimStatus.NEW, ClaimStatus.CLAIMING -> Mark(Icons.Default.Schedule, Palette.Accent2)
    ClaimStatus.FAILED -> Mark(Icons.Default.PriorityHigh, Palette.Error)
    else -> Mark(Icons.Default.PriorityHigh, Palette.Warn)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameCard(g: FreeGame, statuses: List<Pair<Account, ClaimStatus>>, onClaim: (() -> Unit)?, onOpen: () -> Unit, onPick: () -> Unit, modifier: Modifier = Modifier, onBase: () -> Unit = {}) {
    var menu by remember { mutableStateOf(false) }
    Card(modifier, colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(24.dp)) {
        Box {
            GameImage(g, Modifier.fillMaxWidth().aspectRatio(2.14f))
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to MaterialTheme.colorScheme.surface)))
            Row(Modifier.align(Alignment.TopStart).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SolidPill(g.store.label(), g.store.color()); if (g.isDlc) SolidPill(stringResource(R.string.addon), Palette.Warn)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                IconButton({ menu = true }) { Box(Modifier.size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = .55f)), contentAlignment = Alignment.Center) { Icon(Icons.Default.MoreVert, stringResource(R.string.open_with), tint = Color.White, modifier = Modifier.size(18.dp)) } }
                androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                    androidx.compose.material3.DropdownMenuItem({ Text(stringResource(R.string.open)) }, { menu = false; onOpen() }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) })
                    androidx.compose.material3.DropdownMenuItem({ Text(stringResource(R.string.open_with)) }, { menu = false; onPick() })
                }
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(g.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            timeLeft(g.endsAt)?.let { IconLine(Icons.Default.Schedule, it, MaterialTheme.colorScheme.onSurfaceVariant) }
            val lacking = statuses.filter { it.second != ClaimStatus.CLAIMED && it.second != ClaimStatus.ALREADY_OWNED }.map { it.first }
            if (g.baseFree == false && g.baseTitle != null) { if (statuses.isEmpty() || lacking.isNotEmpty()) PaidBase(g, lacking.map { it.country }.filter { it.isNotBlank() }.distinct().ifEmpty { g.basePrices.keys.toList() }, onBase) }
            else if (g.baseTitle != null) IconLine(Icons.Default.Extension, stringResource(when (g.baseFree) { true -> R.string.base_free_x; false -> R.string.base_paid_x; null -> R.string.base_unknown_x }, g.baseTitle), if (g.baseFree == false) Palette.Warn else Palette.Accent2)
            if (statuses.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                statuses.forEach { (a, st) ->
                    val m = st.mark()
                    Row(Modifier.clip(RoundedCornerShape(50)).background(m.color.copy(alpha = .12f)).padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        AccountAvatar(a, 24, badge = false); Spacer(Modifier.width(6.dp))
                        Text(a.title().take(16) + " · " + st.label(), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        Spacer(Modifier.width(4.dp)); Icon(m.icon, null, tint = m.color, modifier = Modifier.size(14.dp))
                    }
                }
            }
            if (onClaim != null) Button(onClaim, Modifier.fillMaxWidth()) { Text(stringResource(R.string.claim), fontWeight = FontWeight.Bold) }
        }
    }
}

/** Paid game an add-on needs, with its price in the store country of each account. Opens the store; never buys. */
@Composable
fun PaidBase(g: FreeGame, countries: List<String>, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Warn.copy(alpha = .1f)).clickable(onClick = onOpen).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        GameImage(g.copy(imageUrl = g.baseImage), Modifier.width(92.dp).aspectRatio(2.14f).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.needs_game), style = MaterialTheme.typography.labelMedium, color = Palette.Warn)
            Text(g.baseTitle ?: "", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            countries.mapNotNull { c -> g.basePrices[c]?.let { c to it } }.forEach { (c, price) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(flagOf(c) + "  " + price, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    g.baseDiscounts[c]?.let { Spacer(Modifier.width(8.dp)); Pill("-$it%", Palette.Accent) }
                }
            }
        }
        Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.open), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun GameImage(g: FreeGame, modifier: Modifier) {
    Box(modifier.background(Brush.linearGradient(listOf(g.store.color().copy(alpha = .35f), MaterialTheme.colorScheme.surfaceVariant)))) {
        if (g.imageUrl != null) AsyncImage(g.imageUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun IconLine(icon: ImageVector, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = color, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(text, style = MaterialTheme.typography.bodySmall, color = color) }
}

/** Label readable on top of any picture. */
@Composable
fun SolidPill(text: String, color: Color) {
    Text(text, color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xE60A0D14)).padding(horizontal = 10.dp, vertical = 5.dp))
}

@Composable
private fun UpcomingRow(g: FreeGame, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onOpen).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        GameImage(g, Modifier.width(104.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(g.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(g.store.label() + (g.startsAt?.let { " · " + stringResource(R.string.starts_x, shortDate(it)) } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun LanguageDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val now = Lang.current().code
    AlertDialog(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface, title = { Text(stringResource(R.string.language)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Lang.all.forEach { o ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (o.code == now) Palette.Accent.copy(alpha = .14f) else MaterialTheme.colorScheme.surfaceVariant).clickable { onPick(o.code) }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(o.flag, fontSize = 24.sp); Spacer(Modifier.width(14.dp))
                        Text(o.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (o.code == now) Icon(Icons.Default.Check, null, tint = Palette.Accent)
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.close)) } })
}
