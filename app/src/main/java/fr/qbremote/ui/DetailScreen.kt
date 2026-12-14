package fr.qbremote.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.qbremote.data.Peer
import fr.qbremote.data.Torrent
import fr.qbremote.data.TorrentFile
import fr.qbremote.data.Tracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val tabs = listOf("Infos", "Fichiers", "Trackers", "Pairs")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(vm: AppViewModel, hash: String, pickFiles: Boolean) {
    val t = vm.torrents.find { it.hash == hash }
    var tab by rememberSaveable { mutableIntStateOf(if (pickFiles) 1 else 0) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    // Right after an add, the torrent can take a few seconds to show up.
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(hash) { delay(8000); waited = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t?.name ?: "Torrent", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { vm.screen = Screen.Torrents }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
                },
                actions = {
                    if (t != null) Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Plus d'actions") }
                        val h = listOf(t.hash)
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Changer l'emplacement") }, { menu = false; dialog = "move" })
                            DropdownMenuItem({ Text("Renommer le torrent") }, { menu = false; dialog = "rename" })
                            DropdownMenuItem({ Text("Catégorie") }, { menu = false; dialog = "category" })
                            DropdownMenuItem({ Text("Tags") }, { menu = false; dialog = "tags" })
                            DropdownMenuItem({ Text("Limites de vitesse et ratio") }, { menu = false; dialog = "limits" })
                            HorizontalDivider()
                            CheckItem("Forcer le démarrage", t.forceStart) { menu = false; vm.setForceStart(h, !t.forceStart) }
                            CheckItem("Téléchargement séquentiel", t.sequential) { menu = false; vm.toggleSequential(h) }
                            CheckItem("Premières et dernières pièces d'abord", t.firstLastPiece) { menu = false; vm.toggleFirstLast(h) }
                            HorizontalDivider()
                            DropdownMenuItem({ Text("Revérifier les fichiers") }, { menu = false; vm.recheck(h) })
                            DropdownMenuItem({ Text("Réannoncer aux trackers") }, { menu = false; vm.reannounce(h) })
                            HorizontalDivider()
                            DropdownMenuItem({ Text("Monter en tête de file") }, { menu = false; vm.queue(h, "topPrio") })
                            DropdownMenuItem({ Text("Monter d'un cran") }, { menu = false; vm.queue(h, "increasePrio") })
                            DropdownMenuItem({ Text("Descendre d'un cran") }, { menu = false; vm.queue(h, "decreasePrio") })
                            DropdownMenuItem({ Text("Descendre en bas de file") }, { menu = false; vm.queue(h, "bottomPrio") })
                            HorizontalDivider()
                            DropdownMenuItem({ Text("Copier le lien magnet") }, {
                                menu = false
                                clipboard.setText(AnnotatedString(t.magnetUri))
                                vm.message("Lien magnet copié")
                            })
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(vm.snackbar) },
    ) { pad ->
        if (t == null) {
            Column(Modifier.padding(pad)) {
                if (!waited) CenterMessage("Chargement du torrent…", null, null, null)
                else CenterMessage("Ce torrent n'est plus sur le serveur", null, "Retour à la liste") { vm.screen = Screen.Torrents }
            }
            return@Scaffold
        }
        Column(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                LinearProgressIndicator(
                    progress = { t.progress.toFloat() }, modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = progressColor(t), drawStopIndicator = {},
                )
                Text(
                    "${stateLabel(t)} · ${fmtPercent(t.progress)}" + if (t.forceStart) " · forcé" else "",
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
            if (pickFiles && t.isPaused && !t.isComplete) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(
                        "Décoche les fichiers à ignorer, puis appuie sur Reprendre pour lancer le téléchargement.",
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            PrimaryScrollableTabRow(selectedTabIndex = tab, modifier = Modifier.padding(top = 8.dp), edgePadding = 8.dp) {
                tabs.forEachIndexed { i, label -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) }) }
            }
            Column(Modifier.weight(1f)) {
                when (tab) {
                    0 -> InfoTab(t, onMove = { dialog = "move" })
                    1 -> FilesTab(vm, t.hash)
                    2 -> Polled(hash, { h -> vm.call { it.trackers(h) } }) { trackers: List<Tracker> ->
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
                    else -> Polled(hash, { h -> vm.call { it.peers(h) } }) { peers: List<Peer> ->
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
                OutlinedButton(onClick = { dialog = "move" }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.DriveFileMove, null, Modifier.size(18.dp))
                    Text("Emplacement", Modifier.padding(start = 6.dp), maxLines = 1)
                }
                IconButton(onClick = { dialog = "delete" }) {
                    Icon(Icons.Outlined.Delete, "Supprimer", tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        val h = listOf(t.hash)
        when (dialog) {
            "move" -> MoveDialog(vm, h, t.savePath) { dialog = null }
            "delete" -> DeleteDialog("Supprimer « ${t.name} » ?", onDismiss = { dialog = null }) { withFiles ->
                dialog = null; vm.delete(h, withFiles)
            }
            "rename" -> RenameDialog(t, { dialog = null }) { vm.rename(t, it) }
            "category" -> CategoryDialog(vm, h, t.category) { dialog = null }
            "tags" -> TagsDialog(vm, listOf(t)) { dialog = null }
            "limits" -> TorrentLimitsDialog(vm, listOf(t)) { dialog = null }
        }
    }
}

@Composable
private fun CheckItem(label: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) }, onClick = onClick,
        trailingIcon = { if (checked) Icon(Icons.Default.Check, "Activé") },
    )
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
private fun InfoTab(t: Torrent, onMove: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Tap the folder to move the torrent.
        Row(Modifier.fillMaxWidth().clickable(onClick = onMove), verticalAlignment = Alignment.CenterVertically) {
            Text("Emplacement", Modifier.weight(0.4f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(t.savePath, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            Icon(Icons.Outlined.DriveFileMove, "Changer l'emplacement", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        InfoLine("Taille", fmtBytes(t.size))
        InfoLine("Téléchargé", fmtBytes(t.downloaded))
        InfoLine("Envoyé", fmtBytes(t.uploaded))
        if (t.isDownloading) InfoLine("Temps restant", fmtEta(t.eta))
        InfoLine("Catégorie", t.category.ifBlank { "Aucune" })
        InfoLine("Tags", t.tags.joinToString(", ").ifBlank { "Aucun" })
        InfoLine("Limites", "↓ ${if (t.dlLimit > 0) fmtSpeed(t.dlLimit) else "∞"}   ↑ ${if (t.upLimit > 0) fmtSpeed(t.upLimit) else "∞"}")
        InfoLine(
            "Ratio max",
            when { t.ratioLimit <= -2.0 -> "Réglage du serveur"; t.ratioLimit < 0 -> "Pas de limite"; else -> fmtRatio(t.ratioLimit) },
        )
        if (t.queuePosition > 0) InfoLine("Place dans la file", t.queuePosition.toString())
        InfoLine("Ajouté le", fmtDate(t.addedOn))
        if (t.completionOn > 0) InfoLine("Terminé le", fmtDate(t.completionOn))
        InfoLine("Hash", t.hash)
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row {
        Text(label, Modifier.weight(0.4f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium)
    }
}

private val priorities = listOf(1 to "Normale", 6 to "Haute", 7 to "Maximale")

@Composable
private fun FilesTab(vm: AppViewModel, hash: String) {
    var files by remember(hash) { mutableStateOf<List<TorrentFile>?>(null) }
    var failed by remember(hash) { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(hash, version) {
        while (true) {
            try {
                files = vm.call { it.files(hash) }; failed = null
            } catch (e: Exception) {
                failed = e.message
            }
            delay(3000)
        }
    }

    var renaming by remember { mutableStateOf<Pair<TorrentFile, Boolean>?>(null) }
    renaming?.let { (file, folder) ->
        val dir = file.name.substringBeforeLast('/', "")
        // For a folder: the one holding the file. Paths are relative to the torrent's folder.
        val old = if (folder) dir else file.name
        val parent = old.substringBeforeLast('/', "")
        RenamePathDialog(
            title = if (folder) "Renommer le dossier" else "Renommer le fichier",
            current = old.substringAfterLast('/'),
            onDismiss = { renaming = null },
        ) { newName ->
            renaming = null
            val new = if (parent.isEmpty()) newName else "$parent/$newName"
            scope.launch {
                try {
                    vm.call { if (folder) it.renameFolder(hash, old, new) else it.renameFile(hash, old, new) }
                    vm.message(if (folder) "Dossier renommé" else "Fichier renommé")
                } catch (e: Exception) {
                    vm.message(e.message ?: "Renommage impossible")
                }
                version++
            }
        }
    }

    fun setPriority(indexes: List<Int>, prio: Int) {
        files = files?.map { if (it.index in indexes) it.copy(priority = prio) else it }
        scope.launch {
            try {
                vm.call { it.setFilePriority(hash, indexes, prio) }
            } catch (e: Exception) {
                vm.message(e.message ?: "Modification impossible")
            }
            version++
        }
    }

    val f = files
    when {
        f == null && failed != null -> CenterMessage("Chargement impossible", failed, null, null)
        f == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        f.isEmpty() -> CenterMessage("Liste des fichiers pas encore connue", "Elle arrive avec les métadonnées du torrent.", null, null)
        else -> LazyColumn(Modifier.fillMaxSize()) {
            item {
                val wanted = f.count { it.priority > 0 }
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "$wanted / ${f.size} fichiers · ${fmtBytes(f.filter { it.priority > 0 }.sumOf { it.size })}",
                        Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = { setPriority(f.map { it.index }, 1) }) { Text("Tout") }
                    TextButton(onClick = { setPriority(f.map { it.index }, 0) }) { Text("Aucun") }
                }
                HorizontalDivider()
            }
            items(f, key = { it.index }) { file ->
                FileRow(file, onRename = { renaming = file to false }, onRenameFolder = { renaming = file to true }) { p ->
                    setPriority(listOf(file.index), p)
                }
            }
        }
    }
}

@Composable
private fun FileRow(f: TorrentFile, onRename: () -> Unit, onRenameFolder: () -> Unit, onPriority: (Int) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { menu = true }.padding(end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = f.priority > 0, onCheckedChange = { onPriority(if (it) 1 else 0) })
        Column(Modifier.weight(1f)) {
            Text(f.name.substringAfterLast('/'), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val dir = f.name.substringBeforeLast('/', "")
            val prio = priorities.firstOrNull { it.first == f.priority }?.second?.let { " · priorité $it".lowercase() }.orEmpty()
            Text(
                (if (dir.isNotEmpty()) "$dir · " else "") + "${fmtBytes(f.size)} · ${fmtPercent(f.progress)}" +
                    (if (f.priority == 0) " · ignoré" else if (f.priority != 1) prio else ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Renommer le fichier") }, { menu = false; onRename() })
                if (f.name.contains('/')) DropdownMenuItem({ Text("Renommer le dossier « ${f.name.substringBeforeLast('/').substringAfterLast('/')} »") }, { menu = false; onRenameFolder() })
                HorizontalDivider()
                DropdownMenuItem({ Text("Ne pas télécharger") }, { menu = false; onPriority(0) })
                priorities.forEach { (p, label) ->
                    DropdownMenuItem(
                        text = { Text("Priorité $label".replaceFirstChar { it.uppercase() }) },
                        onClick = { menu = false; onPriority(p) },
                        trailingIcon = { if (f.priority == p) Icon(Icons.Default.Check, "Actuelle") },
                    )
                }
            }
        }
    }
    HorizontalDivider(Modifier.padding(start = 48.dp))
}

/** Loads a list for the open tab and refreshes it every 3 seconds. */
@Composable
private fun <T> Polled(
    hash: String,
    load: suspend (String) -> List<T>,
    content: LazyListScope.(List<T>) -> Unit,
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
        d == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        d.isEmpty() -> CenterMessage("Rien à afficher pour l'instant", null, null, null)
        else -> LazyColumn(Modifier.fillMaxSize()) { content(d) }
    }
}
