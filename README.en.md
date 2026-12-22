<div align="center">

<img src="docs/media/banner.svg" width="100%" alt="Free Games Claimer">

### 🌐 [Open the website, with a live demo](https://rfc12.github.io/free-games-claimer-android/)

<a href="https://github.com/RFC12/free-games-claimer-android/releases/latest/download/FreeGamesClaimer-Android.apk"><img src="docs/media/download-android.svg" width="270" alt="Download for Android"></a>
<a href="https://github.com/RFC12/free-games-claimer-android/releases/latest/download/FreeGamesClaimer-Windows-Setup.exe"><img src="docs/media/download-windows.svg" width="270" alt="Download for Windows"></a>
<a href="https://github.com/RFC12/free-games-claimer-android/releases/latest/download/FreeGamesClaimer-Linux.AppImage"><img src="docs/media/download-linux.svg" width="270" alt="Download for Linux"></a>

<a href="https://github.com/RFC12/free-games-claimer-android/releases/latest/download/FreeGamesClaimer-Linux.deb">`.deb` package for Debian and Ubuntu</a> · <a href="https://github.com/RFC12/free-games-claimer-android/releases">All versions</a> · <a href="https://github.com/RFC12/free-games-claimer-android/releases/latest/download/SHA256SUMS.txt">SHA-256</a>

[![Version](https://img.shields.io/github/v/release/RFC12/free-games-claimer-android?style=for-the-badge&label=version&color=7cf29c&labelColor=141925)](https://github.com/RFC12/free-games-claimer-android/releases/latest)
[![CI](https://img.shields.io/github/actions/workflow/status/RFC12/free-games-claimer-android/android.yml?branch=main&style=for-the-badge&label=tests&labelColor=141925)](https://github.com/RFC12/free-games-claimer-android/actions)
[![AGPL-3.0](https://img.shields.io/badge/license-AGPL--3.0-ffb547?style=for-the-badge&labelColor=141925)](LICENSE)

<a href="https://rfc12.github.io/free-games-claimer-android/#descargar"><img alt="Total downloads" src="https://img.shields.io/endpoint?style=for-the-badge&cacheSeconds=300&url=https%3A%2F%2Fraw.githubusercontent.com%2FRFC12%2Ffree-games-claimer-android%2Fstats%2Ftotal.json&label=downloads"></a>
<a href="https://rfc12.github.io/free-games-claimer-android/#descargar"><img alt="Android" src="https://img.shields.io/endpoint?style=for-the-badge&cacheSeconds=300&url=https%3A%2F%2Fraw.githubusercontent.com%2FRFC12%2Ffree-games-claimer-android%2Fstats%2Fandroid.json"></a>
<a href="https://rfc12.github.io/free-games-claimer-android/#descargar"><img alt="Windows" src="https://img.shields.io/endpoint?style=for-the-badge&cacheSeconds=300&url=https%3A%2F%2Fraw.githubusercontent.com%2FRFC12%2Ffree-games-claimer-android%2Fstats%2Fwindows.json"></a>
<a href="https://rfc12.github.io/free-games-claimer-android/#descargar"><img alt="Linux" src="https://img.shields.io/endpoint?style=for-the-badge&cacheSeconds=300&url=https%3A%2F%2Fraw.githubusercontent.com%2FRFC12%2Ffree-games-claimer-android%2Fstats%2Flinux.json"></a>

<sub>Real installer downloads according to GitHub, updates included. <a href="https://rfc12.github.io/free-games-claimer-android/#descargar">Live counter</a></sub>

[Español](README.md) · **English**

<a href="docs/media/film.mp4"><img src="docs/media/film.webp" width="860" alt="Film of the app claiming games for four accounts"></a>

<sub>The film uses invented accounts and games. <a href="docs/media/film.mp4">Watch in high quality</a></sub>

</div>

## 🎁 What it does

It finds the games Epic Games, Steam and GOG give away to keep and adds them to the library of each of your accounts, even with the window closed.

| Store | Games | Add-ons | How it claims |
|---|:-:|:-:|---|
| 🚀 **Epic Games** | ✅ | ✅ | By itself, unless Epic asks for a captcha: then you confirm |
| 🎮 **Steam** | ✅ | ✅ | By itself, in a few seconds |
| 🌌 **GOG** | ✅ | ✅ | Experimental: GOG gives games away a few times a year |

- 👥 **Several accounts per store**, each with its own separate session and its progress on screen.
- 🌎 **Region of each account**: it only shows and claims what is free in its country.
- 🧩 **Add-ons with their game**: if you lack the game and it is free, it adds it first; if it is paid, it tells you.
- 🌙 **Background**: it checks every few hours and right when the next announced giveaway starts.
- 🔄 **Remote updates**: it detects the new version on GitHub, downloads it, verifies it and installs it with one click.
- 🗣️ **Five languages**: español, English, português, français, 日本語.

## 🖼️ Screenshots

| 🖥️ Windows and Linux: home | 🖥️ Claiming by account |
|---|---|
| ![](docs/screenshots/desktop_home.png) | ![](docs/screenshots/desktop_claim.png) |

| 📱 Android: free now | 📱 Add-ons | 📱 Claiming by account | 📱 Settings |
|---|---|---|---|
| ![](docs/screenshots/02_free_games_es.png) | ![](docs/screenshots/03_more_es.png) | ![](docs/screenshots/demo_claim.png) | ![](docs/screenshots/05_settings_es.png) |

## ⬇️ Install

| System | Steps |
|---|---|
| **Android** | Open the APK and allow installing from your browser. If Play Protect asks, tap “Scan app”. |
| **Windows** | Open the installer. It has no paid certificate yet, so SmartScreen may warn you: “More info”, then “Run anyway”. |
| **Linux** | `chmod +x FreeGamesClaimer-Linux.AppImage && ./FreeGamesClaimer-Linux.AppImage` or install the `.deb` |

On Windows and Linux the app stays in the tray when you close the window and starts when you sign in (you can turn that off in Settings).

## 🔒 Privacy and limits

- You sign in on each store's official site. The app neither sees nor stores passwords; sessions stay on your device. There are no servers of ours, analytics or ads.
- It does not solve or bypass captchas: if one appears, it shows you the page and continues when you finish.
- It never confirms an order whose total is not zero.
- Stores change their pages and may restrict automation or multiple accounts. Check their terms; you are responsible for how you use it.

## 🛠️ Build

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug   # Android (JDK 17, SDK 35)
cd desktop && npm ci && npm test && npm start          # Windows / Linux (Node 22)
npm run dist                                           # installers
python3 tools/film/film.py                             # README film
```

Android and desktop share the store scripts and translations: when building, the desktop app extracts them from the Android code.

## 🙌 Credits

| | |
|---|---|
| 💡 **Original idea for PC** | [vogler](https://github.com/vogler) · [free-games-claimer](https://github.com/vogler/free-games-claimer) |
| 📱 **Android and desktop version** | [RFC12](https://github.com/RFC12) |

Flags: [flag-icons](https://github.com/lipis/flag-icons) (MIT). License [AGPL-3.0](LICENSE), like the original project. Not affiliated with Epic Games, Valve or GOG.
