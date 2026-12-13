package com.rfc12.freegames.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LinearProgressIndicator
import com.rfc12.freegames.BuildConfig
import com.rfc12.freegames.Palette
import com.rfc12.freegames.R
import com.rfc12.freegames.claim.ClaimEngine
import com.rfc12.freegames.data.Browsers
import com.rfc12.freegames.data.Repo
import com.rfc12.freegames.data.UpdateResult
import com.rfc12.freegames.data.isAdult
import com.rfc12.freegames.model.Account
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.FreeGame
import com.rfc12.freegames.model.GameKind
import com.rfc12.freegames.model.Store
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

// ------------------------------------------------------------------ helpers
fun Store.color(): Color = when (this) { Store.EPIC -> Palette.Epic; Store.STEAM -> Palette.Steam; Store.GOG -> Palette.Gog }
fun Store.label(): String = when (this) { Store.EPIC -> "Epic Games"; Store.STEAM -> "Steam"; Store.GOG -> "GOG" }

@Composable
fun ClaimStatus.label(): String = stringResource(when (this) {
    ClaimStatus.NEW -> R.string.st_new; ClaimStatus.CLAIMING -> R.string.st_claiming; ClaimStatus.CLAIMED -> R.string.st_claimed
    ClaimStatus.ALREADY_OWNED -> R.string.st_owned; ClaimStatus.NEEDS_USER -> R.string.st_needs_user
    ClaimStatus.NEEDS_LOGIN -> R.string.st_needs_login; ClaimStatus.FAILED -> R.string.st_failed
})

fun ClaimStatus.color(): Color = when (this) {
    ClaimStatus.CLAIMED, ClaimStatus.ALREADY_OWNED -> Palette.Accent
    ClaimStatus.NEEDS_USER, ClaimStatus.NEEDS_LOGIN, ClaimStatus.CLAIMING -> Palette.Warn
    ClaimStatus.FAILED -> Palette.Error
    ClaimStatus.NEW -> Palette.Accent2
}

@Composable
fun timeLeft(end: Long?): String? {
    end ?: return null
    val ms = end - System.currentTimeMillis()
    if (ms <= 0) return stringResource(R.string.ended)
    val h = ms / 3_600_000; val d = h / 24
    return if (d >= 1) stringResource(R.string.ends_in_dh, d.toInt(), (h % 24).toInt()) else stringResource(R.string.ends_in_h, h.toInt().coerceAtLeast(1))
}

@Composable
fun StoreBadge(store: Store, size: Int = 40) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(store.color().copy(alpha = .16f)).border(1.dp, store.color().copy(alpha = .5f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Text(when (store) { Store.EPIC -> "E"; Store.STEAM -> "S"; Store.GOG -> "G" }, color = store.color(), fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge)
    }
}

/** The account's profile picture (or its initial) with the store badge in the corner. */
@Composable
fun AccountAvatar(a: Account, size: Int = 40) {
    Box(Modifier.size(size.dp)) {
        val shape = CircleShape
        if (a.avatarUrl.isNotBlank()) AsyncImage(a.avatarUrl, a.title(), Modifier.fillMaxSize().clip(shape).border(1.5.dp, a.store.color().copy(alpha = .7f), shape), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize().clip(shape).background(a.store.color().copy(alpha = .18f)).border(1.5.dp, a.store.color().copy(alpha = .6f), shape), contentAlignment = Alignment.Center) {
            Text(a.title().take(1).uppercase(), color = a.store.color(), fontWeight = FontWeight.Black, style = if (size >= 36) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge)
        }
        val b = (size * 0.42f).dp
        Box(Modifier.size(b).align(Alignment.BottomEnd).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(1.5.dp).clip(CircleShape).background(a.store.color()), contentAlignment = Alignment.Center) {
            Text(when (a.store) { Store.EPIC -> "E"; Store.STEAM -> "S"; Store.GOG -> "G" }, color = Color.Black, fontWeight = FontWeight.Black, fontSize = (size * 0.24f).sp)
        }
    }
}

@Composable
fun Pill(text: String, color: Color) {
    Text(text, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = .14f)).padding(horizontal = 10.dp, vertical = 4.dp))
}

