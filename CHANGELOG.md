# Changelog

## 1.1
- Built to run on webOS 22 and later. webOS 22 to 25 are being tested: nobody has confirmed them on a real TV yet, so please tell us how it goes on yours.
- Faster on the TV: smoother browsing, and updating the catalogue takes about half the time (measured on an LG 43NANO81).
- If your TV does not let Bazar TV install apps, the error now says so.
- New compatibility page, where you can check your TV and tell us how it went.
- Each TV gets its own Bazar TV. For webOS 4 there is a beta made by jhonnyfRiKi, in Releases; from its second beta, the Android app and the installers put it on by themselves and it updates itself. For webOS 5 and 6 there is no version yet.

## 1.0
- First public release: browse, install, update and remove webOS homebrew apps from the TV or from your phone, with no root.
- Apps that ask for root are marked. If the TV has no root you can still install them after a warning ("might not work"); with root, Bazar TV says so and does not ask.
- Checks before installing: free space, webOS compatibility and the SHA-256 of the file. Apps without a checksum, apps that ask for root and apps whose version comes from a different repository than the one you installed from each need their own confirmation.
- Bazar TV only updates itself from its own repository, with a valid signature and a higher version.
- Update-catalog button in the Catalogue (TV and phone), with a result message.
- History of installs and removals (who asked, from which repository) in Settings and on the phone.
- Backup of your apps; apps that need root or that now come from another repository are explained when restoring.
- Phone safeguards: pairing codes, 10 phones at most, 90 days without use expires a phone, and the TV can prove itself to the phone app.
- English, Spanish, Italian and French.
