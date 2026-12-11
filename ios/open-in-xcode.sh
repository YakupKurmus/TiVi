#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"

echo "1/4 Web-Oberfläche bauen…"
cd "$ROOT_DIR/desktop-ios"
npm install
npm run build

echo "2/4 Web-Bundle nach ios/web kopieren…"
rm -rf "$ROOT_DIR/ios/web"
mkdir -p "$ROOT_DIR/ios/web"
cp -R "$ROOT_DIR/desktop-ios/dist/." "$ROOT_DIR/ios/web/"

echo "3/4 Xcode-Projekt generieren…"
cd "$ROOT_DIR/ios"
if ! command -v xcodegen >/dev/null 2>&1; then
  if command -v brew >/dev/null 2>&1; then
    brew install xcodegen
  else
    echo "Fehler: xcodegen ist nicht installiert. Bitte zuerst Homebrew + 'brew install xcodegen' installieren."
    exit 1
  fi
fi
xcodegen generate

echo "4/4 TiVi.xcodeproj in Xcode öffnen…"
open "$ROOT_DIR/ios/TiVi.xcodeproj"
