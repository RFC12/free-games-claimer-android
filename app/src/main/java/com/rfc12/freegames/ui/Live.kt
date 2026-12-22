package com.rfc12.freegames.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rfc12.freegames.Palette
import com.rfc12.freegames.R
import com.rfc12.freegames.data.AppUpdater
import com.rfc12.freegames.data.Background
import com.rfc12.freegames.data.UpdateState
import com.rfc12.freegames.model.Account
import com.rfc12.freegames.model.FreeGame
import com.rfc12.freegames.work.LiveClaim
import kotlinx.coroutines.launch

/** Automatic claim happening right now, shown on the home screen while the background job works. */
@Composable
fun LiveCard(live: LiveClaim, account: Account?, game: FreeGame?) {
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color(0xFF111A2B)).aurora(Palette.Accent2, Palette.Accent).border(1.dp, Palette.Accent.copy(alpha = .35f), shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (account != null) Box(Modifier.halo(account.store.color(), true)) { AccountAvatar(account, 44) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.live_title, (live.done + 1).coerceAtMost(live.total), live.total), style = MaterialTheme.typography.labelLarge, color = Palette.Accent)
                Text(game?.title ?: "", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (account != null) Text(account.title(), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .75f), maxLines = 1)
            }
            if (game != null) GameImage(game, Modifier.width(84.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)))
        }
        if (account != null) StepBar(account.store, stepReached(account.store, live.token), false)
    }
}

/** New version: downloads by itself and only asks for one tap (none when the app is not on screen). */
@Composable
fun UpdateBanner() {
    val st by AppUpdater.state.collectAsStateWithLifecycle()
    val version by AppUpdater.version.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val show = version != null && (st is UpdateState.Downloading || st is UpdateState.Ready || st is UpdateState.Installing || st is UpdateState.NeedsPermission)
    AnimatedVisibility(show, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF15301F)).aurora().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.RocketLaunch, null, tint = Palette.Accent, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(when (st) { is UpdateState.Ready -> stringResource(R.string.up_ready, version ?: ""); is UpdateState.Installing -> stringResource(R.string.update_installing); is UpdateState.NeedsPermission -> stringResource(R.string.update_permission); else -> stringResource(R.string.up_down, version ?: "") }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                (st as? UpdateState.Downloading)?.let { LinearProgressIndicator(progress = { it.progress }, modifier = Modifier.fillMaxWidth().padding(end = 8.dp).height(5.dp).clip(CircleShape), color = Palette.Accent, trackColor = Color.White.copy(alpha = .15f), gapSize = 0.dp, drawStopIndicator = {}) }
            }
            when (st) {
                is UpdateState.Ready -> Button({ scope.launch { AppUpdater.installReady(context.applicationContext, reopen = true) } }, Modifier.clip(CircleShape).sheen()) { Text(stringResource(R.string.up_restart)) }
                is UpdateState.NeedsPermission -> TextButton({ runCatching { context.startActivity(AppUpdater.permissionIntent(context)) } }) { Text(stringResource(R.string.update_allow)) }
                else -> Unit
            }
        }
    }
}

private data class SetupRow(val icon: ImageVector, val title: Int, val sub: Int, val ok: Boolean, val fix: () -> Unit)

/**
 * What the app still needs to claim by itself while closed. Shown on opening only when something is missing;
 * "later" hides it until the next time, "don't show again" forever (the same switches stay in Settings).
 */
@Composable
fun SetupDialog(vm: AppViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { resumes++; onPauseOrDispose { } }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { resumes++; asked = true }
    if (!loaded || s.settings.setupNever || vm.setupSnoozed) return
    val notifications = remember(resumes) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val battery = remember(resumes) { Background.unrestricted(context) }
    val auto = s.settings.autoCheck && s.settings.autoClaim
    val rows = buildList {
        add(SetupRow(Icons.Default.AutoAwesome, R.string.auto_account, R.string.setup_auto, auto) { vm.settings { it.copy(autoCheck = true, autoClaim = true) } })
        add(SetupRow(Icons.Default.Notifications, R.string.notifications, R.string.setup_notif, notifications) {
            if (Build.VERSION.SDK_INT >= 33 && !asked) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            else runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)) }
        })
        add(SetupRow(Icons.Default.BatteryChargingFull, R.string.setup_battery_title, R.string.setup_battery, battery) { Background.askUnrestricted(context) })
        if (Background.hasAutostart()) add(SetupRow(Icons.Default.RocketLaunch, R.string.setup_autostart_title, R.string.setup_autostart, s.settings.autostartSeen) { vm.settings { it.copy(autostartSeen = true) }; Background.openAutostart(context) })
    }
    if (rows.all { it.ok }) return
    AlertDialog(onDismissRequest = { vm.setupSnoozed = true }, containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.setup_title), fontWeight = FontWeight.Bold) },
        text = { SetupRows(rows.map { r -> r.ok to @Composable { SetupLine(r.icon, stringResource(r.title), stringResource(r.sub), r.ok, r.fix) } }) },
        confirmButton = { TextButton({ vm.setupSnoozed = true }) { Text(stringResource(R.string.setup_later)) } },
        dismissButton = { TextButton({ vm.settings { it.copy(setupNever = true) } }) { Text(stringResource(R.string.setup_never), color = MaterialTheme.colorScheme.onSurfaceVariant) } })
}

@Composable
private fun SetupRows(rows: List<Pair<Boolean, @Composable () -> Unit>>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LinearProgressIndicator(progress = { rows.count { it.first }.toFloat() / rows.size }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = Palette.Accent, trackColor = MaterialTheme.colorScheme.surfaceVariant, gapSize = 0.dp, drawStopIndicator = {})
        rows.forEach { it.second() }
    }
}

@Composable
fun SetupLine(icon: ImageVector, title: String, sub: String, ok: Boolean, fix: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (ok) Palette.Accent.copy(alpha = .1f) else MaterialTheme.colorScheme.surfaceVariant).padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (ok) Palette.Accent else Palette.Warn, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ok) Icon(Icons.Default.Check, null, tint = Palette.Accent, modifier = Modifier.padding(horizontal = 12.dp).size(22.dp)) else TextButton(fix) { Text(stringResource(R.string.setup_on)) }
    }
}
