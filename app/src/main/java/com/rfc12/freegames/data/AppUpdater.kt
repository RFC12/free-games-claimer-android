package com.rfc12.freegames.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Downloading(val progress: Float) : UpdateState
    data object NeedsPermission : UpdateState
    data object Installing : UpdateState
    data class Error(val reason: String) : UpdateState
}

/**
 * In-app update: download the release APK, verify it (same package, newer version, same signing
 * certificate) and install it with PackageInstaller. After the first update the app is the
 * installer of record, so on Android 12+ later updates need no extra confirmation.
 */
object AppUpdater {
    val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    const val ACTION_STATUS = "com.rfc12.freegames.UPDATE_STATUS"

    fun canInstall(c: Context) = c.packageManager.canRequestPackageInstalls()

    fun permissionIntent(c: Context) = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))

    suspend fun downloadAndInstall(c: Context, url: String) {
        if (!canInstall(c)) { state.value = UpdateState.NeedsPermission; return }
        val apk = File(c.cacheDir, "update.apk")
        try {
            download(url, apk)
            state.value = UpdateState.Installing
            verify(c, apk)?.let { state.value = UpdateState.Error(it); apk.delete(); return }
            install(c, apk)
        } catch (e: Exception) {
            state.value = UpdateState.Error(e.message ?: "download")
            apk.delete()
        }
    }

    private suspend fun download(url: String, out: File) = withContext(Dispatchers.IO) {
        var u = URL(url); var conn: HttpURLConnection
        var hops = 0
        while (true) {
            conn = u.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000; conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "FreeGamesClaimer-Android")
            val code = conn.responseCode
            if (code in 300..399 && hops++ < 5) {
                val loc = conn.getHeaderField("Location") ?: error("redirect")
                u = URL(u, loc); conn.disconnect()
                require(u.protocol == "https") { "insecure" }
                continue
            }
            if (code != 200) error("http $code")
            break
        }
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            out.outputStream().use { output ->
                val buf = ByteArray(64 * 1024); var read = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    output.write(buf, 0, n); read += n
                    if (total > 0) state.value = UpdateState.Downloading((read.toFloat() / total).coerceIn(0f, 1f))
                }
            }
        }
        conn.disconnect()
    }

    /** Returns an error reason, or null when the APK is safe to install. */
    fun verify(c: Context, apk: File): String? {
        val pm = c.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.path, flags) ?: return "invalid_apk"
        if (archive.packageName != c.packageName) return "wrong_package"
        val installed = pm.getPackageInfo(c.packageName, flags)
        if (versionCode(archive) <= versionCode(installed)) return "not_newer"
        if (certs(archive).isEmpty() || certs(archive) != certs(installed)) return "signature_mismatch"
        return null
    }

    private fun versionCode(p: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()

    private fun certs(p: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val si = p.signingInfo ?: return emptySet()
            if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        } else @Suppress("DEPRECATION") p.signatures
        return sigs.orEmpty().map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
    }

    private suspend fun install(c: Context, apk: File) = withContext(Dispatchers.IO) {
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(c.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= 34) setRequestUpdateOwnership(true)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            apk.inputStream().use { input -> session.openWrite("base.apk", 0, apk.length()).use { out -> input.copyTo(out); session.fsync(out) } }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(c, id, Intent(c, UpdateStatusReceiver::class.java).setAction(ACTION_STATUS), flags)
            session.commit(pi.intentSender)
        }
    }
}

/** Receives PackageInstaller results; shows the system confirmation when Android requires it. */
class UpdateStatusReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { runCatching { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            }
            PackageInstaller.STATUS_SUCCESS -> AppUpdater.state.value = UpdateState.Idle
            else -> AppUpdater.state.value = UpdateState.Error(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "install")
        }
    }
}

/** After the update replaces the app, reopen it (or notify when Android blocks background starts). */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        File(c.cacheDir, "update.apk").delete()
        val launch = c.packageManager.getLaunchIntentForPackage(c.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
        runCatching { c.startActivity(launch) }
        com.rfc12.freegames.work.Notify.post(c, 30, c.getString(com.rfc12.freegames.R.string.updated_title), c.getString(com.rfc12.freegames.R.string.updated_body, com.rfc12.freegames.BuildConfig.VERSION_NAME), false)
    }
}
