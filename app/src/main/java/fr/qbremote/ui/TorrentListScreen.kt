package fr.qbremote.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.qbremote.data.Torrent
import kotlinx.coroutines.launch

private val filters = listOf("Tous", "Actifs", "Terminés", "En pause")

private fun Torrent.matches(filter: Int) = when (filter) {
    1 -> isActive
    2 -> isComplete
    3 -> isPaused
    else -> true
}

@Composable
fun progressColor(t: Torrent): Color = when {
    t.isError -> MaterialTheme.colorScheme.error
    t.isComplete -> MaterialTheme.colorScheme.tertiary
    t.isPaused -> MaterialTheme.colorScheme.outline
    else -> MaterialTheme.colorScheme.primary
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TorrentListScreen(vm: AppViewModel) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val all = vm.torrents
    val shown = all.filter { it.matches(filter) && (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true)) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching) TextField(
                        value = query, onValueChange = { query = it },
                        placeholder = { Text("Rechercher un torrent") }, singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        ),
                    ) else Column {
                        Text("Torrents")
                        vm.activeServer?.let {
                            Text(it.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                        Icon(if (searching) Icons.Default.Close else Icons.Default.Search, if (searching) "Fermer la recherche" else "Rechercher")
                    }
                    IconButton(onClick = { vm.screen = Screen.Servers }) { Icon(Icons.Outlined.Dns, "Serveurs") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { vm.openAdd() },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Ajouter") },
            )
        },
        snackbarHost = { SnackbarHost(vm.snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            vm.transfer?.let { tr ->
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SpeedLabel(Icons.Default.ArrowDownward, fmtSpeed(tr.dlSpeed))
                    SpeedLabel(Icons.Default.ArrowUpward, fmtSpeed(tr.upSpeed))
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEachIndexed { i, label ->
                    FilterChip(
                        selected = filter == i, onClick = { filter = i },
                        label = { Text("$label ${all.count { it.matches(i) }}") },
                    )
                }
            }
            val err = vm.error
            if (err != null && all.isNotEmpty()) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(err, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                }
            }
            when {
                vm.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                err != null && all.isEmpty() -> CenterMessage(
                    "Impossible de joindre le serveur", err, "Réessayer",
                ) { scope.launch { vm.refresh() } }
                all.isEmpty() -> CenterMessage(
                    "Aucun torrent sur ce serveur", "Ajoute un lien magnet ou un fichier .torrent pour commencer.", "Ajouter un torrent",
                ) { vm.openAdd() }
                shown.isEmpty() -> CenterMessage("Aucun torrent ne correspond", null, null, null)
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(shown, key = { it.hash }) { t ->
                        TorrentRow(t, onClick = { vm.screen = Screen.Detail(t.hash) }, onToggle = { vm.togglePause(t) })
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedLabel(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TorrentRow(t: Torrent, onClick: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { t.progress.toFloat() }, modifier = Modifier.fillMaxWidth(),
                color = progressColor(t), drawStopIndicator = {},
            )
            Spacer(Modifier.height(4.dp))
            Row {
                val left = if (t.isComplete) "${stateLabel(t)} · ratio ${fmtRatio(t.ratio)}"
                else "${stateLabel(t)} · ${fmtPercent(t.progress)} · ${fmtBytes(t.downloaded)} / ${fmtBytes(t.size)}"
                Text(left, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val right = when {
                    t.isPaused -> ""
                    !t.isComplete && t.dlspeed > 0 -> "${fmtSpeed(t.dlspeed)} · ${fmtEta(t.eta)}"
                    t.upspeed > 0 -> "↑ ${fmtSpeed(t.upspeed)}"
                    else -> ""
                }
                Text(right, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = onToggle) {
            if (t.isPaused) Icon(Icons.Default.PlayArrow, "Reprendre") else Icon(Icons.Default.Pause, "Mettre en pause")
        }
    }
}

@Composable
fun CenterMessage(title: String, body: String?, action: String?, onAction: (() -> Unit)?) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (action == "Réessayer") Icon(Icons.Outlined.CloudOff, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        if (action != null && onAction != null) Button(onClick = onAction, modifier = Modifier.padding(top = 16.dp)) { Text(action) }
    }
}
