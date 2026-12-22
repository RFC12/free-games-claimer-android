package com.rfc12.freegames.ui

import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.rfc12.freegames.BuildConfig
import com.rfc12.freegames.Palette
import com.rfc12.freegames.R
import com.rfc12.freegames.claim.ClaimEngine
import com.rfc12.freegames.data.Repo
import com.rfc12.freegames.data.isAdult
import com.rfc12.freegames.model.Account
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.FreeGame
import com.rfc12.freegames.model.Store
import com.rfc12.freegames.model.recordKey
import com.rfc12.freegames.work.ClaimLock
import kotlinx.coroutines.launch

typealias Job = Pair<Account, FreeGame>
fun Job.id() = recordKey(first.id, second.key)

val ATTENTION = setOf("CAPTCHA", "LOGIN", "AGE", "PIN", "CONFIRM")

/** Steps of a claim per store and how many of them [token] means are already done. */
fun claimSteps(store: Store): List<Int> = when (store) {
    Store.STEAM -> listOf(R.string.st_open, R.string.st_license, R.string.st_library)
    Store.EPIC -> listOf(R.string.st_open, R.string.st_get, R.string.st_checkout, R.string.st_library)
    Store.GOG -> listOf(R.string.st_open, R.string.st_claim, R.string.st_library)
}

fun stepReached(store: Store, token: String): Int {
    val n = claimSteps(store).size
    return when (token) {
        "DONE", "DONEBASE", "OWNED" -> n
        "VERIFY", "PROCESSING", "ORDERED" -> n - 1
        "CONFIRM" -> if (store == Store.EPIC) 2 else 1
        "ADDING", "CLICKED", "BASE" -> 1
        else -> 0
    }
}

/** Snapshot of the claim screen, free of WebViews so it can also be drawn by the demo. */
data class ClaimUi(
    val jobs: List<Job>, val current: Job?, val results: Map<String, ClaimStatus>, val later: Set<String> = emptySet(),
    val token: String = "", val step: Int = 0, val waiting: Boolean = false, val seconds: Int = 0,
) {
    val done get() = jobs.count { it.id() in results }
    /** One entry per account, in the order they are processed. */
    val accounts get() = jobs.map { it.first }.distinctBy { it.id }
}

