# TiVi

Eine saubere **IPTV-App** im **Apple TV (tvOS) Milchglas-Design** (Obsidian-Hintergrund, schwebende Glass-Panels, feine Ränder, weißer Fokus-Highlight) für **Android TV, Windows, macOS und iOS**.

## Plattformen
| Plattform | Ordner / Technologie | Build / Installation |
|---|---|---|
| **Android TV & Fire TV** | `app/` (Kotlin, Jetpack Compose, Media3 ExoPlayer) | `gradle :app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk` |
| **Windows** | `desktop-ios/` (Electron + React + TypeScript + `hls.js`) | `cd desktop-ios && npm install && npm run build:win` |
| **macOS** | `desktop-ios/` (Electron + React + TypeScript + `hls.js`) | `cd desktop-ios && npm install && npm run build:mac` |
| **iOS (native `.ipa`)** | `ios/` (Swift + `WKWebView` + XcodeGen, bündelt `desktop-ios/dist`) | Automatisch über GitHub Actions → `TiVi-v1.0.0-iOS-unsigned.ipa` (Installation via Sideloadly / AltStore / SideStore / TrollStore) |
| **iOS (Web-App / PWA)** | `desktop-ios/` (Installierbare PWA + natives Safari HLS) | Live unter https://yakupkurmus.github.io/TiVi/ (Safari: *Teilen → Zum Home-Bildschirm*) |

## Automatische Builds (GitHub Actions)
Mit jedem Push auf `main` (und automatisch als Release bei jedem `v*`-Tag) baut [`.github/workflows/build-all.yml`](.github/workflows/build-all.yml):
- `TiVi-Android-TV-APK` (Android TV & Fire TV `.apk`)
- `TiVi-iOS-IPA` (iPhone & iPad native `.ipa`, unsigniert für Sideloading)
- `TiVi-Windows-Installer` (Windows Installer & Portable `.exe`)
- `TiVi-macOS-App` (macOS Apple Silicon & Intel `.dmg` & `.zip`)
- `TiVi-iOS-PWA-Bundle` (iOS Web-App / PWA)

Die fertigen Dateien findest du im Repository unter dem Tab **Actions → letzter Workflow-Lauf → Artifacts**.

## Enthalten auf allen Plattformen
- **Live TV & EPG (TV-Guide)** mit Sendergruppen-Sidebar & Live-Vorschau
- **Live-Player** (Media3 auf Android TV & Fire TV, `hls.js` / Safari HLS auf Windows, macOS & iOS) inkl. **Bild-in-Bild (PiP)**
- **Schwebendes Milchglas-Senderlisten-Overlay im Player** + Erinnerungs-Popup
- **VOD / Filme & Serien** (Genre-Filter, Poster-Raster, Detailansicht mit Staffeln/Folgen)
- **Einheitliche Suche** über Sender, Filme & Serien
- **Playlist-Wizard** (M3U + XMLTV-EPG, Xtream Codes & Demo-Inhalte)
- **Fernbedienung / Tastenbelegung** (lokal gespeichert)

## Android TV & Fire TV (100 % Fernbedienung)
- Vollständige D-Pad-Steuerung ohne Touch-Bedienung (einzelne Fokus-Ziele, klares weißes Highlight, 5 % Overscan-Safe-Area, automatischer Fokus in Overlays & Detailseiten, Doppel-Zurück zum Beenden)
- **Player-Tasten**: `OK` = Senderliste, `OK (lang)` = Schnellmenü, `▲/▼` oder `CH±` = Sender wechseln, `0–9` = direkte Kanalnummer, `◀` = Vorheriger Sender / −10s (VOD), `▶` = Info-Leiste / +10s (VOD), `Play/Pause`, `RW/FF` (±30s), `Menü (≡)`, Farbtasten (Rot = Favorit, Grün = Senderliste, Gelb = Vorheriger, Blau = PiP)
- `FLAG_KEEP_SCREEN_ON` verhindert Standby während der Wiedergabe

## iPhone-Optimierung
Auf dem iPhone (Breite ≤ 820 px) startet automatisch eine eigene Touch-Oberfläche: untere Tab-Leiste, Safe-Areas, große Touch-Ziele, Vollbild-Player mit Wischgesten (hoch/runter = Sender wechseln), Senderliste als Bottom-Sheet, Bild-im-Bild, Favoriten per Stern.
