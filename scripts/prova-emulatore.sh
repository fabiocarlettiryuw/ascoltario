#!/usr/bin/env bash
# Prova l'app nell'emulatore, anche da SSH: lo avvia se è chiuso, installa l'APK, apre
# Ascoltario e ne mostra i messaggi.
#
#   ./scripts/prova-emulatore.sh                  finestra sullo schermo di questo computer
#   ./scripts/prova-emulatore.sh senza-finestra   nessuna finestra, da guardare con scrcpy
set -euo pipefail
source "$(dirname "$0")/comune.sh"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
mode="${1:-finestra}"
app="io.github.fabiocarlettiryuw.ascoltario"

[ -f "$apk" ] || { echo "Manca $apk: lancia prima ./scripts/2-crea-apk.sh" >&2; exit 1; }

running() { adb devices | grep -qE '^emulator-[0-9]+[[:space:]]+device$'; }

# setsid separa l'emulatore da questo script: Ctrl+C sui messaggi non lo chiude.
start() { setsid --wait android --sdk="$ANDROID_HOME" emulator start "$@" medium_phone || true; }

adb start-server >/dev/null 2>&1
if ! running; then
    if [ "$mode" = finestra ] && [ -z "${DISPLAY:-}" ]; then
        # In SSH lo schermo non è impostato: si usa quello della sessione grafica aperta qui, se c'è.
        while IFS= read -r line; do
            export "${line?}"
        done < <(systemctl --user show-environment 2>/dev/null | grep -E '^(DISPLAY|WAYLAND_DISPLAY|XAUTHORITY)=')
        if [ -z "${DISPLAY:-}" ]; then
            echo "Nessuna sessione grafica aperta: avvio senza finestra."
            mode=senza-finestra
        fi
    fi
    if [ "$mode" = finestra ]; then
        start
        running || echo "Con la finestra non parte: riprovo senza."
    fi
    running || start --headless
    if ! running; then
        echo "L'emulatore non si avvia. Ultime righe del suo registro:" >&2
        tail -20 "$HOME/.android/medium_phone/emulator.log" >&2 || true
        exit 1
    fi
fi

adb -e install -r "$apk"
adb -e logcat -c
adb -e shell am start -n "$app/.MainActivity"
echo
echo "Ascoltario è aperto. Qui sotto compaiono i suoi messaggi: Ctrl+C per uscire, l'emulatore resta acceso."
adb -e logcat -s Ascoltario SourceBuilder LibraryStore AndroidRuntime | tee "$HOME/ascoltario-log.txt"