@Composable
fun ClaimScreen(nav: NavController, vm: AppViewModel, key: String?) {
    val context = LocalContext.current
    val engine = remember { ClaimEngine(context) }
    val s by vm.state.collectAsStateWithLifecycle()
    val all = remember { mutableStateListOf<Job>() }
    val queue = remember { mutableStateListOf<Job>() }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!ready) { val now = vm.repo.current(); val t = if (key == null) Repo.toClaim(now) else Repo.pending(now).filter { it.second.key == key }; all += t; queue += t; ready = true }
    }
    val results = remember { mutableStateMapOf<String, ClaimStatus>() }
    // Jobs that need the user go to the end, so the other accounts are not kept waiting.
    val later = remember { mutableStateMapOf<String, Boolean>() }
    var token by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(0) }
    var seconds by remember { mutableIntStateOf(0) }
    var waitingUser by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }
    var round by remember { mutableIntStateOf(0) }
    val webs = remember { mutableMapOf<String, WebView>() }
    DisposableEffect(Unit) { ClaimLock.screenActive = true; onDispose { ClaimLock.screenActive = false; webs.values.forEach { it.destroy() }; vm.clearStale() } }
    val current = queue.firstOrNull()
    var webReady by remember { mutableStateOf<String?>(null) }
    var showPage by remember { mutableStateOf(false) }

    fun finish(job: Job, st: ClaimStatus) { results[job.id()] = st; queue.remove(job); resumeTick = 0; token = ""; step = 0; seconds = 0; waitingUser = false; round++ }

    LaunchedEffect(round, waitingUser) { while (!waitingUser) { kotlinx.coroutines.delay(1000); seconds++ } }
    LaunchedEffect(webReady, round, resumeTick, current?.id()) {
        val job = current ?: return@LaunchedEffect
        val (a, g) = job
        val w = webs[a.id] ?: return@LaunchedEffect
        waitingUser = false
        vm.repo.record(a, g, ClaimStatus.CLAIMING)
        val cfg = vm.repo.current().settings
        val interactive = later[job.id()] == true || queue.size == 1
        val out = engine.claimWithBase(w, g, interactive = interactive, adult = cfg.isAdult(), birthDate = cfg.birthDate, profile = a.profile, reload = resumeTick == 0) {
            token = it; step = if (it == "BASE") 1 else maxOf(step, stepReached(g.store, it))
        }
        vm.repo.record(a, g, out.status, out.detail)
        if (out.status == ClaimStatus.NEEDS_USER || out.status == ClaimStatus.NEEDS_LOGIN) {
            if (interactive) waitingUser = true
            else { later[job.id()] = true; queue.remove(job); queue.add(job); token = ""; step = 0; seconds = 0; round++ }
        } else {
            step = claimSteps(g.store).size
            kotlinx.coroutines.delay(500) // long enough to see it finish before the next one slides in
            finish(job, out.status)
        }
    }

    val ui = ClaimUi(all.toList(), current, results.toMap(), later.keys.toSet(), token, step, waitingUser, seconds)
    val needsYou = waitingUser || token in ATTENTION && (later[current?.id()] == true || queue.size == 1)
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.diag_copied)
    Column(Modifier.fillMaxSize()) {
        ClaimTopBar(ui, onBack = { nav.popBackStack() }, onDiag = current?.let { (a, g) -> {
            webs[a.id]?.let { w -> scope.launch {
                val text = "Free Games Claimer ${BuildConfig.VERSION_NAME} · ${g.store} · ${tokenLabelRaw(token)}\n" + engine.diagnose(w, g.store)
                context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("diagnostic", text))
                android.widget.Toast.makeText(context, copied, android.widget.Toast.LENGTH_SHORT).show()
            } }
            Unit
        } })
        if (!ready) return@Column
        if (current == null) {
            LaunchedEffect(Unit) { if (all.isNotEmpty()) vm.syncLibraries() }
            ClaimSummary(ui, country = { Repo.countryOf(s, it) }, onOpen = { com.rfc12.freegames.data.Browsers.open(context, it, s.settings.browserPackage) }) { nav.popBackStack() }
            return@Column
        }
        val (a, g) = current
        if (needsYou || showPage) {
            CompactJob(ui)
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (needsYou) Text(stringResource(if (token == "AGE" && s.settings.birthDate.isBlank()) R.string.age_needs_birthdate else if (token == "LOGIN") R.string.need_login_body else if (token == "CONFIRM") R.string.tk_confirm else R.string.solve_and_wait), style = MaterialTheme.typography.bodyMedium, color = Palette.Warn)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (waitingUser) Button({ resumeTick++ }) { Text(stringResource(R.string.continue_)) }
                    if (needsYou) OutlinedButton({ finish(current, s.records[current.id()]?.status?.takeIf { it != ClaimStatus.CLAIMING } ?: ClaimStatus.NEEDS_USER) }) { Text(stringResource(R.string.skip)) }
                    else TextButton({ showPage = false }) { Text(stringResource(R.string.hide_page)) }
                }
            }
        }
        Box(Modifier.fillMaxSize().padding(top = 4.dp)) {
            // A separate WebView per account so each one uses its own isolated profile.
            // It stays laid out full size (pages need a real viewport) even when covered.
            androidx.compose.runtime.key(a.id) {
                AndroidView(factory = { c ->
                    val w = webs[a.id] ?: WebView(c).also { ClaimEngine.configure(it, a.profile); webs[a.id] = it }
                    (w.parent as? ViewGroup)?.removeView(w)
                    webReady = a.id
                    w
                }, modifier = Modifier.fillMaxSize())
            }
            if (!needsYou && !showPage) ClaimProgress(ui, Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { showPage = true }
        }
    }
}

