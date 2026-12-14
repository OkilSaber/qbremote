package fr.qbremote.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import fr.qbremote.data.PathEntry
import fr.qbremote.data.PathHistory
import kotlinx.coroutines.delay

private val driveLetter = Regex("^[A-Za-z]:[/\\\\]")

private fun isAbsolute(p: String) = p.startsWith("/") || p.startsWith("\\\\") || driveLetter.containsMatchIn(p)

private fun lastSegment(p: String) = PathHistory.normalize(p).substringAfterLast('/').substringAfterLast('\\')

/** Shortens a long path from the start, keeping its end visible. */
private fun keepEnd(p: String, max: Int = 42) = if (p.length <= max) p else "…" + p.takeLast(max - 1)

private fun withSeparator(p: String): String {
    if (p.endsWith("/") || p.endsWith("\\")) return p
    return p + if (p.contains('\\') && !p.contains('/')) "\\" else "/"
}

/**
 * Save-folder field. Under it: the server's sub-folders matching what is typed
 * (autocompletion), then the folders already used in the app, pinned first.
 */
@Composable
fun PathField(
    value: String,
    onValueChange: (String) -> Unit,
    history: List<PathEntry>,
    defaultPath: String?,
    onTogglePin: (String) -> Unit,
    onRemove: (String) -> Unit,
    listDirs: suspend (String) -> List<String>?,
    modifier: Modifier = Modifier,
) {
    var dirs by remember { mutableStateOf<List<String>>(emptyList()) }
    var dirsLoading by remember { mutableStateOf(false) }
    val cache = remember { mutableMapOf<String, List<String>>() }

    LaunchedEffect(value) {
        val v = value.trim()
        if (!isAbsolute(v)) {
            dirs = emptyList()
            return@LaunchedEffect
        }
        val idx = maxOf(v.lastIndexOf('/'), v.lastIndexOf('\\'))
        val parent = v.substring(0, idx + 1)
        val prefix = v.substring(idx + 1)
        val list = cache[parent] ?: run {
            delay(250)
            dirsLoading = true
            try {
                runCatching { listDirs(parent) }.getOrNull()?.also { cache[parent] = it }
            } finally {
                dirsLoading = false
            }
        }
        val current = PathHistory.normalize(v)
        dirs = list.orEmpty()
            .filter { lastSegment(it).startsWith(prefix, ignoreCase = true) && PathHistory.normalize(it) != current }
            .sortedBy { lastSegment(it).lowercase() }
            .take(12)
    }

    val typed = value.trim()
    val recent = if (typed.isEmpty()) history.take(8)
    else history.filter {
        it.path.contains(typed, ignoreCase = true) && it.path != PathHistory.normalize(typed)
    }.take(5)

    Column(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Dossier de destination") },
            placeholder = { Text(defaultPath?.let { "Défaut : $it" } ?: "Dossier par défaut du serveur") },
            leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
            trailingIcon = {
                if (value.isNotEmpty()) IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = "Effacer")
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
        )

        val showDirs = dirs.isNotEmpty() || dirsLoading
        if (showDirs || recent.isNotEmpty() || typed.isNotEmpty()) {
            OutlinedCard(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                if (showDirs) {
                    SectionLabel("Sur le serveur", loading = dirsLoading)
                    dirs.forEach { d ->
                        SuggestionRow(Icons.Outlined.Folder, lastSegment(d), d, onClick = { onValueChange(withSeparator(d)) })
                    }
                }
                if (recent.isNotEmpty()) {
                    if (showDirs) HorizontalDivider()
                    SectionLabel("Récents")
                    recent.forEach { e ->
                        HistoryRow(e, onClick = { onValueChange(e.path) }, onTogglePin = { onTogglePin(e.path) }, onRemove = { onRemove(e.path) })
                    }
                }
                if (typed.isNotEmpty()) {
                    if (showDirs || recent.isNotEmpty()) HorizontalDivider()
                    SuggestionRow(
                        Icons.Outlined.FolderSpecial, "Dossier par défaut du serveur", defaultPath,
                        onClick = { onValueChange("") },
                    )
                }
            }
        } else if (history.isEmpty()) {
            Text(
                "Les dossiers que tu utilises seront proposés ici. Tape « / » pour parcourir ceux du serveur.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String, loading: Boolean = false) {
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (loading) {
            Spacer(Modifier.width(8.dp))
            CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
        }
    }
}

@Composable
private fun SuggestionRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) Text(
                keepEnd(subtitle), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
        }
    }
}

@Composable
private fun HistoryRow(e: PathEntry, onClick: () -> Unit, onTogglePin: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        // Folder name first, then the whole path cut at the start, so the end always shows.
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) {
            Text(lastSegment(e.path).ifEmpty { e.path }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                keepEnd(e.path), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
        }
        Text("${e.count}×", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = onTogglePin) {
            if (e.pinned) Icon(Icons.Filled.PushPin, "Désépingler", tint = MaterialTheme.colorScheme.primary)
            else Icon(Icons.Outlined.PushPin, "Épingler", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Default.Close, "Retirer de l'historique", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
