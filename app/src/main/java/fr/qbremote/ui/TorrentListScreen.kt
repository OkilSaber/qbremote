package fr.qbremote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Icon
import fr.qbremote.data.Torrent
import kotlinx.coroutines.launch

private val filters = listOf("Tous", "En cours", "Actifs", "Finis", "Pause", "Erreurs")

private fun Torrent.matches(filter: Int) = when (filter) {
    1 -> isDownloading
    2 -> isActive
    3 -> isComplete
    4 -> isPaused
    5 -> isError
    else -> true
}

@Composable
fun progressColor(t: Torrent): Color = tuiColor(t)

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
    BackHandler(enabled = !selecting && searching) { searching = false; query = "" }

    Scaffold(
        containerColor = Tui.bg,
        topBar = {
            if (selecting) TuiTopBar(
                "${vm.selection.size} sélectionné${if (vm.selection.size > 1) "s" else ""}",
                onBack = { vm.selection = emptySet() }, backGlyph = "x",
            ) {
                TuiKey("*", "tout", { vm.selection = shown.map { it.hash }.toSet() })
            } else TuiTopBar("qb-remote") {
                TuiKey("⇄", null, { vm.screen = Screen.Servers }, contentDescription = "Serveurs")
            }
        },
        bottomBar = {
            KeyBar {
                if (selecting) {
                    TuiKey("▶", "reprendre", { vm.start(selectedHashes) })
                    TuiKey("‖", "pause", { vm.stop(selectedHashes) }, color = Tui.amber)
                    TuiKey("⇢", "déplacer", { dialog = "move" })
                    TuiKey("×", "suppr", { dialog = "delete" }, color = Tui.red)
                    Box {
                        TuiKey("⋯", "plus", { menu = true })
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Forcer le démarrage") }, { menu = false; vm.setForceStart(selectedHashes, true) })
                            DropdownMenuItem({ Text("Catégorie") }, { menu = false; dialog = "category" })
                            DropdownMenuItem({ Text("Tags") }, { menu = false; dialog = "tags" })
                            DropdownMenuItem({ Text("Limites") }, { menu = false; dialog = "limits" })
                            HorizontalDivider()
                            DropdownMenuItem({ Text("Revérifier") }, { menu = false; vm.recheck(selectedHashes) })
                            DropdownMenuItem({ Text("Réannoncer") }, { menu = false; vm.reannounce(selectedHashes) })
                            DropdownMenuItem({ Text("Haut de la file") }, { menu = false; vm.queue(selectedHashes, "topPrio") })
                            DropdownMenuItem({ Text("Bas de la file") }, { menu = false; vm.queue(selectedHashes, "bottomPrio") })
                        }
                    }
                } else {
                    TuiKey("+", "ajouter", { vm.openAdd() }, color = Tui.teal)
                    TuiKey("/", "filtrer", { searching = !searching; if (!searching) query = "" })
                    Box {
                        TuiKey("⇅", "trier", { sortMenu = true })
                        DropdownMenu(sortMenu, { sortMenu = false }) {
                            SortBy.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.label) },
                                    onClick = { vm.chooseSort(s) },
                                    trailingIcon = { if (vm.sort == s) Text(if (vm.sortDescending) "↓" else "↑", color = Tui.blue) },
                                )
                            }
                        }
                    }
                    TuiKey(
                        "⚡", if (vm.serverState?.altSpeed == true) "réduite" else null, { dialog = "speed" },
                        contentDescription = "Vitesse du serveur",
                        color = if (vm.serverState?.altSpeed == true) Tui.amber else Tui.blue,
                    )
                    Box {
                        TuiKey("⋯", null, { menu = true }, contentDescription = "Menu")
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Rechercher des torrents") }, { menu = false; vm.screen = Screen.Search })
                            DropdownMenuItem({ Text("Flux RSS") }, { menu = false; vm.screen = Screen.Rss })
                            HorizontalDivider()
                            DropdownMenuItem({ Text("Tout mettre en pause") }, { menu = false; vm.stopAll() })
                            DropdownMenuItem({ Text("Tout reprendre") }, { menu = false; vm.startAll() })
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Notifier les fins de téléchargement") },
                                onClick = { vm.toggleNotifyDone() },
                                trailingIcon = { Text(if (vm.notifyDone) "[x]" else "[ ]", color = Tui.blue) },
                            )
                            DropdownMenuItem({ Text("Serveurs") }, { menu = false; vm.screen = Screen.Servers })
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(vm.snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Header(vm)
            if (searching) OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                prefix = { Text("❯ ", color = Tui.teal) }, placeholder = { Text("filtrer par nom") }, singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
                filters.forEachIndexed { i, label ->
                    val n = byGroup.count { it.matches(i) }
                    if (i == 0 || n > 0 || filter == i) Text(
                        if (filter == i) "[$label $n]" else " $label $n ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (filter == i) Tui.blue else Tui.dim,
                        modifier = Modifier.clickable { filter = i }.padding(horizontal = 4.dp, vertical = 8.dp),
                    )
                }
                if (vm.categories.isNotEmpty()) GroupPicker(
                    label = when (vm.categoryFilter) { null -> "catégorie"; "" -> "sans catégorie"; else -> vm.categoryFilter!! },
                    active = vm.categoryFilter != null,
                    options = listOf(null to "Toutes les catégories", "" to "Sans catégorie") + vm.categories.map { it.name to it.name },
                    onPick = { vm.categoryFilter = it },
                )
                if (vm.tags.isNotEmpty()) GroupPicker(
                    label = when (vm.tagFilter) { null -> "tag"; "" -> "sans tag"; else -> "#" + vm.tagFilter!! },
                    active = vm.tagFilter != null,
                    options = listOf(null to "Tous les tags", "" to "Sans tag") + vm.tags.map { it to it },
                    onPick = { vm.tagFilter = it },
                )
            }
            Text("─".repeat(200), style = MaterialTheme.typography.bodySmall, color = Tui.lineSoft, maxLines = 1, softWrap = false)
            val err = vm.error
            if (err != null && all.isNotEmpty()) Text(
                "× $err", Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                color = Tui.red, style = MaterialTheme.typography.bodySmall,
            )
            when {
                vm.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("connexion…", color = Tui.dim, style = MaterialTheme.typography.bodyMedium)
                }
                err != null && all.isEmpty() -> CenterMessage("Impossible de joindre le serveur", err, "Réessayer") { scope.launch { vm.refresh() } }
                all.isEmpty() -> CenterMessage(
                    "Aucun torrent sur ce serveur", "Ajoute un lien magnet ou un fichier .torrent pour commencer.", "Ajouter un torrent",
                ) { vm.openAdd() }
                shown.isEmpty() -> CenterMessage("Aucun torrent ne correspond", null, null)
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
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

