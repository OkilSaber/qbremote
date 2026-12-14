package fr.qbremote.ui

import android.app.Application
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.qbremote.data.Category
import fr.qbremote.data.PathEntry
import fr.qbremote.data.PathHistory
import fr.qbremote.data.QbClient
import fr.qbremote.data.QbException
import fr.qbremote.data.Server
import fr.qbremote.data.ServerStore
import fr.qbremote.data.Torrent
import fr.qbremote.data.TransferInfo
import kotlinx.coroutines.launch
import java.util.UUID

sealed class Screen {
    data object Torrents : Screen()
    data object Add : Screen()
    data object Servers : Screen()
    data class Detail(val hash: String) : Screen()
}

/** What to prefill in the add screen when the app is opened from a magnet link or a .torrent file. */
data class AddRequest(val magnet: String? = null, val fileUri: Uri? = null)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val serverStore = ServerStore(app)
    private val history = PathHistory(app)
    private var client: QbClient? = null

    val snackbar = SnackbarHostState()

    var servers by mutableStateOf(serverStore.load())
        private set
    var activeServer by mutableStateOf<Server?>(null)
        private set
    var screen by mutableStateOf<Screen>(Screen.Torrents)

    var torrents by mutableStateOf<List<Torrent>>(emptyList())
        private set
    var transfer by mutableStateOf<TransferInfo?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var categories by mutableStateOf<List<Category>>(emptyList())
        private set
    var defaultPath by mutableStateOf<String?>(null)
        private set
    var paths by mutableStateOf<List<PathEntry>>(emptyList())
        private set
    var addRequest by mutableStateOf<AddRequest?>(null)
        private set

    init {
        val active = servers.find { it.id == serverStore.activeId } ?: servers.firstOrNull()
        if (active != null) selectServer(active) else screen = Screen.Servers
    }

    fun message(text: String) {
        viewModelScope.launch { snackbar.showSnackbar(text) }
    }

    // ---- servers ----

    fun selectServer(s: Server) {
        activeServer = s
        serverStore.activeId = s.id
        client = QbClient(s)
        torrents = emptyList()
        transfer = null
        error = null
        loading = true
        categories = emptyList()
        defaultPath = null
        paths = history.get(s.id)
        viewModelScope.launch {
            refresh()
            val c = client ?: return@launch
            runCatching { categories = c.categories() }
            runCatching { defaultPath = c.defaultSavePath() }
        }
    }

    fun saveServer(existingId: String?, name: String, url: String, user: String, pass: String) {
        val s = Server(existingId ?: UUID.randomUUID().toString(), name.trim(), normalizeUrl(url), user.trim(), pass)
        servers = if (existingId == null) servers + s else servers.map { if (it.id == existingId) s else it }
        serverStore.save(servers)
        if (existingId == null || activeServer?.id == existingId || activeServer == null) selectServer(s)
    }

    fun deleteServer(s: Server) {
        servers = servers.filter { it.id != s.id }
        serverStore.save(servers)
        history.clear(s.id)
        if (activeServer?.id == s.id) {
            activeServer = null
            client = null
            torrents = emptyList()
            servers.firstOrNull()?.let { selectServer(it) }
        }
    }

    suspend fun testServer(url: String, user: String, pass: String): String {
        val c = QbClient(Server("test", "", normalizeUrl(url), user.trim(), pass))
        c.login()
        return "Connecté à qBittorrent ${c.version()}"
    }

    private fun normalizeUrl(url: String): String {
        val u = url.trim().trimEnd('/')
        return if (u.startsWith("http://") || u.startsWith("https://")) u else "http://$u"
    }

    // ---- torrents ----

    suspend fun refresh() {
        val c = client ?: return
        try {
            torrents = c.torrents()
            transfer = runCatching { c.transfer() }.getOrNull()
            error = null
        } catch (e: QbException) {
            error = e.message
        } catch (e: Exception) {
            error = "Réponse inattendue du serveur (${e.javaClass.simpleName})"
        }
        loading = false
    }

    private fun act(success: String? = null, block: suspend (QbClient) -> Unit) {
        val c = client ?: return
        viewModelScope.launch {
            try {
                block(c)
                success?.let { message(it) }
            } catch (e: Exception) {
                message(e.message ?: "Action impossible")
            }
            refresh()
        }
    }

    fun togglePause(t: Torrent) = act { if (t.isPaused) it.start(listOf(t.hash)) else it.stop(listOf(t.hash)) }

    fun delete(t: Torrent, withFiles: Boolean) {
        screen = Screen.Torrents
        act(if (withFiles) "Torrent et fichiers supprimés" else "Torrent retiré") { it.delete(listOf(t.hash), withFiles) }
    }

    fun move(t: Torrent, path: String) = act("Déplacement lancé") {
        it.setLocation(listOf(t.hash), path.trim())
        rememberPath(path)
    }

    fun openAdd(req: AddRequest? = null) {
        addRequest = req
        if (activeServer == null) {
            screen = Screen.Servers
            message("Ajoute d'abord un serveur")
        } else {
            screen = Screen.Add
        }
    }

    /** Returns null on success, or the error to show. */
    suspend fun addTorrent(
        urls: String?, file: ByteArray?, fileName: String?,
        savePath: String, category: String, startNow: Boolean,
    ): String? {
        val c = client ?: return "Aucun serveur sélectionné"
        return try {
            c.addTorrent(urls, file, fileName, savePath.trim().ifEmpty { null }, category.ifEmpty { null }, startNow)
            if (savePath.isNotBlank()) rememberPath(savePath)
            addRequest = null
            screen = Screen.Torrents
            message("Torrent ajouté")
            refresh()
            null
        } catch (e: Exception) {
            e.message ?: "Ajout impossible"
        }
    }

    // ---- folders ----

    private fun rememberPath(path: String) {
        val id = activeServer?.id ?: return
        history.record(id, path)
        paths = history.get(id)
    }

    fun togglePin(path: String) {
        val id = activeServer?.id ?: return
        history.togglePin(id, path)
        paths = history.get(id)
    }

    fun removePath(path: String) {
        val id = activeServer?.id ?: return
        history.remove(id, path)
        paths = history.get(id)
    }

    suspend fun listDirs(path: String): List<String>? = client?.listDirs(path)

    suspend fun files(hash: String) = client?.files(hash).orEmpty()
    suspend fun trackers(hash: String) = client?.trackers(hash).orEmpty()
    suspend fun peers(hash: String) = client?.peers(hash).orEmpty()
}
