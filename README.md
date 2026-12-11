# TiVi

Eine saubere **Android TV IPTV-App** in **Kotlin & Jetpack Compose** im **Apple TV (tvOS) Milchglas-Design** (Obsidian-Hintergrund, schwebende Glass-Panels, feine Ränder, weißer Fokus-Highlight).

## Enthaltene Features
- **Live TV & EPG (TV-Guide)** – Schwebende Sendergruppen-Sidebar, Live-Vorschau, Sendungsdetails & horizontale Zeitachse
- **Media3 ExoPlayer** – Vollbild-Wiedergabe (HLS / MP4) inkl. **Bild-in-Bild (PiP)**
- **Senderliste als Overlay im Player** – Schwebendes Milchglas-Panel links mit schmaler Gruppen-Leiste, Sendern & Fortschrittsbalken
- **Erinnerungs-Overlay & Schnellmenü** direkt über dem Live-Bild
- **VOD / Filme & Serien** – Schwebende Pill-Navigation, Genre-Filter, 5-spaltiges Poster-Raster & Detailansicht mit Staffeln/Folgen
- **Suche** über Live-Sender, Filme & Serien
- **Playlist-Wizard** – Unterstützt **M3U-URL (+ XMLTV-EPG)**, **Xtream Codes** und sofort nutzbare **Demo-Inhalte**
- **Fernbedienungs-Einstellungen** – Frei belegbare Tastenaktionen für `Player`, `TV-Guide` & `Allgemein` (persistent in DataStore)

## Bauen
```bash
gradle :app:assembleDebug
```
Das Debug-APK landet unter `app/build/outputs/apk/debug/app-debug.apk`.
