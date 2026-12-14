package fr.qbremote

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import fr.qbremote.ui.AddRequest
import fr.qbremote.ui.AddTorrentScreen
import fr.qbremote.ui.AppViewModel
import fr.qbremote.ui.DetailScreen
import fr.qbremote.ui.Screen
import fr.qbremote.ui.ServersScreen
import fr.qbremote.ui.TorrentListScreen
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent { AppTheme { App(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Opened from a magnet link or a .torrent file: go straight to the add screen. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data = intent.data ?: return
        if (data.scheme == "magnet") vm.openAdd(AddRequest(magnet = data.toString()))
        else vm.openAdd(AddRequest(fileUri = data))
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        android.os.Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme) { Surface(content = content) }
}

@Composable
private fun App(vm: AppViewModel) {
    val owner = LocalLifecycleOwner.current
    // Refresh the list every 2 seconds while the app is on screen.
    LaunchedEffect(vm.activeServer) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                vm.refresh()
                delay(2000)
            }
        }
    }
    BackHandler(enabled = vm.screen !is Screen.Torrents && vm.activeServer != null) { vm.screen = Screen.Torrents }

    when (val s = vm.screen) {
        Screen.Torrents -> TorrentListScreen(vm)
        Screen.Add -> AddTorrentScreen(vm)
        Screen.Servers -> ServersScreen(vm)
        is Screen.Detail -> DetailScreen(vm, s.hash)
    }
}
