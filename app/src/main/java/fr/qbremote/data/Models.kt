package fr.qbremote.data

data class Server(
    val id: String,
    val name: String,
    val url: String,
    val username: String,
    val password: String,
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
    val eta: Long,
    val savePath: String,
    val category: String,
    val ratio: Double,
    val numSeeds: Int,
    val numLeechs: Int,
    val addedOn: Long,
) {
    val isPaused get() = state.startsWith("paused") || state.startsWith("stopped")
    val isComplete get() = progress >= 1.0
    val isActive get() = dlspeed > 0 || upspeed > 0
    val isError get() = state == "error" || state == "missingFiles"
}

data class TransferInfo(val dlSpeed: Long, val upSpeed: Long, val status: String)

data class Category(val name: String, val savePath: String)

data class TorrentFile(val name: String, val size: Long, val progress: Double, val priority: Int)

data class Tracker(val url: String, val status: Int, val msg: String, val peers: Int)

data class Peer(val address: String, val client: String, val progress: Double, val dlSpeed: Long, val upSpeed: Long)

data class PathEntry(val path: String, val count: Int, val lastUsed: Long, val pinned: Boolean)

class QbException(message: String) : Exception(message)
