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
import com.rfc12.freegames.data.Settings
import com.rfc12.freegames.data.isAdult
import com.rfc12.freegames.model.ClaimStatus
import com.rfc12.freegames.model.GameKind
import com.rfc12.freegames.sources.Sources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

object Scheduler {
    private const val PERIODIC = "fgc_periodic"
    private const val NOW = "fgc_now"

    private fun constraints(s: Settings) = Constraints.Builder()
        .setRequiredNetworkType(if (s.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    /** Low power: one short job every few hours, only with network and enough battery. */
    fun apply(context: Context, s: Settings) {
        val wm = WorkManager.getInstance(context)
        if (!s.autoCheck) { wm.cancelUniqueWork(PERIODIC); return }
        val req = PeriodicWorkRequestBuilder<CheckWorker>(s.intervalHours.toLong().coerceAtLeast(6), TimeUnit.HOURS, 1, TimeUnit.HOURS)
            .setConstraints(constraints(s)).build()
        wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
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

/** Periodic job: detect new free games, notify, and optionally claim them in the background. */
class CheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = Repo.get(applicationContext)
        val before = repo.current()
        val res = Sources.fetchAll(before.settings.country, before.settings.enabledStores)
        if (res.games.isEmpty() && res.failedStores.isNotEmpty()) {
            repo.update { it.copy(lastErrors = res.failedStores) }
            return Result.retry()
        }
        val after = repo.update { s ->
            // Keep games from stores that failed this time, replace the rest.
            val kept = s.games.filter { it.store in res.failedStores }
            s.copy(games = res.games + kept, lastCheck = System.currentTimeMillis(), lastErrors = res.failedStores)
        }
        val fresh = after.games.filter { it.kind == GameKind.FREE_TO_KEEP && it.key !in after.seen && it.store in after.settings.enabledStores && (after.settings.includeDlc || !it.isDlc) }
        repo.update { it.copy(seen = it.seen + after.games.map { g -> g.key }) }
        if (fresh.isNotEmpty() && after.settings.notify) {
            val c = applicationContext
            Notify.post(c, 10, c.resources.getQuantityString(R.plurals.new_free_games, fresh.size, fresh.size), fresh.joinToString(" · ") { "${it.title} (${it.store.name.lowercase().replaceFirstChar { ch -> ch.uppercase() }})" }, withClaim = !after.settings.autoClaim)
        }
        if (after.settings.autoClaim) autoClaim(repo)
        return Result.success()
    }

    private suspend fun autoClaim(repo: Repo) {
        val s = repo.current()
        val targets = Repo.pending(s, onlyAuto = true)
        if (targets.isEmpty()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) setForeground(ForegroundInfo(20, Notify.progress(applicationContext), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            else setForeground(ForegroundInfo(20, Notify.progress(applicationContext)))
        }
        val engine = ClaimEngine(applicationContext)
        val claimed = mutableListOf<String>(); val needUser = mutableListOf<String>()
        // One WebView per account: each uses that account's isolated profile.
        for ((account, games) in targets.groupBy({ it.first }, { it.second })) {
            val web = withContext(Dispatchers.Main) { engine.newWebView(account.profile) }
            try {
                for (g in games) {
                    repo.record(account, g, ClaimStatus.CLAIMING)
                    val out = engine.claim(web, g, adult = s.settings.isAdult(), birthDate = s.settings.birthDate, profile = account.profile)
                    repo.record(account, g, out.status, out.detail)
                    val label = "${g.title} (${account.title()})"
                    when (out.status) {
                        ClaimStatus.CLAIMED -> claimed += label
                        ClaimStatus.NEEDS_USER, ClaimStatus.NEEDS_LOGIN, ClaimStatus.FAILED -> needUser += label
                        else -> Unit
                    }
                }
            } finally { withContext(Dispatchers.Main) { web.destroy() } }
        }
        val c = applicationContext
        if (claimed.isNotEmpty()) Notify.post(c, 11, c.getString(R.string.notif_claimed), claimed.joinToString(" · "), false)
        if (needUser.isNotEmpty()) Notify.post(c, 12, c.getString(R.string.notif_need_user), needUser.joinToString(" · "), true)
    }
}
