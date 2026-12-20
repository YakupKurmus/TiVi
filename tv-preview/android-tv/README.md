# TiVi Android TV Preview – 1.8.0

Diese Test-APK bündelt die in Lovable erstellte TiVi-TV-Oberfläche in einer Android-TV-WebView. Sie ist **nicht** die ursprüngliche native Android-App aus dem Hauptzweig und ersetzt diese nicht: Paketname `com.tivi.tvpreview`, App-Name **TiVi TV Preview**.

## Enthalten
- D-Pad-Steuerung mit kurzen, doppelten und langen Tastendrücken (500 ms)
- EPG mit echter Video-Vorschau (1× OK Vorschau, erneut OK Vollbild)
- Vollbild-Zapping, Quick-Switch, Mini-OSD, Kontrollpanel und zuletzt gesehene Sender
- Sender-/Gruppen-Overlay, Vorschau-Modus und 3-Spalten-Catch-up-Archiv
- Verlauf für Catch-up-Sender ab 10 Sekunden tatsächlicher Wiedergabe
- Eigene Gruppen, Favoriten-Mehrfachauswahl, Kopieren/Verschieben, manuelles Sortieren
- Gruppen ausblenden, PIN-Gruppensperren (Standard 0000), Sendernamen-Editor
- IndexedDB-Gerätespeicher und virtualisierte Senderlisten

## Installieren
APK auf ein Android-TV-/Google-TV-Gerät ab Android 8 übertragen, Installation unbekannter Apps für den verwendeten Dateimanager erlauben, APK öffnen. Keine Play-Store-Signierung: dies ist ein test-signiertes Sideload-Paket. Neu gebaute Testpakete können eine andere Signatur haben; vor Neuinstallation gegebenenfalls nur **TiVi TV Preview** deinstallieren (dessen lokale Daten werden dabei gelöscht).

## Prüfung und Grenzen
26 Regeltests und Browserprüfungen der wichtigsten TV-Abläufe bestehen. APK-Signatur v2/v3, Paketstruktur, Leanback-Start und fehlende Touchscreen-Pflicht sind geprüft. **Kein echter TV / keine Installation in einem Android-Emulator getestet.**

Die Oberfläche ist offline gebündelt; echte Playlists und Streams benötigen Internet. Demo-Sendernamen/EPG sind Beispieldaten und spielen Testvideos, keine echten TV-Sender. Catch-up benötigt passende Anbieter-Metadaten, EPG und Archiv-Unterstützung; die Demo simuliert das Archiv mit denselben Testvideos. Anbieter-Streams, DRM, Codecs, Audio-Spuren sowie WebView- und Fernbedienungs-Kompatibilität müssen am Gerät geprüft werden. HTTP-Streams und CORS können je nach Anbieter/WebView nicht funktionieren.

Derzeit wird eine aktive Playlist pro Gerät verwaltet. „Alle Playlists“ bei eigenen Gruppen bezieht sich daher auf die aktive Playlist; es gibt keine kombinierte Mehrfach-Playlist-Verwaltung. Die PIN ist eine lokale Gerätesperre, keine serverseitige Sicherheit gegen Personen mit Zugriff auf die App-Daten.

## Lokal bauen
Bun, Java 17, Android SDK Plattform 34 / Build Tools 34.0.0 und `zip` installieren. Im Quellverzeichnis:

```sh
bun install
ANDROID_HOME=/pfad/zum/android-sdk bash android-tv/build.sh
```

Ausgabe standardmäßig unter `/tmp/android-tv/`. Keine Schlüssel oder Anbieter-Zugangsdaten gehören ins Repository oder die APK.
