# GitHub Release Setup

Diese Variante verteilt deine App kostenlos ueber GitHub Releases.

## 1) Repo erstellen (einmalig)

1. Auf GitHub ein neues Repository erstellen.
2. Lokalen Ordner mit dem Repo verbinden:

```powershell
git init
git config user.name "OwYr7"
git config user.email "owyr7@users.noreply.github.com"
git add .
git commit -m "Initial release"
git branch -M main
git remote add origin https://github.com/DEIN-USER/DEIN-REPO.git
git push -u origin main
```

## 2) APK automatisch pro Release-Tag

Workflow liegt hier:

`/.github/workflows/github-release-apk.yml`

Bei jedem Tag `v*` wird automatisch:
- `app-release.apk` gebaut
- als GitHub Release Asset hochgeladen

Tag erstellen:

```powershell
git tag v1.0.0
git push origin v1.0.0
```

## 3) Downloads / Statistik

- Asset-Downloads pro Version siehst du direkt auf der jeweiligen GitHub Release Seite.
- Repo-Verkehr findest du unter `Insights -> Traffic`.

## 4) Hinweis

- Diese Distribution ist kostenlos.
- Fuer Android kann bei Direkt-APK ein Hinweis zu "unbekannter Quelle" erscheinen.
