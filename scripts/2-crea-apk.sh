#!/usr/bin/env bash
# Esegue le prove, compila l'APK firmato e lo mette in dist/ con la sua impronta SHA-256.
set -euo pipefail
source "$(dirname "$0")/comune.sh"

if [ ! -d "$ANDROID_HOME/cmdline-tools/latest" ]; then
    echo "Manca l'SDK Android: lancia prima ./scripts/1-prepara-ubuntu.sh" >&2
    exit 1
fi

keys="$HOME/.config/ascoltario"
if [ ! -f "$keys/firma.properties" ]; then
    if [ -e "$keys/firma.jks" ]; then
        echo "C'è $keys/firma.jks ma manca firma.properties: recuperalo dalla copia di riserva." >&2
        exit 1
    fi
    echo "Creo la chiave di firma in $keys"
    umask 077
    mkdir -p "$keys"
    chmod 700 "$keys"
    FIRMA_PASS=$(python3 -c 'import secrets; print(secrets.token_hex(24))')
    export FIRMA_PASS
    keytool -genkeypair -keystore "$keys/firma.jks" -storetype PKCS12 -alias ascoltario \
        -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=Ascoltario" \
        -storepass:env FIRMA_PASS -keypass:env FIRMA_PASS
    printf 'storeFile=%s\nstorePassword=%s\nkeyAlias=ascoltario\n' "$keys/firma.jks" "$FIRMA_PASS" \
        > "$keys/firma.properties"
    unset FIRMA_PASS
    umask 022
    echo
    echo "IMPORTANTE: copia la cartella $keys in un posto sicuro e non metterla su GitHub."
    echo "Senza quella chiave non potrai più pubblicare aggiornamenti installabili."
    echo
fi

./gradlew testDebugUnitTest assembleRelease

built="app/build/outputs/apk/release/app-release.apk"
if [ ! -f "$built" ]; then
    echo "L'APK firmato non c'è: controlla $keys/firma.properties" >&2
    exit 1
fi
signer=$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -1)
"$signer" verify --print-certs "$built" | grep 'SHA-256'

mkdir -p dist
cp "$built" "$apk"
(cd dist && sha256sum "ascoltario-$version.apk" > "ascoltario-$version.apk.sha256")

echo
echo "APK pronto: $PWD/$apk"
echo "Provalo sul telefono, poi: ./scripts/3-pubblica-github.sh"
