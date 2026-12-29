# Google TV debloat over adb (CleanYourTV, careful version), 2026-12-04

Todo 0103 (Alex sent the Hacker News thread on https://cleanyour.tv with "Do it, be careful").
Follows docs/google-tv-optimization.md (todo 6c7s).

## What it does

`tools/gtv-debloat apply [ip]` disables 12 packages listed in `tools/gtv-debloat.list` with
`pm disable-user --user 0`. Nothing is uninstalled. The list is CleanYourTV's **keep-cast** list for this
exact device and build (Chromecast with Google TV 4K "sabrina", Google TV 14, UTTC.250917.004, same as the 77):

- **Telemetry, feedback and ads:** feedback, feedbackconsent, remotecontrol.logging, netoscope,
  federatedcompute, ondevicepersonalization, adservices.api, ext.adservices.api.
- **Unused preloads:** Play Games, Google TV/Play Movies (`com.google.android.videos`; re-enable it to watch
  something bought on Google Play), Print Spooler, TalkBack.

`tools/gtv-debloat status [ip]` shows each package's state and the health checks.
`tools/gtv-debloat restore [ip]` re-enables exactly what the tool disabled (logged in
`~/.local/state/gtv-debloat/<ip>.disabled`).

## The careful parts

- **Not while anyone is watching.** Apply refuses if a media session is PLAYING or the stick is awake (TV on).
  On 2026-12-04 at 20:05 Netflix was playing on the 77, so it is scheduled for the night instead.
- **Small batches.** 4 packages, a 20 s pause, then an adb and uptime check. CleanYourTV saw a 21-package batch
  reboot this stick and lose most of the disables.
- **Build check.** It refuses on a firmware other than the tested one unless given `--any-build`.
- **Health check after.** Cast port 8008, the Cast receiver, the Android TV Remote service (Home Assistant's
  remote) and Projectivy must still be running.

## What it deliberately doesn't do

- **Kill the stock Google TV home for good.** That needs `launcherx` *and* `setupwraith` disabled. On this
  build setupwraith holds the Cast receiver's device keys, so after the next reboot phones can't cast and
  plex-play's Cast fallback breaks (CleanYourTV issue #361, reproduced on this model). Instead, Projectivy's
  accessibility override handles Home. On the 77 it is enabled and bound (checked 2026-12-04).
- **Screensaver packages (dreamx, backdrop).** The screensaver is already off (adb-77-revive's `noambient`),
  and disabling them while launcherx stays Home is an untested combination.
- **Assistant/voice search, Play Store, Cast, HA remote service, TV Helper, any streaming app.**
- **Ad-blocking Private DNS (AdGuard).** It can break ad-supported streams (Hulu) and local lookups.

## Honest size of the win

Most of these packages weren't even running (only remotecontrol.logging, 9 MB). So this is mostly less
telemetry and fewer background wake-ups, not a faster stick. The ads Alex sees come from the stock home
screen, and Projectivy already covers that.

## Schedule

- **77:** transient timer `gtv-debloat-77-apply.timer` tries every 30 min, 01:00-06:30 Sat 2026-12-05, and logs to
  `~/.local/state/gtv-debloat/apply-77.log`. Once it has applied, later runs just print the health check.
  Re-check todo bdc5 is assigned to Claude at 09:00 to verify it.
- **55:** after its adb is set up (todo hk7r, 2026-12-12), same command with the 55's IP.
