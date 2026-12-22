package com.rfc12.freegames.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rfc12.freegames.MainActivity
import com.rfc12.freegames.R
import com.rfc12.freegames.claim.ClaimEngine
import com.rfc12.freegames.data.Repo
import com.rfc12.freegames.data.Lang
import com.rfc12.freegames.data.Settings
import com.rfc12.freegames.data.State
import com.rfc12.freegames.data.isAdult
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.GameKind
import com.rfc12.freegames.model.recordKey
import com.rfc12.freegames.sources.Sources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

object Scheduler {
    private const val PERIODIC = "fgc_periodic"
    private const val NOW = "fgc_now"

    private fun constraints(s: Settings) = Constraints.Builder()
        .setRequiredNetworkType(if (s.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .build()

    /** Low power: one short job every few hours, only with network and enough battery. */
    fun apply(context: Context, s: Settings) {
        val wm = WorkManager.getInstance(context)
        if (!s.autoCheck) { wm.cancelUniqueWork(PERIODIC); return }
        val req = PeriodicWorkRequestBuilder<CheckWorker>(s.intervalHours.toLong().coerceAtLeast(3), TimeUnit.HOURS, 1, TimeUnit.HOURS)
            .setConstraints(constraints(s)).build()
        wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /**
     * Stores announce when the next giveaway starts: run once right after that moment instead of waiting
     * for the next periodic check. One job per date, so calling this again changes nothing.
     */
    fun atNextGiveaway(context: Context, state: State, now: Long = System.currentTimeMillis()) {
        if (!state.settings.autoCheck) return
        val start = nextStart(state, now) ?: return
        val req = OneTimeWorkRequestBuilder<CheckWorker>().setInitialDelay(start - now + 3 * 60_000L, TimeUnit.MILLISECONDS)
            .setConstraints(constraints(state.settings)).build()
        WorkManager.getInstance(context).enqueueUniqueWork("fgc_drop_$start", ExistingWorkPolicy.KEEP, req)
    }

    /** Start of the next announced giveaway of the enabled stores, within two weeks. */
    fun nextStart(state: State, now: Long): Long? = state.games
        .filter { it.kind == GameKind.UPCOMING && it.store in state.settings.enabledStores }
        .mapNotNull { it.startsAt }.filter { it > now && it - now < 14 * 86_400_000L }.minOrNull()

    /** Continues a long queue in a new job (Android stops a background job after ten minutes). */
    fun continueLater(context: Context) {
        val req = OneTimeWorkRequestBuilder<CheckWorker>().setInitialDelay(1, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork("fgc_more", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    /** Claims what is pending right now; does nothing when a run is already in progress. */
    fun claimNow(context: Context) {
        val req = OneTimeWorkRequestBuilder<CheckWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, req)
    }

    fun runNow(context: Context) {
        val req = OneTimeWorkRequestBuilder<CheckWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
    }
}

object Notify {
    const val CH_GAMES = "free_games"
    const val CH_WORK = "background_work"

    fun channels(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_GAMES, c.getString(R.string.channel_games), NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_WORK, c.getString(R.string.channel_work), NotificationManager.IMPORTANCE_MIN))
    }

    private fun open(c: Context, claim: Boolean) = PendingIntent.getActivity(
        c, if (claim) 2 else 1,
        Intent(c, MainActivity::class.java).putExtra("claim", claim).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun post(c: Context, id: Int, title: String, text: String, withClaim: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val b = NotificationCompat.Builder(c, CH_GAMES).setSmallIcon(R.drawable.ic_stat_gift)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open(c, false)).setAutoCancel(true)
        if (withClaim) b.addAction(0, c.getString(R.string.claim_now), open(c, true))
        try { NotificationManagerCompat.from(c).notify(id, b.build()) } catch (_: SecurityException) { }
    }

    fun progress(c: Context): android.app.Notification =
        NotificationCompat.Builder(c, CH_WORK).setSmallIcon(R.drawable.ic_stat_gift)
            .setContentTitle(c.getString(R.string.claiming_background)).setOngoing(true).setSilent(true).build()
}

/** Only one automatic claim at a time, and never while the claim screen is working. */
object ClaimLock {
    val mutex = kotlinx.coroutines.sync.Mutex()
    @Volatile var screenActive = false
    /** Automatic claim in progress, for the home screen. */
    val live = kotlinx.coroutines.flow.MutableStateFlow<LiveClaim?>(null)
}

data class LiveClaim(val accountId: String, val gameKey: String, val token: String, val done: Int, val total: Int)

/** Background job: finds new free games for each account's country, notifies and claims them. */
class CheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    private val started = System.currentTimeMillis()

    override suspend fun doWork(): Result {
        val repo = Repo.get(applicationContext)
        if (Lang.code.isBlank()) Lang.code = repo.current().settings.language
        val c = Lang.localized(applicationContext)
        val engine = ClaimEngine(applicationContext)
        runCatching { Library.updateRegion(repo, applicationContext) }
        if (repo.current().settings.autoClaim) { runCatching { Library.reconnect(repo, engine) }; runCatching { Library.completeAccounts(repo, engine) } }
        val before = repo.current()
        // The app may have just read the stores: use that instead of asking again.
        val recent = started - before.lastCheck < 3 * 60_000L && before.lastErrors.isEmpty()
        val res = if (recent) Sources.FetchResult(before.games, emptySet()) else Sources.fetchAll(Repo.countries(before))
        if (res.games.isEmpty() && res.failedStores.isNotEmpty()) {
            repo.update { it.copy(lastErrors = res.failedStores) }
            return Result.retry()
        }
        val after = repo.update { s ->
            // Keep games from stores that failed this time, replace the rest.
            val kept = s.games.filter { it.store in res.failedStores }
            s.copy(games = Sources.keepBase(res.games, s.games) + kept, lastCheck = System.currentTimeMillis(), lastErrors = res.failedStores)
        }
        val fresh = Repo.pendingGames(after).filter { it.key !in after.seen }
        repo.update { it.copy(seen = it.seen + after.games.filter { g -> g.kind == GameKind.FREE_TO_KEEP }.map { g -> g.key }) }
        if (fresh.isNotEmpty() && after.settings.notify) {
            Notify.post(c, 10, c.resources.getQuantityString(R.plurals.new_free_games, fresh.size, fresh.size), fresh.joinToString(" · ") { "${it.title} (${it.store.name.lowercase().replaceFirstChar { ch -> ch.uppercase() }})" }, withClaim = !after.settings.autoClaim)
        }
        var claimed = 0
        if (after.settings.autoClaim && !ClaimLock.screenActive && ClaimLock.mutex.tryLock()) {
            try { claimed = autoClaim(repo, engine, c) } finally { ClaimLock.live.value = null; ClaimLock.mutex.unlock() }
        }
        val end = repo.update { it.copy(lastBackground = System.currentTimeMillis(), lastBackgroundClaimed = claimed) }
        Scheduler.atNextGiveaway(applicationContext, end)
        if (end.settings.checkUpdates) runCatching { com.rfc12.freegames.data.AppUpdater.autoUpdate(applicationContext) }
        return Result.success()
    }

    private suspend fun autoClaim(repo: Repo, engine: ClaimEngine, c: Context): Int {
        val s = repo.current()
        val targets = Repo.pending(s, onlyAuto = true)
        if (targets.isEmpty()) return 0
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) setForeground(ForegroundInfo(20, Notify.progress(c), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            else setForeground(ForegroundInfo(20, Notify.progress(c)))
        }
        val claimed = mutableListOf<String>(); val needUser = mutableListOf<String>()
        var outOfTime = false; var index = 0
        // One WebView per account: each uses that account's isolated profile.
        for ((account, games) in targets.groupBy({ it.first }, { it.second })) {
            if (outOfTime) break
            val web = withContext(Dispatchers.Main) { engine.newWebView(account.profile) }
            try {
                for (g in games) {
                    if (ClaimLock.screenActive) return claimed.size
                    if (System.currentTimeMillis() - started > 7 * 60_000L) { outOfTime = true; break }
                    val previous = s.records[recordKey(account.id, g.key)]?.status
                    repo.record(account, g, ClaimStatus.CLAIMING)
                    val out = engine.claimWithBase(web, g, adult = s.settings.isAdult(), birthDate = s.settings.birthDate, profile = account.profile) { tok -> ClaimLock.live.value = LiveClaim(account.id, g.key, tok, index, targets.size) }
                    index++
                    repo.record(account, g, out.status, out.detail)
                    val label = "${g.title} (${account.title()})"
                    when (out.status) {
                        ClaimStatus.CLAIMED -> claimed += label
                        // Tell the user once, not after every background check.
                        ClaimStatus.NEEDS_USER, ClaimStatus.NEEDS_LOGIN -> if (previous != out.status) needUser += label
                        else -> Unit
                    }
                    if (out.status == ClaimStatus.NEEDS_LOGIN) { repo.editAccount(account.id) { it.copy(connected = false) }; break }
                }
            } finally { withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) { web.destroy() } }
        }
        if (outOfTime) Scheduler.continueLater(applicationContext)
        if (s.settings.notify) {
            if (claimed.isNotEmpty()) Notify.post(c, 11, c.getString(R.string.notif_claimed), claimed.joinToString(" · "), false)
            if (needUser.isNotEmpty()) Notify.post(c, 12, c.getString(R.string.notif_need_user), needUser.joinToString(" · "), true)
        }
        return claimed.size
    }
}
