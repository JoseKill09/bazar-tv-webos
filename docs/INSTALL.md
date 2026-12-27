# Installation

[← README](../README.md) · [Installation](INSTALL.md) · [Phone companion](PHONE.md) · [FAQ](FAQ.md)

The [illustrated install guide](https://josekill09.github.io/bazar-tv-webos/install.html) covers the same steps in English and Spanish
(add `?lang=es` for Spanish), with every way to install from the easiest to the most technical. The
[home page](https://josekill09.github.io/bazar-tv-webos/) introduces the project. There are six ways to install, all below:
the Android app, webOS Dev Manager, Homebrew Channel, one command, LG's command line tools and an AI assistant.

You only do this once. Before, each unofficial app meant finding its project, or a repository that included it, and often sending the file to
the TV yourself. Once Bazar TV is installed, you find, install and update them from the TV.

**Check your webOS version first:** Bazar TV on the TV works on **webOS 26**, and webOS 22 to 25 are being tested. [Check your TV](https://josekill09.github.io/bazar-tv-webos/compatibility.html).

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

**Root:** installing Bazar TV does not need it. From Bazar TV you can install apps that need no root and also apps that do, but without root on
your TV those might not work. They are marked, and you get a warning first.

## 1. Enable Developer Mode

1. Create a free account at the [LG developer site](https://webostv.developer.lge.com/).
2. On the TV, install **Developer Mode** from the LG Content Store, sign in and turn **Dev Mode Status** on.
   The TV restarts.
3. Open the Developer Mode app again and turn **Key Server** on. Leave it open and note the TV's
   IP address and the 6-character passphrase (upper and lower case matter).

## 2. Install Bazar TV (only once)

### Bazar TV app for Android (easiest)

The app is optional: you can use it only for this first installation and uninstall it afterwards; the TV does everything by itself.
For Android 8.0 or newer. The app also guides you through step 1, so you can start here.

1. Download [bazar-tv.apk](https://github.com/JoseKill09/bazar-tv-webos/releases/latest/download/bazar-tv.apk) on the phone and open it.
   It is not on Google Play, so Android asks you to allow installing it.
2. Connect the phone to the same Wi-Fi as the TV, open the app and choose **Phone and Bazar TV**.
3. Follow its steps. It looks for the TV by itself, asks for the passphrase, and downloads and installs Bazar TV.

**Want nothing installed on the TV?** Choose **Phone only** instead: the phone browses, installs and updates apps by itself. You still
need Developer Mode and Key Server on. If you change your mind, **More → Install Bazar TV on the TV** does it later.

### webOS Dev Manager

The computer or phone must be on the same network as the TV.

1. Install [webOS Dev Manager](https://github.com/webosbrew/dev-manager-desktop/releases/latest) on a computer, or on an
   Android phone (the file ending in `universal.apk`).
2. Add your TV using its IP address and the passphrase.
3. Open **Apps**, choose **Install** and select the `.ipk` downloaded from the
   [latest release](https://github.com/JoseKill09/bazar-tv-webos/releases/latest).

### Homebrew Channel

If the TV already has Homebrew Channel, add this repository in its settings and install Bazar TV from its list:
`https://josekill09.github.io/bazar-tv-webos/r.json`

### One command

It finds the TV, asks for the passphrase, chooses the version of Bazar TV that matches your TV's webOS (for webOS 4, from its second beta, the beta), checks the download and installs it. Read it first if you like:
[install.ps1](install.ps1), [install.sh](install.sh).

```sh
# Windows (PowerShell)
irm https://josekill09.github.io/bazar-tv-webos/install.ps1 | iex
# macOS, Linux and Termux on Android (needs curl and openssh)
curl -fsSL https://josekill09.github.io/bazar-tv-webos/install.sh | sh
```

### LG command line tools

With LG's [webOS TV CLI](https://webostv.developer.lge.com/develop/tools/cli-installation) installed, name the TV `tv` when asked:

```sh
ares-setup-device            # add the TV
ares-novacom --getkey -d tv  # paste the passphrase
ares-install -d tv bazar-tv.ipk
ares-launch -d tv tv.bazar.app
```

### Ask an AI assistant

If you use Claude Code, or another AI assistant that can run commands on a computer in the same network as the TV, it can guide you through
this step. **Never type the passphrase in the chat.** The installer asks for it in your own terminal, and only you type it there.
Turn on Developer Mode and **Key Server** first (step 1), then paste the text below. Afterwards, turn Key Server off (step 3):

```text
Help me install Bazar TV on my LG TV following https://github.com/JoseKill09/bazar-tv-webos/blob/main/docs/INSTALL.md
Developer Mode and Key Server are already on.
Do not ask me for the TV's passphrase and do not run the installer yourself. Give me the one command for my system
to paste in my own terminal: I will type the passphrase there when it asks for it.
If something fails, I will describe the error to you without the passphrase.
When it is done, remind me to turn Key Server off.
```

The installer finds the TV by itself and asks for the passphrase when it needs it (if it cannot find the TV, it asks for the IP address too).
Review the commands the assistant proposes before running them. A chat in the browser or on the phone cannot reach your TV.

## After installing: phone pairing

On the TV open Bazar TV, then **Settings → Phone**, turn on **Phone connection** and press **Show code**. Scan the QR code with the Android
app (**Scan QR**), or type the address and PIN. An iPhone or iPad needs no app: open the address in Safari and use
**Share → Add to Home Screen**. More in [Phone companion](PHONE.md).

## 3. Turn Key Server off

Once Bazar TV is on the TV, you can turn **Key Server** off in the Developer Mode app. While it is on, the TV offers its
(encrypted) SSH key to everyone on your network, protected only by the 6-character passphrase. You do not need it again to use Bazar TV.

### The first time you open it

The first time you open it you will see only some of the apps, about 80. That is normal: it shows the webOS Homebrew ones first while it reads
the other repositories, about 200, and then the full catalogue available that day appears by itself, nearly 700 apps. On our TV it took about
5 seconds; with a slower connection it can take longer. The bottom of the screen says **Updating the catalogue…** until it finishes.

## 4. The Developer Mode session

The session expires after about 1000 hours, and the TV then removes sideloaded apps. Renewing it is optional:

- On the TV: **Settings → Your TV** has **Keep it active** and **Renew now**, and shows the time left.
- On Android: **More → Notifications and session**, turn on **Renew the developer session**. The first time, turn Key Server on and
  type the 6 characters next to **Passphrase** (they are used once and not saved); turn it off again afterwards.

If you renewed from the phone and the TV still shows the old hours, the session is renewed, but the TV does not update its counter until you restart it.
This applies to LG's Developer Mode app and to **Settings → Your TV** in Bazar TV. After restarting, it should show close to 1000 hours.

Use only one app to renew it. If the apps are already gone, restore them from **Settings → Your apps** on the TV, or from the phone.

## Updating

Bazar TV on the TV offers new versions when you open it, and lists them under **Updates**. It closes while installing;
open it again afterwards. The Android app has **More → About → Check for updates**. You never need a new Bazar TV to see new apps in the catalogue.

## Removing

Remove Bazar TV like any other app from the TV's app list; the apps it installed stay until you uninstall them. On Android, uninstall the app as
usual (**More → Remove this TV** only makes the phone forget the TV). Turning off Developer Mode on the TV removes every sideloaded app.
