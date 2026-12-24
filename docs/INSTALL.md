# Installation

The [illustrated guide](https://josekill09.github.io/bazar-tv-webos/) covers the same steps in English and Spanish.

## 1. Enable Developer Mode

1. Create a free account at the [LG developer site](https://webostv.developer.lge.com/).
2. On the TV, install **Developer Mode** from the LG Content Store, sign in and turn **Dev Mode Status** on.
   The TV restarts.
3. Open the Developer Mode app again and turn **Key Server** on. Note the TV's IP address and the passphrase.

## 2. Install Bazar TV (only once)

### webOS Dev Manager (easiest)

1. Install [webOS Dev Manager](https://github.com/webosbrew/dev-manager-desktop/releases/latest) on an Android phone
   (the file ending in `universal.apk`) or on a computer.
2. Add your TV using its IP address and the passphrase.
3. Choose **Install** and select the `.ipk` downloaded from the
   [latest release](https://github.com/JoseKill09/bazar-tv-webos/releases/latest).

### LG command line tools

```sh
ares-setup-device            # add the TV
ares-novacom --getkey -d tv  # paste the passphrase
ares-install -d tv bazar-tv.ipk
ares-launch -d tv tv.bazar.app
```

## 3. Keep Developer Mode alive

The Developer Mode session expires after a while, and the TV then removes sideloaded apps. In Bazar TV open
**Settings → Your TV** and turn on **Keep it active**, or press **Renew now**. Do not rely on it blindly:
check the remaining time now and then.

## Updating

Bazar TV offers new versions when you open it, and lists them under **Updates**. It closes while installing;
open it again afterwards.

## Removing

Remove it like any other app from the TV's app list.
