package com.rfc12.freegames.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.WebView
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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.lifecycle.repeatOnLifecycle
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
    ClaimStatus.NEEDS_LOGIN -> R.string.st_needs_login; ClaimStatus.FAILED -> R.string.st_failed; ClaimStatus.NEEDS_BASE -> R.string.st_needs_base
})

fun ClaimStatus.color(): Color = when (this) {
    ClaimStatus.CLAIMED, ClaimStatus.ALREADY_OWNED -> Palette.Accent
    ClaimStatus.NEEDS_USER, ClaimStatus.NEEDS_LOGIN, ClaimStatus.CLAIMING, ClaimStatus.NEEDS_BASE -> Palette.Warn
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
fun AccountAvatar(a: Account, size: Int = 40, badge: Boolean = true) {
    Box(Modifier.size(size.dp)) {
        val shape = CircleShape
        if (a.avatarUrl.isNotBlank()) AsyncImage(a.avatarUrl, a.title(), Modifier.fillMaxSize().clip(shape).border(1.5.dp, a.store.color().copy(alpha = .7f), shape), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize().clip(shape).background(a.store.color().copy(alpha = .18f)).border(1.5.dp, a.store.color().copy(alpha = .6f), shape), contentAlignment = Alignment.Center) {
            Text(a.title().take(1).uppercase(), color = a.store.color(), fontWeight = FontWeight.Black, style = if (size >= 36) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge)
        }
        val b = (size * 0.42f).dp
        if (badge) Box(Modifier.size(b).align(Alignment.BottomEnd).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(1.5.dp).clip(CircleShape).background(a.store.color()), contentAlignment = Alignment.Center) {
            Text(when (a.store) { Store.EPIC -> "E"; Store.STEAM -> "S"; Store.GOG -> "G" }, color = Color.Black, fontWeight = FontWeight.Black, fontSize = (if (size >= 40) size * 0.22f else 0.1f).sp)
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
    // Everything refreshes by itself while the app is open.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { while (true) { runCatching { vm.tick() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }; kotlinx.coroutines.delay(60_000) } } }
    LaunchedEffect(openClaim.value) { if (openClaim.value) { openClaim.value = false; nav.navigate("claim") } }
    UpdateDialog(vm)
    if (route == R2.HOME && !openClaim.value) SetupDialog(vm)

    val tabs = listOf(Triple(R2.HOME, R.string.tab_launcher, Icons.Default.Home), Triple(R2.HISTORY, R.string.tab_history, Icons.Default.History), Triple(R2.SETTINGS, R.string.tab_settings, Icons.Default.Settings))
    Scaffold(containerColor = MaterialTheme.colorScheme.background, bottomBar = {
        if (tabs.any { it.first == route }) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            tabs.forEach { (r, l, i) ->
                NavigationBarItem(selected = route == r, onClick = { nav.navigate(r) { popUpTo(R2.HOME); launchSingleTop = true } }, icon = { Icon(i, null) }, label = { Text(stringResource(l)) })
            }
        }
    }) { pad ->
        Column(Modifier.padding(pad).consumeWindowInsets(pad)) {
        UpdateBanner()
        NavHost(nav, R2.HOME, Modifier.weight(1f)) {
            composable(R2.HOME) { Launcher(nav, vm) }
            composable(R2.HISTORY) { HistoryScreen(vm) }
            composable(R2.SETTINGS) { SettingsScreen(vm) }
            composable(R2.CLAIM, arguments = listOf(androidx.navigation.navArgument("key") { type = androidx.navigation.NavType.StringType; nullable = true; defaultValue = null })) { ClaimScreen(nav, vm, it.arguments?.getString("key")) }
            composable(R2.LOGIN, arguments = listOf(androidx.navigation.navArgument("id") { type = androidx.navigation.NavType.StringType; nullable = true; defaultValue = null })) { LoginScreen(nav, vm, Store.valueOf(it.arguments?.getString("store") ?: "EPIC"), it.arguments?.getString("id")) }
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
    val wasIn = remember { existing && account.connected }
    fun check(w: WebView) {
        if (checking) return
        checking = true; failed = false
        scope.launch {
            val checked = engine.checkAccount(w, account)
            checking = false
            if (checked.connected) { vm.signedIn(checked); nav.popBackStack() } else failed = true
        }
    }
    // Finishes by itself as soon as the store shows a signed-in page.
    LaunchedEffect(web, checking) {
        val w = web ?: return@LaunchedEffect
        if (wasIn || checking) return@LaunchedEffect
        while (true) { kotlinx.coroutines.delay(1200); if (engine.looksSignedIn(w, store)) { check(w); return@LaunchedEffect } }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            StoreBadge(store, 32); Spacer(Modifier.width(8.dp))
            Text(if (existing) account.title() else stringResource(R.string.new_account_x, store.label()), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (existing) TextButton({ confirmOut = true }) { Text(stringResource(R.string.remove), color = Palette.Error) }
            if (checking) CircularProgressIndicator(Modifier.padding(horizontal = 14.dp).size(22.dp), strokeWidth = 2.5.dp)
        }
        Text(stringResource(if (checking) R.string.login_checking else if (failed) R.string.login_not_detected else R.string.login_hint), style = MaterialTheme.typography.bodySmall, color = if (failed) Palette.Warn else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp))
        Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { c -> WebView(c).also { ClaimEngine.configure(it, account.profile); it.webViewClient = android.webkit.WebViewClient(); it.loadUrl(if (existing) store.accountUrl else store.loginUrl); web = it } }, modifier = Modifier.fillMaxSize().padding(top = 6.dp))
        if (checking) Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).aurora(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.halo(store.color(), true)) { StoreBadge(store, 72) }
            Spacer(Modifier.height(28.dp)); Text(stringResource(R.string.login_checking), style = MaterialTheme.typography.titleMedium)
        }
        }
    }
    if (confirmOut) AlertDialog(onDismissRequest = { confirmOut = false }, title = { Text(stringResource(R.string.remove)) }, text = { Text(stringResource(R.string.sign_out_body, account.title())) },
        confirmButton = { TextButton({ vm.removeAccount(account); confirmOut = false; nav.popBackStack() }) { Text(stringResource(R.string.remove), color = Palette.Error) } },
        dismissButton = { TextButton({ confirmOut = false }) { Text(stringResource(R.string.cancel)) } })
}

