#!/usr/bin/env bash
# Installe dans un émulateur l'application tirée du paquet de publication Android, l'ouvre et lit son écran.
# Usage : scripts/check_android.sh <application.apk>
# Télécharge une image d'Android et demande KVM : à réserver à une machine jetable (CI).
set -euo pipefail

apk=$1
application=fr.vetbrain.vetnutri_mp
image='system-images;android-36;google_apis;x86_64'
duree=40 # secondes pendant lesquelles l'application doit rester ouverte
PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
outils=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)
travail=$(mktemp -d)
export ANDROID_AVD_HOME="$travail"

# Android n'installe que des applications signées : une copie l'est, par une clé d'essai. Le paquet reste intact.
keytool -genkeypair -keystore "$travail/essai.p12" -storepass essai-essai -alias essai -keyalg RSA -dname CN=essai 2> /dev/null
"$outils/apksigner" sign --ks "$travail/essai.p12" --ks-pass pass:essai-essai --out "$travail/essai.apk" "$apk"

sdkmanager --install emulator platform-tools "$image" > /dev/null
avdmanager create avd --name essai --package "$image" --device pixel_6 --force > /dev/null
emulator -avd essai -no-window -no-audio -no-boot-anim -no-snapshot -gpu software > "$travail/emulateur.txt" 2>&1 &
trap 'adb emu kill > /dev/null 2>&1 || true; rm -rf "$travail"' EXIT
if ! timeout 400 adb wait-for-device shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 2; done'; then
  tail -20 "$travail/emulateur.txt"
  echo "::error::L'émulateur n'a pas démarré"
  exit 1
fi

adb install "$travail/essai.apk"
adb shell settings put secure immersive_mode_confirmations confirmed # sinon, l'aide du plein écran cache l'application
adb shell am start -W -n "$application/.MainActivity"
sleep "$duree"

if ! adb shell pidof "$application" > /dev/null; then
  adb logcat -d -b crash | tail -60
  echo "::error::L'application s'est arrêtée au démarrage"
  exit 1
fi
for _ in {1..6}; do # la lecture échoue tant que l'écran bouge
  adb shell uiautomator dump /sdcard/ecran.xml || true
  textes=$(adb exec-out cat /sdcard/ecran.xml | grep -oE "<node [^>]*package=\"$application\"[^>]*>" | grep -oP ' text="\K[^"]+' || true)
  [[ -z $textes ]] || break
  sleep 10
done
echo "Ouverte après $duree s. À l'écran :"
echo "${textes:-(rien)}"
if [[ -z $textes ]]; then
  echo "::error::L'écran de l'application est vide"
  exit 1
fi
