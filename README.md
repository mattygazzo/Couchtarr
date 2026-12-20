<div align="center">

# Couchtarr

**Your home media server, in your pocket.**

A native Android app to manage **Radarr**, **Sonarr**, **Prowlarr**, **qBittorrent** and **Seerr** from a single place.

<sub>Formerly <i>Arr Control</i>. Designed and built with <a href="https://claude.com/claude-code">Claude Code</a>.</sub>

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Version](https://img.shields.io/badge/version-2.0.1-4E9BFF)
![License](https://img.shields.io/badge/license-MIT-lightgrey)
[![CodeQL](https://github.com/mattygazzo/Couchtarr/actions/workflows/codeql.yml/badge.svg)](https://github.com/mattygazzo/Couchtarr/actions/workflows/codeql.yml)
[![Claude Code](https://img.shields.io/badge/built%20with-Claude%20Code-D97757?logo=claude&logoColor=white)](https://claude.com/claude-code)

<img src="docs/screenshots/01-home.jpg" width="200" alt="Home" />&nbsp;
<img src="docs/screenshots/02-movies.jpg" width="200" alt="Movies" />&nbsp;
<img src="docs/screenshots/06-movie-detail.jpg" width="200" alt="Movie detail" />

</div>

---

## What it does

Couchtarr brings every service of your *arr stack together in one app. Instead of juggling five web interfaces in your phone's browser, you get a Home screen with the status of everything, a browsable library with posters, and live downloads.

### 🏠 Home
- Status of every service (online/offline, version, response time)
- **Live qBittorrent** panel with speeds and active torrents
- Library counts, disk space and what's coming out this week
- Opens instantly with the last known data, then refreshes in the background

### 🧭 Discover
- Follows the **Discover layout you set up in Seerr**: trending, popular and upcoming movies and series, recently added, and your custom sliders (keywords, genres, studios, networks, searches, streaming services)
- **Streaming platforms** for the region configured in Seerr: pick which ones to show and in what order
- Reorder or hide any section from the app too (✏️ on the Discover screen)
- Search for movies and series
- Request movies and series on Seerr, down to individual seasons
- **Trailers** on YouTube, also from the movie and series pages of your library

### 🎬 Movies and 📺 Series
- Your Radarr and Sonarr libraries with posters, filters (downloaded, missing, continuing…) and search
- Detailed view: file, quality, codecs, audio, languages and subtitles
- **Automatic** or **interactive** release search, for a movie, a season or a single episode

### ⬇️ Downloads
- Every qBittorrent torrent with progress, speed, seeds/peers and ETA
- Pause and resume (one or all), delete with or without files
- Toggle for **alternative speed limits**
- **Free search across all Prowlarr indexers** (from the Prowlarr tile on Home), handy when a release is published under a localized title

### 📱 Android integration
- **Download notification** with live progress (Android 16 Live Update, shown in the Now Bar)
- Notifications for completed downloads and offline services
- Home screen **widget** and **Quick Settings tile** for speed limits
- App icon **shortcuts**
- **Share to the app** links from IMDb, TMDB, YouTube or Letterboxd to jump straight to the title
- Fingerprint lock; credentials stored encrypted on the device

<div align="center">

<img src="docs/screenshots/05-discover.jpg" width="200" alt="Discover" />&nbsp;
<img src="docs/screenshots/04-series.jpg" width="200" alt="TV Series" />&nbsp;
<img src="docs/screenshots/03-downloads.jpg" width="200" alt="Downloads" />

</div>

## Installation

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/mattygazzo/Couchtarr)
[<img src="https://img.shields.io/github/v/release/mattygazzo/Couchtarr?label=Download%20APK&logo=github&style=for-the-badge" alt="Download APK" height="54">](../../releases/latest)

**Recommended: [Obtainium](https://github.com/ImranR98/Obtainium).** Tap the badge above on your phone (with Obtainium installed) and it adds Couchtarr for you; Obtainium then installs every new release automatically from this repository. You can also add it by hand: in Obtainium tap *Add App* and paste `https://github.com/mattygazzo/Couchtarr`.

Or download the APK from the latest [Release](../../releases/latest) and install it yourself (you'll need to allow installs from unknown sources; updates are then up to you).

Requirements: Android 8.0 or later, and your phone must be able to reach the services (same home network, a VPN such as Tailscale/WireGuard, or a reverse proxy).

## Setup

On first launch open **Settings** (the gear icon on Home) and enter the address and key for each service. You can also let the app detect them on your network.

| Service | Default port | Where to find the key |
|---|---|---|
| Radarr | 7878 | Settings › General › API Key |
| Sonarr | 8989 | Settings › General › API Key |
| Prowlarr | 9696 | Settings › General › API Key |
| qBittorrent | 8080 | Web UI username and password |
| Seerr | 5055 | Settings › General › API Key |

Every service is optional: sections for services you haven't set up simply stay empty.

Titles, plots and streaming platforms follow your phone's language and country.

## Building from source

You need JDK 17 and the Android SDK (compileSdk 36).

```bash
git clone https://github.com/mattygazzo/Couchtarr.git
cd Couchtarr
./gradlew assembleRelease
```

The APK ends up in `app/build/outputs/apk/release/`. Without the `keystore/` folder (not included in the repository) the build is signed with the debug key.

## Tech stack

Kotlin · Jetpack Compose · Material 3 · Navigation Compose · OkHttp · kotlinx.serialization · Coil · WorkManager · EncryptedSharedPreferences

## Important notes

- **Unofficial app.** Couchtarr is not affiliated with or endorsed by the Radarr, Sonarr, Prowlarr, qBittorrent or Seerr projects. Their names are used only to describe which services it works with.
- **No content included.** The app is only a front end for services you install and run yourself: it does not contain, search for on its own, or distribute any media. You are responsible for how you use your services and for respecting the copyright laws of your country.
- **No warranty.** The software is provided "as is", without warranty of any kind (see [LICENSE](LICENSE)). Actions such as deleting torrents and files really act on your servers: use them with care.
- **Security.** Credentials stay on your phone, encrypted with the Android Keystore, and are only sent to your own servers. Avoid exposing your services to the internet without protection: prefer a VPN into your home network.

## Security

The code is checked automatically on GitHub:

- **CodeQL** static analysis on every change and once a week ([results](https://github.com/mattygazzo/Couchtarr/security/code-scanning))
- **Dependabot** alerts for known vulnerabilities in the libraries used
- **Secret scanning** with push protection
- No analytics, ads or trackers

Some behaviors are intentional for a home-network app (plain HTTP allowed, an opt-in option to accept self-signed certificates): they are explained in [SECURITY.md](SECURITY.md), which also describes how to report a vulnerability privately.

## Credits

<img src="https://www.themoviedb.org/assets/2/v4/logos/v2/blue_short-8e7b30f73a4020692ccca9c88bafe5dcb6f8a62a4c6bc55cd9ba82bb2cd95f6c.svg" width="120" alt="TMDB" />

Movie and series data and images provided by [TMDB](https://www.themoviedb.org/) via Seerr. This product uses the TMDB API but is not endorsed or certified by TMDB.

- [Inter](https://github.com/rsms/inter) and [Space Grotesk](https://github.com/floriankarsten/space-grotesk) fonts, under the SIL Open Font License 1.1 (full texts in [`licenses/`](licenses/))
- AndroidX, Jetpack Compose, Kotlin, kotlinx, OkHttp and Coil libraries, under the Apache License 2.0
- [Material Design Icons](https://github.com/google/material-design-icons) by Google, under the Apache License 2.0

## License

Released under the [MIT](LICENSE) license: you are free to use, modify and redistribute it, as long as you keep the copyright notice.

---

<sub>Screenshots use made-up data and posters generated for the demo.</sub>
