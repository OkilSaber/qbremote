package fr.qbremote.data

import java.security.MessageDigest

/** Works out a torrent's info-hash before adding it, to open it right after. */
object InfoHash {
    private val btih = Regex("xt=urn:btih:([A-Za-z0-9]+)", RegexOption.IGNORE_CASE)

    fun fromMagnet(link: String): String? {
        val h = btih.find(link)?.groupValues?.get(1) ?: return null
        return when (h.length) {
            40 -> h.lowercase()
            32 -> base32ToHex(h.uppercase())
            else -> null
        }
    }

    private fun base32ToHex(s: String): String? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        var buffer = 0L
        var bits = 0
        val out = StringBuilder()
        for (ch in s) {
            val v = alphabet.indexOf(ch)
            if (v < 0) return null
            buffer = (buffer shl 5) or v.toLong()
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.append("%02x".format(((buffer shr bits) and 0xFF).toInt()))
            }
        }
        return out.toString()
    }

    /** SHA-1 of the bencoded "info" dictionary, as qBittorrent shows it for v1 and hybrid torrents. */
    fun fromTorrentFile(data: ByteArray): String? = runCatching {
        if (data.isEmpty() || data[0] != 'd'.code.toByte()) return null
        var i = 1
        while (i < data.size && data[i] != 'e'.code.toByte()) {
            val (key, afterKey) = readString(data, i)
            val end = skip(data, afterKey)
            if (key == "info") {
                val md = MessageDigest.getInstance("SHA-1")
                md.update(data, afterKey, end - afterKey)
                return md.digest().joinToString("") { "%02x".format(it) }
            }
            i = end
        }
        null
    }.getOrNull()

    private fun readString(d: ByteArray, start: Int): Pair<String, Int> {
        var i = start
        var len = 0
        while (d[i] != ':'.code.toByte()) { len = len * 10 + (d[i] - '0'.code.toByte()); i++ }
        i++
        return String(d, i, len, Charsets.ISO_8859_1) to i + len
    }

    /** Index just after the bencoded value starting at [start]. */
    private fun skip(d: ByteArray, start: Int): Int {
        var i = start
        return when (d[i].toInt().toChar()) {
            'i' -> { while (d[i] != 'e'.code.toByte()) i++; i + 1 }
            'l', 'd' -> {
                i++
                while (d[i] != 'e'.code.toByte()) i = skip(d, i)
                i + 1
            }
            else -> readString(d, i).second
        }
    }
}