// ------------------------------------------------------------------ history
@Composable
fun HistoryScreen(vm: AppViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        var langOpen by remember { mutableStateOf(false) }
        Group(stringResource(R.string.language)) {
            val l = com.rfc12.freegames.data.Lang.current()
            OutlinedButton({ langOpen = true }) { Text(l.flag + "  " + l.label) }
        }
        if (langOpen) LanguageDialog({ langOpen = false }) { vm.setLanguage(it); langOpen = false }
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
                    listOf(3, 6, 12, 24).forEach { h -> FilterChip(st.intervalHours == h, { vm.settings { it.copy(intervalHours = h) } }, label = { Text(stringResource(R.string.every_n_hours, h)) }) }
                }
                Toggle(stringResource(R.string.wifi_only), st.wifiOnly) { v -> vm.settings { it.copy(wifiOnly = v) } }
                Toggle(stringResource(R.string.auto_claim), st.autoClaim, stringResource(R.string.auto_claim_sub)) { v -> vm.settings { it.copy(autoClaim = v) } }
            }
            Toggle(stringResource(R.string.notifications), st.notify) { v -> vm.settings { it.copy(notify = v) } }
            val free = remember { com.rfc12.freegames.data.Background.unrestricted(context) }
            if (!free) OutlinedButton({ com.rfc12.freegames.data.Background.askUnrestricted(context) }) { Text(stringResource(R.string.bg_allow)) }
            if (com.rfc12.freegames.data.Background.hasAutostart()) {
                Text(stringResource(R.string.autostart_note), style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
                OutlinedButton({ com.rfc12.freegames.data.Background.openAutostart(context) }) { Text(stringResource(R.string.autostart_open)) }
            }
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
            FilterChip(st.countryAuto, { vm.autoRegion() }, label = { Text(stringResource(R.string.auto) + if (st.countryAuto) " · " + com.rfc12.freegames.data.flagOf(st.country) + " " + com.rfc12.freegames.data.countryName(st.country) else "") })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (COUNTRIES + st.country).distinct().forEach { c -> FilterChip(!st.countryAuto && st.country == c, { vm.settings { it.copy(country = c, countryAuto = false) }; vm.refresh() }, label = { Text(com.rfc12.freegames.data.flagOf(c) + " " + c) }) }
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ Browsers.open(context, "https://github.com/vogler/free-games-claimer", st.browserPackage) }) { Text("vogler · PC") }
                OutlinedButton({ Browsers.open(context, "https://github.com/RFC12/free-games-claimer-android", st.browserPackage) }) { Text("RFC12 · Android") }
            }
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
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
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
            text = { Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.update_body, u.info.version, BuildConfig.VERSION_NAME))
                when (val x = st) {
                    is com.rfc12.freegames.data.UpdateState.Downloading -> { Text(stringResource(R.string.update_downloading, (x.progress * 100).toInt())); androidx.compose.material3.LinearProgressIndicator(progress = { x.progress }, modifier = Modifier.fillMaxWidth()) }
                    com.rfc12.freegames.data.UpdateState.Installing -> { Text(stringResource(R.string.update_installing)); androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    com.rfc12.freegames.data.UpdateState.NeedsPermission -> Text(stringResource(R.string.update_permission), color = Palette.Warn)
                    is com.rfc12.freegames.data.UpdateState.Error -> Text(stringResource(R.string.update_failed, x.reason), color = Palette.Error)
                    else -> if (u.info.notes.isNotBlank()) Text(com.rfc12.freegames.data.UpdateChecker.latestNotes(u.info.notes), style = MaterialTheme.typography.bodyMedium)
                }
            } },
            confirmButton = {
                when (st) {
                    com.rfc12.freegames.data.UpdateState.NeedsPermission -> TextButton({
                        runCatching { context.startActivity(com.rfc12.freegames.data.AppUpdater.permissionIntent(context)) }
                        com.rfc12.freegames.data.AppUpdater.state.value = com.rfc12.freegames.data.UpdateState.Idle
                    }) { Text(stringResource(R.string.update_allow)) }
                    is com.rfc12.freegames.data.UpdateState.Downloading, com.rfc12.freegames.data.UpdateState.Installing -> Unit
                    else -> Button({ scope.launch { com.rfc12.freegames.data.AppUpdater.downloadAndInstall(context.applicationContext, u.info.downloadUrl) } }) { Text(stringResource(R.string.update_install)) }
                }
            },
            dismissButton = { if (st !is com.rfc12.freegames.data.UpdateState.Downloading && st !is com.rfc12.freegames.data.UpdateState.Installing) Row {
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
