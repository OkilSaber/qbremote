package fr.qbremote.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** Options sent with torrents/add. */
data class AddOptions(
    val savePath: String? = null,
    val category: String? = null,
    val tags: List<String> = emptyList(),
    val startNow: Boolean = true,
    /** Stop once the metadata is in, so the files can be picked before downloading. */
    val stopAfterMetadata: Boolean = false,
    val sequential: Boolean = false,
    val firstLastPiece: Boolean = false,
    val skipChecking: Boolean = false,
    /** "Original", "Subfolder" or "NoSubfolder"; null keeps the server's setting. */
    val contentLayout: String? = null,
    val rename: String? = null,
)

/** Client for the qBittorrent WebUI API (/api/v2). */
class QbClient(private val server: Server) {
    private val base = server.url.trim().trimEnd('/')
    private val cookies = mutableListOf<Cookie>()

    private val http = OkHttpClient.Builder()
        .cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = synchronized(this@QbClient.cookies) {
                cookies.forEach { c ->
                    this@QbClient.cookies.removeAll { it.name == c.name }
                    this@QbClient.cookies.add(c)
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(cookies) {
                cookies.filter { it.expiresAt > System.currentTimeMillis() }
            }
        })
        .apply {
            if (server.basicUser.isNotEmpty()) {
                val auth = Credentials.basic(server.basicUser, server.basicPassword)
                addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("Authorization", auth).build()) }
            }
            if (server.trustAllCerts) {
                val tm = object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                    override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
                }
                val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), SecureRandom()) }
                sslSocketFactory(ssl.socketFactory, tm)
                hostnameVerifier { _, _ -> true }
            }
        }
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val loginMutex = Mutex()
    @Volatile private var authed = false
    /** qBittorrent before 5.0 calls stop/start "pause"/"resume". */
    @Volatile private var legacyPause = false
    @Volatile private var dirsUsePost = false
    @Volatile private var dirsUnsupported = false

    // ---- transport ----

    private fun build(path: String, method: String, params: Map<String, String>, body: RequestBody?): Request {
        val b = Request.Builder().header("Referer", "$base/")
        val url = "$base/api/v2/$path"
        if (method == "GET") {
            val u = url.toHttpUrl().newBuilder()
            params.forEach { (k, v) -> u.addQueryParameter(k, v) }
            b.url(u.build()).get()
        } else {
            val rb = body ?: FormBody.Builder().apply { params.forEach { (k, v) -> add(k, v) } }.build()
            b.url(url).post(rb)
        }
        return b.build()
    }

    private fun exec(req: Request): Pair<Int, String> =
        http.newCall(req).execute().use { it.code to (it.body?.string() ?: "") }

    private suspend fun <T> guard(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: javax.net.ssl.SSLException) {
            throw QbException("Connexion HTTPS refusée. Si le serveur utilise un certificat auto-signé, active l'option dans le serveur")
        } catch (e: IOException) {
            throw QbException("Serveur injoignable (${e.message ?: e.javaClass.simpleName})")
        } catch (e: IllegalArgumentException) {
            throw QbException("Adresse du serveur invalide. Elle doit commencer par http:// ou https://")
        }
    }

    suspend fun login() = guard {
        val (code, body) = exec(
            build("auth/login", "POST", mapOf("username" to server.username, "password" to server.password), null)
        )
        when {
            code == 403 -> throw QbException("Le serveur a bloqué ton adresse IP après trop d'échecs de connexion")
            code == 401 && server.basicUser.isNotEmpty() && body.isBlank() ->
                throw QbException("Le proxy a refusé l'identifiant HTTP")
            code == 401 || (code == 200 && body.trim() != "Ok.") ->
                throw QbException("Identifiant ou mot de passe incorrect")
            code !in 200..299 -> throw QbException("Le serveur a répondu $code. Vérifie l'adresse")
        }
        authed = true
    }

    private suspend fun request(
        path: String,
        method: String = "GET",
        params: Map<String, String> = emptyMap(),
        body: (() -> RequestBody)? = null,
    ): Pair<Int, String> = guard {
        if (!authed) loginMutex.withLock { if (!authed) login() }
        var r = exec(build(path, method, params, body?.invoke()))
        if (r.first == 403) {
            authed = false
            loginMutex.withLock { if (!authed) login() }
            r = exec(build(path, method, params, body?.invoke()))
        }
        r
    }

    private suspend fun ok(path: String, method: String = "GET", params: Map<String, String> = emptyMap()): String {
        val (c, b) = request(path, method, params)
        if (c !in 200..299) throw QbException(errorText(path, c, b))
        return b
    }

    private fun errorText(path: String, code: Int, body: String): String = when {
        code == 409 && path.endsWith("Prio") -> "La file d'attente est désactivée sur le serveur"
        code == 409 && path == "torrents/setCategory" -> "Cette catégorie n'existe pas"
        code == 409 && path == "search/start" -> "Trop de recherches en cours sur le serveur"
        code == 404 && path.startsWith("search/") -> "La recherche n'est pas disponible sur ce serveur"
        body.isNotBlank() && body.length < 200 -> body
        else -> "Le serveur a répondu $code"
    }

    /** POST an action that only needs form fields. */
    suspend fun action(path: String, params: Map<String, String>) {
        ok(path, "POST", params)
    }

    // ---- reads ----

    suspend fun version(): String = ok("app/version").trim()

    suspend fun defaultSavePath(): String = ok("app/defaultSavePath").trim()

    suspend fun torrents(): List<Torrent> {
        val arr = JSONArray(ok("torrents/info"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Torrent.fromJson(o.getString("hash"), o)
        }
    }

    // sync/maindata: only what changed since the last call is sent back.
    private var rid = 0L
    private val syncTorrents = HashMap<String, JSONObject>()
    private val syncCategories = LinkedHashMap<String, String>()
    private val syncTags = sortedSetOf<String>(String.CASE_INSENSITIVE_ORDER)
    private val syncState = JSONObject()

    suspend fun sync(): SyncData {
        val o = JSONObject(ok("sync/maindata", params = mapOf("rid" to rid.toString())))
        synchronized(syncTorrents) {
            if (o.optBoolean("full_update")) {
                syncTorrents.clear(); syncCategories.clear(); syncTags.clear()
                syncState.keys().asSequence().toList().forEach { syncState.remove(it) }
            }
            o.optJSONObject("torrents")?.let { ts ->
                ts.keys().forEach { h ->
                    val part = ts.getJSONObject(h)
                    val cur = syncTorrents.getOrPut(h) { JSONObject() }
                    part.keys().forEach { k -> cur.put(k, part.get(k)) }
                }
            }
            o.optJSONArray("torrents_removed")?.let { a -> for (i in 0 until a.length()) syncTorrents.remove(a.getString(i)) }
            o.optJSONObject("categories")?.let { cs ->
                cs.keys().forEach { k ->
                    val c = cs.getJSONObject(k)
                    syncCategories[k] = if (c.has("savePath")) c.optString("savePath") else syncCategories[k].orEmpty()
                }
            }
            o.optJSONArray("categories_removed")?.let { a -> for (i in 0 until a.length()) syncCategories.remove(a.getString(i)) }
            o.optJSONArray("tags")?.let { a -> for (i in 0 until a.length()) syncTags.add(a.getString(i)) }
            o.optJSONArray("tags_removed")?.let { a -> for (i in 0 until a.length()) syncTags.remove(a.getString(i)) }
            o.optJSONObject("server_state")?.let { s -> s.keys().forEach { k -> syncState.put(k, s.get(k)) } }
            rid = o.optLong("rid", rid)

            return SyncData(
                torrents = syncTorrents.map { (h, t) -> Torrent.fromJson(h, t) },
                state = ServerState(
                    dlSpeed = syncState.optLong("dl_info_speed"),
                    upSpeed = syncState.optLong("up_info_speed"),
                    status = syncState.optString("connection_status"),
                    altSpeed = syncState.optBoolean("use_alt_speed_limits"),
                    dlLimit = syncState.optLong("dl_rate_limit"),
                    upLimit = syncState.optLong("up_rate_limit"),
                    freeSpace = syncState.optLong("free_space_on_disk", -1),
                ),
                categories = syncCategories.map { (k, v) -> Category(k, v) }.sortedBy { it.name.lowercase() },
                tags = syncTags.toList(),
            )
        }
    }

    suspend fun files(hash: String): List<TorrentFile> {
        val arr = JSONArray(ok("torrents/files", params = mapOf("hash" to hash)))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            TorrentFile(o.optInt("index", it), o.optString("name"), o.optLong("size"), o.optDouble("progress", 0.0), o.optInt("priority"))
        }
    }

    suspend fun trackers(hash: String): List<Tracker> {
        val arr = JSONArray(ok("torrents/trackers", params = mapOf("hash" to hash)))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Tracker(o.optString("url"), o.optInt("status"), o.optString("msg"), o.optInt("num_peers"))
        }
    }

    suspend fun peers(hash: String): List<Peer> {
        val o = JSONObject(ok("sync/torrentPeers", params = mapOf("hash" to hash, "rid" to "0")))
        val peers = o.optJSONObject("peers") ?: return emptyList()
        return peers.keys().asSequence().map { k ->
            val p = peers.getJSONObject(k)
            Peer(k, p.optString("client"), p.optDouble("progress", 0.0), p.optLong("dl_speed"), p.optLong("up_speed"))
        }.sortedByDescending { it.dlSpeed + it.upSpeed }.toList()
    }

    /**
     * Sub-folders of [dirPath] on the server, as absolute paths, for autocompletion.
     * Returns null when the server's qBittorrent does not offer this.
     */
    suspend fun listDirs(dirPath: String): List<String>? {
        if (dirsUnsupported) return null
        val params = mapOf("dirPath" to dirPath, "mode" to "dirs")
        var r = request("app/getDirectoryContent", if (dirsUsePost) "POST" else "GET", params)
        if (r.first == 405 && !dirsUsePost) {
            dirsUsePost = true
            r = request("app/getDirectoryContent", "POST", params)
        }
        val (code, body) = r
        return when {
            code in 200..299 -> {
                val arr = JSONArray(body)
                (0 until arr.length()).mapNotNull { i ->
                    when (val e = arr.get(i)) {
                        is String -> e
                        is JSONObject -> e.optString("name").takeIf { it.isNotEmpty() }?.let { joinPath(dirPath, it) }
                        else -> null
                    }
                }
            }
            // Folder missing, invalid or not readable: nothing to suggest.
            code == 400 || code == 403 || (code == 404 && body.contains("irectory")) -> emptyList()
            else -> {
                dirsUnsupported = true
                null
            }
        }
    }

    // ---- torrent actions ----

    private fun hashes(h: List<String>) = h.joinToString("|")

    suspend fun start(hashes: List<String>) = toggle("start", "resume", hashes)
    suspend fun stop(hashes: List<String>) = toggle("stop", "pause", hashes)

    private suspend fun toggle(name: String, legacyName: String, hashes: List<String>) {
        val p = mapOf("hashes" to hashes(hashes))
        if (!legacyPause) {
            val (c, b) = request("torrents/$name", "POST", p)
            if (c in 200..299) return
            if (c != 404) throw QbException(errorText("torrents/$name", c, b))
            legacyPause = true
        }
        ok("torrents/$legacyName", "POST", p)
    }

    suspend fun delete(hashes: List<String>, deleteFiles: Boolean) =
        action("torrents/delete", mapOf("hashes" to hashes(hashes), "deleteFiles" to deleteFiles.toString()))

    suspend fun setLocation(hashes: List<String>, location: String) {
        val (c, b) = request("torrents/setLocation", "POST", mapOf("hashes" to hashes(hashes), "location" to location))
        when {
            c in 200..299 -> {}
            c == 400 -> throw QbException("Indique un dossier")
            c == 409 -> throw QbException("Le serveur n'a pas pu créer ce dossier")
            else -> throw QbException(errorText("torrents/setLocation", c, b))
        }
    }

    suspend fun setCategory(hashes: List<String>, category: String) =
        action("torrents/setCategory", mapOf("hashes" to hashes(hashes), "category" to category))

    suspend fun createCategory(name: String, savePath: String) =
        action("torrents/createCategory", mapOf("category" to name, "savePath" to savePath))

    suspend fun addTags(hashes: List<String>, tags: List<String>) =
        action("torrents/addTags", mapOf("hashes" to hashes(hashes), "tags" to tags.joinToString(",")))

    suspend fun removeTags(hashes: List<String>, tags: List<String>) =
        action("torrents/removeTags", mapOf("hashes" to hashes(hashes), "tags" to tags.joinToString(",")))

    suspend fun rename(hash: String, name: String) = action("torrents/rename", mapOf("hash" to hash, "name" to name))

    suspend fun setForceStart(hashes: List<String>, value: Boolean) =
        action("torrents/setForceStart", mapOf("hashes" to hashes(hashes), "value" to value.toString()))

    suspend fun recheck(hashes: List<String>) = action("torrents/recheck", mapOf("hashes" to hashes(hashes)))
    suspend fun reannounce(hashes: List<String>) = action("torrents/reannounce", mapOf("hashes" to hashes(hashes)))

    /** [move] is one of topPrio, increasePrio, decreasePrio, bottomPrio. */
    suspend fun queue(hashes: List<String>, move: String) = action("torrents/$move", mapOf("hashes" to hashes(hashes)))

    suspend fun toggleSequential(hashes: List<String>) = action("torrents/toggleSequentialDownload", mapOf("hashes" to hashes(hashes)))
    suspend fun toggleFirstLast(hashes: List<String>) = action("torrents/toggleFirstLastPiecePrio", mapOf("hashes" to hashes(hashes)))

    /** Limits in bytes/s, 0 for none. */
    suspend fun setTorrentLimits(hashes: List<String>, dl: Long, up: Long) {
        action("torrents/setDownloadLimit", mapOf("hashes" to hashes(hashes), "limit" to dl.toString()))
        action("torrents/setUploadLimit", mapOf("hashes" to hashes(hashes), "limit" to up.toString()))
    }

    /** Ratio: -2 = global setting, -1 = no limit. */
    suspend fun setRatioLimit(hashes: List<String>, ratio: Double) = action(
        "torrents/setShareLimits",
        mapOf(
            "hashes" to hashes(hashes), "ratioLimit" to ratio.toString(),
            "seedingTimeLimit" to "-2", "inactiveSeedingTimeLimit" to "-2",
        ),
    )

    suspend fun setFilePriority(hash: String, indexes: List<Int>, priority: Int) = action(
        "torrents/filePrio",
        mapOf("hash" to hash, "id" to indexes.joinToString("|"), "priority" to priority.toString()),
    )

    /** [oldPath] and [newPath] are relative to the torrent's folder, as torrents/files gives them. */
    suspend fun renameFile(hash: String, oldPath: String, newPath: String) {
        val (c, b) = request("torrents/renameFile", "POST", mapOf("hash" to hash, "oldPath" to oldPath, "newPath" to newPath))
        when {
            c in 200..299 -> {}
            c == 409 -> throw QbException("Un fichier porte déjà ce nom, ou le nom n'est pas valide")
            else -> throw QbException(errorText("torrents/renameFile", c, b))
        }
    }

    suspend fun renameFolder(hash: String, oldPath: String, newPath: String) {
        val (c, b) = request("torrents/renameFolder", "POST", mapOf("hash" to hash, "oldPath" to oldPath, "newPath" to newPath))
        when {
            c in 200..299 -> {}
            c == 409 -> throw QbException("Un dossier porte déjà ce nom, ou le nom n'est pas valide")
            else -> throw QbException(errorText("torrents/renameFolder", c, b))
        }
    }

    // ---- global speed ----

    suspend fun toggleAltSpeed() = action("transfer/toggleSpeedLimitsMode", emptyMap())

    /** Bytes/s, 0 for none. */
    suspend fun setGlobalLimits(dl: Long, up: Long) {
        action("transfer/setDownloadLimit", mapOf("limit" to dl.toString()))
        action("transfer/setUploadLimit", mapOf("limit" to up.toString()))
    }

    // ---- add ----

    suspend fun addTorrent(urls: String?, file: ByteArray?, fileName: String?, opt: AddOptions) {
        val (c, b) = request("torrents/add", "POST", body = {
            MultipartBody.Builder().setType(MultipartBody.FORM).apply {
                if (!urls.isNullOrBlank()) addFormDataPart("urls", urls)
                if (file != null) addFormDataPart(
                    "torrents", fileName ?: "file.torrent",
                    file.toRequestBody("application/x-bittorrent".toMediaType())
                )
                if (!opt.savePath.isNullOrBlank()) {
                    addFormDataPart("savepath", opt.savePath)
                    addFormDataPart("autoTMM", "false")
                }
                if (!opt.category.isNullOrBlank()) addFormDataPart("category", opt.category)
                if (opt.tags.isNotEmpty()) addFormDataPart("tags", opt.tags.joinToString(","))
                if (!opt.rename.isNullOrBlank()) addFormDataPart("rename", opt.rename)
                // To pick files, a magnet must run until its metadata is in; a .torrent already has it.
                val stopped = if (opt.stopAfterMetadata) file != null else !opt.startNow
                addFormDataPart("stopped", stopped.toString())
                addFormDataPart("paused", stopped.toString())
                if (opt.stopAfterMetadata && !stopped) addFormDataPart("stopCondition", "MetadataReceived")
                if (opt.sequential) addFormDataPart("sequentialDownload", "true")
                if (opt.firstLastPiece) addFormDataPart("firstLastPiecePrio", "true")
                if (opt.skipChecking) {
                    addFormDataPart("skip_checking", "true")
                    addFormDataPart("seedMode", "true")
                }
                opt.contentLayout?.let { addFormDataPart("contentLayout", it) }
            }.build()
        })
        when {
            c == 415 -> throw QbException("Ce fichier torrent n'est pas valide")
            c == 409 -> throw QbException("Aucun torrent ajouté. Il est peut-être déjà dans la liste")
            c !in 200..299 -> throw QbException(errorText("torrents/add", c, b))
            b.trim() == "Fails." -> throw QbException("Le serveur a refusé ce torrent")
        }
    }

    // ---- search ----

    suspend fun searchPluginCount(): Int {
        val arr = JSONArray(ok("search/plugins"))
        return (0 until arr.length()).count { arr.getJSONObject(it).optBoolean("enabled") }
    }

    suspend fun searchStart(pattern: String): Int =
        JSONObject(ok("search/start", "POST", mapOf("pattern" to pattern, "plugins" to "enabled", "category" to "all"))).getInt("id")

    suspend fun searchResults(id: Int): SearchStatus {
        val o = JSONObject(ok("search/results", "POST", mapOf("id" to id.toString(), "limit" to "500", "offset" to "0")))
        val arr = o.optJSONArray("results") ?: JSONArray()
        val results = (0 until arr.length()).map {
            val r = arr.getJSONObject(it)
            SearchResult(
                name = r.optString("fileName"), url = r.optString("fileUrl"), size = r.optLong("fileSize"),
                seeders = r.optInt("nbSeeders"), leechers = r.optInt("nbLeechers"),
                site = r.optString("siteUrl").removePrefix("https://").removePrefix("http://").trimEnd('/'),
                descrLink = r.optString("descrLink"),
            )
        }
        return SearchStatus(o.optString("status") == "Running", o.optInt("total", results.size), results)
    }

    suspend fun searchStop(id: Int) {
        runCatching { action("search/stop", mapOf("id" to id.toString())) }
        runCatching { action("search/delete", mapOf("id" to id.toString())) }
    }

    // ---- RSS ----

    suspend fun rssFeeds(): List<RssFeed> {
        val root = JSONObject(ok("rss/items", params = mapOf("withData" to "true")))
        val out = mutableListOf<RssFeed>()
        fun walk(o: JSONObject, prefix: String) {
            o.keys().forEach { k ->
                val v = o.optJSONObject(k) ?: return@forEach
                val path = if (prefix.isEmpty()) k else "$prefix\\$k"
                if (v.has("url") && v.has("uid")) {
                    val arts = v.optJSONArray("articles") ?: JSONArray()
                    out += RssFeed(
                        path = path,
                        title = v.optString("title").ifBlank { k },
                        url = v.optString("url"),
                        loading = v.optBoolean("isLoading"),
                        hasError = v.optBoolean("hasError"),
                        articles = (0 until arts.length()).map { i ->
                            val a = arts.getJSONObject(i)
                            RssArticle(
                                id = a.optString("id"), title = a.optString("title"), date = a.optString("date"),
                                torrentUrl = a.optString("torrentURL"), link = a.optString("link"),
                                isRead = a.optBoolean("isRead"),
                            )
                        },
                    )
                } else walk(v, path)
            }
        }
        walk(root, "")
        return out
    }

    suspend fun rssAddFeed(url: String) = action("rss/addFeed", mapOf("url" to url, "path" to ""))
    suspend fun rssRemove(path: String) = action("rss/removeItem", mapOf("path" to path))
    suspend fun rssRefresh(path: String) = action("rss/refreshItem", mapOf("itemPath" to path))
    suspend fun rssMarkRead(path: String, articleId: String) =
        action("rss/markAsRead", mapOf("itemPath" to path, "articleId" to articleId))

    suspend fun rssRules(): List<RssRule> {
        val o = JSONObject(ok("rss/rules"))
        return o.keys().asSequence().map { k ->
            val d = o.getJSONObject(k)
            RssRule(k, d.optBoolean("enabled", true), d)
        }.sortedBy { it.name.lowercase() }.toList()
    }

    suspend fun rssSetRule(name: String, def: JSONObject) =
        action("rss/setRule", mapOf("ruleName" to name, "ruleDef" to def.toString()))

    suspend fun rssRemoveRule(name: String) = action("rss/removeRule", mapOf("ruleName" to name))

    companion object {
        fun joinPath(dir: String, name: String): String {
            val sep = if (dir.contains('\\') && !dir.contains('/')) "\\" else "/"
            return if (dir.endsWith("/") || dir.endsWith("\\")) dir + name else dir + sep + name
        }
    }
}
