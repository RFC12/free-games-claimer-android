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
        CoroutineScope(Dispatchers.Default).launch { Scheduler.apply(this@FgcApp, Repo.get(this@FgcApp).current().settings) }
    }
}

object Palette {
    val Bg = Color(0xFF0B0E14)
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
        enableEdgeToEdge()
        openClaim.value = intent?.getBooleanExtra("claim", false) == true
        setContent { MaterialTheme(colorScheme = Scheme) { AppRoot(openClaim) } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("claim", false)) openClaim.value = true
    }
}
