package com.doe.tvhelper

// Pure logic (no Android classes): HTTP parsing, auth, routing. Unit-tested on the JVM.

import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.URLDecoder
import java.security.MessageDigest

const val PORT = 8765
const val PLEX_PKG = "com.plexapp.android"
const val START_PLAYBACK = "android.intent.extra.START_PLAYBACK"
const val VERSION = "1.3"

class Request(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    val headers: Map<String, String>,   // lower-cased names
    val body: String,
) {
    /** A parameter from the query string or a form-encoded body (query wins). */
    fun param(name: String): String? = query[name] ?: form[name]
    private val form: Map<String, String> by lazy {
        if (headers["content-type"]?.startsWith("application/x-www-form-urlencoded") == true) parseQuery(body) else emptyMap()
    }
}

class Response(val status: Int, val body: String, val type: String = "application/json") {
    fun bytes(): ByteArray {
        val b = body.toByteArray(Charsets.UTF_8)
        val reason = REASONS[status] ?: "Status"
        val head = "HTTP/1.1 $status $reason\r\nContent-Type: $type; charset=utf-8\r\n" +
            "Content-Length: ${b.size}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n"
        return head.toByteArray(Charsets.US_ASCII) + b
    }
    companion object {
        val REASONS = mapOf(200 to "OK", 400 to "Bad Request", 401 to "Unauthorized", 403 to "Forbidden",
            404 to "Not Found", 405 to "Method Not Allowed", 413 to "Payload Too Large", 500 to "Internal Server Error",
            503 to "Service Unavailable")
    }
}

fun parseQuery(q: String): Map<String, String> =
    q.split('&').filter { it.isNotEmpty() }.associate {
        val i = it.indexOf('=')
        val k = if (i < 0) it else it.substring(0, i)
        val v = if (i < 0) "" else it.substring(i + 1)
        URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
    }

class BadRequest(msg: String, val status: Int = 400) : Exception(msg)

private const val MAX_LINE = 8192
private const val MAX_BODY = 64 * 1024

private fun readLine(ins: InputStream): String? {
    val sb = StringBuilder()
    while (true) {
        val c = ins.read()
        if (c < 0) return if (sb.isEmpty()) null else sb.toString()
        if (c == '\n'.code) return sb.toString().trimEnd('\r')
        sb.append(c.toChar())
        if (sb.length > MAX_LINE) throw BadRequest("line too long", 413)
    }
}