@Composable
fun Section(title: String, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

// ------------------------------------------------------------------ root
object R2 { const val HOME = "home"; const val HISTORY = "history"; const val SETTINGS = "settings"; const val CLAIM = "claim?key={key}"; const val LOGIN = "login/{store}?id={id}" }

@Composable
fun AppRoot(openClaim: MutableState<Boolean>, vm: AppViewModel = viewModel()) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
        if (System.currentTimeMillis() - vm.repo.current().lastCheck > 30 * 60_000) vm.refresh()
        vm.checkForUpdates(false)
    }
    LaunchedEffect(openClaim.value) { if (openClaim.value) { openClaim.value = false; nav.navigate("claim") } }
    UpdateDialog(vm)

    val tabs = listOf(Triple(R2.HOME, R.string.tab_launcher, Icons.Default.Home), Triple(R2.HISTORY, R.string.tab_history, Icons.Default.History), Triple(R2.SETTINGS, R.string.tab_settings, Icons.Default.Settings))
    Scaffold(containerColor = MaterialTheme.colorScheme.background, bottomBar = {
        if (tabs.any { it.first == route }) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            tabs.forEach { (r, l, i) ->
                NavigationBarItem(selected = route == r, onClick = { nav.navigate(r) { popUpTo(R2.HOME); launchSingleTop = true } }, icon = { Icon(i, null) }, label = { Text(stringResource(l)) })
            }
        }
    }) { pad ->
        NavHost(nav, R2.HOME, Modifier.padding(pad)) {
            composable(R2.HOME) { Launcher(nav, vm) }
            composable(R2.HISTORY) { HistoryScreen(vm) }
            composable(R2.SETTINGS) { SettingsScreen(vm) }
            composable(R2.CLAIM, arguments = listOf(androidx.navigation.navArgument("key") { type = androidx.navigation.NavType.StringType; nullable = true; defaultValue = null })) { ClaimScreen(nav, vm, it.arguments?.getString("key")) }
            composable(R2.LOGIN, arguments = listOf(androidx.navigation.navArgument("id") { type = androidx.navigation.NavType.StringType; nullable = true; defaultValue = null })) { LoginScreen(nav, vm, Store.valueOf(it.arguments?.getString("store") ?: "EPIC"), it.arguments?.getString("id")) }
        }
    }
}

