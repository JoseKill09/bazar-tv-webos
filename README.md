<div align="center">

# Bazar TV

**The unofficial webOS app store for LG TVs. Browse, install and update homebrew apps from the sofa. Bazar TV itself needs no root.**

[**Install guide**](https://josekill09.github.io/bazar-tv-webos/install.html) · [Compatibility](https://josekill09.github.io/bazar-tv-webos/compatibility.html) · [Home page](https://josekill09.github.io/bazar-tv-webos/) · [En español](https://josekill09.github.io/bazar-tv-webos/?lang=es) · [Download](https://github.com/JoseKill09/bazar-tv-webos/releases/latest)

[![Latest release](https://img.shields.io/github/v/release/JoseKill09/bazar-tv-webos?style=for-the-badge&label=Download&color=2ea44f)](https://github.com/JoseKill09/bazar-tv-webos/releases/latest)
[![Apps you can install](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2FJoseKill09%2Fbazar-tv-webos%2Findex%2Fcontador.json&style=for-the-badge)](https://github.com/JoseKill09/bazar-tv-webos/tree/index)
[![Total downloads](https://img.shields.io/github/downloads/JoseKill09/bazar-tv-webos/total?style=for-the-badge&label=Downloads&color=2b3240)](https://github.com/JoseKill09/bazar-tv-webos/releases)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue?style=for-the-badge)](LICENSE)

![Home screen](docs/img/home.png)

</div>

Bazar TV gathers homebrew repositories for LG smart TVs into one catalogue you can browse with the remote or
the pointer: install, update and remove IPK apps directly on the TV.

- **One unified catalogue**: more than 1,100 apps that authors and the community publish all over GitHub, in one list. It is the
  largest unified catalogue of unofficial apps for LG TVs that we could find (December 2026).
- **It keeps itself current**: new apps and versions appear without installing a new Bazar TV.
- **Bazar TV works without root.** You can install apps that need no root and also apps that ask for it; without root on your TV, those might not work.
- No accounts, no telemetry.
- **Three ways to use it**: on the TV with the remote (it does everything), with the Android app (optional, alone or alongside Bazar TV on the TV),
  or from an iPhone through a web page the TV serves.

## Before and now

Until now, unofficial apps for LG TVs were scattered over dozens of places. Now they are one click of the remote away.

| | Before | With Bazar TV |
| --- | --- | --- |
| **Find** | Search GitHub project by project, or add to Homebrew Channel the repositories that collect some of them | More than 1,100 apps in one catalogue, with categories, search and screenshots |
| **Install** | If the app was in none of those repositories, download its IPK and send it to the TV with another tool | One button on the TV, no computer |
| **Update** | For those apps, visit each project to look for a new version and repeat the process | New versions of the apps you already have and the ones you install later, if they are in the catalogue |
| **Discover** | Hear about a new app by chance | The catalogue grows by itself, and new apps appear on the home screen |

You need LG's Developer Mode, which is free, and a computer or an Android phone to install Bazar TV the first time only.

## Features

- **Your own repositories**: add any HTTPS repository in the webOS Homebrew format.
- **Updates the apps you already have, and the ones you install later**: it recognises the apps on your TV that are in its catalogue, even if you
  installed them with another tool, and offers their new versions.
- **Updates** with release notes, "Update all", version pinning and rollback to the previous version.
- **Keeps itself up to date**: each time it opens it looks for a new release here and offers to install it.
- **Checks for you**: free space, root requirement and webOS compatibility before downloading, and the SHA-256
  checksum before installing. If the repository publishes no checksum, it asks you first.
- **Survives Developer Mode resets**: your app list is backed up and can be restored; optionally renews the session for you.
- **Phone companion** (a web page served by the TV, no app to install, iPhone included): browse, install, manage your
  repositories, and send any IPK by link, GitHub repository or file.
- **Android app** (optional): it walks you through Developer Mode, finds the TV, installs Bazar TV on it (or, with **Phone only**,
  installs nothing on the TV), and lets you browse, install and update apps from the phone. It can also renew the Developer Mode session.
- Categories, search, hide apps, sort by size.
- Three text sizes for reading from a distance.
- English, Español, Italiano, Français.

| Catalogue | App page |
| --- | --- |
| ![Catalogue](docs/img/catalogue.png) | ![App page](docs/img/app-page.png) |
| **Updates** | **My apps** |
| ![Updates](docs/img/updates.png) | ![My apps](docs/img/my-apps.png) |
| **Settings** | **Your TV** |
| ![App settings](docs/img/settings-app.png) | ![TV settings](docs/img/settings-tv.png) |
| **Settings → Phone** | |
| ![Phone settings](docs/img/settings-phone.png) | |

### On your phone: the Android app

| Catalogue | App page | The author's project | Session and notices |
| --- | --- | --- | --- |
| ![Catalogue](docs/img/android-catalogue.png) | ![App page](docs/img/android-app-page.png) | ![Button to the project on GitHub](docs/img/android-project.png) | ![Developer session](docs/img/android-session.png) |

On iPhone, iPad or any browser there is a [web page served by the TV](docs/PHONE.md), with nothing to install.

## The apps come from their authors

Bazar TV does not modify the apps it installs. They are downloaded directly from their authors' repositories, or from
community ones, and installed as they are.

Bazar TV makes no money from them: no sales, no adverts, no fees. The aim is the opposite, to give developers more visibility. Each app page names the
repository the app comes from and, when its publisher provides it, shows the address of the project's code or website; in the Android app, a button opens it directly.

## For developers: get your app seen

Bazar TV also helps webOS projects get noticed, especially new ones. If you publish an IPK on GitHub, add the topic
`bazar-tv-app` to your project. Once it is approved and the catalogue updates, it appears on the home screen of every user
who already has Bazar TV, under **New since your last visit**, the next time they open it. [How to list your app](docs/DEVELOPERS.md).

## Root: what you need to know

- **Bazar TV itself does not need root**, only LG's Developer Mode.
- **Apps that do not need root** are the ones meant for a TV without it.
- **Apps that need root can be installed too**, but if your TV has no root they might not work, or only in part. Bazar TV marks them and warns you before installing. The information comes from each repository, and some do not say whether their app needs root.
- Bazar TV does not root your TV.

## Requirements

- An LG TV running webOS with **Developer Mode** enabled. Bazar TV does not need root; [some of the apps do](#root-what-you-need-to-know).
- **webOS 26** for Bazar TV on the TV; webOS 22 to 25 are being tested. See the table below.

### Supported webOS versions

| webOS version | Bazar TV on the TV |
| --- | --- |
| **webOS 26** | **Works.** Tested on an LG 43NANO81 (webOS SDK 11.2.0) |
| webOS 22, 23, 24 and 25 | **Being tested.** You can install it, but nobody has confirmed it on a real TV yet |
| webOS 5 and 6 | No version yet |
| webOS 4 | Beta made by a user, see below |
| webOS 3 and earlier | Not supported |

Since version 1.1, Bazar TV is built to run on webOS 22 and later. On webOS 22 to 25 we have only run its service and its screens on a computer, with
the same versions of Node.js and Chromium that [LG lists](https://webostv.developer.lge.com/develop/guides/js-service-basics) for them, not on a real TV. The part we cannot check that way is installing apps.
If you try it, [tell us how it went](https://josekill09.github.io/bazar-tv-webos/compatibility.html). What counts is the webOS version, not the year of the TV: look it up in the TV's settings, in the TV information section.

If the app on the TV fails on webOS 22 to 25, the [Android app](https://josekill09.github.io/bazar-tv-webos/install.html#android) in **Phone only** mode is an alternative:
it installs apps on the TV from your phone and does not use that service. It should work, although we have only confirmed it on webOS 26.

**webOS 4:** there is a beta version, made by the user [jhonnyfRiKi](https://github.com/jhonnyfRiKi) and published in
[Releases](https://github.com/JoseKill09/bazar-tv-webos/releases). It has been tested only on an LG OLED65E9PLA with webOS 4.10, and you install it from a computer with webOS Dev Manager.
From its second beta, the Android app 1.1 and the automatic installers put it on a TV with webOS 4 by themselves, and it updates itself. The first beta does not update itself.
Being a beta, it can have faults.

**webOS 5 and 6:** there is no version yet. The Android app in **Phone only** mode can still install apps on the TV from your phone.

Reports from other models are very welcome.

## Install

Follow the [step-by-step guide](https://josekill09.github.io/bazar-tv-webos/install.html). You need a computer or an Android phone.

**Easiest, with an Android phone (8.0 or newer), used only for the first installation if you like:** install
[`bazar-tv.apk`](https://github.com/JoseKill09/bazar-tv-webos/releases/latest/download/bazar-tv.apk) and follow its steps. It is not on Google
Play, so Android will ask you to allow installing it. Phone and TV must be on the same network. Choose **Phone only** if you do not want
anything installed on the TV.

**From a computer:**

1. Enable Developer Mode on the TV.
2. Download [`bazar-tv.ipk`](https://github.com/JoseKill09/bazar-tv-webos/releases/latest/download/bazar-tv.ipk).
3. Install it with [webOS Dev Manager](https://github.com/webosbrew/dev-manager-desktop) (Android, Windows, macOS, Linux)
   or [any of the other ways](https://josekill09.github.io/bazar-tv-webos/install.html): Homebrew Channel, one command in a terminal, LG's tools, or an AI assistant.

Using Claude Code or another AI assistant that can run commands on your computer? [Ask it to install Bazar TV for you](docs/INSTALL.md#ask-an-ai-assistant).

Already using Homebrew Channel? Add this repository in its settings: `https://josekill09.github.io/bazar-tv-webos/r.json`

From then on Bazar TV offers its own updates.

## Good to know

- The first time you open it you will see about 80 apps; the full catalogue, more than 1,100, appears by itself when it finishes reading the
  repositories (a few seconds, longer on a slow connection).
- Apps come from third parties. Bazar TV checks that the file matches the published checksum,
  **not** what the app does. Community repositories are not reviewed; you can switch any of them off in Settings.
- Removing Developer Mode, or letting it expire, removes sideloaded apps. That is how webOS works.
- The phone page uses plain HTTP inside your home network and is off by default.
- No accounts and no telemetry. Bazar TV only contacts the repositories, the sites that host the apps,
  icons and screenshots, and GitHub (release notes and the download counter). Developer Mode is renewed through
  the TV's own service, which talks to LG.

## Documentation

- [Installation](docs/INSTALL.md) and the [illustrated install guide](https://josekill09.github.io/bazar-tv-webos/install.html)
- [Phone companion](docs/PHONE.md)
- [FAQ and troubleshooting](docs/FAQ.md)
- [List your app](docs/DEVELOPERS.md) and the [public list of indexed apps](https://github.com/JoseKill09/bazar-tv-webos/tree/index)
- [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) · [Changelog](CHANGELOG.md)

## Build from source

Needs Python 3 (and Docker for the tests).

```sh
python3 herramientas/construir.py          # builds salida/tv.bazar.app_X.Y.Z.ipk
python3 tests/servicio/ejecutar.py         # service tests
tests/ui/lanzar.sh prueba_ui.py            # TV interface tests
python3 tests/sim/lanzar.py --fondo        # simulated TV, needed by the phone tests
RED="--network container:bazar-tv-sim" tests/ui/lanzar.sh prueba_movil.py
```

The Android app (Kotlin, Jetpack Compose) is in `android/`. It needs JDK 17, Gradle 8.11 and the Android SDK 35:

```sh
cd android && gradle assembleRelease      # unsigned APK in app/build/outputs/apk/release/
```

Source file names and code comments are in Spanish (`fuente/tele` is the TV app, `fuente/servicio` the service).
Issues and pull requests in English or Spanish are fine.

## How it was made

All of Bazar TV's code and logic was written by [Claude](https://claude.com/claude-code), Anthropic's AI. The ideas and the
testing are by [JoseKill09](https://github.com/JoseKill09). [Credits](CREDITS.md).

## Disclaimer

Bazar TV is unofficial and not affiliated with or endorsed by LG Electronics or the repositories it reads. It only acts as an intermediary between
the repositories or authors that publish the apps and the person who installs them: it does not host or modify the app packages, and it does not provide content.
Each app is the responsibility of its author, and the use you make of Bazar TV and of the apps is yours. It is provided without warranty, to the extent
permitted by law.

Read the full [legal notice](DISCLAIMER.md#english) · [aviso legal en español](DISCLAIMER.md#español). Rights holder? [Request a removal](https://github.com/JoseKill09/bazar-tv-webos/issues/new?template=removal_request.md).

## License

[GPL-3.0](LICENSE). The bundled Exo 2 font is under the [SIL Open Font License](fuente/comun/Exo2-OFL.txt).

<sub>Keywords: webOS app store, LG TV app store, webOS TV homebrew store, Homebrew Channel alternative, IPK installer, developer mode, sideload apps on LG smart TV, works without root.</sub>
