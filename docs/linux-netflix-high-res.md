# High-res Netflix on a Linux mini PC: every route (2026-11-27)

Todo hjn1, from chat 7p7h. The question: would an Intel N150 mini PC (e.g. Beelink EQ14) on a second HDMI input
of the 77 (LG C2) be able to run Netflix at 1080p/4K, ideally with HDR and 5.1, while running Linux? The
plan is for it to be the Plex player (Kodi or Plex HTPC, SSH-controlled, decoding DTS itself).
Research only: nothing was bought or changed. Sources were checked 2026-11-27; source dates are given where
the page had one.

## Bottom line

- **Linux can get 1080p, but not 4K and not HDR.** On 1080p Alex was right. Netflix's own browser table
  lists Chrome, Firefox, Edge and Opera on Linux as "up to Full HD (1080p)". In practice a stock browser
  plays at **720p**. Getting 1080p takes an extension or patches.
- **Best Linux route: Chrome + the "New Netflix 1080p" extension (jangxx fork).** It gives 1080p SDR,
  possibly 5.1, and is updated as of April 2026. It patches Netflix's player JavaScript, so any Netflix
  update can break it.
- **Second best: Kodi's Netflix add-on.** In November 2026 it reaches 1080p on x86 Linux only with
  hand-applied patches that aren't in a release yet. It's been breaking every month or two.
- **Nothing on Linux reaches 4K or HDR.** That needs hardware DRM (Widevine L1 or PlayReady SL3000) plus
  HDCP 2.2. Intel's hardware Widevine L1 ships only on certified Chromebooks and Android, never desktop
  Linux. No Android-on-Linux route (Waydroid, BlissOS, an Android TV VM) gets past L3. L3 in the Android
  app is about 540p, worse than the browser.
- **Is it worth it? No, not for Netflix.** The 77 already has two ways to get 4K Dolby Vision Netflix with
  Dolby audio and a real remote, at no cost: the Chromecast with Google TV and the LG C2's own webOS Netflix
  app. Since c5jg (2026-11-27), the Chromecast also plays native Plex through HA. A Linux box would give a
  77" 4K OLED a fragile 1080p SDR picture. **Recommendation:** buy the mini PC only for what it's actually
  good at (Plex/Kodi, decoding DTS itself, SSH control). Keep Netflix on the Chromecast or the TV's app.
  If you want a fallback anyway, install the extension in Chrome on the box. It costs nothing.
- **5.1 makes little difference today.** The 77's audio path is LG decodes, then PCM stereo, then the WiiM
  (NOTES.md, "DTS on the 77, take two"). Surround only matters if the speakers change.
- **Windows on the mini PC** is the only PC route to 4K and HDR10 (Edge or the Netflix app, PlayReady,
  HEVC extension, HDCP 2.2). There's no verified N100/N150 report of 4K HDR Netflix, and a 2023 Beelink
  N100 thread had Edge failing HDCP 2.2. It would still be worse than the Chromecast: HDR10 rather than
  Dolby Vision, and a desktop UI instead of a remote. Kodi does run on Windows and Windows has OpenSSH, so it
  isn't a dead end. It just buys nothing the 77 doesn't already have.
- **Windows in a VM on the Linux host: don't.** N150 SR-IOV needs the out-of-tree `i915-sriov-dkms` and a
  Windows guest often hits Code 43. A virtual function has no display output, so HDCP has to come from the
  host. No one reports PlayReady or 4K working in a VM.

## Every route

| Route | Max real res | HDR | 5.1 / Atmos | Fragility | Couch remote |
|---|---|---|---|---|---|
| Chrome / Firefox / Edge on Linux, stock | **720p** (Netflix says 1080p) | no | stereo | low | poor (browser), OK with a kiosk launcher + air mouse |
| Chrome + "New Netflix 1080p" extension | **1080p** | no | 5.1 claimed, not confirmed on Linux; no Atmos | medium-high | same as above |
| Firefox + "Netflix 1080p UA" / Netflux | 1080p claimed | no | Netflux has a 5.1 option; unconfirmed | medium | same |
| Edge for Linux | 1080p on paper; Widevine was "not available on Linux" (MS Q&A 2025-03-31), and there's no PlayReady | no | no evidence | high | poor |
| Kodi + CastagnaIT plugin.video.netflix | **1080p with manual patches** (one user saw 576p before patching) | no (Android L1 only) | DD+ listed (Premium plan); unconfirmed on x86 | **very high** | good (Kodi UI, CEC, Kore) |
| Waydroid | SD (L3); the app may not even run | no | no | high | poor-OK |
| Android-x86 / BlissOS / PrimeOS | ~480-540p (L3) | no | no | high | OK |
| Android TV / Google TV in a VM (x86 builds, Cuttlefish) | SD (L3) | no | no | high | good UI, bad picture |
| ChromeOS Flex | unverified; likely like Linux Chrome (L3, 720p, maybe 1080p). No Android apps | no | stereo | low | poor-OK |
| Real ChromeOS (certified 11th/12th-gen Intel Chromebook/Chromebox) | 4K (Widevine L1 + HDCP 2.2) | yes on supported models | n/a | low | poor-OK |
| SteamOS / Steam Deck (Chrome flatpak) | 720p | no | no | medium | good in Gaming Mode |
| Wine / Proton + the Netflix Windows app or Edge | doesn't work: no PlayReady under Wine, and no report of success | no | no | n/a | n/a |
| Windows VM on the Linux host (SR-IOV VF or GVT-d) | unverified; likely ≤1080p (no protected path/HDCP) | unlikely | maybe | **very high** | poor |
| Intel Widevine L1 on desktop Linux | **doesn't exist** (ChromeOS and Android only) | — | — | — | — |
| Windows 11 bare metal / dual boot on the N150 | 4K on paper; unverified on N150 | HDR10 | 5.1 + Atmos (Edge or app) | medium | poor without an air mouse/Flirc |
| **For comparison: Chromecast with Google TV / LG C2 webOS app** | **4K** | **Dolby Vision** | **DD+ / Atmos** | **low** | **native remote** |