// ------------------------------------------------------------------ launcher
@Composable
fun Launcher(nav: NavController, vm: AppViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    LaunchedEffect(s.games.size, s.accountList.count { it.connected }) { if (s.games.isNotEmpty() && s.accountList.any { it.connected }) vm.syncLibraries(auto = true) }
    val context = LocalContext.current
    var pickFor by remember { mutableStateOf<FreeGame?>(null) }
    val current = s.games.filter { it.kind == GameKind.FREE_TO_KEEP && it.store in s.settings.enabledStores && (s.settings.includeDlc || !it.isDlc) }
    val upcoming = s.games.filter { it.kind == GameKind.UPCOMING && it.store in s.settings.enabledStores }
    val pending = Repo.pending(s)
    val connectedStores = s.accountList.filter { it.connected }.map { it.store }.toSet()

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Free Games", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
                    Text("Claimer", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, color = Palette.Accent)
                }
                if (refreshing) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                else IconButton({ vm.refresh() }) { Icon(Icons.Default.Refresh, stringResource(R.string.check_now)) }
            }
            Text(
                if (s.lastCheck == 0L) stringResource(R.string.never_checked) else stringResource(R.string.last_check_x, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(s.lastCheck))) +
                    if (s.settings.autoCheck) " · " + stringResource(R.string.every_n_hours, s.settings.intervalHours) else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (s.lastErrors.isNotEmpty()) Text(stringResource(R.string.source_error, s.lastErrors.joinToString { it.label() }), style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
        }
        item { Section(stringResource(R.string.accounts)) }
        if (!ClaimEngine.multiAccountSupported()) item { Text(stringResource(R.string.multi_unsupported), style = MaterialTheme.typography.bodySmall, color = Palette.Warn) }
        items(Store.entries.toList(), key = { "acc_" + it.name }) { st ->
            StoreAccounts(st, s.accountList.filter { it.store == st }, st in s.settings.enabledStores,
                onAdd = { nav.navigate("login/${st.name}") },
                onManage = { a -> nav.navigate("login/${st.name}?id=${a.id}") },
                onAuto = { a, on -> vm.setAccount(a.copy(autoClaim = on)) })
        }
        item {
            Section(stringResource(R.string.free_now)) {
                if (syncing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else if (s.accountList.any { it.connected }) TextButton({ vm.syncLibraries() }) { Text(stringResource(R.string.sync_libraries)) }
                if (pending.isNotEmpty()) Button({ nav.navigate("claim") }) { Text(stringResource(R.string.claim_all_n, pending.size)) }
            }
            if (syncing) Text(stringResource(R.string.syncing_libraries), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (current.isEmpty()) item {
            Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.no_free_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.no_free_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(current, key = { it.key }) { g ->
            val accs = s.accountList.filter { it.store == g.store && it.connected }
            GameCard(g, accs.map { a -> a.title() to (s.records[com.rfc12.freegames.model.recordKey(a.id, g.key)]?.status ?: ClaimStatus.NEW) },
                onClaim = if (g.store in connectedStores && accs.any { !Repo.isDone(s, it, g) }) ({ nav.navigate("claim?key=" + Uri.encode(g.key)) }) else null,
                onOpen = { Browsers.open(context, g.pageUrl, s.settings.browserPackage) },
                onPick = { pickFor = g })
        }
        if (upcoming.isNotEmpty()) {
            item { Section(stringResource(R.string.upcoming)) }
            items(upcoming, key = { it.key }) { g -> GameCard(g, emptyList(), onClaim = null, onOpen = { Browsers.open(context, g.pageUrl, s.settings.browserPackage) }, onPick = { pickFor = g }) }
        }
        item { Text(stringResource(R.string.disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    pickFor?.let { g -> BrowserPicker(onDismiss = { pickFor = null }) { pkg -> Browsers.open(context, g.pageUrl, pkg); pickFor = null } }
}

@Composable
fun StoreAccounts(store: Store, accounts: List<Account>, enabled: Boolean, onAdd: () -> Unit, onManage: (Account) -> Unit, onAuto: (Account, Boolean) -> Unit) {
    val canAdd = enabled && (accounts.isEmpty() || ClaimEngine.multiAccountSupported())
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StoreBadge(store); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(store.label(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(if (!enabled) stringResource(R.string.store_disabled) else pluralStringResource(R.plurals.n_accounts, accounts.size, accounts.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (canAdd) Button(onAdd) { Text(stringResource(if (accounts.isEmpty()) R.string.connect else R.string.add_account)) }
            }
            accounts.forEach { a ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    AccountAvatar(a, 34)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.title(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(if (a.connected) R.string.connected else R.string.session_expired), style = MaterialTheme.typography.bodySmall, color = if (a.connected) Palette.Accent else Palette.Error)
                    }
                    Text(stringResource(R.string.auto), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Switch(a.autoClaim, { onAuto(a, it) }, Modifier.padding(horizontal = 4.dp))
                    TextButton({ onManage(a) }) { Text(stringResource(R.string.manage)) }
                }
            }
        }
    }
}

@Composable
fun GameCard(g: FreeGame, statuses: List<Pair<String, ClaimStatus>>, onClaim: (() -> Unit)?, onOpen: () -> Unit, onPick: () -> Unit) {
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
        Column {
            if (g.imageUrl != null) AsyncImage(g.imageUrl, g.title, Modifier.fillMaxWidth().aspectRatio(16f / 7f), contentScale = ContentScale.Crop)
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(g.store.label(), g.store.color())
                    if (g.isDlc) Pill("DLC", Palette.Muted)
                    if (g.kind == GameKind.UPCOMING) Pill(stringResource(R.string.soon), Palette.Accent2)
                }
                Text(g.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val left = if (g.kind == GameKind.UPCOMING) g.startsAt?.let { stringResource(R.string.starts_x, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))) } else timeLeft(g.endsAt)
                left?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                statuses.forEach { (name, st) -> Row(verticalAlignment = Alignment.CenterVertically) { Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis); Pill(st.label(), st.color()) } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onClaim != null) Button(onClaim) { Text(stringResource(R.string.claim)) }
                    FilledTonalButton(onOpen) { Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp)); Text(" " + stringResource(R.string.open)) }
                    TextButton(onPick) { Text(stringResource(R.string.open_with)) }
                }
            }
        }
    }
}

