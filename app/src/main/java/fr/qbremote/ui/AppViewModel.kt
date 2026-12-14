package fr.qbremote.ui

import android.app.Application
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.qbremote.bg.Completion
import fr.qbremote.bg.SpeedWidget
import fr.qbremote.data.AddOptions
import fr.qbremote.data.AppPrefs
import fr.qbremote.data.Category
import fr.qbremote.data.PathEntry
import fr.qbremote.data.PathHistory
import fr.qbremote.data.QbClient
import fr.qbremote.data.QbException
import fr.qbremote.data.Server
import fr.qbremote.data.ServerState
import fr.qbremote.data.ServerStore
import fr.qbremote.data.Torrent
import kotlinx.coroutines.launch
import java.util.UUID

sealed class Screen {
    data object Torrents : Screen()
    data object Add : Screen()
    data object Servers : Screen()
    data object Search : Screen()
    data object Rss : Screen()
    /** [pickFiles]: just added with "choose files", open on the Files tab with a hint. */
    data class Detail(val hash: String, val pickFiles: Boolean = false) : Screen()
}

/** What to prefill in the add screen when the app is opened from a link, a share or a file. */
data class AddRequest(val links: String = "", val fileUris: List<Uri> = emptyList())

enum class SortBy(val label: String) {
    Added("Date d'ajout"), Name("Nom"), Size("Taille"), Progress("Progression"),
    DlSpeed("Vitesse de réception"), UpSpeed("Vitesse d'envoi"), Ratio("Ratio"),
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val serverStore = ServerStore(app)
    private val history = PathHistory(app)
    val prefs = AppPrefs(app)
    private var client: QbClient? = null

    val snackbar = SnackbarHostState()

    var servers by mutableStateOf(serverStore.load())
        private set
    var activeServer by mutableStateOf<Server?>(null)
        private set
    var screen by mutableStateOf<Screen>(Screen.Torrents)

    var torrents by mutableStateOf<List<Torrent>>(emptyList())
        private set
    var serverState by mutableStateOf<ServerState?>(null)
        private set
    /** Last minutes of total speeds, for the sparkline. */
    var dlHistory by mutableStateOf<List<Long>>(emptyList())
        private set
    var upHistory by mutableStateOf<List<Long>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var categories by mutableStateOf<List<Category>>(emptyList())
        private set
    var tags by mutableStateOf<List<String>>(emptyList())
        private set
    var defaultPath by mutableStateOf<String?>(null)
        private set
    var paths by mutableStateOf<List<PathEntry>>(emptyList())
        private set
    var addRequest by mutableStateOf<AddRequest?>(null)
        private set

    // List options
    var selection by mutableStateOf<Set<String>>(emptySet())
    var sort by mutableStateOf(SortBy.entries.getOrElse(prefs.sort) { SortBy.Added })
        private set
    var sortDescending by mutableStateOf(prefs.sortDescending)
        private set
    /** null: every category; "": no category. Same for tags. */
    var categoryFilter by mutableStateOf<String?>(null)
    var tagFilter by mutableStateOf<String?>(null)
    var notifyDone by mutableStateOf(prefs.notifyDone)
        private set

    init {
        val active = servers.find { it.id == serverStore.activeId } ?: servers.firstOrNull()
        if (active != null) selectServer(active) else screen = Screen.Servers
    }

    fun message(text: String) {
        viewModelScope.launch { snackbar.showSnackbar(text) }
    }

    fun chooseSort(by: SortBy) {
        if (sort == by) sortDescending = !sortDescending
        else {
            sort = by
            sortDescending = by != SortBy.Name
        }
        prefs.sort = sort.ordinal
        prefs.sortDescending = sortDescending
    }

    fun toggleNotifyDone() {
        notifyDone = !notifyDone
        prefs.notifyDone = notifyDone
    }

    fun sorted(list: List<Torrent>): List<Torrent> {
        val cmp: Comparator<Torrent> = when (sort) {
            SortBy.Added -> compareBy { it.addedOn }
            SortBy.Name -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortBy.Size -> compareBy { it.size }
            SortBy.Progress -> compareBy { it.progress }
            SortBy.DlSpeed -> compareBy { it.dlspeed }
            SortBy.UpSpeed -> compareBy { it.upspeed }
            SortBy.Ratio -> compareBy { it.ratio }
        }
        return list.sortedWith(if (sortDescending) cmp.reversed() else cmp)
    }

    // ---- servers ----

    fun selectServer(s: Server) {
        activeServer = s
        serverStore.activeId = s.id
        client = QbClient(s)
        torrents = emptyList()
        serverState = null
        dlHistory = emptyList()
        upHistory = emptyList()
        error = null
        loading = true
        categories = emptyList()
        tags = emptyList()
        selection = emptySet()
        categoryFilter = null
        tagFilter = null
        defaultPath = null
        paths = history.get(s.id)
        viewModelScope.launch {
            refresh()
            runCatching { defaultPath = client?.defaultSavePath() }
        }
    }

    fun selectServerById(id: String) {
        if (activeServer?.id != id) servers.find { it.id == id }?.let { selectServer(it) }
    }

