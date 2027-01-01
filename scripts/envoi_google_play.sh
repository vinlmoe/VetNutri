#!/usr/bin/env bash
# Signe le paquet Android (.aab) avec la clé d'importation, puis l'envoie à Google Play, piste « production ».
# Usage : scripts/envoi_google_play.sh <paquet.aab> brouillon|publication
# Variables d'environnement :
#   PLAY_SERVICE_ACCOUNT                   fichier JSON du compte de service
#   PLAY_KEYSTORE, PLAY_KEYSTORE_PASSWORD  fichier de clés (en base64) et son mot de passe
#   PLAY_KEY_ALIAS, PLAY_KEY_PASSWORD      clé d'importation et son mot de passe
set -euo pipefail

paquet=$1
case $2 in
  brouillon) etat=draft ;;
  publication) etat=completed ;;
  *) echo "Destination inconnue : $2" >&2; exit 2 ;;
esac
application=fr.vetbrain.vetnutri_mp
travail=$(mktemp -d)
trap 'rm -rf "$travail"' EXIT

signe="$travail/paquet.aab"
base64 --decode <<< "$PLAY_KEYSTORE" > "$travail/cles"
jarsigner -keystore "$travail/cles" -storepass:env PLAY_KEYSTORE_PASSWORD -keypass:env PLAY_KEY_PASSWORD \
  -signedjar "$signe" "$paquet" "$PLAY_KEY_ALIAS"

# appel <méthode> <adresse> [options de curl] : la réponse va dans $travail/reponse, un refus arrête tout
appel() {
  local methode=$1 adresse=$2 code
  shift 2
  code=$(curl -sS --max-time 900 -X "$methode" -o "$travail/reponse" -w '%{http_code}' "$@" "$adresse")
  if [[ $code != 2* ]]; then
    echo "::error::Google refuse ($code) : $(jq -r '.error.message? // .error_description? // .' "$travail/reponse")"
    exit 1
  fi
}

# Le compte de service signe une demande (JWT) et reçoit un jeton d'une heure
base64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }
compte() { jq -r "$1" <<< "$PLAY_SERVICE_ACCOUNT"; }
demande="$(printf '{"alg":"RS256","typ":"JWT"}' | base64url).$(compte '{
  iss: .client_email, aud: .token_uri, scope: "https://www.googleapis.com/auth/androidpublisher",
  iat: (now | floor), exp: (now | floor + 3600) } | tojson' | base64url)"
signature=$(printf '%s' "$demande" | openssl dgst -sha256 -sign <(compte .private_key) -binary | base64url)
appel POST "$(compte .token_uri)" -d grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer -d "assertion=$demande.$signature"
acces=(-H "Authorization: Bearer $(jq -r .access_token "$travail/reponse")")

# Rien ne change sur Google Play avant la validation finale (commit)
serveur=${PLAY_API:-https://androidpublisher.googleapis.com}
chemin="androidpublisher/v3/applications/$application/edits"
appel POST "$serveur/$chemin" "${acces[@]}" --json '{}'
modification=$(jq -r .id "$travail/reponse")

appel POST "$serveur/upload/$chemin/$modification/bundles?uploadType=media" "${acces[@]}" \
  -H 'Content-Type: application/octet-stream' -T "$signe"
code=$(jq -r .versionCode "$travail/reponse")

appel PUT "$serveur/$chemin/$modification/tracks/production" "${acces[@]}" \
  --json "$(jq -n --arg code "$code" --arg etat "$etat" '{track: "production", releases: [{versionCodes: [$code], status: $etat}]}')"

# Une version déjà en cours d'examen n'est pas annulée : l'envoi est refusé
appel POST "$serveur/$chemin/$modification:commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW" "${acces[@]}" \
  -H 'Content-Type:' -d ''
echo "Version $code envoyée à Google Play : $2"