@Composable
fun BrowserPicker(onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val context = LocalContext.current
    val list = remember { Browsers.installed(context) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.choose_browser)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (list.isEmpty()) Text(stringResource(R.string.no_browsers))
                list.forEach { b -> TextButton({ onPick(b.packageName) }, Modifier.fillMaxWidth()) { Text(b.label, Modifier.fillMaxWidth()) } }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } })
}

// ------------------------------------------------------------------ login
@Composable
fun LoginScreen(nav: NavController, vm: AppViewModel, store: Store, accountId: String?) {
    val context = LocalContext.current
    val engine = remember { ClaimEngine(context) }
    val scope = rememberCoroutineScope()
    val s by vm.state.collectAsStateWithLifecycle()
    val account = remember { s.accountList.firstOrNull { it.id == accountId } ?: vm.newAccount(store) }
    val existing = s.accountList.any { it.id == account.id }
    var web by remember { mutableStateOf<WebView?>(null) }
    var checking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var confirmOut by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { web?.destroy() } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            StoreBadge(store, 32); Spacer(Modifier.width(8.dp))
            Text(if (existing) account.title() else stringResource(R.string.new_account_x, store.label()), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (existing) TextButton({ confirmOut = true }) { Text(stringResource(R.string.remove), color = Palette.Error) }
            Button(enabled = !checking, onClick = {
                val w = web ?: return@Button
                checking = true; failed = false
                scope.launch {
                    val checked = engine.checkAccount(w, account)
                    checking = false
                    if (checked.connected || existing) { vm.setAccount(checked); nav.popBackStack() } else failed = true
                }
            }) { Text(stringResource(if (checking) R.string.checking else R.string.done)) }
        }
        Text(stringResource(if (failed) R.string.login_not_detected else R.string.login_hint), style = MaterialTheme.typography.bodySmall, color = if (failed) Palette.Warn else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp))
        AndroidView(factory = { c -> WebView(c).also { ClaimEngine.configure(it, account.profile); it.webViewClient = android.webkit.WebViewClient(); it.loadUrl(if (existing) store.accountUrl else store.loginUrl); web = it } }, modifier = Modifier.fillMaxSize().padding(top = 6.dp))
    }
    if (confirmOut) AlertDialog(onDismissRequest = { confirmOut = false }, title = { Text(stringResource(R.string.remove)) }, text = { Text(stringResource(R.string.sign_out_body, account.title())) },
        confirmButton = { TextButton({ vm.removeAccount(account); confirmOut = false; nav.popBackStack() }) { Text(stringResource(R.string.remove), color = Palette.Error) } },
        dismissButton = { TextButton({ confirmOut = false }) { Text(stringResource(R.string.cancel)) } })
}

