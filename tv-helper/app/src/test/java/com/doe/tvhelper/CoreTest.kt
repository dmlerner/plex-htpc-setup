package com.doe.tvhelper

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class FakeDevice : Device {
    val calls = mutableListOf<String>()
    val settings = mutableMapOf("global/encoded_surround_output" to "3")
    var viewError: String? = null
    override fun view(uri: String, pkg: String, startPlayback: Boolean): String? { calls += "view $uri $pkg $startPlayback"; return viewError }
    override fun launch(pkg: String): String? { calls += "launch $pkg"; return null }
    override fun stop(pkg: String, force: Boolean): Map<String, Any?> { calls += "stop $pkg $force"; return mapOf("foreground" to "launcher") }
    override fun key(name: String): String? { calls += "key $name"; return null }
    override fun home(): String? { calls += "home"; return null }
    override fun foreground(): Map<String, Any?> = mapOf("package" to PLEX_PKG, "screen_on" to true)
    override fun media(): List<Map<String, Any?>> = listOf(mapOf("package" to PLEX_PKG, "state" to "playing", "position_ms" to 1000L))
    override fun bluetooth(): Map<String, Any?> = mapOf("awake" to true, "playing" to true, "devices" to listOf(mapOf("mac" to "02:00:00:00:00:04", "name" to "WH-1000XM6", "major" to 1024, "connected" to true)))
    override fun mediaControl(pkg: String, action: String, posMs: Long?): String? { calls += "media $pkg $action $posMs"; return null }
    override fun getSetting(ns: String, name: String): String? = settings["$ns/$name"]
    override fun putSetting(ns: String, name: String, value: String?): String? { if (value == null) settings.remove("$ns/$name") else settings["$ns/$name"] = value; return null }
    override fun wifiAdb(on: Boolean): Map<String, Any?> { calls += "wifiAdb $on"; return mapOf("wifi_held" to on) }
    override fun status(): Map<String, Any?> = mapOf("overlay" to true)
}

class CoreTest {
    private val lan = InetAddress.getByName("192.168.0.50")
    private val wan = InetAddress.getByName("8.8.8.8")
    private val dev = FakeDevice()
    private var tok: String? = "s3cret"
    private val router = Router(dev) { tok }

    private fun req(raw: String) = readRequest(raw.replace("\n", "\r\n").byteInputStream())!!
    private fun call(raw: String, peer: InetAddress = lan): Pair<Int, JSONObject> {
        val r = router.handle(req(raw), peer)
        return r.status to JSONObject(r.body)
    }

    @Test fun btNeedsTokenAndReturnsDevices() {
        assertEquals(401, call("GET /bt HTTP/1.1\n\n").first)
        val (st, j) = call("GET /bt?token=s3cret HTTP/1.1\n\n")
        assertEquals(200, st); assertTrue(j.toString().contains("WH-1000XM6")); assertTrue(j.toString().contains("true"))
    }

    @Test fun parsesRequestLineQueryHeadersAndBody() {
        val r = req("POST /play?uri=plex%3A%2F%2Fx&a=1 HTTP/1.1\nHost: tv\nContent-Length: 5\nX-Token: t\n\nhello")
        assertEquals("POST", r.method); assertEquals("/play", r.path)
        assertEquals("plex://x", r.query["uri"]); assertEquals("t", r.headers["x-token"]); assertEquals("hello", r.body)
    }

    @Test fun formBodyParams() {
        val body = "uri=plex%3A%2F%2Fserver%3A%2F%2Fabc%2Fcom.plexapp.plugins.library%2Flibrary%2Fmetadata%2F42"
        val r = req("POST /play HTTP/1.1\nContent-Type: application/x-www-form-urlencoded\nContent-Length: ${body.length}\n\n$body")
        assertEquals("plex://server://abc/com.plexapp.plugins.library/library/metadata/42", r.param("uri"))
    }

    @Test fun emptyConnectionIsNull() { assertNull(readRequest("".byteInputStream())) }

    @Test(expected = BadRequest::class) fun hugeBodyRejected() {
        req("POST / HTTP/1.1\nContent-Length: 999999\n\n")
    }

    @Test fun lanCheck() {
        for (a in listOf("192.168.0.2", "10.0.0.1", "172.16.5.5", "127.0.0.1", "::1", "fd00::1", "fe80::1", "::ffff:192.168.0.3"))
            assertTrue(a, isLan(InetAddress.getByName(a)))
        for (a in listOf("8.8.8.8", "100.64.0.1", "2001:4860::8888", "::ffff:8.8.8.8", "172.32.0.1"))
            assertFalse(a, isLan(InetAddress.getByName(a)))
    }

    @Test fun healthNeedsNoTokenButLan() {
        val (s, j) = call("GET /health HTTP/1.1\n\n")
        assertEquals(200, s); assertTrue(j.getBoolean("ok")); assertTrue(j.getBoolean("token_set")); assertTrue(j.getBoolean("overlay"))
        assertEquals(403, call("GET /health HTTP/1.1\n\n", wan).first)
    }

    @Test fun tokenRequired() {
        assertEquals(401, call("GET /foreground HTTP/1.1\n\n").first)
        assertEquals(401, call("GET /foreground HTTP/1.1\nAuthorization: Bearer nope\n\n").first)
        assertEquals(200, call("GET /foreground HTTP/1.1\nAuthorization: Bearer s3cret\n\n").first)
        assertEquals(200, call("GET /foreground?token=s3cret HTTP/1.1\n\n").first)
        assertEquals(200, call("GET /foreground HTTP/1.1\nX-Token: s3cret\n\n").first)
    }

