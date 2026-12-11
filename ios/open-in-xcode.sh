#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"

echo "1/3 Web-Oberfläche bauen…"
cd "$ROOT_DIR/desktop-ios"
npm install
npm run build

echo "2/3 Web-Bundle nach ios/web kopieren…"
rm -rf "$ROOT_DIR/ios/web"
mkdir -p "$ROOT_DIR/ios/web"
cp -R "$ROOT_DIR/desktop-ios/dist/." "$ROOT_DIR/ios/web/"

echo "3/3 TiVi.xcodeproj direkt in Xcode öffnen…"
open "$ROOT_DIR/ios/TiVi.xcodeproj"
