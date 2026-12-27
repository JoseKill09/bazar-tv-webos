# FAQ and troubleshooting

[← README](../README.md) · [Installation](INSTALL.md) · [Phone companion](PHONE.md) · [FAQ](FAQ.md)

**Which webOS versions does it work on?**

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

**Do I need root?**
Not for Bazar TV: LG's Developer Mode is enough. It depends on the app you want to install:
- Apps that do not need root are the ones meant for a TV without it.
- Apps that need root can be installed too, but if your TV has no root they might not work, or only in part. About 200 of the nearly 700 apps in the
  catalogue ask for it (counted on 26 Dec 2026). Bazar TV marks them and asks you to confirm.
- Some repositories do not say whether their app needs root. In that case the app's page tells you so.

What each repository declares about its apps is not a guarantee: Bazar TV cannot check it. If the TV itself is rooted, an app has far more
reach than it would otherwise. Bazar TV does not root your TV.

**How did people install unofficial apps before, and what changes?**
They were scattered over dozens of places: you searched GitHub project by project, or added to Homebrew Channel the repositories that
collect some of them. Bazar TV brings about 200 repositories together in one catalogue on the TV, and offers new versions of the apps you
have that are in it. You can keep Homebrew Channel: both can be installed at the same time.

**Who can see that I use Bazar TV?**
Icons and screenshots in the catalogue are loaded from the servers of each repository's author. Opening the catalogue
therefore shows your home IP address to them, as visiting any web page would. Apps are also downloaded from the
authors' own servers or GitHub.

**Why do I see so few apps the first time?**
The first time you open it you will see only some of the apps, about 80. That is normal: it shows the webOS Homebrew ones first while it reads
the other repositories, about 200, and then the full catalogue available that day appears by itself, nearly 700 apps. On our TV it took about
5 seconds; with a slower connection it can take longer. The bottom of the screen says **Updating the catalogue…** until it finishes.
If it finishes and there are still few, check **Settings → Repositories** for errors.

**My apps disappeared.**
The Developer Mode session probably expired. Enable it again, reinstall Bazar TV and use
**Settings → Your apps** to restore your backup, if the backup survived on the TV.

**A repository shows an error.**
It may be down or publishing a broken file. Bazar TV keeps the last good copy. You can switch it off in
**Settings → Repositories**.

**An app says its file does not match.**
The download differs from the checksum published by the repository, so it is not installed. Report it to the
repository owner.

**Not enough space.**
TVs have little storage. Sort **My apps** by size and remove what you do not use.

**What does the download counter mean?**
It is GitHub's count of how many times a release `.ipk` was downloaded, updates included. It is not a count of
users or of TVs.

**The text is too small.**
Change it in **Settings → The app → Text size**.

**Can it add my own repository?**
Yes: **Settings → Repositories**, or the Repositories tab on the phone. It must be HTTPS and use the webOS Homebrew repository format.

## Basics

**What is Bazar TV, and how is it different from other options?**
It is one catalogue that merges the webOS Homebrew repository and about 200 author and community repositories (nearly 700 apps), with
install, update and remove from the TV remote, an Android phone or an iPhone, and Bazar TV itself needs no root. Other tools install one file or read one
repository at a time. It is unofficial and has no relation with LG.

**Is it the biggest catalogue?**
It is the largest unified catalogue of unofficial apps for LG TVs that we could find (December 2026): nearly 700 apps, against 121 in
Awesome webOS and 77 in webOS Homebrew (counted on 25 December 2026). Bazar TV includes the apps of those projects.

**Is it free? Are there ads? What does it collect?**
It is free, open source (GPL-3.0) and has no ads, accounts or analytics. It only contacts the repositories, the sites that host the
apps, icons and screenshots, and GitHub (release notes, the catalogue index and the download counter). Renewing the Developer Mode
session goes through LG's own service.

**Is it safe for my TV? Does it void the warranty?**
Bazar TV runs without root and does not change the TV's system: it uses Developer Mode, which LG provides, and installs and removes
ordinary apps. It cannot tell you what the third-party apps do inside. For warranty terms, read LG's, because this project cannot say.
Tested only on an LG 43NANO81 (webOS SDK 11.2.0).

**How often is the catalogue updated? Do I need a new Bazar TV to see new apps?**
No. New apps and new versions show up on their own: an automatic job looks for projects and new versions twice a day, and the TV
refreshes its copy of the catalogue when you open it if the last one is more than about 6 hours old. New projects are reviewed
by a person before they are listed. Bazar TV itself offers its own updates when you open it.

## Using it

