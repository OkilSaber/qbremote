package fr.qbremote.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import fr.qbremote.data.Server
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServersScreen(vm: AppViewModel) {
    var editing by remember { mutableStateOf<Server?>(null) }
    var name by remember(editing) { mutableStateOf(editing?.name ?: "") }
    var url by remember(editing) { mutableStateOf(editing?.url ?: "") }
    var user by remember(editing) { mutableStateOf(editing?.username ?: "admin") }
    var pass by remember(editing) { mutableStateOf(editing?.password ?: "") }
    var showPass by remember { mutableStateOf(false) }
    var trustAll by remember(editing) { mutableStateOf(editing?.trustAllCerts ?: false) }
    var basicUser by remember(editing) { mutableStateOf(editing?.basicUser ?: "") }
    var basicPass by remember(editing) { mutableStateOf(editing?.basicPassword ?: "") }
    var advanced by remember(editing) { mutableStateOf(editing?.let { it.trustAllCerts || it.basicUser.isNotEmpty() } ?: false) }
    var test by remember(editing) { mutableStateOf<Pair<Boolean, String>?>(null) }
    var testing by remember { mutableStateOf(false) }
    var formError by remember(editing) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Serveurs") },
                navigationIcon = {
                    if (vm.activeServer != null) IconButton(onClick = { vm.screen = Screen.Torrents }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(vm.snackbar) },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            vm.servers.forEach { s ->
                val active = vm.activeServer?.id == s.id
                OutlinedCard(
                    onClick = { vm.selectServer(s); vm.screen = Screen.Torrents },
                    border = if (active) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else CardDefaults.outlinedCardBorder(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Dns, null)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(s.name, style = MaterialTheme.typography.titleSmall)
                            Text(s.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (active) Icon(Icons.Default.CheckCircle, "Serveur actif", tint = MaterialTheme.colorScheme.primary)
                        IconButton(onClick = { editing = s }) { Icon(Icons.Outlined.Edit, "Modifier ${s.name}") }
                    }
                }
            }

            Text(
                editing?.let { "Modifier ${it.name}" } ?: "Nouveau serveur",
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp),
            )
            OutlinedTextField(name, { name = it; formError = null }, Modifier.fillMaxWidth(), label = { Text("Nom") }, placeholder = { Text("NAS maison") }, singleLine = true)
            OutlinedTextField(
                url, { url = it; formError = null; test = null }, Modifier.fillMaxWidth(),
                label = { Text("Adresse") }, placeholder = { Text("http://192.168.1.20:8080") }, singleLine = true,
                supportingText = { Text("Adresse de l'interface web de qBittorrent, avec le port") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            )
            OutlinedTextField(
                user, { user = it; test = null }, Modifier.fillMaxWidth(), label = { Text("Utilisateur") }, singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            )
            OutlinedTextField(
                pass, { pass = it; test = null }, Modifier.fillMaxWidth(), label = { Text("Mot de passe") }, singleLine = true,
                visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showPass = !showPass }) {
                        Icon(if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showPass) "Masquer" else "Afficher")
                    }
                },
            )

            Row(
                Modifier.fillMaxWidth().clickable { advanced = !advanced }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("HTTPS et proxy", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Icon(if (advanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (advanced) "Masquer" else "Afficher")
            }
            if (advanced) {
                Row(Modifier.fillMaxWidth().clickable { trustAll = !trustAll; test = null }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Accepter un certificat auto-signé")
                        Text(
                            "Seulement pour ton propre serveur : la connexion reste chiffrée, mais l'app ne vérifie plus qui répond.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = trustAll, onCheckedChange = { trustAll = it; test = null })
                }
                Text(
                    "Identifiant du proxy (authentification HTTP), si ton reverse proxy en demande un",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    basicUser, { basicUser = it; test = null }, Modifier.fillMaxWidth(), label = { Text("Utilisateur du proxy") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                )
                OutlinedTextField(
                    basicPass, { basicPass = it; test = null }, Modifier.fillMaxWidth(), label = { Text("Mot de passe du proxy") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }

            test?.let { (ok, msg) -> Text(msg, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
            formError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (url.isBlank()) { formError = "Indique l'adresse du serveur"; return@OutlinedButton }
                        testing = true
                        scope.launch {
                            test = try { true to vm.testServer(url, user, pass, trustAll, basicUser, basicPass) } catch (e: Exception) { false to (e.message ?: "Échec") }
                            testing = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Tester")
                }
                Button(
                    onClick = {
                        when {
                            name.isBlank() -> formError = "Donne un nom au serveur"
                            url.isBlank() -> formError = "Indique l'adresse du serveur"
                            else -> {
                                vm.saveServer(editing?.id, name, url, user, pass, trustAll, basicUser, basicPass)
                                editing = null
                                vm.screen = Screen.Torrents
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Enregistrer") }
            }
            editing?.let { s ->
                Row {
                    TextButton(onClick = { editing = null }) { Text("Annuler") }
                    TextButton(onClick = { vm.deleteServer(s); editing = null }) {
                        Text("Supprimer ce serveur", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