## Details and sources

### Netflix's own requirements
- [Supported browsers](https://help.netflix.com/en/node/30081) (undated; fetched 2026-11-27): Linux Chrome 117+,
  Firefox 129+, Edge 118+, Opera 92+ are all "Up to Full HD (1080p)". The page also says "we can't guarantee
  Netflix will work on devices with a Linux OS". Windows Chrome/Edge are 2160p. Mac Edge is 720p.
  ChromeOS Chrome is 4K on Chromebooks that meet the UHD requirements.
- [Netflix on Windows](https://help.netflix.com/node/23931): 4K needs a Premium plan, Windows 11, Edge/Chrome/the
  Netflix app, a 7th-gen+ Intel Core (the N150 is Alder Lake-N/Twin Lake, branded "Intel Processor" rather
  than "Core"; probably fine, not guaranteed), the HEVC Video Extension, and HDCP 2.2 to a 4K60 display.
  Atmos works only in Edge and the app. Engadget (2026-08-22) reports Chrome on Windows now also gets 4K.
- [4K requirements](https://help.netflix.com/en/node/13444): HDCP 2.2, Premium plan, a Premium High Speed HDMI cable.
- Netflix's Windows app has been an Edge/WebView wrapper since mid-2024 (downloads were removed), per
  [Windows Latest, 2024-07-25](https://www.windowslatest.com/2024/07/25/windows-11s-netflix-loses-downloads-downgraded-to-microsoft-edge-based-web-app/).

### Linux browsers (Widevine L3)
- Stock browsers get 720p despite the 1080p row in Netflix's table. The client has to ask for 1080p, and
  Netflix's player doesn't for Linux. Sources:
  [WebCompat #185280, Oct 2025](https://webcompat.com/issues/185280) (Firefox 144 on Mint 22.2 capped at 720p; Opera
  on Linux got 1080p); [Mozilla support thread](https://support.mozilla.org/en-US/questions/1543349) (the stats
  overlay showed 1280x720; Chromium and Edge also affected); [D. Buchanan, 2023-03-09](https://www.da.vidbuchanan.co.uk/blog/netflix-on-asahi.html).
- **New Netflix 1080p** ([Chrome Web Store](https://chromewebstore.google.com/detail/new-netflix-1080p/mdlbikciddolbenfkgggdegphnhmnfcg),
  v1.34.0, updated 2026-04-07, ~30K users, 4.4★; [GitHub jangxx/netflix-1080p](https://github.com/jangxx/netflix-1080p)).
  It forces 1080p and max bitrate, "unlocks 5.1 audio where available", and brings back Ctrl+Shift+Alt+D (stats) and
  Ctrl+Shift+Alt+B (stream picker). Some 2026 reviews report stutter on Linux. The original truedread repo is
  dead, and an older "Netflix 1080p" listing was delisted 2026-09-01.
- Firefox: [Netflix 1080p UA](https://addons.mozilla.org/en-US/firefox/addon/netflix-1080p-ua/) (spoofs the user agent,
  updated Mar 2026) and [Netflux](https://addons.mozilla.org/en-US/firefox/addon/netflux/) (a 2.0/5.1 option; warns
  that you get ~960x540 without the HD stream).
- Edge for Linux: Widevine is greyed out
  ([MS Q&A, 2025-03-31](https://learn.microsoft.com/en-us/answers/questions/2241881/widevine-drm-disabled-for-linux-environments),
  workaround flag `--enable-features=msWidevinePlatform`). PlayReady is Windows-only, so Edge on Linux has
  nothing over Chrome.
- No Linux browser route gives HDR or Atmos.

### Kodi Netflix add-on (CastagnaIT/plugin.video.netflix)
- The [README](https://github.com/CastagnaIT/plugin.video.netflix) lists Linux/LibreELEC at 1080p (software decode,
  "not guaranteed") and 4K "No" (L3). HDR10/Dolby Vision are "only on capable Android devices". The README
  also says development is suspended because of Netflix website changes and "everything could break at any time".
- Latest release v1.23.5 (Aug 2026) fixes ESN login. Email/password login was removed in v1.23.3, so login is
  by auth key only: run `NFAuthenticationKey.py` on a PC with Chrome, then give Kodi the key file, PIN and
  password. Expect to redo this whenever Netflix breaks sessions.
- 56 open issues, newest 2026-11-27. Netflix playback broke widely on 2026-03-26 (#1785, "Decrypt Sample returns
  failure"). The auth-key endpoint returned 404 (#1806, 2026-09-30). A working x86_64 Ubuntu 26.04 / Kodi 21.3
  setup ([#1627](https://github.com/CastagnaIT/plugin.video.netflix/issues/1627), 2026-11-22) needed all of these:
  a current Chrome user agent in place of the hard-coded `Chrome/108` (Netflix answers 108 with MSL
  `DEVICE_EOL_FINAL`), Widevine CDM ≥ 4.10.3112, inputstream.adaptive ≥ 21.5.17, and the KeyError and
  `profile_hub` fixes from #1806. With those, 1080p worked. Before them, the same user got 576p.
- This is the friendliest route for a couch remote, but it's the most fragile.

### Android on Linux, ChromeOS, SteamOS, Wine
- Waydroid: L3 only ([issue #1408](https://www.github.com/waydroid/waydroid/issues/1408); r/waydroid, Mar 2025).
  The Netflix app is reported to have stopped working ([UBports forum](https://forums.ubports.com/post/86605)).
- Android-x86/BlissOS/PrimeOS have no TEE, so L3 only, and the Netflix app on L3 is ~480-540p. There's
  no user-reachable L1 on x86 Android. Netflix also requires its own device certification on top of L1.
- Android TV x86 builds / Cuttlefish / emulators report L3
  ([waydroid-androidtv-builds](https://github.com/supechicken/waydroid-androidtv-builds)).
- ChromeOS: Intel and Google's hardware Widevine L1 is only on certified 11th/12th-gen Core Chromebooks
  ([Intel](https://www.intel.com/content/www/us/en/developer/articles/news/bring-premium-protected-content-to-chrome-os.html);
  [starryhope, 2026-07-19](https://www.starryhope.com/chromebooks/netflix-chromebook-streaming-caps/)). No source
  says Flex gets L1. On an uncertified N150 it would presumably be L3, the same as Linux Chrome. That's an
  inference and wasn't tested. Flex also has no Android apps.
- SteamOS / Steam Deck: Chrome flatpak, L3, 720p ([TVDeck](https://github.com/sparatan117/TVDeck); 2025 Reddit
  reports). It works well with a couch remote in Gaming Mode.
- Wine/Proton: no PlayReady, and there are no reports of the Netflix app or Edge playing protected content.
  Chrome under Wine would still be L3.

### Windows on the N150, bare metal or in a VM
- Bare metal: 4K/HDR10/Atmos on paper. There's no verified N100/N150 Netflix-4K report, only an unsourced SEO
  article, and a [2023 MS Tech Community thread](https://techcommunity.microsoft.com/t5/discussions/intel-n100-processor-computers-do-not-support-hdcp-2-2-and-av1/m-p/3897312)
  where a Beelink N100's Edge didn't use the iGPU for HDCP 2.2 (Chrome worked). If this route is ever chosen,
  buy where returns are easy and test with the Ctrl+Shift+Alt+D overlay in the return window.
- VM: N150 SR-IOV needs [strongtz/i915-sriov-dkms](https://github.com/strongtz/i915-sriov-dkms) (out of tree,
  `i915.enable_guc=3`, on both host and guest). Proxmox threads from 2025
  ([N150 iGPU passthrough](https://forum.proxmox.com/threads/n150-igpu-passthrough.163704/)) show Windows guests
  hitting Code 43 and DMC firmware errors, and "no real HDMI output". A VF has no connector, so HDCP and the
  protected path can't reach the TV. Full GVT-d passthrough takes the only GPU away from the host. There are
  no reports of PlayReady or 4K Netflix working in a VM.
- Intel Widevine L1 on desktop Linux: none. [Mozilla bug 1700815](https://bugzilla.mozilla.org/show_bug.cgi?id=1700815)
  (libva protected content) is only a discussion, and LibreELEC says Linux has no framework for it.

## What wasn't verified
- No first-hand 2025-26 report of the jangxx extension's 5.1 actually reaching HDMI on Linux.
- ChromeOS Flex's Widevine level and resolution on Netflix.
- N150 Windows 11 4K HDR Netflix, end to end.
- Testing any of these would mean buying the mini PC, or a test on this desktop (Chrome + extension +
  Ctrl+Shift+Alt+D). That would confirm the 1080p claim, but it can't change the conclusion, because the
  77's Chromecast and webOS app already beat it.
