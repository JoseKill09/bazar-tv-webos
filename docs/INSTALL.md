# Installation

[← README](../README.md) · [Installation](INSTALL.md) · [Phone companion](PHONE.md) · [FAQ](FAQ.md)

The [illustrated guide](https://josekill09.github.io/bazar-tv-webos/) covers the same steps in English and Spanish.

## 1. Enable Developer Mode

1. Create a free account at the [LG developer site](https://webostv.developer.lge.com/).
2. On the TV, install **Developer Mode** from the LG Content Store, sign in and turn **Dev Mode Status** on.
   The TV restarts.
3. Open the Developer Mode app again and turn **Key Server** on. Leave it open and note the TV's
   IP address and the 6-character passphrase (upper and lower case matter).

## 2. Install Bazar TV (only once)

### webOS Dev Manager (easiest)

The computer or phone must be on the same network as the TV.

1. Install [webOS Dev Manager](https://github.com/webosbrew/dev-manager-desktop/releases/latest) on a computer, or on an
   Android phone (the file ending in `universal.apk`).
2. Add your TV using its IP address and the passphrase.
3. Open **Apps**, choose **Install** and select the `.ipk` downloaded from the
   [latest release](https://github.com/JoseKill09/bazar-tv-webos/releases/latest).

### Homebrew Channel

If the TV already has Homebrew Channel, add this repository in its settings and install Bazar TV from its list:
`https://josekill09.github.io/bazar-tv-webos/r.json`

### LG command line tools

With LG's [webOS TV CLI](https://webostv.developer.lge.com/develop/tools/cli-installation) installed, name the TV `tv` when asked:

```sh
ares-setup-device            # add the TV
ares-novacom --getkey -d tv  # paste the passphrase
ares-install -d tv bazar-tv.ipk
ares-launch -d tv tv.bazar.app
```

### Ask an AI assistant

If you use Claude Code, or another AI assistant that can run commands on a computer in the same network as the TV, it can do
this step for you. Turn on Developer Mode and **Key Server** first (step 1), then paste:

```text
Install Bazar TV on my LG TV following https://github.com/JoseKill09/bazar-tv-webos/blob/main/docs/INSTALL.md
Developer Mode and Key Server are already on. Ask me for the TV's IP address and passphrase.
```

Review the commands it asks to run before accepting them. A chat in the browser or on the phone cannot reach your TV.

## 3. Keep Developer Mode alive

The Developer Mode session expires after a while, and the TV then removes sideloaded apps. In Bazar TV open
**Settings → Your TV** and turn on **Keep it active**, or press **Renew now**. The same
screen shows the time left; check it now and then.

## Updating

Bazar TV offers new versions when you open it, and lists them under **Updates**. It closes while installing;
open it again afterwards.

## Removing

Remove it like any other app from the TV's app list.
