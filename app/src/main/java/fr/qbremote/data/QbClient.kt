package fr.qbremote.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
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
import java.util.concurrent.TimeUnit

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
        if (c !in 200..299) throw QbException(b.ifBlank { "Erreur $c sur $path" })
        return b
    }

    // ---- reads ----

    suspend fun version(): String = ok("app/version").trim()

    suspend fun defaultSavePath(): String = ok("app/defaultSavePath").trim()

    suspend fun torrents(): List<Torrent> {
        val arr = JSONArray(ok("torrents/info"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Torrent(
                hash = o.getString("hash"),
                name = o.optString("name"),
                progress = o.optDouble("progress", 0.0),
                dlspeed = o.optLong("dlspeed"),
                upspeed = o.optLong("upspeed"),
                state = o.optString("state"),
                size = o.optLong("size"),
                downloaded = o.optLong("downloaded"),
                eta = o.optLong("eta"),
                savePath = o.optString("save_path"),
                category = o.optString("category"),
                ratio = o.optDouble("ratio", 0.0),
                numSeeds = o.optInt("num_seeds"),
                numLeechs = o.optInt("num_leechs"),
                addedOn = o.optLong("added_on"),
            )
        }.sortedByDescending { it.addedOn }
    }

    suspend fun transfer(): TransferInfo {
        val o = JSONObject(ok("transfer/info"))
        return TransferInfo(o.optLong("dl_info_speed"), o.optLong("up_info_speed"), o.optString("connection_status"))
    }

    suspend fun categories(): List<Category> {
        val o = JSONObject(ok("torrents/categories"))
        return o.keys().asSequence().map { k ->
            val c = o.optJSONObject(k)
            Category(k, c?.optString("savePath").orEmpty())
        }.sortedBy { it.name.lowercase() }.toList()
    }

    suspend fun files(hash: String): List<TorrentFile> {
        val arr = JSONArray(ok("torrents/files", params = mapOf("hash" to hash)))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            TorrentFile(o.optString("name"), o.optLong("size"), o.optDouble("progress", 0.0), o.optInt("priority"))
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

    // ---- actions ----

    suspend fun start(hashes: List<String>) = toggle("start", "resume", hashes)
    suspend fun stop(hashes: List<String>) = toggle("stop", "pause", hashes)

    private suspend fun toggle(name: String, legacyName: String, hashes: List<String>) {
        val p = mapOf("hashes" to hashes.joinToString("|"))
        if (!legacyPause) {
            val (c, b) = request("torrents/$name", "POST", p)
            if (c in 200..299) return
            if (c != 404) throw QbException(b.ifBlank { "Erreur $c" })
            legacyPause = true
        }
        ok("torrents/$legacyName", "POST", p)
    }

    suspend fun delete(hashes: List<String>, deleteFiles: Boolean) {
        ok("torrents/delete", "POST", mapOf("hashes" to hashes.joinToString("|"), "deleteFiles" to deleteFiles.toString()))
    }

    suspend fun setLocation(hashes: List<String>, location: String) {
        val (c, b) = request("torrents/setLocation", "POST", mapOf("hashes" to hashes.joinToString("|"), "location" to location))
        when {
            c in 200..299 -> {}
            c == 400 -> throw QbException("Indique un dossier")
            c == 409 -> throw QbException("Le serveur n'a pas pu créer ce dossier")
            else -> throw QbException(b.ifBlank { "Erreur $c" })
        }
    }

    suspend fun addTorrent(
        urls: String?,
        file: ByteArray?,
        fileName: String?,
        savePath: String?,
        category: String?,
        startNow: Boolean,
    ) {
        val (c, b) = request("torrents/add", "POST", body = {
            MultipartBody.Builder().setType(MultipartBody.FORM).apply {
                if (!urls.isNullOrBlank()) addFormDataPart("urls", urls)
                if (file != null) addFormDataPart(
                    "torrents", fileName ?: "file.torrent",
                    file.toRequestBody("application/x-bittorrent".toMediaType())
                )
                if (!savePath.isNullOrBlank()) {
                    addFormDataPart("savepath", savePath)
                    addFormDataPart("autoTMM", "false")
                }
                if (!category.isNullOrBlank()) addFormDataPart("category", category)
                addFormDataPart("stopped", (!startNow).toString())
                addFormDataPart("paused", (!startNow).toString())
            }.build()
        })
        when {
            c == 415 -> throw QbException("Ce fichier torrent n'est pas valide")
            c == 409 -> throw QbException("Aucun torrent ajouté. Il est peut-être déjà dans la liste")
            c !in 200..299 -> throw QbException(b.ifBlank { "Erreur $c" })
            b.trim() == "Fails." -> throw QbException("Le serveur a refusé ce torrent")
        }
    }

    companion object {
        fun joinPath(dir: String, name: String): String {
            val sep = if (dir.contains('\\') && !dir.contains('/')) "\\" else "/"
            return if (dir.endsWith("/") || dir.endsWith("\\")) dir + name else dir + sep + name
        }
    }
}
