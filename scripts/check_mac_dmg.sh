#!/usr/bin/env bash
# Contrôle le DMG construit : architecture du lanceur, de Java et de Skiko, puis démarrage de l'application.
# Usage (sur un Mac de cette architecture) : bash scripts/check_mac_dmg.sh arm64|x86_64
set -euo pipefail
cd "$(dirname "$0")/.."

attendue="${1:?architecture attendue : arm64 ou x86_64}"
duree=30 # secondes pendant lesquelles l'application doit rester ouverte
dmg=$(ls composeApp/build/compose/binaries/main-release/dmg/*.dmg)
volume=$(mktemp -d)
journal=$(mktemp)
classes=$(mktemp)
pid=""
nettoyer() {
    [ -z "$pid" ] || kill "$pid" 2>/dev/null || true
    hdiutil detach "$volume" -force -quiet || true
}
trap nettoyer EXIT

hdiutil attach "$dmg" -mountpoint "$volume" -nobrowse -readonly -quiet
contenu="$volume/VetNutriMP.app/Contents"

for nom in VetNutriMP libjvm.dylib 'libskiko-*.dylib'; do
    binaire=$(find "$contenu/MacOS" "$contenu/runtime" "$contenu/app" -type f -name "$nom" | head -1)
    [ -n "$binaire" ] || { echo "::error::$nom absent de l'application"; exit 1; }
    trouvee=$(lipo -archs "$binaire")
    echo "$(basename "$binaire") : $trouvee"
    [ "$trouvee" = "$attendue" ] || { echo "::error::$binaire est en $trouvee, pas en $attendue"; exit 1; }
done

# Java note d'où vient chaque classe : « (top) » pour celles de l'archive faite à l'empaquetage, qui divise par deux
# le temps de démarrage. Une archive refusée ne se voit pas autrement : l'application démarre sans elle.
JAVA_TOOL_OPTIONS="-Xlog:class+load:file=$classes" "$contenu/MacOS/VetNutriMP" > "$journal" 2>&1 &
pid=$!
sleep "$duree"
cat "$journal"
kill -0 "$pid" 2>/dev/null || { echo "::error::L'application s'est arrêtée au démarrage"; exit 1; }
if grep -qE "UnsatisfiedLinkError|Exception in thread" "$journal"; then
    echo "::error::Erreur au démarrage de l'application"
    exit 1
fi
archivees=$(grep -c "shared objects file (top)" "$classes" || true)
echo "Classes prises dans l'archive : $archivees"
[ "$archivees" -gt 1000 ] || { echo "::error::Archive de classes absente ou refusée"; exit 1; }
echo "Application encore ouverte après $duree s"
