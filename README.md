# Gen5W Web Browser

A full-screen web browser for Hyundai, Kia and Genesis cars with a Gen5W head unit, as a NEMESIS package. On the car it's called **Web Browser**.

> [!CAUTION]
> $\color{red}{\textsf{\textbf{Does not work while driving.}}}$ When the car's driving restriction is on, the page is covered and video and sound stop.

> [!NOTE]
> **Not optimized for video.** Video plays, but the browser is made for ordinary web pages. For watching video, an app made for it will do better.

![Gen5W Web Browser on the car's screen](docs/screenshot.png)

- **Its own web engine:** GeckoView, the engine of Firefox for Android, so current sites, Google Search and YouTube work. The head unit's built-in engine (Chromium 30, from 2013) can't run them.
- **Full screen:** only the browser's own bar at the top, no car status bar. Full-screen video fills the whole screen.
- **Sound through the car's speakers,** with the volume knob.
- **Its own keyboard,** a **touch mouse**, **favorites** you can edit, and a **Home** page you choose.
- **Covered while driving:** when the car's driving restriction is on, the page is covered and video and sound stop.
- **Day and night:** the browser follows the car's day and night colours, and so do sites that have a dark look.

By DeFlight, LLC.

[![Donate with PayPal](https://img.shields.io/badge/Donate-PayPal-0070BA?logo=paypal&logoColor=white)](https://paypal.me/deflight) [![Sponsor on GitHub](https://img.shields.io/badge/Sponsor-GitHub-EA4AAA?logo=githubsponsors&logoColor=white)](https://github.com/sponsors/DeFlight)

> [!WARNING]
> **Not for banking or anything sensitive.** The newest web engine that runs on the head unit's Android 4.4 is GeckoView 118 (Firefox 118, October 2023). It no longer gets security updates. Browse ordinary sites; don't use it for banking, payments or important accounts.

## Contents

- [Using it](#using-it)
- [Good to know](#good-to-know)
- [Requirements](#requirements) · [Compatibility](#compatibility) · [Install](#install)
- [How it works](#how-it-works) · [Building](#building)
- [Support](#support)

## Using it

Open it with **Launch** on Gen5W Web Browser in NEMESIS Manager, or its **Web Browser** card on the ccNC home screen if you use ccNC.

**The bar**, left to right:

| Button | Does |
|---|---|
| ‹ › | Back and forward |
| ↻ | Reload |
| ⌂ | Your Home page (google.com until you set one) |
| Address | Tap to type a web address or a search (Google). ↵ opens it |
| ☆ | Add the page to your favorites, or remove it (gold when it's a favorite) |
| ≡ | Your favorites |
| Keyboard | The browser's keyboard |
| Pointer | The touch mouse |
| ✕ | Close |

- **Keyboard:** opens by itself when you tap the address bar or a text box on a page; the car's own keyboard stays away. **123** for numbers and symbols, ⇧ for one capital, ↵ to go, and the key at the bottom right to hide it.
- **Touch mouse:** a pointer for small links. Drag to move it, tap to click, drag with two fingers to scroll.
- **Favorites (≡):** tap one to open it, the pencil to change its name or web address, ✕ to remove it. **Set as Home** makes the page you're on the Home page.
- **Full-screen video:** use the video's own full-screen button. The bar goes away and the video keeps its shape: 16:9 video has bars at the sides, because the screen is wider (1920 × 720).
- **Downloads:** saved to the **Download** folder of a USB drive plugged into the car. Without a USB drive there are no downloads.

## Good to know

- **Internet:** Wi-Fi, or your phone's hotspot over Bluetooth or USB. To join a Wi-Fi network (your phone's hotspot or another), use the **WiFi** tile on the NEMESIS home screen or the **WiFi** button in NEMESIS Manager (on head units with a Wi-Fi module). The browser **never uses the car's built-in mobile data** (the modem behind the car's connected services), the same as NEMESIS Manager by default: while that's the only connection, the page is covered with "No Wi-Fi or phone connection", and it comes back by itself once Wi-Fi or the phone is connected. NEMESIS Manager's "Use built-in modem" setting doesn't change this.
- **While driving:** the browser follows the car's own driving restriction, the one that blocks the car's video player while you drive. The car decides when it's on; on some cars a dealer or region setting turns it off.
- **Sound:** when a page plays sound, the browser takes over the car's media source, like switching to Bluetooth or radio. Closing the browser gives the previous source back. If another source takes over (radio, CarPlay, a call), the page's video pauses. After a restart the car may try to go back to the source the browser used; pick any source and it's back to normal.
- **Your data stays through updates:** favorites, the Home page and sign-ins (cookies, site data) are kept in `/data/nemesis/webbrowser` on the head unit, which NEMESIS updates don't touch. Uninstalling leaves them there; delete that folder to clear them.
- **Size:** the web engine makes the package about 66 MB.
- **The log** is `/data/nemesis/logs/deflight.browser/browser.log` on the head unit. It records what the app does (starting, audio, the driving cover), not the pages you visit.

## Requirements

- A Hyundai, Kia or Genesis with a **Gen5W** navigation head unit (32-bit ARM, Android 4.4).
- **NEMESIS 1.17 or newer.** After a car firmware update, NEMESIS has to be installed again.
- **Wi-Fi, or a phone hotspot over Bluetooth or USB,** on the head unit. The car's built-in mobile data isn't used (see [Good to know](#good-to-know)).
- **[Wireless CarPlay and Improved Android Auto](https://github.com/xwtk/projection.carplay-aa)** (NEMESIS package `projection.carplay-aa`). NEMESIS won't install the browser without it.

## Compatibility

**Tested:**

| Car | Firmware |
|---|---|
| 2025 Hyundai Ioniq 6 Limited (US) | CEEV.USA.0000.V015.012.260507 |

**Should work on** other Gen5W cars, but that's unconfirmed.

Tried it on another car, or something doesn't work? Please [report a bug](../../issues/new?template=bug-report.yml) or [say it works on your car](../../issues/new?template=works-on-my-car.yml).

## Install

Download the files from [Releases](../../releases).

| File | For |
|---|---|
| `gen5w-web-browser-v<version>-usb.zip` | installing from NEMESIS with a USB drive |
| `gen5w-web-browser-v<version>-nemesis-package.zip` | the NEMESIS package itself, for the Package Store or `nemesis install`. Not for unzipping onto a drive |

1. Unzip `gen5w-web-browser-v<version>-usb.zip` onto the top level of a FAT32 or exFAT USB drive, so the drive has `NEMESIS.data` and the `packages` folder at its top level. Keep only one NEMESIS package on the drive.
2. Once Android is up, plug the drive into the car and confirm the install of "Gen5W Web Browser".
3. Open it with **Launch** in NEMESIS Manager (or from the ccNC home screen if you use ccNC).

Updates install the same way; your favorites, Home page and sign-ins stay. To remove it, uninstall Gen5W Web Browser in NEMESIS Manager.

## How it works

- **Web engine:** Mozilla GeckoView 118 (32-bit ARM), the last GeckoView that runs on Android 4.4; from 119 it needs Android 5. GeckoView skips its settings file on Android 4.4, so the browser passes its two engine settings the way GeckoView passes its own: partial redraw off (`gfx.webrender.max-partial-present-rects` 0), because the head unit's Mali graphics driver fails it on every frame (`eglSetDamageRegion` 0x3008), which made the page flicker and draw only in part.
- **Full screen:** the activity is full screen from the start (`Theme.Holo.NoActionBar.Fullscreen`), as ccNC's apps are; the car's status bar then stays away. A window drawn over the status bar doesn't work: the car keeps every touch in that strip.
- **Keyboard:** the browser's keys go into the address bar, or into the page through the engine's own text input (`SessionTextInput`); the engine's requests to show a keyboard open the browser's keyboard instead of the car's.
- **Sound:** the head unit only plays app audio from the current source. The browser takes audio focus with the Music Streaming mode (130), unmutes the car's media output (`MicomAudioManager.setMute(3)`) and lets its audio sessions through (`track_exclusive=50`), as [cabinwright](https://github.com/cabinwright/menu/blob/main/docs/audio.md) found on a Gen5W EV6. Abandoning focus gives the previous source back.
- **Driving:** `com.hkmc.regulation.RegulationActivityManager.getStatus()`, with the car's `ACTION_ENTER_REGULATION` / `ACTION_EXIT_REGULATION` broadcasts, checked every 2 s too.
- **Not the car's modem:** the modem is the active connection when Android reports it as mobile data or its interface is `rmnet`. Android 4.4 can't tie one app to one network, so meanwhile every request of the engine goes to a proxy that isn't there (`127.0.0.1:9`; host names are left to the proxy, so nothing is looked up), WebRTC is off, and the page is covered and paused. DNS prefetch, the predictor, the connectivity and captive-portal checks and DNS over HTTPS are always off.
- **Day and night:** the car's day or night mode (`uiMode`), for the browser and as the pages' preferred colour scheme.
- **Video shape:** a small add-on built into the app (`app/assets/fit`) with one style rule, `video { object-fit: contain }`.
- **Data:** the package's `postinstall` script (`pkg/scripts/setup.sh`, runs as root) makes `/data/nemesis/webbrowser` and `/data/nemesis/logs/deflight.browser` and gives them to the app. So the app can reach them, it adds the "search" (pass-through) permission for others on `/data/nemesis` and `/data/nemesis/logs`, nothing else: other apps still can't list or read those folders. The engine's profile is `/data/nemesis/webbrowser/engine`, favorites and the Home page `/data/nemesis/webbrowser/browser.properties`.

Files, in `gen5w-web-browser/`: `app/java/com/deflight/browser/Browser.java` (the browser), `App.java` (where the engine keeps its files), `Store.java` (favorites and Home), `app/assets/fit/` (the video add-on), `pkg/` (the NEMESIS package and its setup script).

## Building

`gen5w-web-browser/build.sh` makes both zips and `SHA256SUMS` in `out/`. It needs JDK 17, Gradle 8, an Android SDK with platform 34 and build-tools 34.0.0, and the app's signing keystore; the variables are listed at the top of the script. Gradle fetches GeckoView from Mozilla's Maven repository. Keys never go in this repository.

## Support

Gen5W Web Browser is free. If it's useful to you, you can leave a tip to support DeFlight's work on it and future mods: **[PayPal](https://paypal.me/deflight)** (one-time, no account needed) or **[GitHub Sponsors](https://github.com/sponsors/DeFlight)** (one-time or monthly, with a GitHub account). Tips are optional and don't unlock anything.

[![Donate with PayPal](https://img.shields.io/badge/Donate-PayPal-0070BA?logo=paypal&logoColor=white)](https://paypal.me/deflight) [![Sponsor on GitHub](https://img.shields.io/badge/Sponsor-GitHub-EA4AAA?logo=githubsponsors&logoColor=white)](https://github.com/sponsors/DeFlight)

## Credits

- [Mozilla GeckoView](https://mozilla.github.io/geckoview/), the web engine.
- [xwtk/hmg_nemesis](https://github.com/xwtk/hmg_nemesis), NEMESIS, which installs and runs it.
- [cabinwright/menu](https://github.com/cabinwright/menu), whose notes on the Gen5W audio path showed how an app's sound reaches the car's speakers.
- [JacobPantuso/ccnc-gen5w](https://github.com/JacobPantuso/ccnc-gen5w), whose apps showed how a screen stays clear of the car's status bar.

Gen5W Web Browser contains no code from them. Third-party libraries in the package and their licenses: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

## Disclaimer

Not affiliated with or endorsed by Hyundai, Kia, Genesis or Mozilla. Modifying your car's head unit is at your own risk. Don't use the browser while driving.

## License

MIT, see [LICENSE](LICENSE). The bundled libraries keep their own licenses ([THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)).
