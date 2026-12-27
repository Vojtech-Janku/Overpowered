#!/usr/bin/env bash
# android/check.sh <signed apk>: installs the app on the running emulator, opens it, and expects the site's login
# page without the browser's address bar. Leaves what it saw in screen.png and screen.xml.
set -euo pipefail

adb install "$1"
# No welcome screens in Chrome. And the key of a check is not the one the site names, so Chrome takes the app's
# word for it.
adb shell 'echo "chrome --disable-fre --no-first-run --disable-digital-asset-link-verification-for-url=https://overpowered.you" > /data/local/tmp/chrome-command-line'
adb shell am set-debug-app --persistent com.android.chrome
adb shell am start -n you.overpowered.app/com.google.androidbrowserhelper.trusted.LauncherActivity

for _ in $(seq 30); do
    sleep 2
    adb exec-out uiautomator dump /dev/tty > screen.xml || true
    if grep -q 'Username' screen.xml; then break; fi
done
adb exec-out screencap -p > screen.png

grep -q 'Username' screen.xml || { echo "The login page did not open." >&2; exit 1; }
if grep -q 'url_bar' screen.xml; then echo "The browser shows its address bar." >&2; exit 1; fi
echo "The app opened the site, without an address bar."
