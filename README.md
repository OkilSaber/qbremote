# QB Remote

Client Android pour piloter qBittorrent à distance via son interface web (API WebUI v2).

## Fonctionnalités

- Plusieurs serveurs qBittorrent, avec test de connexion
- Liste des torrents rafraîchie toutes les 2 s, filtres et recherche
- Ajout par lien magnet ou fichier `.torrent`, et ouverture directe depuis un lien magnet
- Chemin de destination avec :
  - autocomplétion des dossiers du serveur au fur et à mesure de la saisie (`app/getDirectoryContent`)
  - historique des dossiers déjà utilisés, par serveur, avec épinglage
- Détail d'un torrent : infos, fichiers, trackers, pairs ; pause, reprise, déplacement, suppression

## Compiler

Android SDK requis (compileSdk 35, minSdk 26).

```
./gradlew assembleDebug
```

L'APK se trouve dans `app/build/outputs/apk/debug/`.