@Composable
fun ClaimTopBar(ui: ClaimUi, onBack: () -> Unit, onDiag: (() -> Unit)?) {
    val part = ui.current?.let { ui.step.toFloat() / claimSteps(it.second.store).size } ?: 0f
    val total by animateFloatAsState(if (ui.jobs.isEmpty()) 0f else ((ui.done + part.coerceAtMost(.95f)) / ui.jobs.size).coerceIn(0f, 1f), tween(500), label = "total")
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Text(if (ui.current == null) stringResource(R.string.claim_finished) else stringResource(R.string.done_x_of_y, ui.done, ui.jobs.size), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (onDiag != null) TextButton(onDiag) { Text(stringResource(R.string.diag_short), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (ui.current != null) LinearProgressIndicator(progress = { total }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(5.dp).clip(CircleShape), color = Palette.Accent, trackColor = MaterialTheme.colorScheme.surfaceVariant, gapSize = 0.dp, drawStopIndicator = {})
    }
}

/** Accounts on top, the game being claimed in the middle, and the list of every account below. */
@Composable
fun ClaimProgress(ui: ClaimUi, modifier: Modifier, onShowPage: () -> Unit) {
    val job = ui.current ?: return
    LazyColumn(modifier, contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (ui.accounts.size > 1) item(key = "rail") { AccountRail(ui) }
        item(key = "now") {
            AnimatedContent(job.id(), Modifier.padding(horizontal = 16.dp), transitionSpec = {
                (slideInHorizontally(tween(350)) { it / 2 } + fadeIn(tween(350))) togetherWith (slideOutHorizontally(tween(250)) { -it / 2 } + fadeOut(tween(250)))
            }, label = "job") { id ->
                val j = ui.jobs.firstOrNull { it.id() == id } ?: job
                CurrentJob(j, if (id == job.id()) ui else ui.copy(step = claimSteps(j.second.store).size, token = "DONE"))
            }
        }
        item(key = "page") {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.queue), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onShowPage) { Text(stringResource(R.string.show_page)) }
            }
        }
        items(ui.accounts, key = { "g_" + it.id }) { a -> AccountGroup(a, ui) }
    }
}

