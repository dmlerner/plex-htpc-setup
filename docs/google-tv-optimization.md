# Google TV dongles: debloat, launcher, and whether to replace them (2026-11-21)

Todo task 6c7s. The research sources are listed at the bottom.

## Short answer

- **Keep the two Chromecasts for now.** Use Projectivy Launcher on both, with its Home-button override turned on. That removes the "selling me services" home screen.
- **The override takes one 2-minute visit to each TV with the remote.** You only do it once.
- **Everything else can be done from here.** Home Assistant's TV remote can open a Play Store page and press Install with no one in the room. This was tested today on 55 office.
- **Don't move these TVs to a Linux PC if they're used for Netflix, Hulu or Disney+.** On Linux those services stream at 720p SDR in a browser.
- **The GPU is not what matters.** What matters is the video decode block, the DRM level and the RAM.
- **If you do replace a dongle,** the cheap pick is the onn 4K Pro (~$60, 3 GB RAM). The premium pick is the Shield TV Pro (~$300). The Google TV Streamer is now $150 and not worth it.

## What's there now (checked today)

| TV | Device | Launcher | ADB |
|---|---|---|---|
| 77 (living room, LG OLED77C2) | Chromecast with Google TV 4K ("sabrina"), 192.168.0.210 | **Projectivy installed**, but the override only half works: Home Assistant history shows the stock Google TV home (`launcherx`) on about half of the wake-ups since October. | Off. No port 5555, no wireless debugging. |
| 55 office (LG OLED55C9) | Chromecast with Google TV 4K, 192.168.0.206 | Stock Google TV home. **Projectivy is now installed** (today, via Home Assistant). The override is not on yet. | Off |

Both are paired with Home Assistant's "Android TV Remote" integration (`remote.77`, `remote.55_office`; `media_player.77` and `media_player.55_office_2` report the app in the foreground).

I didn't find the fanless Linux PC on the LAN: no SSH, Kodi or Plex port answered except on the desktop and the network gear. The comparison below treats it as a typical Intel N100/N150 fanless box.

## Which launcher

**Projectivy Launcher** (`com.spocky.projengmenu`) is the right pick, and it's the one already on 77.
- **It's free with no ads.** There's an optional ~$7 premium tier, but it only adds wallpapers and icon packs.
- **It lets you hide preinstalled apps** and add HDMI-input shortcuts.
- **There's no real competitor.** FLauncher is discontinued, and Projectivy is descended from a fork of it. Wolf Launcher and ATV Launcher have had no coverage in 2025-26.

**Google's built-in "Apps only mode" is not a substitute.** Google's own page says it still shows "sponsored content and teasers", and ads were extended into it in 2024. It also turns off Search, the Assistant and the watchlist.

## Making Projectivy take over the Home button (the one hands-on step)

Do this once per TV, with the remote:
1. Go to **Settings > System > Accessibility > Projectivy Launcher** and turn the service **on**. Android warns that it can read the screen; that's normal for this feature.
2. Open **Projectivy > Settings > General** and turn on **Override current launcher**.
3. Press Home. You should land in Projectivy.

**On 77,** both are probably already on, because Projectivy shows up often. The stock home still appears after power-on, after updates and sometimes after a reboot, because Android kills or disables the accessibility service. The fix is to toggle the accessibility service off and on.

**The only permanent fix is ADB:** `pm disable-user --user 0 com.google.android.apps.tv.launcherx`.
- **The disable survives reboots,** but getting ADB on takes a remote session too: Settings > System > About, tap the build number 7 times, then Developer options > Wireless debugging and pair.
- **On Android 14, wireless debugging turns itself off** at reboot and the port changes.
- **The re-enable command is** `pm enable com.google.android.apps.tv.launcherx`. Keep it handy, because disabling the stock home can upset Settings or the Assistant on some builds.
- **I'd only do this if the override keeps failing.**

## What can be done without you

**Works (tested on 55 office today):**
- `remote.turn_on` with `activity: market://details?id=<package>` opens that app's Play Store page. Send it once to wake the box, then again to open the page.
- `remote.send_command DPAD_CENTER` then presses the focused button (Install or Open).
- `media_player.<tv>` `app_id` confirms the result. It showed `com.android.vending`, then `com.spocky.projengmenu`.

**So any app can be installed remotely.** Hiding apps and reordering inside Projectivy could be done too, but it would be blind.

**Doesn't work:**
- **No screenshots.** The LG C9's webOS screenshot call is not available (404). So settings menus can't be navigated safely from here. That's why the accessibility toggle above is the one hands-on step.
- **`market://launch?id=` has been broken since August 2026** by a Play Store change, and Home Assistant's docs say so. Use `market://details?id=` or the package name instead.

**Watchdog idea (not built):** a Home Assistant automation that notices `app_id == com.google.android.apps.tv.launcherx` on 77 and sends HOME. Whether HOME then lands in Projectivy depends on the override being alive, so this hides the problem rather than fixing it.

