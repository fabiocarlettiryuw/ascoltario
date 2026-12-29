#!/usr/bin/env bash
# Prepara Ubuntu LTS per compilare Ascoltario: JDK 21 e strumenti dell'SDK Android.
# Si può rilanciare senza problemi: salta ciò che c'è già.
set -euo pipefail

sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
repo="https://dl.google.com/android/repository"

if [ "$(uname -m)" != x86_64 ]; then
    echo "Google distribuisce gli strumenti Linux dell'SDK solo per x86_64." >&2
    exit 1
fi

free_mb=$(df -Pm "$HOME" | awk 'NR==2 {print $4}')
if [ "$free_mb" -lt 6000 ]; then
    echo "Servono circa 6 GB liberi, ce ne sono ${free_mb} MB." >&2
    exit 1
fi

missing=()
for package in openjdk-21-jdk-headless curl unzip git python3; do
    dpkg -s "$package" >/dev/null 2>&1 || missing+=("$package")
done
if [ "${#missing[@]}" -gt 0 ]; then
    echo "Installo: ${missing[*]}"
    sudo apt-get update
    sudo apt-get install -y "${missing[@]}"
fi

if [ ! -x "$sdk/cmdline-tools/latest/bin/sdkmanager" ]; then
    work=$(mktemp -d)
    trap 'rm -rf "$work"' EXIT
    # Nome e impronta del file vengono dal catalogo ufficiale di Google.
    curl -fsSL --proto '=https' -o "$work/catalogo.xml" "$repo/repository2-3.xml"
    python3 "$(dirname "$0")/trova-strumenti.py" "$work/catalogo.xml" > "$work/scelta"
    read -r archive checksum < "$work/scelta"
    echo "Scarico $archive"
    curl -fL --proto '=https' -o "$work/strumenti.zip" "$repo/$archive"
    case "${#checksum}" in
        40) echo "$checksum  $work/strumenti.zip" | sha1sum -c - ;;
        64) echo "$checksum  $work/strumenti.zip" | sha256sum -c - ;;
        *) echo "Impronta non riconosciuta nel catalogo." >&2; exit 1 ;;
    esac
    unzip -q "$work/strumenti.zip" -d "$work"
    mkdir -p "$sdk/cmdline-tools"
    mv "$work/cmdline-tools" "$sdk/cmdline-tools/latest"
fi

echo
echo "Google chiede di accettare le licenze dell'SDK: leggile e rispondi y."
"$sdk/cmdline-tools/latest/bin/sdkmanager" --licenses
"$sdk/cmdline-tools/latest/bin/sdkmanager" "platform-tools"

echo
echo "Pronto. SDK in $sdk"
echo "Ora: ./scripts/2-crea-apk.sh"
