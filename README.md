# TiVi

Eine saubere **IPTV-App** im **Apple TV (tvOS) Milchglas-Design** (Obsidian-Hintergrund, schwebende Glass-Panels, feine Ränder, weißer Fokus-Highlight) für **Android TV, Windows, macOS und iOS**.

## Plattformen (getrennt aufgebaut)
| Plattform | Ordner / Technologie | Workflow / Release-Tag | Build / Installation |
|---|---|---|---|
| **Android TV & Fire TV** | `android-tv/` (Kotlin, Jetpack Compose, Media3 ExoPlayer) | [`.github/workflows/android-tv.yml`](.github/workflows/android-tv.yml) (`android-v*`) | `cd android-tv && gradle :app:assembleDebug` |
| **Desktop (Windows & macOS)** | `desktop/` (Electron + React + TypeScript + `hls.js`) | [`.github/workflows/desktop.yml`](.github/workflows/desktop.yml) (`desktop-v*`) | `cd desktop && npm install && npm run build:win` / `build:mac` |
| **iOS (native `.ipa`)** | `ios/` (Swift + `MPVKit` + eigene Web-UI in `ios/web-src/`) | [`.github/workflows/ios.yml`](.github/workflows/ios.yml) (`ios-v*`) | `cd ios && ./open-in-xcode.sh` oder GitHub Actions `.ipa` |
| **Web-App / iOS PWA** | `pwa/` (Installierbare PWA + Safari HLS) | [`.github/workflows/pwa.yml`](.github/workflows/pwa.yml) (`pwa-v*`) | Live unter https://yakupkurmus.github.io/TiVi/ |

## Getrennte CI/CD-Workflows (GitHub Actions)
Jede Plattform hat ihren eigenen Ordner und einen eigenen Workflow mit Pfad-Filter (`paths`). Änderungen an einer Plattform lösen nur den Build dieser Plattform aus; Releases lassen sich pro Plattform über eigene Tags (`android-v*`, `desktop-v*`, `ios-v*`, `pwa-v*`) veröffentlichen.

## Enthalten auf allen Plattformen
- **Komplette Playlists ohne Limit**: M3U / M3U8 / M3U.GZ + XMLTV-EPG (inkl. `.xml.gz` & automatischer `url-tvg`-Erkennung) sowie Xtream Codes (alle Live-Sender, alle Filme, alle Serien & Server-EPG) mit **Bearbeiten & Synchronisieren / Aktualisieren**
- **Wählbare TV-Guide- & Playlist-Designs**:
  - *Playlist mit EPG* (Live-Vorschau + voller horizontaler EPG-Zeitplan)
  - *Playlist mit EPG & Gruppen* (Icon-Leiste, Gruppenliste + EPG-Zeitplan)
  - *EPG, Gruppen & Einstellungen* (Volles Seitenmenü, Gruppen + EPG)
  - *Apple TV Milchglas (Klassisch)*
- **5 Farbschemata**: TiviMate Midnight Blue, Apple TV Obsidian Glass, OLED Tiefschwarz, Nordic Slate & Cinema Gold
- **Live-Player** (Media3 auf Android TV & Fire TV, `hls.js` / Safari HLS auf Windows, macOS, `MPVKit` / Apple Player auf iOS) inkl. **Bild-in-Bild (PiP)** & Erinnerungs-Popup
- **TiviMate-Overlay im Player**: `1× ◀` zeigt Senderliste + EPG-Plan & Detail-Karte über Live-TV, `2× ◀` öffnet Gruppen + Senderliste
- **VOD / Filme & Serien** (Genre-Filter, Poster-Raster, Detailansicht mit Staffeln/Folgen)
- **Einheitliche Suche** über Sender, Filme & Serien
- **Fernbedienung / Tastenbelegung** (lokal gespeichert)

## Android TV & Fire TV (100 % Fernbedienung)
- Vollständige D-Pad-Steuerung ohne Touch-Bedienung (einzelne Fokus-Ziele, klares Fokus-Highlight, automatischer Fokus in Overlays & Detailseiten, Doppel-Zurück zum Beenden)
- **Player-Tasten**: `1× ◀` = Senderliste & EPG-Overlay, `2× ◀` = Gruppen-Overlay, `OK` = Senderliste, `OK (lang)` = Schnellmenü (inkl. Playlist synchronisieren), `▲/▼` oder `CH±` = Sender wechseln, `0–9` = direkte Kanalnummer, `▶` = Info-Leiste / +10s (VOD), `Play/Pause`, `RW/FF` (±30s), `Menü (≡)`, Farbtasten (Rot = Favorit, Grün = Senderliste, Gelb = Vorheriger, Blau = PiP)
- `FLAG_KEEP_SCREEN_ON` verhindert Standby während der Wiedergabe

## iPhone-Optimierung
Auf dem iPhone startet automatisch eine eigene Touch-Oberfläche: untere Tab-Leiste, Safe-Areas, große Touch-Ziele, Vollbild-Player (MPVKit + Apple System-Player) mit Wischgesten (links/rechts = Sender wechseln, hoch = Senderliste, vertikal links/rechts = Helligkeit/Lautstärke), Bildschirmsperre, Sleep-Timer, Catch-Up & Favoriten direkt im Player.
