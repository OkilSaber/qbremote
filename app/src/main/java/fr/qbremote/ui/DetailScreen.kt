package fr.qbremote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.qbremote.data.Peer
import fr.qbremote.data.Torrent
import fr.qbremote.data.TorrentFile
import fr.qbremote.data.Tracker
import kotlinx.coroutines.delay

private val tabs = listOf("Infos", "Fichiers", "Trackers", "Pairs")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(vm: AppViewModel, hash: String) {
    val t = vm.torrents.find { it.hash == hash }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showMove by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t?.name ?: "Torrent", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { vm.screen = Screen.Torrents }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
                },
            )
        },
        snackbarHost = { SnackbarHost(vm.snackbar) },
    ) { pad ->
        if (t == null) {
            Column(Modifier.padding(pad)) { CenterMessage("Ce torrent n'est plus sur le serveur", null, "Retour à la liste") { vm.screen = Screen.Torrents } }
            return@Scaffold
        }
        Column(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                LinearProgressIndicator(
                    progress = { t.progress.toFloat() }, modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = progressColor(t), drawStopIndicator = {},
                )
                Text(
                    "${stateLabel(t)} · ${fmtPercent(t.progress)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Réception", fmtSpeed(t.dlspeed), Modifier.weight(1f))
                    Stat("Envoi", fmtSpeed(t.upspeed), Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Sources / pairs", "${t.numSeeds} / ${t.numLeechs}", Modifier.weight(1f))
                    Stat("Ratio", fmtRatio(t.ratio), Modifier.weight(1f))
                }
            }
            PrimaryTabRow(selectedTabIndex = tab, modifier = Modifier.padding(top = 8.dp)) {
                tabs.forEachIndexed { i, label -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) }) }
            }
            Column(Modifier.weight(1f)) {
                when (tab) {
                    0 -> InfoTab(t)
                    1 -> Polled(vm, hash, { vm.files(it) }) { files: List<TorrentFile> ->
                        items(files) { f ->
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text(f.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${fmtBytes(f.size)} · ${fmtPercent(f.progress)}" + if (f.priority == 0) " · ignoré" else "",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        }
                    }
                    2 -> Polled(vm, hash, { vm.trackers(it) }) { trackers: List<Tracker> ->
                        items(trackers) { tr ->
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text(tr.url, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val st = when (tr.status) { 0 -> "Désactivé"; 1 -> "Pas encore contacté"; 2 -> "Fonctionne"; 3 -> "Mise à jour"; else -> "Ne répond pas" }
                                Text(
                                    "$st · ${tr.peers} pairs" + if (tr.msg.isNotBlank()) " · ${tr.msg}" else "",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        }
                    }
                    else -> Polled(vm, hash, { vm.peers(it) }) { peers: List<Peer> ->
                        items(peers) { p ->
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.address, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${p.client.ifBlank { "Client inconnu" }} · ${fmtPercent(p.progress)}",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("↓ ${fmtSpeed(p.dlSpeed)}", style = MaterialTheme.typography.bodySmall)
                                    Text("↑ ${fmtSpeed(p.upSpeed)}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { vm.togglePause(t) }, modifier = Modifier.weight(1f)) {
                    Icon(if (t.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, null, Modifier.size(18.dp))
                    Text(if (t.isPaused) "Reprendre" else "Pause", Modifier.padding(start = 6.dp))
                }
                OutlinedButton(onClick = { showMove = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.DriveFileMove, null, Modifier.size(18.dp))
                    Text("Déplacer", Modifier.padding(start = 6.dp))
                }
                IconButton(onClick = { showDelete = true }) {
                    Icon(Icons.Outlined.Delete, "Supprimer", tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        if (showMove) MoveDialog(vm, t) { showMove = false }
        if (showDelete) DeleteDialog(t, onDismiss = { showDelete = false }) { withFiles ->
            showDelete = false
            vm.delete(t, withFiles)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Column(Modifier.padding(10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun InfoTab(t: Torrent) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InfoLine("Dossier", t.savePath)
        InfoLine("Taille", fmtBytes(t.size))
        InfoLine("Téléchargé", fmtBytes(t.downloaded))
        if (!t.isComplete && !t.isPaused) InfoLine("Temps restant", fmtEta(t.eta))
        InfoLine("Catégorie", t.category.ifBlank { "Aucune" })
        InfoLine("Ajouté le", fmtDate(t.addedOn))
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row {
        Text(label, Modifier.weight(0.4f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Loads a list for the open tab and refreshes it every 3 seconds. */
@Composable
private fun <T> Polled(
    vm: AppViewModel,
    hash: String,
    load: suspend (String) -> List<T>,
    content: androidx.compose.foundation.lazy.LazyListScope.(List<T>) -> Unit,
) {
    var data by remember(hash) { mutableStateOf<List<T>?>(null) }
    var failed by remember(hash) { mutableStateOf<String?>(null) }
    val currentLoad by rememberUpdatedState(load)
    LaunchedEffect(hash) {
        while (true) {
            try {
                data = currentLoad(hash); failed = null
            } catch (e: Exception) {
                failed = e.message
            }
            delay(3000)
        }
    }
    val d = data
    when {
        d == null && failed != null -> CenterMessage("Chargement impossible", failed, null, null)
        d == null -> CenterMessage("Chargement…", null, null, null)
        d.isEmpty() -> CenterMessage("Rien à afficher pour l'instant", null, null, null)
        else -> LazyColumn(Modifier.fillMaxSize()) { content(d) }
    }
}

@Composable
private fun MoveDialog(vm: AppViewModel, t: Torrent, onDismiss: () -> Unit) {
    var path by remember { mutableStateOf(t.savePath) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Déplacer le torrent") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PathField(
                    value = path, onValueChange = { path = it },
                    history = vm.paths, defaultPath = vm.defaultPath,
                    onTogglePin = vm::togglePin, onRemove = vm::removePath,
                    listDirs = vm::listDirs,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (path.isNotBlank()) { vm.move(t, path); onDismiss() }
            }) { Text("Déplacer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun DeleteDialog(t: Torrent, onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
    var withFiles by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Supprimer « ${t.name} » ?") },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = withFiles, onCheckedChange = { withFiles = it })
                Text("Supprimer aussi les fichiers téléchargés (définitif)")
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(withFiles) }) {
                Text(if (withFiles) "Supprimer avec les fichiers" else "Retirer le torrent", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
