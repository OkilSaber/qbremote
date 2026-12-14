package fr.qbremote.data

import org.json.JSONObject

data class Server(
    val id: String,
    val name: String,
    val url: String,
    val username: String,
    val password: String,
    /** Accept a self-signed HTTPS certificate for this server only. */
    val trustAllCerts: Boolean = false,
    /** HTTP Basic credentials, for a server behind a reverse proxy that asks for them. */
    val basicUser: String = "",
    val basicPassword: String = "",
)

data class Torrent(
    val hash: String,
    val name: String,
    val progress: Double,
    val dlspeed: Long,
    val upspeed: Long,
    val state: String,
    val size: Long,
    val downloaded: Long,
    val uploaded: Long,
    val eta: Long,
    val savePath: String,
    val category: String,
    val tags: List<String>,
    val ratio: Double,
    val ratioLimit: Double,
    val numSeeds: Int,
    val numLeechs: Int,
    val addedOn: Long,
    val completionOn: Long,
    val dlLimit: Long,
    val upLimit: Long,
    val sequential: Boolean,
    val firstLastPiece: Boolean,
    val forceStart: Boolean,
    /** Position in the queue, or 0 when queueing is off or the torrent is seeding. */
    val queuePosition: Int,
    val magnetUri: String,
) {
    val isPaused get() = state.startsWith("paused") || state.startsWith("stopped")
    val isComplete get() = progress >= 1.0
    val isActive get() = dlspeed > 0 || upspeed > 0
    val isError get() = state == "error" || state == "missingFiles"
    val isDownloading get() = !isComplete && !isPaused

    companion object {
        fun fromJson(hash: String, o: JSONObject) = Torrent(
            hash = hash,
            name = o.optString("name"),
            progress = o.optDouble("progress", 0.0),
            dlspeed = o.optLong("dlspeed"),
            upspeed = o.optLong("upspeed"),
            state = o.optString("state"),
            size = o.optLong("size"),
            downloaded = o.optLong("downloaded"),
            uploaded = o.optLong("uploaded"),
            eta = o.optLong("eta"),
            savePath = o.optString("save_path"),
            category = o.optString("category"),
            tags = o.optString("tags").split(",").map { it.trim() }.filter { it.isNotEmpty() },
            ratio = o.optDouble("ratio", 0.0),
            ratioLimit = o.optDouble("ratio_limit", -2.0),
            numSeeds = o.optInt("num_seeds"),
            numLeechs = o.optInt("num_leechs"),
            addedOn = o.optLong("added_on"),
            completionOn = o.optLong("completion_on"),
            dlLimit = o.optLong("dl_limit"),
            upLimit = o.optLong("up_limit"),
            sequential = o.optBoolean("seq_dl"),
            firstLastPiece = o.optBoolean("f_l_piece_prio"),
            forceStart = o.optBoolean("force_start"),
            queuePosition = o.optInt("priority"),
            magnetUri = o.optString("magnet_uri"),
        )
    }
}

data class ServerState(
    val dlSpeed: Long = 0,
    val upSpeed: Long = 0,
    val status: String = "",
    val altSpeed: Boolean = false,
    val dlLimit: Long = 0,
    val upLimit: Long = 0,
    val freeSpace: Long = -1,
)

data class SyncData(
    val torrents: List<Torrent>,
    val state: ServerState,
    val categories: List<Category>,
    val tags: List<String>,
)

data class Category(val name: String, val savePath: String)

data class TorrentFile(val index: Int, val name: String, val size: Long, val progress: Double, val priority: Int)

data class Tracker(val url: String, val status: Int, val msg: String, val peers: Int)

data class Peer(val address: String, val client: String, val progress: Double, val dlSpeed: Long, val upSpeed: Long)

data class PathEntry(val path: String, val count: Int, val lastUsed: Long, val pinned: Boolean)

data class SearchResult(
    val name: String,
    val url: String,
    val size: Long,
    val seeders: Int,
    val leechers: Int,
    val site: String,
    val descrLink: String,
)

data class SearchStatus(val running: Boolean, val total: Int, val results: List<SearchResult>)

data class RssArticle(
    val id: String,
    val title: String,
    val date: String,
    val torrentUrl: String,
    val link: String,
    val isRead: Boolean,
)

data class RssFeed(
    /** Path in the RSS tree, folders separated by "\". Used by the API to name the item. */
    val path: String,
    val title: String,
    val url: String,
    val loading: Boolean,
    val hasError: Boolean,
    val articles: List<RssArticle>,
)

data class RssRule(val name: String, val enabled: Boolean, val def: JSONObject) {
    val mustContain: String get() = def.optString("mustContain")
    val mustNotContain: String get() = def.optString("mustNotContain")
    val savePath: String
        get() = def.optJSONObject("torrentParams")?.optString("save_path")?.takeIf { it.isNotEmpty() }
            ?: def.optString("savePath")
    val category: String
        get() = def.optJSONObject("torrentParams")?.optString("category")?.takeIf { it.isNotEmpty() }
            ?: def.optString("assignedCategory")
    val affectedFeeds: List<String>
        get() = def.optJSONArray("affectedFeeds")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
}

class QbException(message: String) : Exception(message)