    fun saveServer(
        existingId: String?, name: String, url: String, user: String, pass: String,
        trustAll: Boolean, basicUser: String, basicPass: String,
    ) {
        val s = Server(
            existingId ?: UUID.randomUUID().toString(), name.trim(), normalizeUrl(url), user.trim(), pass,
            trustAll, basicUser.trim(), basicPass,
        )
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

    suspend fun testServer(url: String, user: String, pass: String, trustAll: Boolean, basicUser: String, basicPass: String): String {
        val c = QbClient(Server("test", "", normalizeUrl(url), user.trim(), pass, trustAll, basicUser.trim(), basicPass))
        c.login()
        return "Connecté à qBittorrent ${c.version()}"
    }

    private fun normalizeUrl(url: String): String {
        val u = url.trim().trimEnd('/')
        return if (u.startsWith("http://") || u.startsWith("https://")) u else "http://$u"
    }

    // ---- refresh ----

    suspend fun refresh() {
        val c = client ?: return
        val server = activeServer ?: return
        try {
            val d = c.sync()
            if (client !== c) return
            torrents = d.torrents
            serverState = d.state
            dlHistory = (dlHistory + d.state.dlSpeed).takeLast(90)
            upHistory = (upHistory + d.state.upSpeed).takeLast(90)
            categories = d.categories
            tags = d.tags
            error = null
            selection = selection.filter { h -> d.torrents.any { it.hash == h } }.toSet()
            Completion.check(getApplication(), server, d.torrents)
            SpeedWidget.update(getApplication(), server.name, d.torrents, throttle = true)
        } catch (e: QbException) {
            error = e.message
        } catch (e: Exception) {
            error = "Réponse inattendue du serveur (${e.javaClass.simpleName})"
        }
        loading = false
    }

    /** Runs a call on the server, shows its error if it fails, then refreshes. */
    fun act(success: String? = null, block: suspend (QbClient) -> Unit) {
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

    /** For screens that load their own data (files, search, RSS). */
    suspend fun <T> call(block: suspend (QbClient) -> T): T {
        val c = client ?: throw QbException("Aucun serveur sélectionné")
        return block(c)
    }

    // ---- torrent actions (one torrent or the selection) ----

    fun start(hashes: List<String>) = act { it.start(hashes) }
    fun stop(hashes: List<String>) = act { it.stop(hashes) }

    fun togglePause(t: Torrent) = if (t.isPaused) start(listOf(t.hash)) else stop(listOf(t.hash))

    fun stopAll() = act("Tous les torrents sont en pause") { c -> c.stop(listOf("all")) }
    fun startAll() = act("Tous les torrents ont repris") { c -> c.start(listOf("all")) }

    fun delete(hashes: List<String>, withFiles: Boolean) {
        screen = Screen.Torrents
        selection = emptySet()
        val what = if (hashes.size > 1) "${hashes.size} torrents" else "Torrent"
        act(if (withFiles) "$what et fichiers supprimés" else "$what retiré${if (hashes.size > 1) "s" else ""}") {
            it.delete(hashes, withFiles)
        }
    }

    fun move(hashes: List<String>, path: String) = act("Déplacement lancé") {
        it.setLocation(hashes, path.trim())
        rememberPath(path)
    }

    fun setCategory(hashes: List<String>, category: String, newCategoryPath: String? = null) = act {
        if (newCategoryPath != null) it.createCategory(category, newCategoryPath)
        it.setCategory(hashes, category)
    }

    fun setTags(hashes: List<String>, add: List<String>, remove: List<String>) = act {
        if (remove.isNotEmpty()) it.removeTags(hashes, remove)
        if (add.isNotEmpty()) it.addTags(hashes, add)
    }

    fun rename(t: Torrent, name: String) = act { it.rename(t.hash, name.trim()) }
    fun setForceStart(hashes: List<String>, value: Boolean) = act { it.setForceStart(hashes, value) }
    fun recheck(hashes: List<String>) = act("Vérification lancée") { it.recheck(hashes) }
    fun reannounce(hashes: List<String>) = act("Annonce envoyée aux trackers") { it.reannounce(hashes) }
    fun queue(hashes: List<String>, move: String) = act { it.queue(hashes, move) }
    fun toggleSequential(hashes: List<String>) = act { it.toggleSequential(hashes) }
    fun toggleFirstLast(hashes: List<String>) = act { it.toggleFirstLast(hashes) }

    fun setLimits(hashes: List<String>, dl: Long, up: Long, ratio: Double?) = act("Limites enregistrées") {
        it.setTorrentLimits(hashes, dl, up)
        if (ratio != null) it.setRatioLimit(hashes, ratio)
    }

    fun toggleAltSpeed() = act { it.toggleAltSpeed() }
    fun setGlobalLimits(dl: Long, up: Long) = act("Limites enregistrées") { it.setGlobalLimits(dl, up) }

    // ---- add ----

    fun openAdd(req: AddRequest? = null) {
        addRequest = req
        if (activeServer == null) {
            screen = Screen.Servers
            message("Ajoute d'abord un serveur")
        } else {
            screen = Screen.Add
        }
    }

    /**
     * Adds the links and files. Returns null on success, or the error to show.
     * [hashGuess] is the torrent to open after, when the user wants to pick its files.
     */
    suspend fun addTorrents(
        links: String?, files: List<Pair<String?, ByteArray>>, opt: AddOptions, hashGuess: String?,
    ): String? {
        val c = client ?: return "Aucun serveur sélectionné"
        return try {
            if (!links.isNullOrBlank()) c.addTorrent(links, null, null, opt)
            files.forEach { (name, bytes) -> c.addTorrent(null, bytes, name, opt) }
            if (!opt.savePath.isNullOrBlank()) rememberPath(opt.savePath)
            addRequest = null
            refresh()
            if (opt.stopAfterMetadata && hashGuess != null) {
                screen = Screen.Detail(hashGuess, pickFiles = true)
            } else {
                screen = Screen.Torrents
                val n = links.orEmpty().lines().count { it.isNotBlank() } + files.size
                message(if (n > 1) "$n torrents ajoutés" else "Torrent ajouté")
            }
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
}
