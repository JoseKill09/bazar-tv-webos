# FAQ and troubleshooting

[← README](../README.md) · [Installation](INSTALL.md) · [Phone companion](PHONE.md) · [FAQ](FAQ.md)

**Do I need root?**
Bazar TV does not need it. Apps that say they need root are marked; if your TV has no root you can still install them after a confirmation, but they might not work. Be aware that "does not need
root" is what each repository declares about its own apps: Bazar TV cannot check it, so it is not a guarantee. If the TV
itself is rooted, an app has far more reach than it would otherwise.

**Who can see that I use Bazar TV?**
Icons and screenshots in the catalogue are loaded from the servers of each repository's author. Opening the catalogue
therefore shows your home IP address to them, as visiting any web page would. Apps are also downloaded from the
authors' own servers or GitHub.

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
