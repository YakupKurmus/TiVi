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
- **Komplette Playlists ohne Limit**: M3U / M3U8 / M3U.GZ + XMLTV-EPG (inkl. `.xml.gz` & automatischer `url-tvg`-Erkennung) sowie Xtream Codes (alle Live-Sender, alle Filme, alle Serien & Server-EPG) mit **Bearbeiten & Synchronisieren / Aktualisieren**
- **Wählbare TV-Guide- & Playlist-Designs**:
  - *Playlist mit EPG* (Live-Vorschau + voller horizontaler EPG-Zeitplan)
  - *Playlist mit EPG & Gruppen* (Icon-Leiste, Gruppenliste + EPG-Zeitplan)
  - *EPG, Gruppen & Einstellungen* (Volles Seitenmenü, Gruppen + EPG)
  - *Apple TV Milchglas (Klassisch)*
- **5 Farbschemata**: TiviMate Midnight Blue, Apple TV Obsidian Glass, OLED Tiefschwarz, Nordic Slate & Cinema Gold
- **Live-Player** (Media3 auf Android TV & Fire TV, `hls.js` / Safari HLS auf Windows, macOS & iOS) inkl. **Bild-in-Bild (PiP)** & Erinnerungs-Popup
- **TiviMate-Overlay im Player**: `1× ◀` zeigt Senderliste + EPG-Plan & Detail-Karte über Live-TV, `2× ◀` öffnet Gruppen + Senderliste
- **VOD / Filme & Serien** (Genre-Filter, Poster-Raster, Detailansicht mit Staffeln/Folgen)
- **Einheitliche Suche** über Sender, Filme & Serien
- **Fernbedienung / Tastenbelegung** (lokal gespeichert)

## Android TV & Fire TV (100 % Fernbedienung)
- Vollständige D-Pad-Steuerung ohne Touch-Bedienung (einzelne Fokus-Ziele, klares Fokus-Highlight, automatischer Fokus in Overlays & Detailseiten, Doppel-Zurück zum Beenden)
- **Player-Tasten**: `1× ◀` = Senderliste & EPG-Overlay, `2× ◀` = Gruppen-Overlay, `OK` = Senderliste, `OK (lang)` = Schnellmenü (inkl. Playlist synchronisieren), `▲/▼` oder `CH±` = Sender wechseln, `0–9` = direkte Kanalnummer, `▶` = Info-Leiste / +10s (VOD), `Play/Pause`, `RW/FF` (±30s), `Menü (≡)`, Farbtasten (Rot = Favorit, Grün = Senderliste, Gelb = Vorheriger, Blau = PiP)
- `FLAG_KEEP_SCREEN_ON` verhindert Standby während der Wiedergabe

## iPhone-Optimierung
Auf dem iPhone (Breite ≤ 820 px) startet automatisch eine eigene Touch-Oberfläche: untere Tab-Leiste, Safe-Areas, große Touch-Ziele, Vollbild-Player mit Wischgesten (hoch/runter = Sender wechseln), Senderliste als Bottom-Sheet, Bild-im-Bild, Favoriten per Stern.
