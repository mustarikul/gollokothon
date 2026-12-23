package app.gollokothon

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import app.gollokothon.ui.AppRoot
import app.gollokothon.ui.AppTheme

class MainActivity : ComponentActivity() {
    /** Bumped every time the media notification asks us to show the player. */
    private val openPlayerSignal = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true) openPlayerSignal.intValue++
        setContent {
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            AppTheme { AppRoot(openPlayerSignal = openPlayerSignal.intValue) }
        }
    }

    private val vmHolder by lazy { androidx.lifecycle.ViewModelProvider(this)[MainViewModel::class.java] }

    override fun onStart() {
        super.onStart()
        vmHolder.refreshGreeting()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) openPlayerSignal.intValue++
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "open_player"
    }
}