**Do I need the Android app?**
No. Everything works from the TV with the remote. Only the first installation needs an Android phone, a computer, or a TV that already
has Homebrew Channel. If you keep the app you get: no remote needed and a real keyboard, the option to leave nothing installed on the TV
(**Phone only**), optional notices of updates and of lost apps, renewal of the Developer Mode session in the background, and sending
an IPK (**More → Install an IPK**).

**Does it update the apps I already had?**
Yes. Bazar TV recognises the apps already on your TV that are in its catalogue, even if you installed them with Homebrew Channel, webOS Dev Manager or
another tool, and offers their new versions in **Updates**. The same goes for everything you install later. You choose when to update, one by one or all
at once, and you can pin a version. Apps that are not in any of your repositories cannot be updated from here.

**Can I remove the Android app afterwards?**
Yes. Once Bazar TV is on the TV, uninstall the app and nothing is lost on the TV. If you used **Phone only**, the apps stay on the TV
as well. You can reinstall the app or use the phone web page whenever you want.

**Can I use it without installing anything on the TV?**
Yes, with the Android app. Choose **Phone only** when it asks how you want to use it: the phone does everything and nothing stays on
the TV. You still need Developer Mode on the TV. You can add **Install Bazar TV on the TV** later, from **More**.

**Does it work on iPhone or iPad?**
Yes, as a web page served by the TV, with nothing to install. Bazar TV must already be on the TV (the first installation needs a
computer or an Android phone). On the TV open **Settings → Phone**, turn on **Phone connection**, press **Show code**, and scan the QR
code or type the address and PIN. In Safari, use **Share → Add to Home Screen** to keep it like an app.
See [Phone companion](PHONE.md).

**Why is the Android app not on Google Play, and how does it update?**
It is distributed only here, so Android asks you once to allow installing from your browser. The app checks for new versions
(**More → About → Check for updates**), verifies the signature of the update information and of the file, and installs it
over the old one. Android may ask you to confirm.

**What is Key Server, and why turn it off?**
Developer Mode's Key Server lets a computer or phone ask the TV for its SSH key, protected only by the 6-character passphrase. You need it
for the first installation and to renew the session once. While it is on, anyone on your network can ask for that (encrypted) key, so
turn it off afterwards.

## Developer Mode session

**I renewed the session from the phone, but the TV still shows the old hours.**
That is normal: the session is renewed, but the TV does not update its counter until you restart it.
This applies to LG's Developer Mode app and to **Settings → Your TV** in Bazar TV. After restarting, it should show close to 1000 hours.

**Why do my apps disappear, and how do I renew the session?**
LG's Developer Mode session runs out after about 1000 hours, and the TV then removes sideloaded apps. On the TV, **Settings → Your TV**
has **Keep it active** and **Renew now**. In the Android app, open **More → Notifications and session**, turn on **Renew the developer
session** and read the code from the TV once: with Key Server on, type the 6 characters next to **Passphrase**. The phone then renews
the session about every 3 days. Use only one app that renews it. LG could still turn Developer Mode off, for example if you sign in on
another TV with the same account.

## Apps and checks

**How do I check that what I installed is the real thing?**
For the files of Bazar TV itself, the SHA-256 is published in the
[release manifest](https://josekill09.github.io/bazar-tv-webos/tv.bazar.app.manifest.json) (`ipkHash`) and in
[`android.json`](https://josekill09.github.io/bazar-tv-webos/android.json) (`sha256`, for the APK). Compare with
`sha256sum bazar-tv.ipk` (or `bazar-tv.apk`). Both files are also signed, and the app and the TV verify the signature and the checksum before installing.
For other apps, the TV checks the checksum published by their repository.

**An installation failed. What now?**
Read the message: it says what failed. Common causes are little free space on the TV (remove apps in **My apps**), a wrong or expired
passphrase (copy the 6 characters again; zero and the letter O, or one and the letter I, look alike), Key Server turned off, or phone and
TV on different networks. Then try again. If the TV answers but refuses the file, restart it and turn Key Server on again.

**How do I suggest an app, or ask for mine to be removed?**
See [List your app](DEVELOPERS.md): add the topic `bazar-tv-app` to your GitHub project to suggest it, or `no-bazar-tv` to be left out at
the next index update. Opening an issue works too. For a problem in an app, see [Security](../SECURITY.md).

**How do I remove everything?**
Remove Bazar TV from the TV's app list like any app. Apps it installed stay until you uninstall them (**My apps**, or the TV's app list).
On Android, uninstall the app as usual. To also turn Developer Mode off, do it in the Developer Mode app on the TV; that removes
every sideloaded app. The phone page is off when you turn off **Phone connection**, and you can remove paired phones on the TV.
