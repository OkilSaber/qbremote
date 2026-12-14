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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.qbremote.data.SearchResult
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val searchSorts = listOf("Sources", "Taille", "Nom")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(vm: AppViewModel) {
    var query by remember { mutableStateOf("") }
    var searchId by remember { mutableStateOf<Int?>(null) }
    var running by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var plugins by remember { mutableStateOf<Int?>(null) }
    var sortBy by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        plugins = runCatching { vm.call { it.searchPluginCount() } }.getOrElse {
            error = it.message; -1
        }
    }
    // Poll the running search.
    LaunchedEffect(searchId) {
        val id = searchId ?: return@LaunchedEffect
        while (true) {
            try {
                val st = vm.call { it.searchResults(id) }
                results = st.results
                running = st.running
                if (!st.running) break
            } catch (e: Exception) {
                error = e.message; running = false; break
            }
            delay(1000)
        }
    }
    // Free the search on the server when leaving the screen.
    DisposableEffect(Unit) {
        onDispose {
            searchId?.let { id ->
                @Suppress("OPT_IN_USAGE")
                GlobalScope.launch { runCatching { vm.call { it.searchStop(id) } } }
            }
        }
    }

    fun start() {
        val q = query.trim()
        if (q.length < 2) { error = "Tape au moins 2 caractères"; return }
        error = null
        scope.launch {
            searchId?.let { old -> runCatching { vm.call { it.searchStop(old) } } }
            results = emptyList()
            running = true
            try {
                searchId = vm.call { it.searchStart(q) }
            } catch (e: Exception) {
                error = e.message; running = false
            }
        }
    }

    val sorted = when (sortBy) {
        0 -> results.sortedByDescending { it.seeders }
        1 -> results.sortedByDescending { it.size }
        else -> results.sortedBy { it.name.lowercase() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Rechercher des torrents") },
                navigationIcon = { IconButton(onClick = { vm.screen = Screen.Torrents }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
            )
        },
        snackbarHost = { SnackbarHost(vm.snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                query, { query = it; error = null },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("debian iso") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { start() }),
                trailingIcon = {
                    if (running) IconButton(onClick = {
                        searchId?.let { id -> scope.launch { runCatching { vm.call { it.searchStop(id) } } } }
                        running = false
                    }) { Icon(Icons.Default.Stop, "Arrêter la recherche") }
                    else IconButton(onClick = ::start) { Icon(Icons.Default.Search, "Rechercher") }
                },
            )
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            if (results.isNotEmpty()) Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("${results.size} résultats", Modifier.padding(top = 16.dp, end = 8.dp), style = MaterialTheme.typography.bodySmall)
                searchSorts.forEachIndexed { i, label ->
                    FilterChip(selected = sortBy == i, onClick = { sortBy = i }, label = { Text(label) })
                }
            }
            Box(Modifier.weight(1f)) {
                when {
                    error != null && results.isEmpty() -> CenterMessage("Recherche impossible", error, null, null)
                    plugins == 0 -> CenterMessage(
                        "Aucun moteur de recherche actif",
                        "Installe et active des plugins de recherche dans qBittorrent (onglet Recherche), puis reviens ici.",
                        null, null,
                    )
                    results.isEmpty() && searchId != null && !running -> CenterMessage("Aucun résultat", "Essaie d'autres mots.", null, null)
                    results.isEmpty() && searchId == null -> CenterMessage(
                        "Cherche avec les moteurs de qBittorrent",
                        "La recherche passe par les plugins installés sur le serveur.", null, null,
                    )
                    else -> LazyColumn {
                        items(sorted, key = { it.url + it.site }) { r ->
                            Column(
                                Modifier.fillMaxWidth()
                                    .clickable { vm.openAdd(AddRequest(links = r.url)) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Text(r.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${fmtBytes(r.size)} · ${r.seeders} sources · ${r.leechers} pairs · ${r.site}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }
    }
}