## Hardware: does anything have a way better GPU, and does it matter?

For "basically watching TV" the GPU barely matters. Netflix, YouTube and Plex playback run on the fixed-function **video decode block**, not the GPU. In order, what matters is:

1. **DRM level.** Widevine L1 is needed for 4K/HDR from Netflix, Disney+, Hulu and Max.
2. **Codec support.** HEVC 10-bit for Plex files, and AV1 for newer YouTube and Netflix streams.
3. **RAM.** This decides how snappy the menus are.

The Chromecast's sluggishness is a well-documented RAM/CPU problem with the heavy Google TV home screen, not a GPU problem. A light launcher logically helps, but nobody has benchmarked it.

| Device | Chip / RAM | 4K HDR streaming (DRM) | AV1 | Dolby Vision / Atmos | Price now |
|---|---|---|---|---|---|
| Chromecast w/ Google TV 4K (current) | Amlogic S905D3G, Mali-G31 GPU, **2 GB** / 8 GB | Yes (L1) | **No** | Yes / passthrough | discontinued |
| onn 4K Pro (2026) | Amlogic S905X5M, 3 GB / 32 GB | Yes | not confirmed | Yes / Yes | ~$60 |
| Google TV Streamer (2024) | MediaTek, 4 GB / 32 GB | Yes | Yes | Yes / Yes | $150 (price hike) |
| Nvidia Shield TV Pro (2019) | Tegra X1+, 3 GB / 16 GB; strongest GPU of the Android boxes | Yes | No | Yes / best passthrough (TrueHD, DTS-HD) | ~$300; still getting updates (Jan 2026) |
| Apple TV 4K (2022) | A15, 4 GB; by far the strongest GPU | Yes | No (software only) | Yes / Yes | $199+ after the 2026 hikes; no ads, but no sideloading |
| Fanless N100/N150 mini PC, Linux | Intel UHD iGPU, 8-16 GB | **No.** Netflix, Disney+, Max and Hulu run 720p SDR in a browser (Widevine L3); Netflix is 1080p with an extension. YouTube is fine. | Yes (Quick Sync) | No DV; HDR on Linux is immature | ~$150-250 |

**What this means here:**
- **The Linux PC wins for Plex and local files.** It has full HEVC/AV1 decode, Plex HTPC or Kodi, and no ads ever.
- **It loses badly for the paid services.** Those are about half of 77's use, per Home Assistant history: Plex, Netflix, YouTube, Hulu.
- **So keep a Google TV box on any TV that watches Netflix or Hulu.**
- **If the Chromecasts start to annoy you even with Projectivy,** the $60 onn 4K Pro is the sensible upgrade: 50% more RAM, a newer chip, and the same Projectivy setup.
- **Updates are a watch item.** Google's support page briefly said in May 2026 that the 4K Chromecast no longer gets security updates, then called that an error. When it really stops getting updates, replace it with the onn.

## Decisions made (Alex can revisit)

- Installed Projectivy on 55 office to match 77, rather than trying a different launcher.
- Didn't touch 77: it was playing Netflix at the time.
- Didn't turn on Apps only mode. It isn't ad-free and it breaks the Assistant and search.
- Didn't build the launcher watchdog automation. It doesn't fix the root cause.

## Sources

- Projectivy review: https://www.androidauthority.com/projectivy-launcher-android-tv-3684205/
- Projectivy setup: https://maketecheasier.com/use-projectivy-launcher-android-tv
- Override broken by an update: https://www.androidauthority.com/google-tv-update-blocks-projectivy-override-3649445
- ADB disable of launcherx: https://www.phonandroid.com/?p=2687694
- Apps only mode: https://support.google.com/googletv/answer/10070784
- Ads in Apps only mode: https://9to5google.com/2024/10/29/google-tv-apps-only-ads-expansion/
- Wireless ADB not persisting: https://community.home-assistant.io/t/android-debug-bridge-on-chromecast-wgtv-4k-after-android-14-update/864037
- Home Assistant Android TV Remote: https://www.home-assistant.io/integrations/androidtv_remote
- Broken `market://launch` links: https://community.home-assistant.io/t/android-tv-remote-no-longer-launching-apps/1021224
- Linux DRM limits: https://www.xda-developers.com/linux-finally-working-hdr-but-still-cant-use-it-most-streaming-services/
- Chromecast slowness: https://9to5google.com/2021/07/30/chromecast-google-tv-slow-tricks/
- Chromecast updates: https://9to5google.com/2026/05/22/google-chromecast-updates-ended/
- onn 4K Pro (2026): https://www.notebookcheck.net/Onn-4K-Pro-2026-Refreshed-Google-TV-streaming-device-quietly-debuts-with-higher-pricing-and-sparse-upgrades.1274405.0.html
- Google TV Streamer price: https://engadget.com/2248329/google-tv-streamer-150-50-percent-price-hike/
- Shield update: https://9to5google.com/2026/02/25/nvidia-shield-tv-is-getting-a-new-update-following-promise-of-continued-support/