/** Server status, total speeds with their recent history, free space. */
@Composable
private fun Header(vm: AppViewModel) {
    val st = vm.serverState
    val (dot, dotColor) = when {
        vm.error != null -> "●" to Tui.red
        st?.status == "firewalled" -> "●" to Tui.amber
        st == null -> "○" to Tui.dim
        else -> "●" to Tui.teal
    }
    TuiFrame(
        title = "$dot ${vm.activeServer?.name ?: ""}" + if (st?.status == "firewalled") " · pare-feu" else "",
        titleColor = dotColor,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("↓ " + fmtSpeed(st?.dlSpeed ?: 0), style = MaterialTheme.typography.titleLarge, color = Tui.blue)
                Text("  ↑ " + fmtSpeed(st?.upSpeed ?: 0), style = MaterialTheme.typography.bodyMedium, color = Tui.teal, modifier = Modifier.weight(1f))
                if (st != null && st.freeSpace >= 0) Text("${fmtBytes(st.freeSpace)} libres", style = MaterialTheme.typography.bodySmall, color = Tui.dim)
            }
            Sparkline(vm.dlHistory, Tui.blue, Modifier.fillMaxWidth())
            if (st != null && (st.altSpeed || st.dlLimit > 0 || st.upLimit > 0)) Text(
                (if (st.altSpeed) "⚡ vitesse réduite · " else "") +
                    "max ↓ ${if (st.dlLimit > 0) fmtSpeed(st.dlLimit) else "∞"}  ↑ ${if (st.upLimit > 0) fmtSpeed(st.upLimit) else "∞"}",
                style = MaterialTheme.typography.bodySmall, color = if (st.altSpeed) Tui.amber else Tui.dim,
            )
        }
    }
}

