package fr.qbremote.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.qbremote.data.AddOptions
import fr.qbremote.data.InfoHash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val layouts = listOf(null to "Réglage du serveur", "Original" to "Original", "Subfolder" to "Sous-dossier", "NoSubfolder" to "Sans sous-dossier")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTorrentScreen(vm: AppViewModel) {
    val req = vm.addRequest
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableIntStateOf(if (req?.fileUris?.isNotEmpty() == true) 1 else 0) }
    var links by remember { mutableStateOf(req?.links ?: "") }
    var fileUris by remember { mutableStateOf(req?.fileUris.orEmpty()) }
    var path by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf(setOf<String>()) }
    var startNow by remember { mutableStateOf(true) }
    var pickFiles by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var sequential by remember { mutableStateOf(false) }
    var firstLast by remember { mutableStateOf(false) }
    var skipCheck by remember { mutableStateOf(false) }
    var layout by remember { mutableStateOf<String?>(null) }
    var rename by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) { fileUris = (fileUris + uris).distinct(); error = null }
    }
    val linkCount = links.lines().count { it.isNotBlank() }
    val single = if (mode == 0) linkCount <= 1 else fileUris.size <= 1

    fun submit() {
        if (mode == 0 && linkCount == 0) { error = "Colle un lien magnet ou une adresse .torrent"; return }
        if (mode == 1 && fileUris.isEmpty()) { error = "Choisis au moins un fichier .torrent"; return }
        busy = true
        error = null
        scope.launch {
            val files = if (mode == 1) withContext(Dispatchers.IO) {
                fileUris.map { u -> displayName(ctx, u) to runCatching { ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() }
            } else emptyList()
            val unreadable = files.firstOrNull { it.second == null }
            if (unreadable != null) {
                error = "Impossible de lire ${unreadable.first ?: "un fichier"}. Choisis-le à nouveau."
                busy = false
                return@launch
            }
            val ok = files.map { it.first to it.second!! }
            val hash = when {
                !single -> null
                mode == 0 -> InfoHash.fromMagnet(links.trim())
                else -> ok.firstOrNull()?.let { InfoHash.fromTorrentFile(it.second) }
            }
            error = vm.addTorrents(
                links = if (mode == 0) links.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n") else null,
                files = ok,
                opt = AddOptions(
                    savePath = path.trim().ifEmpty { null },
                    category = category.ifEmpty { null },
                    tags = tags.toList(),
                    startNow = startNow,
                    stopAfterMetadata = pickFiles && single,
                    sequential = sequential,
                    firstLastPiece = firstLast,
                    skipChecking = skipCheck,
                    contentLayout = layout,
                    rename = rename.trim().takeIf { single && it.isNotEmpty() },
                ),
                hashGuess = hash,
            )
            busy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ajouter des torrents") },
                navigationIcon = {
                    IconButton(onClick = { vm.screen = Screen.Torrents }) { Icon(Icons.Default.Close, "Fermer") }
                },
            )
        },
        snackbarHost = { SnackbarHost(vm.snackbar) },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(mode == 0, { mode = 0; error = null }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Liens") }
                SegmentedButton(mode == 1, { mode = 1; error = null }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Fichiers .torrent") }
            }

            if (mode == 0) {
                OutlinedTextField(
                    value = links, onValueChange = { links = it; error = null },
                    label = { Text("Liens magnet ou adresses, un par ligne") },
                    placeholder = { Text("magnet:?xt=urn:btih:…") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 8,
                    supportingText = { if (linkCount > 1) Text("$linkCount liens") },
                    trailingIcon = {
                        IconButton(onClick = {
                            clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { pasted ->
                                links = if (links.isBlank()) pasted else links.trimEnd() + "\n" + pasted
                                error = null
                            }
                        }) { Icon(Icons.Outlined.ContentPaste, "Coller") }
                    },
                )
            } else {
                Column {
                    fileUris.forEach { u ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                remember(u) { displayName(ctx, u) ?: u.toString() },
                                Modifier.weight(1f).padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            IconButton(onClick = { fileUris = fileUris - u }) { Icon(Icons.Default.Close, "Retirer ce fichier") }
                        }
                    }
                    OutlinedButton(onClick = { picker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.NoteAdd, null, Modifier.size(18.dp))
                        Text(if (fileUris.isEmpty()) "Choisir des fichiers" else "Ajouter d'autres fichiers", Modifier.padding(start = 8.dp))
                    }
                }
            }

            PathField(
                value = path, onValueChange = { path = it },
                history = vm.paths, defaultPath = vm.defaultPath,
                onTogglePin = vm::togglePin, onRemove = vm::removePath,
                listDirs = vm::listDirs,
            )

            if (vm.categories.isNotEmpty()) ChipGroup("Catégorie") {
                vm.categories.forEach { c ->
                    FilterChip(
                        selected = category == c.name,
                        onClick = {
                            category = if (category == c.name) "" else c.name
                            if (category.isNotEmpty() && path.isBlank() && c.savePath.isNotBlank()) path = c.savePath
                        },
                        label = { Text(c.name) },
                    )
                }
            }
            if (vm.tags.isNotEmpty()) ChipGroup("Tags") {
                vm.tags.forEach { tag ->
                    FilterChip(
                        selected = tag in tags,
                        onClick = { tags = if (tag in tags) tags - tag else tags + tag },
                        label = { Text(tag) },
                    )
                }
            }

            SwitchRow("Démarrer tout de suite", startNow) { startNow = it }
            if (single) SwitchRow(
                "Choisir les fichiers avant de télécharger", pickFiles,
                hint = "Le torrent s'arrête dès qu'il connaît ses fichiers, pour que tu choisisses lesquels garder.",
            ) { pickFiles = it }

            Column {
                Row(
                    Modifier.fillMaxWidth().clickable { advanced = !advanced }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Options avancées", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(if (advanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (advanced) "Masquer" else "Afficher")
                }
                if (advanced) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider()
                    SwitchRow("Téléchargement séquentiel", sequential) { sequential = it }
                    SwitchRow("Premières et dernières pièces d'abord", firstLast) { firstLast = it }
                    SwitchRow(
                        "Ne pas vérifier les fichiers", skipCheck,
                        hint = "Seulement si les fichiers sont déjà complets à cet endroit.",
                    ) { skipCheck = it }
                    ChipGroup("Organisation du contenu") {
                        layouts.forEach { (value, label) ->
                            FilterChip(selected = layout == value, onClick = { layout = value }, label = { Text(label) })
                        }
                    }
                    if (single) OutlinedTextField(
                        rename, { rename = it }, Modifier.fillMaxWidth(),
                        label = { Text("Renommer le torrent") }, placeholder = { Text("Nom d'origine") }, singleLine = true,
                    )
                }
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

            Button(onClick = ::submit, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else {
                    val n = if (mode == 0) linkCount else fileUris.size
                    Text(if (n > 1) "Ajouter $n torrents" else "Ajouter le torrent")
                }
            }
        }
    }
}

@Composable
private fun ChipGroup(label: String, content: @Composable () -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun displayName(ctx: Context, uri: Uri): String? =
    runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
