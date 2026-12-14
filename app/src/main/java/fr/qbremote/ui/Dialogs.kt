package fr.qbremote.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.qbremote.data.Torrent
import java.util.Locale

@Composable
private fun OptionRow(selected: Boolean, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label)
    }
}

@Composable
private fun CheckRow(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}

private fun count(n: Int) = if (n > 1) " ($n torrents)" else ""

@Composable
fun MoveDialog(vm: AppViewModel, hashes: List<String>, initialPath: String, onDismiss: () -> Unit) {
    var path by remember { mutableStateOf(initialPath) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Changer l'emplacement${count(hashes.size)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PathField(
                    value = path, onValueChange = { path = it },
                    history = vm.paths, defaultPath = vm.defaultPath,
                    onTogglePin = vm::togglePin, onRemove = vm::removePath,
                    listDirs = vm::listDirs,
                )
                Text(
                    "Les fichiers déjà téléchargés sont déplacés par le serveur.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (path.isNotBlank()) { vm.move(hashes, path); onDismiss() }
            }) { Text("Déplacer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
fun DeleteDialog(title: String, onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
    var withFiles by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { CheckRow(withFiles, "Supprimer aussi les fichiers téléchargés (définitif)") { withFiles = it } },
        confirmButton = {
            TextButton(onClick = { onConfirm(withFiles) }) {
                Text(if (withFiles) "Supprimer avec les fichiers" else "Retirer", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
fun CategoryDialog(vm: AppViewModel, hashes: List<String>, current: String?, onDismiss: () -> Unit) {
    var chosen by remember { mutableStateOf(current ?: "") }
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Catégorie${count(hashes.size)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OptionRow(chosen == "" && newName.isBlank(), "Aucune") { chosen = ""; newName = "" }
                vm.categories.forEach { c ->
                    OptionRow(chosen == c.name && newName.isBlank(), c.name) { chosen = c.name; newName = "" }
                }
                OutlinedTextField(
                    newName, { newName = it }, Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text("Nouvelle catégorie") }, singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = newName.trim()
                if (n.isNotEmpty()) vm.setCategory(hashes, n, newCategoryPath = "")
                else vm.setCategory(hashes, chosen)
                onDismiss()
            }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
fun TagsDialog(vm: AppViewModel, torrents: List<Torrent>, onDismiss: () -> Unit) {
    val hashes = torrents.map { it.hash }
    val initial = remember { vm.tags.filter { tag -> torrents.isNotEmpty() && torrents.all { tag in it.tags } }.toSet() }
    var checked by remember { mutableStateOf(initial) }
    var newTag by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tags${count(hashes.size)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (vm.tags.isEmpty()) Text("Aucun tag sur ce serveur pour l'instant.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                vm.tags.forEach { tag ->
                    CheckRow(tag in checked, tag) { on -> checked = if (on) checked + tag else checked - tag }
                }
                OutlinedTextField(
                    newTag, { newTag = it.replace(",", "") }, Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text("Nouveau tag") }, singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val add = (checked - initial) + listOfNotNull(newTag.trim().takeIf { it.isNotEmpty() })
                val remove = initial - checked
                vm.setTags(hashes, add.toList(), remove.toList())
                onDismiss()
            }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
fun RenameDialog(t: Torrent, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var name by remember { mutableStateOf(t.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Renommer le torrent") },
        text = { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nom") }) },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) { onRename(name); onDismiss() } }) { Text("Renommer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
fun RenamePathDialog(title: String, current: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var name by remember { mutableStateOf(current) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(name, { name = it; err = null }, Modifier.fillMaxWidth(), label = { Text("Nouveau nom") }, singleLine = true)
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = name.trim()
                when {
                    n.isEmpty() -> err = "Indique un nom"
                    n.contains('/') || n.contains('\\') -> err = "Le nom ne peut pas contenir / ou \\"
                    n == current -> onDismiss()
                    else -> onRename(n)
                }
            }) { Text("Renommer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

private fun kib(bytes: Long) = if (bytes <= 0) "" else (bytes / 1024).toString()
private fun parseKib(s: String): Long? = s.trim().ifEmpty { "0" }.toLongOrNull()?.takeIf { it >= 0 }?.times(1024)

@Composable
private fun SpeedFields(dl: String, onDl: (String) -> Unit, up: String, onUp: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            dl, { onDl(it.filter(Char::isDigit)) }, Modifier.weight(1f),
            label = { Text("Réception") }, suffix = { Text("Ko/s") }, placeholder = { Text("∞") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        OutlinedTextField(
            up, { onUp(it.filter(Char::isDigit)) }, Modifier.weight(1f),
            label = { Text("Envoi") }, suffix = { Text("Ko/s") }, placeholder = { Text("∞") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
}

@Composable
fun TorrentLimitsDialog(vm: AppViewModel, torrents: List<Torrent>, onDismiss: () -> Unit) {
    val one = torrents.singleOrNull()
    var dl by remember { mutableStateOf(kib(one?.dlLimit ?: 0)) }
    var up by remember { mutableStateOf(kib(one?.upLimit ?: 0)) }
    val r0 = one?.ratioLimit ?: -2.0
    var ratioMode by remember { mutableStateOf(if (r0 <= -2.0) 0 else if (r0 < 0) 1 else 2) }
    var ratio by remember { mutableStateOf(if (r0 >= 0) String.format(Locale.US, "%.2f", r0) else "2") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Limites${count(torrents.size)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Vitesse (vide : pas de limite)", style = MaterialTheme.typography.labelMedium)
                SpeedFields(dl, { dl = it }, up, { up = it })
                Text("Ratio de partage", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp))
                OptionRow(ratioMode == 0, "Réglage du serveur") { ratioMode = 0 }
                OptionRow(ratioMode == 1, "Pas de limite") { ratioMode = 1 }
                OptionRow(ratioMode == 2, "S'arrêter au ratio :") { ratioMode = 2 }
                if (ratioMode == 2) OutlinedTextField(
                    ratio, { ratio = it; err = null }, Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val r = when (ratioMode) {
                    0 -> -2.0
                    1 -> -1.0
                    else -> ratio.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
                }
                if (r == null) { err = "Indique un ratio, par exemple 2 ou 1,5"; return@TextButton }
                vm.setLimits(torrents.map { it.hash }, parseKib(dl) ?: 0, parseKib(up) ?: 0, r)
                onDismiss()
            }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
fun GlobalSpeedDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val st = vm.serverState
    var dl by remember { mutableStateOf(if (st?.altSpeed == true) "" else kib(st?.dlLimit ?: 0)) }
    var up by remember { mutableStateOf(if (st?.altSpeed == true) "" else kib(st?.upLimit ?: 0)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vitesse du serveur") },
        text = {
            Column {
                CheckRow(st?.altSpeed == true, "Vitesse réduite (limites alternatives)") { vm.toggleAltSpeed() }
                Text(
                    "Les limites alternatives se règlent dans qBittorrent.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp, bottom = 12.dp),
                )
                Text("Limites normales (vide : pas de limite)", style = MaterialTheme.typography.labelMedium)
                SpeedFields(dl, { dl = it }, up, { up = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.setGlobalLimits(parseKib(dl) ?: 0, parseKib(up) ?: 0)
                onDismiss()
            }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}
