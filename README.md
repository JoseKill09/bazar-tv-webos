<div align="center">

# Bazar TV

**The unofficial webOS app store for LG TVs. Browse, install and update homebrew apps from the sofa. No root.**

[**Install guide**](https://josekill09.github.io/bazar-tv-webos/) · [Guía en español](https://josekill09.github.io/bazar-tv-webos/) · [Download](https://github.com/JoseKill09/bazar-tv-webos/releases/latest)

[![Latest release](https://img.shields.io/github/v/release/JoseKill09/bazar-tv-webos?style=for-the-badge&label=Download&color=2ea44f)](https://github.com/JoseKill09/bazar-tv-webos/releases/latest)
[![Total downloads](https://img.shields.io/github/downloads/JoseKill09/bazar-tv-webos/total?style=for-the-badge&label=Downloads&color=2b3240)](https://github.com/JoseKill09/bazar-tv-webos/releases)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue?style=for-the-badge)](LICENSE)

![Home screen](docs/img/home.png)

</div>

Bazar TV gathers homebrew repositories for LG smart TVs into one catalogue you can browse with the remote or
the pointer: install, update and remove IPK apps directly on the TV. It is not affiliated with LG Electronics
or with any of the repositories it reads.

## Features

- **One catalogue** with over 500 apps, built from the webOS Homebrew repository plus about 200 author and
  community repositories. Add your own.
- **Updates** with release notes, "Update all", version pinning and rollback to the previous version.
- **Keeps itself up to date**: each time it opens it checks this repository and offers the new version.
- **Checks for you**: free space, root requirement and webOS compatibility before downloading, and the SHA-256
  checksum before installing.
- **Survives Developer Mode resets**: your app list is backed up and can be restored; optionally renews the session for you.
- **Phone companion** (a web page served by the TV, no app to install): browse, install, manage your
  repositories, and send any IPK by link, GitHub repository or file.
- Three text sizes, so the interface can be read comfortably from the sofa.
- Categories, search, hide apps, sort by size.
- English, Español, Italiano, Français.

| Catalogue | App page |
| --- | --- |
| ![Catalogue](docs/img/catalogue.png) | ![App page](docs/img/app-page.png) |
| **Updates** | **My apps** |
| ![Updates](docs/img/updates.png) | ![My apps](docs/img/my-apps.png) |
| **Settings** | **Your TV** |
| ![App settings](docs/img/settings-app.png) | ![TV settings](docs/img/settings-tv.png) |

### On your phone

| Catalogue | App page | Repositories | Send an IPK |
| --- | --- | --- | --- |
| ![Phone catalogue](docs/img/phone-catalogue.png) | ![Phone app page](docs/img/phone-app-page.png) | ![Phone repositories](docs/img/phone-repositories.png) | ![Phone IPK install](docs/img/phone-ipk.png) |

## Requirements

- An LG TV running webOS with **Developer Mode** enabled. Root is not needed.
- A reasonably recent webOS: the background service needs a modern Node.js on the TV.
  **Tested only on an LG 43NANO81 (webOS SDK 11.2.0).** Reports from other models are very welcome.

## Install

Follow the [step-by-step guide](https://josekill09.github.io/bazar-tv-webos/). An Android phone is enough; a computer works too.

1. Enable Developer Mode on the TV.
2. Download [`bazar-tv.ipk`](https://github.com/JoseKill09/bazar-tv-webos/releases/latest/download/bazar-tv.ipk).
3. Install it with [webOS Dev Manager](https://github.com/webosbrew/dev-manager-desktop) (Android, Windows, macOS, Linux)
   or LG's `ares-install`.

Already using Homebrew Channel? Add this repository in its settings: `https://josekill09.github.io/bazar-tv-webos/r.json`

From then on Bazar TV updates itself.

## Good to know

- Apps come from third parties. Bazar TV checks file integrity, **not** what an app does. Community repositories
  are not reviewed; you can switch any of them off in Settings.
- Some apps need root and are marked as such; they are not installed.
- Removing Developer Mode, or letting it expire, removes sideloaded apps. That is how webOS works.
- The phone page uses plain HTTP inside your home network and is off by default.
- No accounts and no telemetry. The TV only contacts the repositories, the app download sites, GitHub (release
  notes and the download counter) and LG (Developer Mode renewal).

## Documentation

- [Installation](docs/INSTALL.md)
- [Phone companion](docs/PHONE.md)
- [FAQ and troubleshooting](docs/FAQ.md)
- [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) · [Changelog](CHANGELOG.md)

## Build from source

Needs Python 3 (and Docker for the tests).

```sh
python3 herramientas/construir.py          # builds salida/tv.bazar.app_X.Y.Z.ipk
python3 tests/servicio/ejecutar.py         # service tests
tests/ui/lanzar.sh prueba_ui.py            # TV interface tests
```

Source file names and code comments are in Spanish (`fuente/tele` is the TV app, `fuente/servicio` the service).
Issues and pull requests in English or Spanish are fine.

## License

[GPL-3.0](LICENSE). The bundled Exo 2 font is under the [SIL Open Font License](fuente/comun/Exo2-OFL.txt).

<sub>Keywords: webOS app store, LG TV app store, webOS TV homebrew store, Homebrew Channel alternative, IPK installer, developer mode, sideload apps on LG smart TV, no root.</sub>
