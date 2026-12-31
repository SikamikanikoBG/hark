#!/usr/bin/env bash
# A new version for every phone: bump versionCode and versionName in app/build.gradle.kts, commit, then
#   bash scripts/release.sh "What is new, in a sentence"
# Phones look at releases/latest/download/latest.json a few times a day and install it by themselves.
set -euo pipefail
NOTES="${1:?say what is new}"
cd "$(dirname "$0")/.."
[ -z "$(git status --porcelain)" ] || { echo "commit first"; exit 1; }
git fetch -q origin && [ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "push main first"; exit 1; }
bash scripts/ci.sh
out=app/build/outputs/apk/release
read -r CODE VERSION < <(python3 -c 'import json,sys; e=json.load(open(sys.argv[1]))["elements"][0]; print(e["versionCode"], e["versionName"])' $out/output-metadata.json)
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
cp $out/app-release.apk "$tmp/hark-$VERSION.apk"
sha="$(sha256sum "$tmp/hark-$VERSION.apk" | cut -d' ' -f1)"
python3 -c 'import json,sys; a=sys.argv; print(json.dumps(dict(version_code=int(a[1]), version_name=a[2], apk=a[3], sha256=a[4], notes=a[5]), ensure_ascii=False))' \
  "$CODE" "$VERSION" "hark-$VERSION.apk" "$sha" "$NOTES" > "$tmp/latest.json"
gh release create "v$VERSION" "$tmp/hark-$VERSION.apk" "$tmp/latest.json" --title "Hark $VERSION" --notes "$NOTES"
