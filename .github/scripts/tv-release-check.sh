#!/usr/bin/env bash
# Quallenkino: vor einem Release prüfen, dass die Version erhöht und der Changelog ergänzt wurde und dass es das
# Release noch nicht gibt. Aufruf: tv-release-check.sh <Version>  (braucht gh mit GH_TOKEN und GITHUB_REPOSITORY)
set -euo pipefail
VERSION="${1:?Version fehlt}"
TAG="v$VERSION"
fail() {
	echo "::error::$1"
	exit 1
}

[[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || fail "Version „$VERSION“ hat nicht die Form 1.2.3."

FILE_VERSION="$(tr -d '[:space:]' < tv-client-version.txt)"
[ "$VERSION" = "$FILE_VERSION" ] || fail "Tag $TAG passt nicht zu tv-client-version.txt ($FILE_VERSION). Erst die Datei erhöhen, dann den Tag setzen."

grep -q "^## $(printf '%s' "$VERSION" | sed 's/\./\\./g') " CHANGELOG-TV.md \
	|| fail "CHANGELOG-TV.md hat keinen Abschnitt „## $VERSION – Datum“. Erst die Änderungen eintragen."

# Nie ein bestehendes Release ersetzen (Geräte merken sich Prüfsumme und Größe der APK)
if gh release view "$TAG" --repo "$GITHUB_REPOSITORY" >/dev/null 2>&1; then
	fail "Release $TAG gibt es schon – es wird nicht überschrieben. tv-client-version.txt erhöhen und CHANGELOG-TV.md ergänzen."
fi

# Neuer als das neueste Release? (Der libass-Eigenbau „v0.0.0-libass-…“ zählt nicht.)
LATEST="$(gh api "repos/$GITHUB_REPOSITORY/releases?per_page=30" --jq '[.[] | select(.draft | not) | .tag_name | select(test("^v[0-9]+\\.[0-9]+\\.[0-9]+$"))] | .[]' | sed 's/^v//' | sort -V | tail -1)"
if [ -n "$LATEST" ] && [ "$(printf '%s\n%s\n' "$LATEST" "$VERSION" | sort -V | tail -1)" != "$VERSION" ]; then
	fail "Version $VERSION ist nicht neuer als das neueste Release ($LATEST)."
fi
echo "Release-Prüfung bestanden: $TAG (bisher neuestes Release: ${LATEST:-keins})"