// ------------------------------------------------------------------ claim
@Composable
fun ClaimScreen(nav: NavController, vm: AppViewModel, key: String?) {
    val context = LocalContext.current
    val engine = remember { ClaimEngine(context) }
    val s by vm.state.collectAsStateWithLifecycle()
    val targets = remember { Repo.pending(s).filter { key == null || it.second.key == key } }
    val results = remember { mutableStateListOf<Triple<Account, FreeGame, ClaimStatus>>() }
    var idx by remember { mutableIntStateOf(0) }
    var token by remember { mutableStateOf("") }
    var waitingUser by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }
    val webs = remember { mutableMapOf<String, WebView>() }
    DisposableEffect(Unit) { onDispose { webs.values.forEach { it.destroy() }; vm.clearStale() } }
    val current = targets.getOrNull(idx)
    var webReady by remember { mutableStateOf<String?>(null) }
    var showPage by remember { mutableStateOf(false) }

    LaunchedEffect(webReady, idx, resumeTick) {
        val (a, g) = current ?: return@LaunchedEffect
        val w = webs[a.id] ?: return@LaunchedEffect
        waitingUser = false
        vm.repo.record(a, g, ClaimStatus.CLAIMING)
        // Interactive: if the store shows a real challenge, wait for the user and continue automatically.
        val out = engine.claim(w, g, reload = resumeTick == 0, interactive = true, adult = vm.repo.current().settings.isAdult(), birthDate = vm.repo.current().settings.birthDate, profile = a.profile) { token = it }
        vm.repo.record(a, g, out.status, out.detail)
        if (out.status == ClaimStatus.NEEDS_USER || out.status == ClaimStatus.NEEDS_LOGIN) { waitingUser = true; return@LaunchedEffect }
        results += Triple(a, g, out.status)
        resumeTick = 0; idx++
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Text(stringResource(R.string.claiming_x_of_y, (idx + 1).coerceAtMost(targets.size), targets.size), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            val scope = rememberCoroutineScope()
            val copied = stringResource(R.string.diag_copied)
            if (current != null) TextButton({
                val w = webs[current.first.id] ?: return@TextButton
                scope.launch {
                    val text = "Free Games Claimer ${BuildConfig.VERSION_NAME} · ${current.second.store} · ${tokenLabelRaw(token)}\n" + engine.diagnose(w, current.second.store)
                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("diagnostic", text))
                    android.widget.Toast.makeText(context, copied, android.widget.Toast.LENGTH_SHORT).show()
                }
            }) { Text(stringResource(R.string.diag_copy)) }
        }
        if (current == null) {
            LaunchedEffect(Unit) { if (targets.isNotEmpty()) vm.syncLibraries() }
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (targets.isEmpty()) R.string.nothing_to_claim else R.string.claim_finished), style = MaterialTheme.typography.headlineSmall)
                results.forEach { (a, g, st) -> Row(verticalAlignment = Alignment.CenterVertically) { AccountAvatar(a, 30); Spacer(Modifier.width(10.dp)); Column(Modifier.weight(1f)) { Text(g.title, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(a.title(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Pill(st.label(), st.color()) } }
                Button({ nav.popBackStack() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.done)) }
            }
        } else {
            val (a, g) = current
            Column(Modifier.padding(horizontal = 14.dp)) {
                Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(22.dp)) {
                    Box {
                        if (g.imageUrl != null) AsyncImage(g.imageUrl, g.title, Modifier.fillMaxWidth().aspectRatio(16f / 6f), contentScale = ContentScale.Crop)
                        else Box(Modifier.fillMaxWidth().aspectRatio(16f / 6f).background(g.store.color().copy(alpha = .15f)))
                        Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.surface))))
                        Row(Modifier.align(Alignment.TopStart).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Pill(g.store.label(), g.store.color()); if (g.isDlc) Pill("DLC", Palette.Muted) }
                    }
                    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(g.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AccountAvatar(a, 30); Spacer(Modifier.width(8.dp))
                            Text(a.title(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!waitingUser) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = g.store.color())
                        }
                        ClaimSteps(g.store, token, attention = waitingUser || token in setOf("CAPTCHA", "LOGIN", "AGE", "CONFIRM"), key = "${a.id}|${g.key}")
                        Text(tokenLabel(token), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (token == "AGE" && s.settings.birthDate.isBlank()) Text(stringResource(R.string.age_needs_birthdate), style = MaterialTheme.typography.bodySmall, color = Palette.Warn, modifier = Modifier.padding(vertical = 4.dp))
                if (!waitingUser && token in setOf("CAPTCHA", "LOGIN", "AGE", "CONFIRM")) Text(stringResource(R.string.solve_and_wait), style = MaterialTheme.typography.bodySmall, color = Palette.Warn, modifier = Modifier.padding(vertical = 4.dp))
                if (waitingUser) {
                    val st = s.records[com.rfc12.freegames.model.recordKey(a.id, g.key)]
                    Card(colors = CardDefaults.cardColors(Palette.Warn.copy(alpha = .14f)), modifier = Modifier.padding(vertical = 8.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(stringResource(if (st?.status == ClaimStatus.NEEDS_LOGIN) R.string.need_login_body else R.string.need_user_body), color = Palette.Warn)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button({ resumeTick++ }) { Text(stringResource(R.string.continue_)) }
                                OutlinedButton({ results += Triple(a, g, st?.status ?: ClaimStatus.FAILED); resumeTick = 0; idx++ }) { Text(stringResource(R.string.skip)) }
                            }
                        }
                    }
                }
            }
            val needsYou = waitingUser || token in setOf("CAPTCHA", "LOGIN", "AGE", "CONFIRM")
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.queue), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!needsYou) TextButton({ showPage = !showPage }) { Text(stringResource(if (showPage) R.string.hide_page else R.string.show_page)) }
            }
            Box(Modifier.fillMaxSize().padding(top = 4.dp)) {
                // A separate WebView per account so each one uses its own isolated profile.
                // It stays laid out full size (pages need a real viewport) even when covered.
                androidx.compose.runtime.key(a.id) {
                    AndroidView(factory = { c -> (webs[a.id] ?: WebView(c).also { ClaimEngine.configure(it, a.profile); webs[a.id] = it }).also { webReady = a.id } },
                        modifier = Modifier.fillMaxSize())
                }
                if (!needsYou && !showPage) LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(targets.indices.toList()) { i ->
                        val (ta, tg) = targets[i]
                        val st = results.firstOrNull { it.first.id == ta.id && it.second.key == tg.key }?.third
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (tg.imageUrl != null) AsyncImage(tg.imageUrl, tg.title, Modifier.width(76.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                            else StoreBadge(tg.store, 40)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(tg.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(verticalAlignment = Alignment.CenterVertically) { AccountAvatar(ta, 18); Spacer(Modifier.width(6.dp)); Text(ta.title(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                            }
                            when {
                                st != null -> Pill(st.label(), st.color())
                                i == idx -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                else -> Pill(stringResource(R.string.queued), Palette.Muted)
                            }
                        }
                    }
                }
            }
        }
    }
}

