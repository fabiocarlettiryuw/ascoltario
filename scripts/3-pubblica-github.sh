#!/usr/bin/env bash
# Salva il codice in git, crea il tag della versione e pubblica la release con l'APK su GitHub.
# Prima di pubblicare mostra tutto e chiede conferma.
set -euo pipefail
source "$(dirname "$0")/comune.sh"

tag="v$version"
notes="docs/note-$version.md"

for tool in git gh; do
    command -v "$tool" >/dev/null || { echo "Manca $tool: sudo apt install $tool" >&2; exit 1; }
done
gh auth status >/dev/null 2>&1 || { echo "Accedi prima a GitHub con: gh auth login" >&2; exit 1; }
[ -f "$notes" ] || { echo "Mancano le note di versione: $notes" >&2; exit 1; }
[ -f "$apk" ] || { echo "Manca $apk: lancia prima ./scripts/2-crea-apk.sh" >&2; exit 1; }
(cd dist && sha256sum -c "ascoltario-$version.apk.sha256")

newer=$(find app gradle build.gradle.kts settings.gradle.kts -path app/build -prune -o -type f -newer "$apk" -print | head -1)
if [ -n "$newer" ]; then
    echo "Il codice è cambiato dopo l'APK ($newer): rilancia ./scripts/2-crea-apk.sh" >&2
    exit 1
fi

[ -d .git ] || git init -q -b main
if ! git config user.name >/dev/null || ! git config user.email >/dev/null; then
    echo "Imposta prima nome ed email di git (git config --global user.name e user.email)." >&2
    exit 1
fi
owner=$(gh api user --jq .login)
echo
echo "Sto per pubblicare, visibile a tutti:"
echo "  progetto  https://github.com/$owner/ascoltario"
echo "  tag       $tag"
echo "  file      $apk e la sua impronta"
echo "  autore    $(git config user.name) <$(git config user.email)>"
read -r -p "Procedo? Scrivi si: " answer
if [ "$answer" != si ] && [ "$answer" != sì ]; then
    echo "Non ho pubblicato nulla e non ho creato né commit né tag."
    exit 0
fi

git add -A
if ! git diff --cached --quiet; then
    git commit -q -m "Ascoltario $version"
fi

if git rev-parse -q --verify "refs/tags/$tag" >/dev/null; then
    if [ "$(git rev-list -n1 "$tag")" != "$(git rev-parse HEAD)" ]; then
        echo "Il tag $tag esiste già su un altro commit: aumenta versionName e versionCode." >&2
        exit 1
    fi
else
    git tag -a "$tag" -m "Ascoltario $version"
fi

if ! git remote get-url origin >/dev/null 2>&1; then
    if gh repo view "$owner/ascoltario" >/dev/null 2>&1; then
        echo "Su GitHub esiste già $owner/ascoltario: collegalo tu con git remote add origin." >&2
        exit 1
    fi
    gh auth setup-git
    gh repo create "$owner/ascoltario" --public --source . --remote origin \
        --description "$(cat docs/descrizione-breve.txt)"
    gh repo edit "$owner/ascoltario" --add-topic android,kotlin,jetpack-compose,education,study,subtitles,transcript-search,note-taking,youtube,peertube,privacy,foss
fi
git push -u origin HEAD
git push origin "$tag"
gh release create "$tag" "$apk" "$apk.sha256" --repo "$owner/ascoltario" --verify-tag --prerelease \
    --title "Ascoltario $version" --notes-file "$notes"