/** Reads one HTTP/1.x request. Null on an empty connection. */
fun readRequest(raw: InputStream): Request? {
    val ins = if (raw is BufferedInputStream) raw else BufferedInputStream(raw)
    val first = readLine(ins) ?: return null
    val parts = first.split(' ')
    if (parts.size < 2) throw BadRequest("bad request line")
    val headers = mutableMapOf<String, String>()
    while (true) {
        val l = readLine(ins) ?: break
        if (l.isEmpty()) break
        val i = l.indexOf(':')
        if (i > 0) headers[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
        if (headers.size > 100) throw BadRequest("too many headers")
    }
    val len = headers["content-length"]?.toIntOrNull() ?: 0
    if (len > MAX_BODY) throw BadRequest("body too large", 413)
    val buf = ByteArray(len)
    var n = 0
    while (n < len) {
        val r = ins.read(buf, n, len - n)
        if (r < 0) break
        n += r
    }
    val target = parts[1]
    val q = target.indexOf('?')
    val path = if (q < 0) target else target.substring(0, q)
    val query = if (q < 0) emptyMap() else parseQuery(target.substring(q + 1))
    return Request(parts[0].uppercase(), path, query, headers, String(buf, 0, n, Charsets.UTF_8))
}

/** Only home-network and loopback peers: 10/8, 172.16/12, 192.168/16, 127/8, link-local, IPv6 ULA/link-local. */
fun isLan(addr: InetAddress): Boolean {
    if (addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress) return true
    val b = addr.address
    if (b.size == 16) {
        if ((b[0].toInt() and 0xfe) == 0xfc) return true            // fc00::/7 ULA
        // IPv4-mapped ::ffff:a.b.c.d
        if (b.take(10).all { it.toInt() == 0 } && b[10].toInt() == -1 && b[11].toInt() == -1)
            return isLan(InetAddress.getByAddress(b.copyOfRange(12, 16)))
    }
    return false
}

fun tokenOk(expected: String?, req: Request): Boolean {
    if (expected.isNullOrEmpty()) return false          // no token set: nothing but /health works
    val auth = req.headers["authorization"]
    val got = when {
        auth != null && auth.startsWith("Bearer ", ignoreCase = true) -> auth.substring(7).trim()
        else -> req.headers["x-token"] ?: req.query["token"] ?: ""
    }
    return MessageDigest.isEqual(expected.toByteArray(), got.toByteArray())
}

/** Package names as Android allows them; keeps junk out of intents. */
fun validPkg(p: String?): Boolean = p != null && Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+").matches(p)

/** Settings we let clients write (reads of any global/secure/system name are allowed). */
val WRITABLE_SETTINGS = setOf(
    "global/encoded_surround_output",
    "global/encoded_surround_output_enabled_formats",
    "global/adb_wifi_enabled",      // 1.1: the desktop can re-trigger wireless debugging
)

/** What the router needs from the device. AndroidDevice implements it; tests use a fake. */
interface Device {
    /** Fires ACTION_VIEW <uri> at pkg (with START_PLAYBACK if asked). Returns an error string or null. */
    fun view(uri: String, pkg: String, startPlayback: Boolean): String?
    fun launch(pkg: String): String?
    /** Stops playback (media stop key), goes Home, then kills pkg's background process if force. */
    fun stop(pkg: String, force: Boolean): Map<String, Any?>
    fun key(name: String): String?
    fun home(): String?
    fun foreground(): Map<String, Any?>
    fun media(): List<Map<String, Any?>>
    /** Bluetooth state for the headphone auto-connect: awake, bonded audio devices with connected flag. In-process, no dumpsys. */
    fun bluetooth(): Map<String, Any?>
    fun mediaControl(pkg: String, action: String, posMs: Long?): String?
    fun getSetting(ns: String, name: String): String?
    fun putSetting(ns: String, name: String, value: String?): String?
    /** 1.3: hold (on) or release (off) the Wi-Fi network request on demand; Wireless debugging turns on while held. */
    fun wifiAdb(on: Boolean): Map<String, Any?>
    fun status(): Map<String, Any?>
}

class Router(private val device: Device, private val token: () -> String?) {

    fun handle(req: Request, peer: InetAddress): Response = try {
        if (!isLan(peer)) Response(403, err("not a LAN address"))
        else if (req.path == "/health") Response(200, json(mapOf("ok" to true, "version" to VERSION,
            "token_set" to !token().isNullOrEmpty()) + device.status()))
        else if (!tokenOk(token(), req)) Response(401, err("bad or missing token"))
        else route(req)
    } catch (e: BadRequest) {
        Response(e.status, err(e.message ?: "bad request"))
    } catch (e: Exception) {
        Response(500, err("${e.javaClass.simpleName}: ${e.message}"))
    }

    private fun need(req: Request, name: String): String =
        req.param(name)?.takeIf { it.isNotEmpty() } ?: throw BadRequest("missing '$name'")

    private fun pkgParam(req: Request, default: String? = PLEX_PKG): String {
        val p = req.param("pkg") ?: default ?: throw BadRequest("missing 'pkg'")
        if (!validPkg(p)) throw BadRequest("bad package name")
        return p
    }

    private fun mutating(req: Request) {
        if (req.method != "POST") throw BadRequest("use POST", 405)
    }

    private fun result(e: String?, extra: Map<String, Any?> = emptyMap()) =
        if (e == null) Response(200, json(mapOf("ok" to true) + extra)) else Response(500, err(e))

    private fun truthy(v: String?, default: Boolean) = when (v?.lowercase()) {
        null, "" -> default
        "1", "true", "yes", "on" -> true
        else -> false
    }

    private fun route(req: Request): Response = when (req.path) {
        "/play" -> {
            mutating(req)
            val uri = need(req, "uri")
            if (!Regex("[a-z][a-z0-9+.-]*://.+").matches(uri)) throw BadRequest("bad uri")
            val sp = truthy(req.param("start_playback"), true)
            result(device.view(uri, pkgParam(req), sp), mapOf("uri" to uri, "start_playback" to sp))
        }
        "/launch" -> { mutating(req); result(device.launch(pkgParam(req))) }
        "/stop" -> {
            mutating(req)
            Response(200, json(mapOf("ok" to true) + device.stop(pkgParam(req), truthy(req.param("force"), false))))
        }
        "/home" -> { mutating(req); result(device.home()) }
        "/key" -> {
            mutating(req)
            val k = need(req, "key").uppercase()
            if (!Regex("[A-Z0-9_]{1,40}").matches(k)) throw BadRequest("bad key")
            result(device.key(k))
        }
        "/foreground" -> Response(200, json(device.foreground()))
        "/media" -> Response(200, json(mapOf("sessions" to device.media())))
        "/bt" -> Response(200, json(device.bluetooth()))
        "/wifi-adb" -> {
            mutating(req)
            val on = when (need(req, "on")) { "1" -> true; "0" -> false; else -> throw BadRequest("on: 1|0") }
            Response(200, json(mapOf("ok" to true) + device.wifiAdb(on)))
        }
        "/media/control" -> {
            mutating(req)
            val a = need(req, "action")
            if (a !in setOf("play", "pause", "stop", "seek")) throw BadRequest("action: play|pause|stop|seek")
            val pos = req.param("pos_ms")?.toLongOrNull()
            if (a == "seek" && pos == null) throw BadRequest("seek needs pos_ms")
            result(device.mediaControl(pkgParam(req), a, pos))
        }
        "/setting" -> {
            val ns = req.param("ns") ?: "global"
            if (ns !in setOf("global", "secure", "system")) throw BadRequest("ns: global|secure|system")
            val name = need(req, "name")
            if (!Regex("[A-Za-z0-9_.]{1,80}").matches(name)) throw BadRequest("bad name")
            if (req.method == "POST") {
                if ("$ns/$name" !in WRITABLE_SETTINGS) throw BadRequest("not writable: $ns/$name", 403)
                val v = req.param("value")      // absent = delete (back to the default)
                val e = device.putSetting(ns, name, v)
                if (e != null) Response(500, err(e))
                else Response(200, json(mapOf("ok" to true, "ns" to ns, "name" to name, "value" to device.getSetting(ns, name))))
            } else Response(200, json(mapOf("ns" to ns, "name" to name, "value" to device.getSetting(ns, name))))
        }
        else -> Response(404, err("no such endpoint"))
    }
}

fun err(msg: String) = json(mapOf("ok" to false, "error" to msg))

/** Minimal JSON writer for maps, lists, strings, numbers, booleans and null. */
fun json(v: Any?): String = when (v) {
    null -> "null"
    is String -> quote(v)
    is Boolean, is Int, is Long -> v.toString()
    is Number -> if (v.toDouble().isFinite()) v.toString() else "null"
    is Map<*, *> -> v.entries.joinToString(",", "{", "}") { quote(it.key.toString()) + ":" + json(it.value) }
    is Iterable<*> -> v.joinToString(",", "[", "]") { json(it) }
    else -> quote(v.toString())
}

private fun quote(s: String): String {
    val sb = StringBuilder("\"")
    for (c in s) when {
        c == '"' -> sb.append("\\\"")
        c == '\\' -> sb.append("\\\\")
        c == '\n' -> sb.append("\\n")
        c == '\r' -> sb.append("\\r")
        c == '\t' -> sb.append("\\t")
        c < ' ' -> sb.append(String.format("\\u%04x", c.code))
        else -> sb.append(c)
    }
    return sb.append('"').toString()
}