@Composable
private fun GroupPicker(label: String, active: Boolean, options: List<Pair<String?, String>>, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Text(
            if (active) "[$label ▾]" else " $label ▾ ",
            style = MaterialTheme.typography.bodyMedium, color = if (active) Tui.blue else Tui.dim,
            modifier = Modifier.clickable { open = true }.padding(horizontal = 4.dp, vertical = 8.dp),
        )
        DropdownMenu(open, { open = false }) {
            options.forEach { (value, text) -> DropdownMenuItem({ Text(text) }, { open = false; onPick(value) }) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TorrentRow(t: Torrent, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, onToggle: () -> Unit) {
    val (glyph, glyphColor) = stateGlyph(t)
    val color = tuiColor(t)
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) Tui.sel else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 8.dp, end = 0.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            if (selected) "▣" else glyph, color = if (selected) Tui.blue else glyphColor,
            style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 1.dp, end = 8.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                t.name, style = MaterialTheme.typography.bodyMedium,
                color = if (t.isPaused && !t.isComplete) Tui.dim else Tui.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Finished torrents: a quieter bar, so the ones still moving stand out.
                BlockBar(t.progress.toFloat(), if (t.isComplete && !t.isError) color.copy(alpha = 0.45f) else color, Modifier.weight(1f))
                val tail = when {
                    t.isError -> " erreur"
                    t.isComplete -> " r ${fmtRatio(t.ratio)}"
                    t.isPaused -> " ${fmtPercent(t.progress).replace(" ", "")} pause"
                    else -> " ${fmtPercent(t.progress).replace(" ", "")} ${fmtEta(t.eta)}"
                }
                Text(tail, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1)
            }
            Text(
                buildAnnotatedString {
                    val parts = mutableListOf<String>()
                    when {
                        t.isError -> parts += stateLabel(t)
                        !t.isPaused && t.dlspeed > 0 -> parts += "↓ ${fmtSpeed(t.dlspeed)}"
                        !t.isPaused && t.upspeed > 0 -> parts += "↑ ${fmtSpeed(t.upspeed)}"
                        else -> parts += stateLabel(t).lowercase()
                    }
                    parts += fmtBytes(t.size)
                    withStyle(SpanStyle(color = Tui.dim)) { append(parts.joinToString(" · ")) }
                    if (t.category.isNotEmpty()) withStyle(SpanStyle(color = Tui.amber)) { append("  ${t.category}") }
                    t.tags.forEach { tag -> withStyle(SpanStyle(color = Tui.teal)) { append(" #$tag") } }
                },
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            if (t.isPaused) "▶" else "‖",
            color = if (t.isPaused) Tui.teal else Tui.amber,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.clickable(onClickLabel = if (t.isPaused) "Reprendre" else "Mettre en pause", onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun CenterMessage(title: String, body: String?, action: String?, icon: ImageVector? = null, onAction: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(32.dp), tint = Tui.dim)
        Text("┌ $title", style = MaterialTheme.typography.titleSmall, color = Tui.text, textAlign = TextAlign.Center)
        if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, color = Tui.dim, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        if (action != null && onAction != null) TuiButton(action, onAction, Modifier.padding(top = 16.dp), primary = true)
    }
}

@Composable
fun Spinner() = CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Tui.blue)