@Composable
private fun AccountRail(ui: ClaimUi) {
    val accounts = ui.accounts
    val active = accounts.indexOfFirst { it.id == ui.current?.first?.id }.coerceAtLeast(0)
    val list = rememberLazyListState()
    LaunchedEffect(active) { list.animateScrollToItem((active - 1).coerceAtLeast(0)) }
    LazyRow(state = list, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(accounts, key = { it.id }) { a ->
            val mine = ui.jobs.filter { it.first.id == a.id }
            val done = mine.count { it.id() in ui.results }
            val isActive = accounts[active].id == a.id
            val part = if (isActive) ui.step.toFloat() / claimSteps(a.store).size else 0f
            val p by animateFloatAsState(((done + part) / mine.size).coerceIn(0f, 1f), tween(500), label = "acc")
            Column(Modifier.width(84.dp).alpha(if (isActive || done == mine.size) 1f else .5f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { p }, modifier = Modifier.size(64.dp), strokeWidth = 4.dp, color = if (done == mine.size) Palette.Accent else a.store.color(), trackColor = MaterialTheme.colorScheme.surfaceVariant, gapSize = 0.dp)
                    Box(Modifier.halo(a.store.color(), isActive)) { AccountAvatar(a, 50) }
                    if (done == mine.size) Box(Modifier.size(20.dp).align(Alignment.TopEnd).clip(CircleShape).background(Palette.Accent), contentAlignment = Alignment.Center) { Icon(Icons.Default.Check, null, tint = Color(0xFF07210F), modifier = Modifier.size(14.dp)) }
                }
                Text(a.title(), style = MaterialTheme.typography.labelMedium, fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$done/${mine.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CurrentJob(job: Job, ui: ClaimUi) {
    val (a, g) = job
    // Slow camera push on the artwork while it is being claimed.
    val zoom by rememberInfiniteTransition(label = "z").animateFloat(initialValue = 1f, targetValue = 1.12f, animationSpec = infiniteRepeatable(tween(7000), RepeatMode.Reverse), label = "zoom")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surface).aurora(g.store.color(), Palette.Accent2)) {
        Box {
            Box(Modifier.fillMaxWidth().aspectRatio(2.14f).clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))) { GameImage(g, Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom }) }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to MaterialTheme.colorScheme.surface)))
            Row(Modifier.align(Alignment.TopStart).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { SolidPill(g.store.label(), g.store.color()); if (g.isDlc) SolidPill(stringResource(R.string.addon), Palette.Warn) }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(g.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccountAvatar(a, 28); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.for_account_x, a.title()), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${ui.seconds} s", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StepBar(g.store, ui.step, ui.waiting)
            Text(if (ui.token == "BASE" && g.baseTitle != null) stringResource(R.string.tk_base, g.baseTitle) else tokenLabel(ui.token), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun StepBar(store: Store, reached: Int, attention: Boolean) {
    val steps = claimSteps(store)
    val pulse by rememberInfiniteTransition(label = "p").animateFloat(initialValue = .35f, targetValue = 1f, animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEachIndexed { i, r ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(when {
                    i < reached -> Palette.Accent
                    i == reached -> (if (attention) Palette.Warn else store.color()).copy(alpha = pulse)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }))
                Text(stringResource(r), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (i <= reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (i == reached) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

/** Small header used while the store page is on screen. */
@Composable
private fun CompactJob(ui: ClaimUi) {
    val (a, g) = ui.current ?: return
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        AccountAvatar(a, 40); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(g.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(a.title() + " · " + g.store.label(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** One account with all its games; accounts that are finished shrink to a single line. */
@Composable
private fun AccountGroup(a: Account, ui: ClaimUi, expandAll: Boolean = false, country: String = a.country, onOpen: (String) -> Unit = {}) {
    val mine = ui.jobs.filter { it.first.id == a.id }
    val done = mine.count { it.id() in ui.results }
    val folded = !expandAll && done == mine.size && ui.accounts.size > 1
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface).animateContentSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccountAvatar(a, 34); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(a.title(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(a.store.label(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val got = mine.count { ui.results[it.id()].let { r -> r == ClaimStatus.CLAIMED || r == ClaimStatus.ALREADY_OWNED } }
            Text("${if (expandAll) got else done}/${mine.size}", style = MaterialTheme.typography.labelLarge, color = if ((if (expandAll) got else done) == mine.size) Palette.Accent else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!folded) mine.forEach { j ->
            val st = ui.results[j.id()]
            Row(verticalAlignment = Alignment.CenterVertically) {
                GameImage(j.second, Modifier.width(72.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).alpha(if (st == null && j.id() != ui.current?.id()) .55f else 1f))
                Spacer(Modifier.width(10.dp))
                Text(j.second.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(8.dp))
                when {
                    st != null -> Pill(st.label(), st.color())
                    j.id() == ui.current?.id() -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = a.store.color())
                    j.id() in ui.later -> Pill(stringResource(R.string.at_the_end), Palette.Warn)
                    else -> Pill(stringResource(R.string.queued), Palette.Muted)
                }
            }
            if (st == ClaimStatus.NEEDS_BASE && j.second.baseFree == false) PaidBase(j.second, listOf(country)) { j.second.baseUrl?.let(onOpen) }
        }
    }
}

@Composable
fun ClaimSummary(ui: ClaimUi, country: (Account) -> String = { it.country }, onOpen: (String) -> Unit = {}, onDone: () -> Unit) {
    val ok = ui.results.values.count { it == ClaimStatus.CLAIMED || it == ClaimStatus.ALREADY_OWNED }
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().aurora(), contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val tone = if (ok > 0 || ui.jobs.isEmpty()) Palette.Accent else Palette.Warn
                Box(Modifier.size(76.dp).clip(CircleShape).background(tone.copy(alpha = .16f)), contentAlignment = Alignment.Center) { Icon(if (tone == Palette.Accent) Icons.Default.Check else Icons.Default.PriorityHigh, null, tint = tone, modifier = Modifier.size(40.dp)) }
                Text(if (ui.jobs.isEmpty()) stringResource(R.string.nothing_to_claim) else if (ok == 0) stringResource(R.string.nothing_added) else pluralStringResource(R.plurals.in_library, ok, ok), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                val left = ui.jobs.size - ok
                if (left > 0) Text(pluralStringResource(R.plurals.not_claimed, left, left), color = Palette.Warn, style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(ui.accounts, key = { it.id }) { a -> AccountGroup(a, ui, expandAll = true, country = country(a), onOpen = onOpen) }
        item { Button(onDone, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text(stringResource(R.string.done)) } }
    }
    if (ok > 0) Confetti(Modifier.fillMaxSize())
    }
}

fun tokenLabelRaw(t: String) = t.ifBlank { "WAIT" }

@Composable
fun tokenLabel(t: String): String = if (t.startsWith("ERR:")) stringResource(R.string.tk_error, t.removePrefix("ERR:").take(80)) else stringResource(when (t) {
    "FALLBACK" -> R.string.tk_fallback; "VERIFY" -> R.string.tk_verify; "ADDING" -> R.string.tk_adding; "BASE" -> R.string.tk_base_any
    "CLICKED", "PROCESSING" -> R.string.tk_clicked; "LOGIN" -> R.string.tk_login; "CAPTCHA" -> R.string.tk_captcha; "CONFIRM" -> R.string.tk_confirm; "OWNED" -> R.string.tk_owned
    "DONE", "DONEBASE" -> R.string.tk_done; "AGE" -> R.string.tk_age; "NONE" -> R.string.tk_none; "NEEDBASE" -> R.string.st_needs_base; else -> R.string.tk_wait
})
