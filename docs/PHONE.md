# Phone companion

[← README](../README.md) · [Installation](INSTALL.md) · [Phone companion](PHONE.md) · [FAQ](FAQ.md)

The TV serves a small web page on your home network. There is nothing to install on the phone.

1. On the TV: **Settings → Phone**, turn on **Phone connection** and press **Show code**.
2. On the phone (same Wi-Fi): scan the QR code, or open the address shown and type the PIN.

From the phone you can browse the catalogue, install and update apps, restore your backup and, in the **IPK** tab,
install an app that is not in the catalogue:

- paste a link to an `.ipk` file or to a GitHub repository or release, or
- choose an `.ipk` file stored on the phone.

Apps installed this way do not update themselves unless they are also in the catalogue.

In the **Repositories** tab you can add a repository, switch any of them on or off, search them, see which ones
fail and remove the ones you added.

## Notes

- The connection is plain HTTP on your local network. Leave it off on networks you do not trust.
- A paired phone can install and remove apps and change repositories: pair only phones you trust.
- You can remove paired phones from the TV at any time.
- After turning the TV off, open Bazar TV once so the phone page is available again.
