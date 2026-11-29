package com.doe.tvhelper

import android.app.Activity
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.media.MediaMetadata
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import android.view.KeyEvent
import android.widget.TextView
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

const val TAG = "TvHelper"
private const val PREFS = "tvhelper"

fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

/** Always-on LAN HTTP endpoint (see README.md). Started at boot, on app update and by ConfigReceiver. */
class HelperService : Service() {
    @Volatile private var server: ServerSocket? = null
    @Volatile private var stopping = false
    private val pool = Executors.newFixedThreadPool(4)
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("svc", "TV Helper", NotificationManager.IMPORTANCE_MIN))
        val n = Notification.Builder(this, "svc").setContentTitle("TV Helper on :$PORT")
            .setSmallIcon(android.R.drawable.ic_media_play).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        prefs(this).edit().putLong("started_at", System.currentTimeMillis()).apply()
        startServer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        applyWakeLock()
        return START_STICKY
    }

    private fun applyWakeLock() {
        val want = prefs(this).getBoolean("wakelock", false)
        if (want && wake == null) {
            wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tvhelper:server").apply { acquire() }
        } else if (!want && wake != null) {
            wake?.release(); wake = null
        }
    }

    /** One accept thread for the service's life; it re-binds after any error (e.g. the port still in use). */
    private fun startServer() {
        val router = Router(AndroidDevice(applicationContext)) { prefs(this).getString("token", null) }
        Thread({
            while (!stopping) {
                var ss: ServerSocket? = null
                try {
                    ss = ServerSocket().apply { reuseAddress = true; bind(java.net.InetSocketAddress(PORT)) }
                    server = ss
                    Log.i(TAG, "listening on :$PORT")
                    while (!stopping) {
                        val s = ss.accept()
                        pool.execute { serve(s, router) }
                    }
                } catch (e: Exception) {
                    if (!stopping) Log.w(TAG, "server: $e; retrying in 5 s")
                    try { ss?.close() } catch (_: Exception) {}
                    if (!stopping) SystemClock.sleep(5000)
                }
            }
        }, "tvhelper-http").start()
    }

    private fun serve(s: Socket, router: Router) {
        s.use {
            try {
                it.soTimeout = 10_000
                val req = readRequest(it.getInputStream()) ?: return
                val resp = router.handle(req, it.inetAddress)
                Log.i(TAG, "${it.inetAddress.hostAddress} ${req.method} ${req.path} -> ${resp.status}")
                it.getOutputStream().apply { write(resp.bytes()); flush() }
            } catch (e: BadRequest) {
                it.getOutputStream().write(Response(e.status, err(e.message ?: "bad request")).bytes())
            } catch (e: Exception) {
                Log.w(TAG, "serve: $e")
            }
        }
    }

    override fun onDestroy() {
        stopping = true
        try { server?.close() } catch (_: Exception) {}
        wake?.release()
        pool.shutdownNow()
        super.onDestroy()
    }

    companion object {
        fun start(c: Context) {
            c.startForegroundService(Intent(c, HelperService::class.java))
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Log.i(TAG, "boot/update: ${i.action}")
        HelperService.start(c)
    }
}

/**
 * Setup over adb (protected by DUMP, which only the shell and the system hold):
 *   am broadcast -n com.doe.tvhelper/.ConfigReceiver --es token SECRET [--ez wakelock true]
 * Also (re)starts the service.
 */
class ConfigReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val e = prefs(c).edit()
        i.getStringExtra("token")?.let { e.putString("token", it) }
        if (i.hasExtra("wakelock")) e.putBoolean("wakelock", i.getBooleanExtra("wakelock", false))
        e.apply()
        HelperService.start(c)
        resultData = "token_set=${!prefs(c).getString("token", null).isNullOrEmpty()} " +
            "wakelock=${prefs(c).getBoolean("wakelock", false)}"
    }
}

/** Enabled once with `cmd notification allow_listener`; gives read/control of media sessions. */
class MediaListener : NotificationListenerService()

/** Status screen (also clears the app's "stopped" state so BOOT_COMPLETED is delivered). */
class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        HelperService.start(this)
        val st = AndroidDevice(applicationContext).status()
        setContentView(TextView(this).apply {
            textSize = 22f
            setPadding(60, 60, 60, 60)
            text = "TV Helper $VERSION on port $PORT\n\n" + st.entries.joinToString("\n") { "${it.key}: ${it.value}" } +
                "\n\ntoken set: ${!prefs(context).getString("token", null).isNullOrEmpty()}"
        })
    }
}

class AndroidDevice(private val c: Context) : Device {
    private val pm = c.packageManager

