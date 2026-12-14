package fr.qbremote.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.RssFeed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.qbremote.data.RssFeed
import fr.qbremote.data.RssRule
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RssScreen(vm: AppViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    var feeds by remember { mutableStateOf<List<RssFeed>?>(null) }
    var rules by remember { mutableStateOf<List<RssRule>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<RssRule?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(version) {
        while (true) {
            try {
                feeds = vm.call { it.rssFeeds() }
                rules = vm.call { it.rssRules() }
                error = null
            } catch (e: Exception) {
                error = e.message
            }
            delay(10_000)
        }
    }

    fun run(success: String? = null, block: suspend (fr.qbremote.data.QbClient) -> Unit) {
        scope.launch {
            try {
                vm.call(block); success?.let { vm.message(it) }
            } catch (e: Exception) {
                vm.message(e.message ?: "Action impossible")
            }
            version++
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Flux RSS") },
                navigationIcon = { IconButton(onClick = { vm.screen = Screen.Torrents }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
                actions = {
                    if (tab == 0) IconButton(onClick = { run("Actualisation demandée") { c -> feeds.orEmpty().forEach { c.rssRefresh(it.path) } } }) {
                        Icon(Icons.Default.Refresh, "Actualiser les flux")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { if (tab == 0) dialog = "feed" else { editing = null; dialog = "rule" } },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text(if (tab == 0) "Ajouter un flux" else "Ajouter une règle") },
            )
        },
        snackbarHost = { SnackbarHost(vm.snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Flux") })
                Tab(tab == 1, { tab = 1 }, text = { Text("Téléchargement auto") })
            }
            val f = feeds
            val r = rules
            when {
                error != null && f == null -> CenterMessage("RSS indisponible", error, null, null)
                f == null || r == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                tab == 0 && f.isEmpty() -> CenterMessage("Aucun flux RSS", "Ajoute l'adresse d'un flux pour voir ses torrents ici.", null, icon = Icons.Outlined.RssFeed)
                tab == 0 -> FeedList(vm, f, onRefresh = { p -> run { it.rssRefresh(p) } }, onDelete = { p -> run("Flux supprimé") { it.rssRemove(p) } }) { feed, articleId ->
                    run { it.rssMarkRead(feed.path, articleId) }
                }
                r.isEmpty() -> CenterMessage(
                    "Aucune règle", "Une règle télécharge automatiquement les nouveaux torrents d'un flux qui correspondent à des mots-clés.", null, null,
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(r, key = { it.name }) { rule ->
                        Row(
                            Modifier.fillMaxWidth().clickable { editing = rule; dialog = "rule" }.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(rule.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    listOfNotNull(
                                        rule.mustContain.takeIf { it.isNotBlank() }?.let { "contient « $it »" },
                                        rule.savePath.takeIf { it.isNotBlank() }?.let { "→ $it" },
                                    ).joinToString(" · ").ifEmpty { "Tous les articles" },
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Switch(rule.enabled, { on ->
                                val def = JSONObject(rule.def.toString()).put("enabled", on)
                                run { it.rssSetRule(rule.name, def) }
                            })
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }

    when (dialog) {
        "feed" -> AddFeedDialog({ dialog = null }) { url -> dialog = null; run("Flux ajouté") { it.rssAddFeed(url) } }
        "rule" -> RuleDialog(
            vm, editing, feeds.orEmpty(),
            onDismiss = { dialog = null },
            onDelete = { name -> dialog = null; run("Règle supprimée") { it.rssRemoveRule(name) } },
        ) { name, def -> dialog = null; run("Règle enregistrée") { it.rssSetRule(name, def) } }
    }
}

@Composable
private fun FeedList(
    vm: AppViewModel,
    feeds: List<RssFeed>,
    onRefresh: (String) -> Unit,
    onDelete: (String) -> Unit,
    onRead: (RssFeed, String) -> Unit,
) {
    var open by remember { mutableStateOf(feeds.singleOrNull()?.path) }
    LazyColumn(Modifier.fillMaxSize()) {
        feeds.forEach { feed ->
            item(key = "f:" + feed.path) {
                var menu by remember { mutableStateOf(false) }
                val unread = feed.articles.count { !it.isRead }
                Row(
                    Modifier.fillMaxWidth().clickable { open = if (open == feed.path) null else feed.path }
                        .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (feed.hasError) Icons.Outlined.ErrorOutline else Icons.Outlined.RssFeed, null,
                        tint = if (feed.hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(feed.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (feed.loading) "Actualisation…" else "${feed.articles.size} articles" + if (unread > 0) " · $unread non lus" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(if (open == feed.path) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Actions du flux") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Actualiser") }, { menu = false; onRefresh(feed.path) })
                            DropdownMenuItem({ Text("Supprimer le flux", color = MaterialTheme.colorScheme.error) }, { menu = false; onDelete(feed.path) })
                        }
                    }
                }
                HorizontalDivider()
            }
            if (open == feed.path) items(feed.articles, key = { "a:" + feed.path + it.id }) { a ->
                Column(
                    Modifier.fillMaxWidth()
                        .clickable {
                            onRead(feed, a.id)
                            vm.openAdd(AddRequest(links = a.torrentUrl.ifBlank { a.link }))
                        }
                        .padding(start = 52.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                ) {
                    Text(
                        a.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (a.isRead) FontWeight.Normal else FontWeight.SemiBold,
                    )
                    if (a.date.isNotBlank()) Text(a.date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun AddFeedDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var url by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter un flux RSS") },
        text = {
            Column {
                OutlinedTextField(
                    url, { url = it; err = null }, Modifier.fillMaxWidth(),
                    label = { Text("Adresse du flux") }, placeholder = { Text("https://exemple.org/rss") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (!url.trim().startsWith("http")) err = "L'adresse doit commencer par http:// ou https://" else onAdd(url.trim())
            }) { Text("Ajouter") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun RuleDialog(
    vm: AppViewModel,
    rule: RssRule?,
    feeds: List<RssFeed>,
    onDismiss: () -> Unit,
    onDelete: (String) -> Unit,
    onSave: (String, JSONObject) -> Unit,
) {
    var name by remember { mutableStateOf(rule?.name ?: "") }
    var contains by remember { mutableStateOf(rule?.mustContain ?: "") }
    var notContains by remember { mutableStateOf(rule?.mustNotContain ?: "") }
    var path by remember { mutableStateOf(rule?.savePath ?: "") }
    var category by remember { mutableStateOf(rule?.category ?: "") }
    var chosenFeeds by remember { mutableStateOf(rule?.affectedFeeds?.toSet() ?: feeds.map { it.url }.toSet()) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (rule == null) "Nouvelle règle" else "Modifier la règle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rule == null) OutlinedTextField(name, { name = it; err = null }, Modifier.fillMaxWidth(), label = { Text("Nom") }, singleLine = true)
                OutlinedTextField(
                    contains, { contains = it }, Modifier.fillMaxWidth(), label = { Text("Doit contenir") }, singleLine = true,
                    supportingText = { Text("Mots séparés par des espaces, tous requis. « | » pour « ou ».") },
                )
                OutlinedTextField(notContains, { notContains = it }, Modifier.fillMaxWidth(), label = { Text("Ne doit pas contenir") }, singleLine = true)
                PathField(
                    value = path, onValueChange = { path = it },
                    history = vm.paths, defaultPath = vm.defaultPath,
                    onTogglePin = vm::togglePin, onRemove = vm::removePath,
                    listDirs = vm::listDirs,
                )
                if (vm.categories.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.categories.forEach { c ->
                        FilterChip(category == c.name, { category = if (category == c.name) "" else c.name }, label = { Text(c.name) })
                    }
                }
                if (feeds.isNotEmpty()) {
                    Text("Flux surveillés", style = MaterialTheme.typography.labelMedium)
                    feeds.forEach { f ->
                        Row(Modifier.fillMaxWidth().clickable {
                            chosenFeeds = if (f.url in chosenFeeds) chosenFeeds - f.url else chosenFeeds + f.url
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(f.url in chosenFeeds, { on -> chosenFeeds = if (on) chosenFeeds + f.url else chosenFeeds - f.url })
                            Text(f.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (rule != null) TextButton(onClick = { onDelete(rule.name) }) {
                    Text("Supprimer la règle", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = name.trim()
                when {
                    n.isEmpty() -> err = "Donne un nom à la règle"
                    chosenFeeds.isEmpty() && feeds.isNotEmpty() -> err = "Choisis au moins un flux"
                    else -> {
                        // Keep the fields this screen does not show, and fill both the old and new save-path keys.
                        val def = rule?.let { JSONObject(it.def.toString()) } ?: JSONObject().put("enabled", true)
                        def.put("mustContain", contains.trim())
                        def.put("mustNotContain", notContains.trim())
                        def.put("savePath", path.trim())
                        def.put("assignedCategory", category)
                        def.put("affectedFeeds", JSONArray(chosenFeeds.toList()))
                        val tp = def.optJSONObject("torrentParams") ?: JSONObject()
                        tp.put("save_path", path.trim())
                        tp.put("category", category)
                        if (path.isNotBlank()) tp.put("use_auto_tmm", false)
                        def.put("torrentParams", tp)
                        onSave(n, def)
                    }
                }
            }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
