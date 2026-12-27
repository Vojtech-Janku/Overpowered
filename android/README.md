# The Android app

It opens <https://overpowered.you> in a window of its own, with its own icon and without an address
bar (Android calls this a Trusted Web Activity). The phone's browser draws the pages, so a change to
the site is in the app at once. A new version of the app is needed only when something in this folder
changes.

## Set it up once

1. On the server, run `~/Overpowered/android/new-key.sh`. It makes the key that signs the app and
   prints it, then its fingerprint.
2. On github.com, in the repository: *Settings → Secrets and variables → Actions → New repository
   secret*. Name: `ANDROID_KEY`. Secret: everything the script printed between the two lines.
3. Copy `~/overpowered-android-key.txt` from the server to a safe place. Without the key there are no
   more updates: every player would have to remove the app and install a new one.
4. Put the fingerprint into `src/main/resources/static/.well-known/assetlinks.json` and update the
   server. This is how the site says that the app is its own.

## Make a new version

*Actions → Build the Android app → Run workflow*. The app is then at
<https://github.com/Vojtech-Janku/Overpowered/releases/latest/download/overpowered.apk>.

The phone warns about an app from outside Google Play, and the player has to allow it.