    private fun startAct(i: Intent): String? = try {
        c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); null
    } catch (e: ActivityNotFoundException) {
        "no activity for ${i.data ?: i.`package`}"
    } catch (e: Exception) {
        "${e.javaClass.simpleName}: ${e.message}"
    }

    override fun view(uri: String, pkg: String, startPlayback: Boolean): String? {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(pkg)
        if (startPlayback) i.putExtra(START_PLAYBACK, true)
        return startAct(i)
    }

    override fun launch(pkg: String): String? {
        val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            ?: return "no launcher activity in $pkg"
        return startAct(i)
    }

    override fun home(): String? = startAct(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))

    override fun key(name: String): String? {
        if (!name.startsWith("MEDIA_")) return "only MEDIA_* keys can be sent without INJECT_EVENTS"
        val code = KeyEvent.keyCodeFromString("KEYCODE_$name")
        if (code == KeyEvent.KEYCODE_UNKNOWN) return "unknown key $name"
        val am = c.getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return null
    }

    override fun stop(pkg: String, force: Boolean): Map<String, Any?> {
        val had = controllers().firstOrNull { it.packageName == pkg }
        val how = if (had != null) { had.transportControls.stop(); "session stop" }
                  else { key("MEDIA_STOP"); "MEDIA_STOP key" }
        SystemClock.sleep(1500)
        val homeErr = home()
        var killed = false
        if (force) {
            SystemClock.sleep(1500)
            c.getSystemService(ActivityManager::class.java).killBackgroundProcesses(pkg)
            killed = true
        }
        SystemClock.sleep(500)
        return mapOf("stopped_with" to how, "home_error" to homeErr, "killed_background" to killed,
            "foreground" to foreground()["package"])
    }

    override fun foreground(): Map<String, Any?> {
        val screenOn = c.getSystemService(PowerManager::class.java).isInteractive
        if (!usageAccess()) return mapOf("package" to null, "screen_on" to screenOn,
            "error" to "no usage access (appops set com.doe.tvhelper GET_USAGE_STATS allow)")
        val usm = c.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val ev = usm.queryEvents(now - 7L * 24 * 3600 * 1000, now + 1000)
        val e = UsageEvents.Event()
        var pkg: String? = null; var cls: String? = null; var at = 0L
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) { pkg = e.packageName; cls = e.className; at = e.timeStamp }
        }
        return mapOf("package" to pkg, "activity" to cls, "since_ms" to (if (at > 0) now - at else null), "screen_on" to screenOn)
    }

    private fun controllers(): List<MediaController> = try {
        c.getSystemService(MediaSessionManager::class.java)
            .getActiveSessions(ComponentName(c, MediaListener::class.java))
    } catch (e: SecurityException) {
        emptyList()
    }

    override fun media(): List<Map<String, Any?>> = controllers().map { mc ->
        val ps = mc.playbackState
        val md = mc.metadata
        var pos = ps?.position
        if (ps != null && ps.state == PlaybackState.STATE_PLAYING && ps.lastPositionUpdateTime > 0)
            pos = ps.position + ((SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong()
        mapOf("package" to mc.packageName, "state" to stateName(ps?.state), "position_ms" to pos,
            "duration_ms" to md?.getLong(MediaMetadata.METADATA_KEY_DURATION),
            "title" to md?.getString(MediaMetadata.METADATA_KEY_TITLE),
            "subtitle" to (md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: md?.getString(MediaMetadata.METADATA_KEY_ARTIST)))
    }

    override fun mediaControl(pkg: String, action: String, posMs: Long?): String? {
        val mc = controllers().firstOrNull { it.packageName == pkg }
            ?: return if (listenerEnabled()) "no media session for $pkg" else "notification listener not enabled"
        val t = mc.transportControls
        when (action) { "play" -> t.play(); "pause" -> t.pause(); "stop" -> t.stop(); "seek" -> t.seekTo(posMs!!) }
        return null
    }

    private fun stateName(s: Int?) = when (s) {
        null -> null
        PlaybackState.STATE_PLAYING -> "playing"; PlaybackState.STATE_PAUSED -> "paused"
        PlaybackState.STATE_BUFFERING -> "buffering"; PlaybackState.STATE_STOPPED -> "stopped"
        PlaybackState.STATE_NONE -> "none"; PlaybackState.STATE_ERROR -> "error"
        PlaybackState.STATE_CONNECTING -> "connecting"
        else -> "state_$s"
    }

    override fun getSetting(ns: String, name: String): String? = when (ns) {
        "global" -> Settings.Global.getString(c.contentResolver, name)
        "secure" -> Settings.Secure.getString(c.contentResolver, name)
        else -> Settings.System.getString(c.contentResolver, name)
    }

    override fun putSetting(ns: String, name: String, value: String?): String? = try {
        val ok = when (ns) {
            "global" -> Settings.Global.putString(c.contentResolver, name, value)
            "secure" -> Settings.Secure.putString(c.contentResolver, name, value)
            else -> Settings.System.putString(c.contentResolver, name, value)
        }
        if (ok) null else "put failed"
    } catch (e: SecurityException) {
        "no WRITE_SECURE_SETTINGS (pm grant com.doe.tvhelper android.permission.WRITE_SECURE_SETTINGS)"
    }

    private fun usageAccess(): Boolean {
        val ao = c.getSystemService(AppOpsManager::class.java)
        return ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    private fun listenerEnabled(): Boolean =
        (Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: "").contains(c.packageName)

    override fun status(): Map<String, Any?> = mapOf(
        "overlay" to Settings.canDrawOverlays(c),     // lets it start activities from the background
        "write_secure_settings" to (c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") ==
            PackageManager.PERMISSION_GRANTED),
        "usage_access" to usageAccess(),
        "media_listener" to listenerEnabled(),
        "battery_exempt" to c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName),
        "wakelock" to prefs(c).getBoolean("wakelock", false),
        "started_at" to prefs(c).getLong("started_at", 0),
        "uptime_s" to SystemClock.elapsedRealtime() / 1000,
        "android" to Build.VERSION.RELEASE,
    )
}