    @Test fun noTokenConfiguredLocksEverythingButHealth() {
        tok = null
        assertEquals(401, call("GET /foreground?token= HTTP/1.1\n\n").first)
        assertFalse(call("GET /health HTTP/1.1\n\n").second.getBoolean("token_set"))
    }

    @Test fun playFiresViewIntentWithStartPlayback() {
        val uri = "plex%3A%2F%2Fserver%3A%2F%2Fm1%2Fcom.plexapp.plugins.library%2Flibrary%2Fmetadata%2F7"
        val (s, j) = call("POST /play?uri=$uri&token=s3cret HTTP/1.1\n\n")
        assertEquals(200, s); assertTrue(j.getBoolean("ok"))
        assertEquals("view plex://server://m1/com.plexapp.plugins.library/library/metadata/7 $PLEX_PKG true", dev.calls.single())
    }

    @Test fun playOptions() {
        call("POST /play?uri=plex%3A%2F%2Fa&pkg=com.other.app&start_playback=0&token=s3cret HTTP/1.1\n\n")
        assertEquals("view plex://a com.other.app false", dev.calls.single())
    }

    @Test fun playValidation() {
        assertEquals(405, call("GET /play?uri=plex%3A%2F%2Fa&token=s3cret HTTP/1.1\n\n").first)
        assertEquals(400, call("POST /play?token=s3cret HTTP/1.1\n\n").first)
        assertEquals(400, call("POST /play?uri=notauri&token=s3cret HTTP/1.1\n\n").first)
        assertEquals(400, call("POST /play?uri=plex%3A%2F%2Fa&pkg=bad%20pkg&token=s3cret HTTP/1.1\n\n").first)
        assertTrue(dev.calls.isEmpty())
    }

    @Test fun playErrorSurfaces() {
        dev.viewError = "no activity"
        val (s, j) = call("POST /play?uri=plex%3A%2F%2Fa&token=s3cret HTTP/1.1\n\n")
        assertEquals(500, s); assertEquals("no activity", j.getString("error"))
    }

    @Test fun launchStopKeyHome() {
        assertEquals(200, call("POST /launch?token=s3cret HTTP/1.1\n\n").first)
        assertEquals(200, call("POST /stop?force=1&token=s3cret HTTP/1.1\n\n").first)
        assertEquals(200, call("POST /key?key=media_play_pause&token=s3cret HTTP/1.1\n\n").first)
        assertEquals(400, call("POST /key?key=a;b&token=s3cret HTTP/1.1\n\n").first)
        assertEquals(200, call("POST /home?token=s3cret HTTP/1.1\n\n").first)
        assertEquals(listOf("launch $PLEX_PKG", "stop $PLEX_PKG true", "key MEDIA_PLAY_PAUSE", "home"), dev.calls)
    }

    @Test fun mediaAndControl() {
        val (_, j) = call("GET /media?token=s3cret HTTP/1.1\n\n")
        assertEquals("playing", j.getJSONArray("sessions").getJSONObject(0).getString("state"))
        assertEquals(400, call("POST /media/control?action=seek&token=s3cret HTTP/1.1\n\n").first)
        assertEquals(400, call("POST /media/control?action=explode&token=s3cret HTTP/1.1\n\n").first)
        assertEquals(200, call("POST /media/control?action=seek&pos_ms=5000&token=s3cret HTTP/1.1\n\n").first)
        assertEquals("media $PLEX_PKG seek 5000", dev.calls.single())
    }

    @Test fun settingsReadAnyWriteAllowlisted() {
        val (_, j) = call("GET /setting?name=encoded_surround_output&token=s3cret HTTP/1.1\n\n")
        assertEquals("3", j.getString("value"))
        assertEquals(403, call("POST /setting?name=adb_enabled&value=1&token=s3cret HTTP/1.1\n\n").first)
        val (s, k) = call("POST /setting?name=encoded_surround_output_enabled_formats&value=5%2C6&token=s3cret HTTP/1.1\n\n")
        assertEquals(200, s); assertEquals("5,6", k.getString("value"))
        assertEquals(400, call("GET /setting?ns=root&name=x&token=s3cret HTTP/1.1\n\n").first)
    }

    @Test fun adbWifiSettingIsWritable() {
        assertTrue("global/adb_wifi_enabled" in WRITABLE_SETTINGS)
        assertEquals(403, call("POST /setting?name=adb_enabled&value=1&token=s3cret HTTP/1.1\n\n").first)
        val (s, j) = call("POST /setting?name=adb_wifi_enabled&value=1&token=s3cret HTTP/1.1\n\n")
        assertEquals(200, s); assertEquals("1", j.getString("value"))
        assertEquals("1.3", VERSION)
    }

    @Test fun wifiAdbOnDemand() {
        val (s, j) = call("POST /wifi-adb?on=1&token=s3cret HTTP/1.1\n\n")
        assertEquals(200, s); assertEquals(true, j.getBoolean("wifi_held")); assertTrue("wifiAdb true" in dev.calls)
        assertEquals(400, call("POST /wifi-adb?on=yes&token=s3cret HTTP/1.1\n\n").first)
        assertEquals(401, call("POST /wifi-adb?on=1 HTTP/1.1\n\n").first)
    }

    @Test fun unknownPath() { assertEquals(404, call("GET /nope?token=s3cret HTTP/1.1\n\n").first) }

    @Test fun jsonEscapes() {
        assertEquals("{\"a\":\"x\\\"y\\n\",\"b\":[1,true,null]}", json(mapOf("a" to "x\"y\n", "b" to listOf(1, true, null))))
    }

    @Test fun responseBytes() {
        val s = String(Response(200, "{}").bytes())
        assertTrue(s.startsWith("HTTP/1.1 200 OK\r\n")); assertTrue(s.contains("Content-Length: 2\r\n")); assertTrue(s.endsWith("\r\n\r\n{}"))
    }
}
