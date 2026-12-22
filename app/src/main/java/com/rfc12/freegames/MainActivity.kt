package com.rfc12.freegames

import android.app.Application
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import com.rfc12.freegames.data.AppUpdater
import com.rfc12.freegames.data.Foreground
import com.rfc12.freegames.data.Lang
import com.rfc12.freegames.data.UpdateState
import com.rfc12.freegames.work.ClaimLock
import com.rfc12.freegames.data.Repo
import com.rfc12.freegames.ui.AppRoot
import com.rfc12.freegames.work.Notify
import com.rfc12.freegames.work.Scheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class FgcApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notify.channels(this)
        registerActivityLifecycleCallbacks(Foreground)
        // A verified update waits until the app leaves the screen and nothing is being claimed.
        Foreground.onHidden = {
            if (AppUpdater.state.value is UpdateState.Ready) CoroutineScope(Dispatchers.Default).launch {
                kotlinx.coroutines.delay(15_000)
                if (!Foreground.visible && ClaimLock.live.value == null) AppUpdater.autoUpdate(this@FgcApp)
            }
        }
        CoroutineScope(Dispatchers.Default).launch {
            val s = Repo.get(this@FgcApp).current()
            Scheduler.apply(this@FgcApp, s.settings)
            Scheduler.atNextGiveaway(this@FgcApp, s)
        }
    }
}

object Palette {
    val Bg = Color(0xFF0A0D14)
    val Surface = Color(0xFF141925)
    val Surface2 = Color(0xFF1C2332)
    val Accent = Color(0xFF7CF29C)
    val Accent2 = Color(0xFF5CC8FF)
    val Warn = Color(0xFFFFB547)
    val Error = Color(0xFFFF5C6C)
    val Muted = Color(0xFF8B95A8)
    val Epic = Color(0xFFEDEDED)
    val Steam = Color(0xFF66C0F4)
    val Gog = Color(0xFFB065D8)
}

private val Scheme = darkColorScheme(
    primary = Palette.Accent, onPrimary = Color(0xFF07210F),
    secondary = Palette.Accent2, onSecondary = Color(0xFF04202D),
    secondaryContainer = Color(0xFF1E3A2C), onSecondaryContainer = Palette.Accent,
    background = Palette.Bg, onBackground = Color.White,
    surface = Palette.Surface, onSurface = Color.White,
    surfaceVariant = Palette.Surface2, onSurfaceVariant = Palette.Muted,
    surfaceContainer = Palette.Surface, surfaceContainerHigh = Palette.Surface2, surfaceContainerHighest = Color(0xFF262F42),
    error = Palette.Error, outlineVariant = Color(0xFF232B3B), outline = Color(0xFF2E3850),
)

class MainActivity : AppCompatActivity() {
    /** Set when the user taps "Claim now" in a notification. */
    val openClaim = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        // The language on screen (picked in the app or in Android's settings) is also used for stores and notifications.
        val lang = resources.configuration.locales[0].language
        Lang.code = lang
        lifecycleScope.launch(Dispatchers.Default) {
            val repo = Repo.get(applicationContext)
            if (repo.current().settings.language != lang) repo.update { it.copy(settings = it.settings.copy(language = lang)) }
        }
        openClaim.value = intent?.getBooleanExtra("claim", false) == true
        val demo = if (BuildConfig.DEBUG) intent?.getStringExtra("demo") else null
        setContent { MaterialTheme(colorScheme = Scheme) { if (demo != null) com.rfc12.freegames.ui.Demo(demo) else AppRoot(openClaim) } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("claim", false)) openClaim.value = true
    }
}
