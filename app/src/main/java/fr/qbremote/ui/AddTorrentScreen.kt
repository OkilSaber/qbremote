package fr.qbremote.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTorrentScreen(vm: AppViewModel) {
    val req = vm.addRequest
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableIntStateOf(if (req?.fileUri != null) 1 else 0) }
    var link by remember { mutableStateOf(req?.magnet ?: "") }
    var fileUri by remember { mutableStateOf(req?.fileUri) }
    var path by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var startNow by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { fileUri = uri; error = null }
    }
    val fileName = remember(fileUri) { fileUri?.let { displayName(ctx, it) } }

    fun submit() {
        if (mode == 0 && link.isBlank()) { error = "Colle un lien magnet ou une adresse .torrent"; return }
        if (mode == 1 && fileUri == null) { error = "Choisis un fichier .torrent"; return }
        busy = true
        error = null
        scope.launch {
            val bytes = if (mode == 1) withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openInputStream(fileUri!!)?.use { it.readBytes() } }.getOrNull()
            } else null
            if (mode == 1 && bytes == null) {
                error = "Impossible de lire ce fichier. Choisis-le à nouveau."
            } else {
                error = vm.addTorrent(
                    urls = if (mode == 0) link.trim() else null,
                    file = bytes, fileName = fileName,
                    savePath = path, category = category, startNow = startNow,
                )
            }
            busy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ajouter un torrent") },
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
                SegmentedButton(mode == 0, { mode = 0; error = null }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Lien magnet") }
                SegmentedButton(mode == 1, { mode = 1; error = null }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Fichier .torrent") }
            }

            if (mode == 0) {
                OutlinedTextField(
                    value = link, onValueChange = { link = it; error = null },
                    label = { Text("Lien") }, placeholder = { Text("magnet:?xt=urn:btih:…") },
                    modifier = Modifier.fillMaxWidth(), maxLines = 4,
                    trailingIcon = {
                        IconButton(onClick = { clipboard.getText()?.text?.let { link = it.trim(); error = null } }) {
                            Icon(Icons.Outlined.ContentPaste, "Coller")
                        }
                    },
                )
            } else {
                OutlinedButton(onClick = { picker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Description, null, Modifier.size(18.dp))
                    Text(fileName ?: "Choisir un fichier", Modifier.padding(start = 8.dp), maxLines = 1)
                }
            }

            PathField(
                value = path, onValueChange = { path = it },
                history = vm.paths, defaultPath = vm.defaultPath,
                onTogglePin = vm::togglePin, onRemove = vm::removePath,
                listDirs = vm::listDirs,
            )

            if (vm.categories.isNotEmpty()) {
                Column {
                    Text("Catégorie", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Démarrer tout de suite", Modifier.weight(1f))
                Switch(checked = startNow, onCheckedChange = { startNow = it })
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

            Button(onClick = ::submit, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Ajouter le torrent")
            }
        }
    }
}

private fun displayName(ctx: android.content.Context, uri: Uri): String? =
    runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
