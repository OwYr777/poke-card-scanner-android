# Poke Card Scanner (Android)

Modern Android-App (Jetpack Compose) zum Scannen von Pokemon-Karten mit Kamera, OCR und API-Abgleich.

## Features

- Kamera-Scanner mit `CameraX`
- OCR fuer mehrere Schriften (Latein, Japanisch, Chinesisch, Koreanisch, Devanagari) via ML Kit
- Kartenabgleich ueber Online-Karten-API (TCG-Daten + Preise)
- Visuelle KI-Heuristik fuer Holo/Shiny direkt aus dem Kartenfoto
- Anzeige von:
  - Kartenname, Nummer, Set, Serie
  - Rarity, Holo/Shiny-Erkennung
  - Live-Preisen (Cardmarket/TCGplayer, falls vorhanden)
  - KI-basierter Preis-Schaetzung (gewichtete Markt-Prognose)
- Karten-Index mit lokaler Speicherung (`Room`)
- Karten aus dem Index entfernen (Loeschen)

## Projekt oeffnen

Voraussetzungen:

- JDK 17
- Android SDK installiert (`sdk.dir` in `local.properties` oder `ANDROID_HOME`)
- Du kannst `local.properties.example` nach `local.properties` kopieren und anpassen.

1. Ordner in Android Studio oeffnen.
2. Gradle Sync starten.
3. App auf Android-Geraet starten (Kamera noetig).

## Play Store Release (AAB)

Signierung ist vorbereitet ueber `keystore.properties`.

1. Release-Bundle bauen:

```powershell
.\gradlew.bat :app:bundleRelease
```

2. Ergebnis-Datei:

`app/build/outputs/bundle/release/app-release.aab`

3. Upload-Key Dateien (wichtig sichern):

- `keystore/upload-owyr7-keystore.jks`
- `keystore.properties`

4. Store-Textvorlagen:

- `playstore/listing_de_short.txt`
- `playstore/listing_de_full.txt`
- `playstore/release_notes_de.txt`

## Play Console Schritte

1. Play Console: `https://play.google.com/console`
2. App waehlen oder neue App erstellen.
3. `Release` -> `Production` (oder erst `Testing`).
4. `Create new release` -> `app-release.aab` hochladen.
5. In `Monetize`/`Pricing` die App auf **Free** stellen.
6. Store Listing ausfuellen und `Submit for review`.
7. Nach Freigabe siehst du Downloads in `Statistics` / `Dashboard`.

## Kostenlose GitHub-Distribution

Wenn du ohne Play-Store-Gebuehr verteilen willst:

1. Siehe Anleitung: `GITHUB_RELEASE.md`
2. Workflow: `.github/workflows/github-release-apk.yml`
3. Bei Tag `v*` wird automatisch eine Release-APK auf GitHub erzeugt.

## Hinweise

- "Alle Sprachen" ist im MVP als Multi-Script OCR umgesetzt; die echte Trefferquote haengt von Kartenzustand, Licht und Datenlage ab.
- Preiswerte haengen von verfuegbaren Marktdaten ab.
- Fuer weitere Releases muss derselbe Upload-Key verwendet werden.