fun tokenLabelRaw(t: String) = t.ifBlank { "WAIT" }

/** Store-specific steps of a claim, lit in real time from the engine's tokens, with an elapsed-time counter. */
@Composable
fun ClaimSteps(store: Store, token: String, attention: Boolean, key: String) {
    val steps = when (store) {
        Store.STEAM -> listOf(R.string.st_open, R.string.st_license, R.string.st_library)
        Store.EPIC -> listOf(R.string.st_open, R.string.st_get, R.string.st_checkout, R.string.st_library)
        Store.GOG -> listOf(R.string.st_open, R.string.st_claim, R.string.st_library)
    }
    // Highest step reached so far (never goes backwards while the same game is being claimed).
    var reached by remember(key) { mutableIntStateOf(0) }
    val now = when (token) {
        "DONE", "OWNED" -> steps.size
        "VERIFY" -> steps.size - 1
        "PROCESSING", "ORDERED" -> steps.size - 1
        "ADDING" -> 1
        "CLICKED" -> 1
        "CONFIRM" -> if (store == Store.EPIC) 2 else 1
        else -> 0
    }
    if (now > reached) reached = now
    var seconds by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key) { while (true) { kotlinx.coroutines.delay(1000); seconds++ } }
    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "p").animateFloat(initialValue = .35f, targetValue = 1f, animationSpec =
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(700), androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEachIndexed { i, _ ->
                val c = when {
                    i < reached -> Palette.Accent
                    i == reached && attention -> Palette.Warn.copy(alpha = pulse)
                    i == reached -> store.color().copy(alpha = pulse)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(50)).background(c))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEachIndexed { i, r ->
                Text(stringResource(r), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                    color = if (i <= reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (i == reached) FontWeight.Bold else FontWeight.Normal)
            }
            Text("${seconds}s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun tokenLabel(t: String): String = if (t.startsWith("ERR:")) stringResource(R.string.tk_error, t.removePrefix("ERR:").take(80)) else stringResource(when (t) {
    "FALLBACK" -> R.string.tk_fallback; "VERIFY" -> R.string.tk_verify; "LOAD" -> R.string.tk_wait; "ADDING" -> R.string.tk_adding
    "CLICKED", "PROCESSING" -> R.string.tk_clicked; "LOGIN" -> R.string.tk_login; "CAPTCHA" -> R.string.tk_captcha; "CONFIRM" -> R.string.tk_confirm; "OWNED" -> R.string.tk_owned
    "DONE" -> R.string.tk_done; "AGE" -> R.string.tk_age; "NONE" -> R.string.tk_none; else -> R.string.tk_wait
})

// ------------------------------------------------------------------ history
@Composable
fun HistoryScreen(vm: AppViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Section(stringResource(R.string.tab_history)) { if (s.history.isNotEmpty()) TextButton({ vm.clearHistory() }) { Text(stringResource(R.string.clear)) } }
            val claimed = s.history.filter { it.status == ClaimStatus.CLAIMED }.distinctBy { it.key }.size
            Text(pluralStringResource(R.plurals.claimed_total, claimed, claimed), color = Palette.Accent)
        }
        if (s.history.isEmpty()) item { Text(stringResource(R.string.no_history), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(s.history.filter { it.status != ClaimStatus.CLAIMING }) { r ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                StoreBadge(r.store, 32); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(r.at)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Pill(r.status.label(), r.status.color())
            }
        }
    }
}

