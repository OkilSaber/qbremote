package fr.qbremote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.qbremote.data.Torrent
import kotlinx.coroutines.launch

private val filters = listOf("Tous", "En cours", "Actifs", "Terminés", "En pause", "Erreurs")

private fun Torrent.matches(filter: Int) = when (filter) {
    1 -> isDownloading
    2 -> isActive
    3 -> isComplete
    4 -> isPaused
    5 -> isError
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
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val all = vm.torrents
    val byGroup = all.filter {
        (vm.categoryFilter == null || it.category == vm.categoryFilter) &&
            (vm.tagFilter == null || (if (vm.tagFilter == "") it.tags.isEmpty() else vm.tagFilter in it.tags))
    }
    val shown = vm.sorted(
        byGroup.filter { it.matches(filter) && (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true)) }
    )
    val selecting = vm.selection.isNotEmpty()
    val selected = all.filter { it.hash in vm.selection }
    val selectedHashes = selected.map { it.hash }

    BackHandler(enabled = selecting) { vm.selection = emptySet() }

    Scaffold(
        topBar = {
            if (selecting) TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                navigationIcon = { IconButton(onClick = { vm.selection = emptySet() }) { Icon(Icons.Default.Close, "Annuler la sélection") } },
                title = { Text("${vm.selection.size} sélectionné${if (vm.selection.size > 1) "s" else ""}") },
                actions = {
                    IconButton(onClick = { vm.selection = shown.map { it.hash }.toSet() }) { Icon(Icons.Outlined.SelectAll, "Tout sélectionner") }
                    IconButton(onClick = { dialog = "move" }) { Icon(Icons.Outlined.DriveFileMove, "Changer l'emplacement") }
                    IconButton(onClick = { dialog = "delete" }) { Icon(Icons.Outlined.Delete, "Supprimer") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Plus d'actions") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Reprendre") }, { menu = false; vm.start(selectedHashes) })
                            DropdownMenuItem({ Text("Mettre en pause") }, { menu = false; vm.stop(selectedHashes) })
                            DropdownMenuItem({ Text("Forcer le démarrage") }, { menu = false; vm.setForceStart(selectedHashes, true) })
                            HorizontalDivider()
                            DropdownMenuItem({ Text("Catégorie") }, { menu = false; dialog = "category" })
                            DropdownMenuItem({ Text("Tags") }, { menu = false; dialog = "tags" })
                            DropdownMenuItem({ Text("Limites") }, { menu = false; dialog = "limits" })
                            HorizontalDivider()
                            DropdownMenuItem({ Text("Revérifier") }, { menu = false; vm.recheck(selectedHashes) })
                            DropdownMenuItem({ Text("Réannoncer") }, { menu = false; vm.reannounce(selectedHashes) })
                            DropdownMenuItem({ Text("Monter en tête de file") }, { menu = false; vm.queue(selectedHashes, "topPrio") })
                            DropdownMenuItem({ Text("Descendre en bas de file") }, { menu = false; vm.queue(selectedHashes, "bottomPrio") })
                        }
                    }
                },
            ) else TopAppBar(
                title = {
                    if (searching) TextField(
                        value = query, onValueChange = { query = it },
                        placeholder = { Text("Filtrer par nom") }, singleLine = true,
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
                        Icon(if (searching) Icons.Default.Close else Icons.Default.Search, if (searching) "Fermer le filtre" else "Filtrer par nom")
                    }
                    IconButton(onClick = { vm.toggleAltSpeed() }) {
                        Icon(
                            Icons.Outlined.Speed,
                            if (vm.serverState?.altSpeed == true) "Désactiver la vitesse réduite" else "Activer la vitesse réduite",
                            tint = if (vm.serverState?.altSpeed == true) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Trier") }
                        DropdownMenu(sortMenu, { sortMenu = false }) {
                            SortBy.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.label) },
                                    onClick = { vm.chooseSort(s) },
                                    trailingIcon = {
                                        if (vm.sort == s) Icon(if (vm.sortDescending) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward, if (vm.sortDescending) "Décroissant" else "Croissant")
                                    },
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Rechercher des torrents") }, { menu = false; vm.screen = Screen.Search })
                            DropdownMenuItem({ Text("Flux RSS") }, { menu = false; vm.screen = Screen.Rss })
                            HorizontalDivider()
                            DropdownMenuItem({ Text("Tout mettre en pause") }, { menu = false; vm.stopAll() })
                            DropdownMenuItem({ Text("Tout reprendre") }, { menu = false; vm.startAll() })
                            DropdownMenuItem({ Text("Vitesse du serveur") }, { menu = false; dialog = "speed" })
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Notifier les téléchargements terminés") },
                                onClick = { vm.toggleNotifyDone() },
                                trailingIcon = { if (vm.notifyDone) Icon(Icons.Default.CheckCircle, "Activé", tint = MaterialTheme.colorScheme.primary) },
                            )
                            DropdownMenuItem({ Text("Serveurs") }, { menu = false; vm.screen = Screen.Servers })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!selecting) ExtendedFloatingActionButton(
                onClick = { vm.openAdd() },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Ajouter") },
            )
        },
        snackbarHost = { SnackbarHost(vm.snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            vm.serverState?.let { st ->
                Row(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SpeedLabel(Icons.Default.ArrowDownward, fmtSpeed(st.dlSpeed) + if (st.dlLimit > 0) " (max ${fmtSpeed(st.dlLimit)})" else "")
                    SpeedLabel(Icons.Default.ArrowUpward, fmtSpeed(st.upSpeed) + if (st.upLimit > 0) " (max ${fmtSpeed(st.upLimit)})" else "")
                    Spacer(Modifier.weight(1f))
                    if (st.freeSpace >= 0) Text(
                        "${fmtBytes(st.freeSpace)} libres", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEachIndexed { i, label ->
                    val n = byGroup.count { it.matches(i) }
                    if (i == 0 || n > 0 || filter == i) FilterChip(
                        selected = filter == i, onClick = { filter = i },
                        label = { Text("$label $n") },
                    )
                }
            }
            if (vm.categories.isNotEmpty() || vm.tags.isNotEmpty()) Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (vm.categories.isNotEmpty()) GroupChip(
                    label = when (vm.categoryFilter) { null -> "Catégorie"; "" -> "Sans catégorie"; else -> vm.categoryFilter!! },
                    active = vm.categoryFilter != null,
                    options = listOf(null to "Toutes les catégories", "" to "Sans catégorie") + vm.categories.map { it.name to it.name },
                    onPick = { vm.categoryFilter = it },
                )
                if (vm.tags.isNotEmpty()) GroupChip(
                    label = when (vm.tagFilter) { null -> "Tag"; "" -> "Sans tag"; else -> vm.tagFilter!! },
                    active = vm.tagFilter != null,
                    options = listOf(null to "Tous les tags", "" to "Sans tag") + vm.tags.map { it to it },
                    onPick = { vm.tagFilter = it },
                )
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
                    "Impossible de joindre le serveur", err, "Réessayer", icon = Icons.Outlined.CloudOff,
                ) { scope.launch { vm.refresh() } }
                all.isEmpty() -> CenterMessage(
                    "Aucun torrent sur ce serveur", "Ajoute un lien magnet ou un fichier .torrent pour commencer.", "Ajouter un torrent",
                ) { vm.openAdd() }
                shown.isEmpty() -> CenterMessage("Aucun torrent ne correspond", null, null, null)
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(shown, key = { it.hash }) { t ->
                        val isSel = t.hash in vm.selection
                        TorrentRow(
                            t, selected = isSel,
                            onClick = {
                                if (selecting) vm.selection = if (isSel) vm.selection - t.hash else vm.selection + t.hash
                                else vm.screen = Screen.Detail(t.hash)
                            },
                            onLongClick = { vm.selection = if (isSel) vm.selection - t.hash else vm.selection + t.hash },
                            onToggle = { vm.togglePause(t) },
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }

    when (dialog) {
        "move" -> MoveDialog(vm, selectedHashes, selected.map { it.savePath }.distinct().singleOrNull().orEmpty()) {
            dialog = null; vm.selection = emptySet()
        }
        "delete" -> DeleteDialog(
            "Supprimer ${selected.size} torrent${if (selected.size > 1) "s" else ""} ?",
            onDismiss = { dialog = null },
        ) { withFiles -> dialog = null; vm.delete(selectedHashes, withFiles) }
        "category" -> CategoryDialog(vm, selectedHashes, selected.map { it.category }.distinct().singleOrNull()) { dialog = null }
        "tags" -> TagsDialog(vm, selected) { dialog = null }
        "limits" -> TorrentLimitsDialog(vm, selected) { dialog = null }
        "speed" -> GlobalSpeedDialog(vm) { dialog = null }
    }
}

@Composable
private fun GroupChip(label: String, active: Boolean, options: List<Pair<String?, String>>, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = active, onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp)) },
        )
        DropdownMenu(open, { open = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem({ Text(text) }, { open = false; onPick(value) })
            }
        }
    }
}

@Composable
private fun SpeedLabel(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TorrentRow(t: Torrent, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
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
            if (t.category.isNotEmpty() || t.tags.isNotEmpty()) Text(
                (listOf(t.category).filter { it.isNotEmpty() } + t.tags.map { "#$it" }).joinToString("  "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
            )
        }
        IconButton(onClick = onToggle) {
            if (t.isPaused) Icon(Icons.Default.PlayArrow, "Reprendre") else Icon(Icons.Default.Pause, "Mettre en pause")
        }
    }
}

@Composable
fun CenterMessage(title: String, body: String?, action: String?, icon: ImageVector? = null, onAction: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        if (action != null && onAction != null) Button(onClick = onAction, modifier = Modifier.padding(top = 16.dp)) { Text(action) }
    }
}
