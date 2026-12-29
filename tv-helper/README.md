# TV Helper (`com.doe.tvhelper`)

A small always-on Android TV app for the Chromecasts with Google TV. It gives plex-play a LAN HTTP API into
the TV that needs no adb after a one-time setup (todo c5jg, 2026-11-27).

**Status: installed on the 77 (2026-12-01, todo qpg6; see ../NOTES.md "77 Chromecast: adb + TV Helper installed"). Not on the 55. Optional.** Playback
in the native Plex app turned out to work without it: an HA Android TV Remote app link
(`remote.turn_on activity=plex://watch/video?...`) plays on the real 77 (see `../NOTES.md`, "Native Plex
without adb"). The helper is still the only adb-free way to do two things: write a secure setting (the
Chromecast DTS formats, todo qdaa) and read every app's media session (YouTube etc.). Install it if one of
those is ever needed. Installing takes adb once, over USB or the network.

## What it does
- Starts on `BOOT_COMPLETED` as a foreground service and listens on **port 8765**.
- Answers LAN clients only (RFC 1918, loopback, link-local, ULA). Everything except `/health` needs the
  token, sent as `Authorization: Bearer`, `X-Token` or `?token=`. With no token set, everything but `/health` is locked.
- 1.1: holds a `NetworkRequest` for Wi-Fi so Wi-Fi stays connected next to Ethernet (never the default route), and
  sets `adb_wifi_enabled=1` (plus `adb_enabled`) when Wi-Fi is up: at most 3 tries, 20 s apart, per Wi-Fi-available
  event. This brings Wireless debugging back after every reboot; the desktop finds its port by mDNS. `/health` shows
  `wifi_held`, `wifi_up`, `adb_wifi_enabled`, `adb_wifi_last`. Needs only normal permissions (nothing new to grant).
- **1.3 (todo 3m6x, 2026-12-13): no Wi-Fi hold at boot.** `POST /wifi-adb?on=1` holds it on demand (Wireless debugging
  turns on as above), `on=0` releases it, and it auto-releases after 5 min. `tools/tv77-audio` uses it only to reopen adb
  after a reboot. The 1.1 boot behaviour above no longer happens.
- The token lives on the desktop in `~/.config/tv-helper/token` (chmod 600, never printed). It reaches the TV
  through a broadcast to `ConfigReceiver`, which is protected by the DUMP permission, so only the adb shell can send it.

| Endpoint | Method | What it does |
|---|---|---|
| `/health` | GET | `ok`, version, `token_set`, overlay/permission status (no token needed) |
| `/play?uri=&pkg=&start_playback=` | POST | ACTION_VIEW deep link (default pkg Plex) |
| `/launch?pkg=` | POST | Launches an app (leanback launcher intent) |
| `/stop?pkg=&force=` | POST | Stops an app, returns the new foreground app |
| `/home`, `/key?key=MEDIA_PLAY_PAUSE` | POST | Home, key events |
| `/foreground` | GET | Foreground package (usage stats), screen on |
| `/media` | GET | Every app's MediaSession: package, state, position |
| `/bt` | GET | 1.2: awake, playing, bonded Bluetooth devices with A2DP-connected flag (in-process, no dumpsys; needs BLUETOOTH_CONNECT, granted by `pm grant`). Used by `tools/tv77-headphones` (todo dgfe) |
| `/media/control?action=play\|pause\|stop\|seek&pos_ms=` | POST | Controls a media session (Plex 2026.23 ignores seek) |
| `/setting?ns=global&name=` | GET / POST `value=` | Reads any setting. Writes only `WRITABLE_SETTINGS` (`encoded_surround_output`, `..._enabled_formats`, `adb_wifi_enabled`); no `value` restores the default |

Code: `app/src/main/java/com/doe/tvhelper/Core.kt` (HTTP parsing, router, LAN check, no Android
imports, unit tested) and `TvHelper.kt` (service, boot receiver, media listener, `AndroidDevice`).

## Build and test
```bash
./gradlew testDebugUnitTest assembleRelease    # 19 unit tests (CoreTest.kt); APK in app/build/outputs/apk/release/
```
Uses the chargedebug Android toolchain (SDK path in `local.properties`, not committed). Verified on an
Android TV 14 emulator (AVD `c5jg_TV34`): it comes back by itself after a reboot, `/play` with the new
Plex link plays, plex-play's native backend works through it, and its busy check sees the media session.

## Install on a TV (once, over adb)
```bash
adb connect 192.168.0.210:5555    # needs Wireless debugging (Wi-Fi) or USB, authorized on the TV
./setup-tv 192.168.0.210:5555     # installs, grants, sets the token, checks /health
```
`setup-tv` grants: appops `SYSTEM_ALERT_WINDOW` (background activity starts) and `GET_USAGE_STATS`,
`WRITE_SECURE_SETTINGS`, notification-listener access for `.MediaListener`, and a Doze whitelist entry.
On the real 77 (Android TV 14) both appops reset to `default` on every reboot; the rest survives.
`../tools/adb-77-revive` (timer, every 5 min) re-grants them whenever `/health` shows `usage_access` or
`overlay` false.
Then reboot the TV and check that `curl http://<ip>:8765/health` answers. plex-play uses the helper
automatically once `/health` shows the token set.