// ------------------------------------------------------------------ settings
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val st = s.settings
    val context = LocalContext.current
    var pick by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }
    val browsers = remember { Browsers.installed(context) }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Group(stringResource(R.string.stores)) {
            Store.entries.forEach { store -> Toggle(store.label(), store in st.enabledStores) { vm.storeEnabled(store, it) } }
            Toggle(stringResource(R.string.include_dlc), st.includeDlc) { v -> vm.settings { it.copy(includeDlc = v) } }
            // Date of birth: answers the stores' age checks with the user's real date (like browser autofill).
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.birth_date))
                    Text(st.birthDate.ifBlank { stringResource(R.string.birth_date_unset) }, style = MaterialTheme.typography.bodySmall, color = if (st.birthDate.isBlank()) Palette.Warn else Palette.Accent)
                    Text(stringResource(R.string.birth_date_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton({
                    val init = runCatching { java.time.LocalDate.parse(st.birthDate) }.getOrDefault(java.time.LocalDate.now().minusYears(25))
                    android.app.DatePickerDialog(context, { _, y, m, d -> vm.settings { it.copy(birthDate = "%04d-%02d-%02d".format(y, m + 1, d)) } }, init.year, init.monthValue - 1, init.dayOfMonth)
                        .apply { datePicker.maxDate = System.currentTimeMillis() }.show()
                }) { Text(stringResource(if (st.birthDate.isBlank()) R.string.set else R.string.change)) }
            }
        }
        Group(stringResource(R.string.background)) {
            Toggle(stringResource(R.string.auto_check), st.autoCheck, stringResource(R.string.auto_check_sub)) { v -> vm.settings { it.copy(autoCheck = v) } }
            if (st.autoCheck) {
                Text(stringResource(R.string.interval), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(6, 12, 24).forEach { h -> FilterChip(st.intervalHours == h, { vm.settings { it.copy(intervalHours = h) } }, label = { Text(stringResource(R.string.every_n_hours, h)) }) }
                }
                Toggle(stringResource(R.string.wifi_only), st.wifiOnly) { v -> vm.settings { it.copy(wifiOnly = v) } }
                Toggle(stringResource(R.string.auto_claim), st.autoClaim, stringResource(R.string.auto_claim_sub)) { v -> vm.settings { it.copy(autoClaim = v) } }
            }
            Toggle(stringResource(R.string.notifications), st.notify) { v -> vm.settings { it.copy(notify = v) } }
            Text(stringResource(R.string.battery_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Group(stringResource(R.string.browser)) {
            Text(stringResource(R.string.browser_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(st.browserPackage?.let { p -> browsers.firstOrNull { it.packageName == p }?.label ?: p } ?: stringResource(R.string.system_default), style = MaterialTheme.typography.titleMedium, color = Palette.Accent2)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ pick = true }) { Text(stringResource(R.string.change)) }
                if (st.browserPackage != null) TextButton({ vm.settings { it.copy(browserPackage = null) } }) { Text(stringResource(R.string.system_default)) }
            }
            Text(stringResource(R.string.n_browsers, browsers.size) + ": " + browsers.joinToString { it.label }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Group(stringResource(R.string.region)) {
            Text(stringResource(R.string.region_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("CO", "MX", "AR", "CL", "PE", "ES", "US", "BR", "FR", "JP") + st.country).distinct().forEach { c -> FilterChip(st.country == c, { vm.settings { it.copy(country = c) }; vm.refresh() }, label = { Text(c) }) }
            }
        }
        Group(stringResource(R.string.updates)) {
            Toggle(stringResource(R.string.check_updates), st.checkUpdates, stringResource(R.string.check_updates_sub)) { v -> vm.settings { it.copy(checkUpdates = v) } }
            TextButton({ vm.checkForUpdates(true) }) { Text(stringResource(R.string.check_now)) }
        }
        Group(stringResource(R.string.privacy)) {
            Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ confirmWipe = true }) { Text(stringResource(R.string.wipe), color = Palette.Error) }
        }
        Group(stringResource(R.string.about)) {
            Text("v" + BuildConfig.VERSION_NAME + " · AGPL-3.0", style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ Browsers.open(context, "https://github.com/RFC12/free-games-claimer-android", st.browserPackage) }) { Text("GitHub") }
        }
    }
    if (pick) BrowserPicker(onDismiss = { pick = false }) { pkg -> vm.settings { it.copy(browserPackage = pkg) }; pick = false }
    if (confirmWipe) AlertDialog(onDismissRequest = { confirmWipe = false }, title = { Text(stringResource(R.string.wipe)) }, text = { Text(stringResource(R.string.wipe_body)) },
        confirmButton = { TextButton({
            val e = ClaimEngine(context); s.accountList.forEach { e.signOut(it.store, it.profile) }; Store.entries.forEach { e.signOut(it) }
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
            android.webkit.WebStorage.getInstance().deleteAllData()
            vm.wipe(); confirmWipe = false
        }) { Text(stringResource(R.string.wipe), color = Palette.Error) } },
        dismissButton = { TextButton({ confirmWipe = false }) { Text(stringResource(R.string.cancel)) } })
}

