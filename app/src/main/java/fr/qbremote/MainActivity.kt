package fr.qbremote

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import fr.qbremote.bg.EXTRA_HASH
import fr.qbremote.bg.EXTRA_SERVER
import fr.qbremote.bg.SyncWorker
import fr.qbremote.ui.AddRequest
import fr.qbremote.ui.AddTorrentScreen
import fr.qbremote.ui.AppViewModel
import fr.qbremote.ui.DetailScreen
import fr.qbremote.ui.RssScreen
import fr.qbremote.ui.Screen
import fr.qbremote.ui.SearchScreen
import fr.qbremote.ui.ServersScreen
import fr.qbremote.ui.TorrentListScreen
import fr.qbremote.ui.Tui
import fr.qbremote.ui.TuiTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (savedInstanceState == null) handleIntent(intent)
        SyncWorker.schedule(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { TuiTheme { Surface(color = Tui.bg) { App(vm) } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        // From a "download finished" notification.
        intent.getStringExtra(EXTRA_HASH)?.let { hash ->
            intent.getStringExtra(EXTRA_SERVER)?.let { vm.selectServerById(it) }
            vm.screen = Screen.Detail(hash)
            return
        }
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                if (data.scheme == "magnet") vm.openAdd(AddRequest(links = data.toString()))
                else vm.openAdd(AddRequest(fileUris = listOf(data)))
            }
            Intent.ACTION_SEND -> {
                val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (stream != null) vm.openAdd(AddRequest(fileUris = listOf(stream)))
                else intent.getStringExtra(Intent.EXTRA_TEXT)?.let { vm.openAdd(AddRequest(links = linksIn(it))) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                if (uris.isNotEmpty()) vm.openAdd(AddRequest(fileUris = uris))
            }
        }
    }

    /** Keeps the magnet links and addresses of shared text, one per line. */
    private fun linksIn(text: String): String {
        val found = Regex("""(magnet:\?\S+|https?://\S+)""").findAll(text).map { it.value }.toList()
        return if (found.isEmpty()) text.trim() else found.joinToString("\n")
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme) { Surface(content = content) }
}

@Composable
private fun App(vm: AppViewModel) {
    val owner = LocalLifecycleOwner.current
    // Refresh every 2 seconds while the app is on screen.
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
        Screen.Search -> SearchScreen(vm)
        Screen.Rss -> RssScreen(vm)
        is Screen.Detail -> DetailScreen(vm, s.hash, s.pickFiles)
    }
}
