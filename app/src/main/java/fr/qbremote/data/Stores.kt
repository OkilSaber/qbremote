package fr.qbremote.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Saved qBittorrent servers and the one in use. */
class ServerStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("servers", Context.MODE_PRIVATE)

    fun load(): List<Server> {
        val arr = JSONArray(prefs.getString("list", "[]"))
        var migrate = false
        val list = (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            // Version 1.0 kept the password in clear text: read it once, then save it encrypted.
            if (o.has("password")) migrate = true
            Server(
                id = o.getString("id"),
                name = o.optString("name"),
                url = o.optString("url"),
                username = o.optString("username"),
                password = if (o.has("password")) o.optString("password") else Secrets.decrypt(o.optString("pwEnc")),
                trustAllCerts = o.optBoolean("trustAll"),
                basicUser = o.optString("basicUser"),
                basicPassword = Secrets.decrypt(o.optString("basicPwEnc")),
            )
        }
        if (migrate) save(list)
        return list
    }

    fun save(list: List<Server>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id).put("name", it.name).put("url", it.url)
                    .put("username", it.username).put("pwEnc", Secrets.encrypt(it.password))
                    .put("trustAll", it.trustAllCerts)
                    .put("basicUser", it.basicUser).put("basicPwEnc", Secrets.encrypt(it.basicPassword))
            )
        }
        prefs.edit().putString("list", arr.toString()).apply()
    }

    var activeId: String?
        get() = prefs.getString("active", null)
        set(v) = prefs.edit().putString("active", v).apply()
}

/** Small app settings. */
class AppPrefs(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    var sort: Int
        get() = prefs.getInt("sort", 0)
        set(v) = prefs.edit().putInt("sort", v).apply()

    var sortDescending: Boolean
        get() = prefs.getBoolean("sortDesc", true)
        set(v) = prefs.edit().putBoolean("sortDesc", v).apply()

    var notifyDone: Boolean
        get() = prefs.getBoolean("notifyDone", true)
        set(v) = prefs.edit().putBoolean("notifyDone", v).apply()
}

/**
 * Save folders already used, kept per server: how many times, when last, and
 * whether the user pinned it to the top.
 */
class PathHistory(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("paths", Context.MODE_PRIVATE)

    fun get(serverId: String): List<PathEntry> =
        read(serverId).sortedWith(
            compareByDescending<PathEntry> { it.pinned }
                .thenByDescending { it.count }
                .thenByDescending { it.lastUsed }
        )

    fun record(serverId: String, rawPath: String) {
        val path = normalize(rawPath)
        if (path.isEmpty()) return
        val list = read(serverId).toMutableList()
        val i = list.indexOfFirst { it.path == path }
        val now = System.currentTimeMillis()
        if (i >= 0) list[i] = list[i].copy(count = list[i].count + 1, lastUsed = now)
        else list.add(PathEntry(path, 1, now, false))
        write(serverId, list)
    }

    fun togglePin(serverId: String, path: String) =
        write(serverId, read(serverId).map { if (it.path == path) it.copy(pinned = !it.pinned) else it })

    fun remove(serverId: String, path: String) =
        write(serverId, read(serverId).filter { it.path != path })

    fun clear(serverId: String) = prefs.edit().remove(serverId).apply()

    private fun read(serverId: String): List<PathEntry> {
        val arr = JSONArray(prefs.getString(serverId, "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            PathEntry(o.getString("p"), o.optInt("c", 1), o.optLong("t"), o.optBoolean("pin"))
        }
    }

    private fun write(serverId: String, list: List<PathEntry>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("p", it.path).put("c", it.count).put("t", it.lastUsed).put("pin", it.pinned)) }
        prefs.edit().putString(serverId, arr.toString()).apply()
    }

    companion object {
        private val driveRoot = Regex("^[A-Za-z]:[/\\\\]$")

        /** Trims spaces and the trailing separator, but keeps "/" and "C:/" as they are. */
        fun normalize(p: String): String {
            var s = p.trim()
            while (s.length > 1 && (s.endsWith("/") || s.endsWith("\\")) && !driveRoot.matches(s)) s = s.dropLast(1)
            return s
        }
    }
}