@Composable
fun Group(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Palette.Accent)
            content()
        }
    }
}

@Composable
fun Toggle(title: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, null)
    }
}

@Composable
fun UpdateDialog(vm: AppViewModel) {
    val r by vm.update.collectAsStateWithLifecycle()
    val st by com.rfc12.freegames.data.AppUpdater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    when (val u = r) {
        is UpdateResult.Available -> AlertDialog(
            onDismissRequest = { if (st !is com.rfc12.freegames.data.UpdateState.Downloading && st !is com.rfc12.freegames.data.UpdateState.Installing) vm.update.value = null },
            title = { Text(stringResource(R.string.update_title)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.update_body, u.info.version, BuildConfig.VERSION_NAME))
                when (val x = st) {
                    is com.rfc12.freegames.data.UpdateState.Downloading -> { Text(stringResource(R.string.update_downloading, (x.progress * 100).toInt())); androidx.compose.material3.LinearProgressIndicator(progress = { x.progress }, modifier = Modifier.fillMaxWidth()) }
                    com.rfc12.freegames.data.UpdateState.Installing -> { Text(stringResource(R.string.update_installing)); androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    com.rfc12.freegames.data.UpdateState.NeedsPermission -> Text(stringResource(R.string.update_permission), color = Palette.Warn)
                    is com.rfc12.freegames.data.UpdateState.Error -> Text(stringResource(R.string.update_failed, x.reason), color = Palette.Error)
                    else -> if (u.info.notes.isNotBlank()) Text(u.info.notes, style = MaterialTheme.typography.bodySmall)
                }
            } },
            confirmButton = {
                when (st) {
                    com.rfc12.freegames.data.UpdateState.NeedsPermission -> TextButton({
                        runCatching { context.startActivity(com.rfc12.freegames.data.AppUpdater.permissionIntent(context)) }
                        com.rfc12.freegames.data.AppUpdater.state.value = com.rfc12.freegames.data.UpdateState.Idle
                    }) { Text(stringResource(R.string.update_allow)) }
                    is com.rfc12.freegames.data.UpdateState.Downloading, com.rfc12.freegames.data.UpdateState.Installing -> Unit
                    else -> TextButton({ scope.launch { com.rfc12.freegames.data.AppUpdater.downloadAndInstall(context.applicationContext, u.info.downloadUrl) } }) { Text(stringResource(R.string.update_install)) }
                }
            },
            dismissButton = { if (st !is com.rfc12.freegames.data.UpdateState.Downloading && st !is com.rfc12.freegames.data.UpdateState.Installing) Column {
                TextButton({ vm.update.value = null }) { Text(stringResource(R.string.update_later)) }
                TextButton({ vm.skipVersion(u.info.version) }) { Text(stringResource(R.string.update_skip)) }
            } },
        )
        UpdateResult.UpToDate, UpdateResult.Failed -> AlertDialog(
            onDismissRequest = { vm.update.value = null },
            text = { Text(stringResource(if (u == UpdateResult.UpToDate) R.string.up_to_date else R.string.update_error)) },
            confirmButton = { TextButton({ vm.update.value = null }) { Text(stringResource(R.string.close)) } })
        null -> Unit
    }
}
