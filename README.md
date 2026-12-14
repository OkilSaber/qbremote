<div align="center">

<img src="docs/icon.svg" width="112" alt="Icône de QB Remote" />

# QB Remote

**Pilote ton qBittorrent depuis ton téléphone, dans une interface de terminal.**

[![Release](https://img.shields.io/github/v/release/OkilSaber/qbremote?style=flat-square&color=5DCAA5&label=release)](https://github.com/OkilSaber/qbremote/releases/latest)
![Android 8+](https://img.shields.io/badge/Android-8%2B-85B7EB?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)

[**Télécharger l'APK**](https://github.com/OkilSaber/qbremote/releases/latest)

</div>

```
┌ qb-remote ─────────────────────────────── [⇄] ┐
│ ┌ ● NAS maison ─────────────────────────────┐ │
│ │ ↓ 12,4 Mo/s   ↑ 840 ko/s      1,2 To libres │ │
│ │ ▁▂▂▃▄▃▅▆▅▇▆█▇█▆▇▆▇█▇█▇▆▇█▇▆▅▆▇█▇▆▇█▇▆▅▆▇ │ │
│ └───────────────────────────────────────────┘ │
│ [Tous 14]  En cours 3   Actifs 2   Finis 9      │
│───────────────────────────────────────────────│
│ ◔ debian-13.2-amd64.iso                     ‖ │
│   ████████████████▌░░░░░░░░░░  64% 30s        │
│   ↓ 8,1 Mo/s · 650 Mo  iso                    │
│ ◌ Big Buck Bunny 4K                         ‖ │
│   ██████▌░░░░░░░░░░░░░░░░░░░░  22% 26min      │
│ ‖ ubuntu-26.04-desktop                      ▶ │
│   ████████████▌░░░░░░░░░░░░░░  47% pause      │
│ ✓ archlinux-2026.12.01                      ▶ │
│   ███████████████████████████  r 2,40  #linux │
│───────────────────────────────────────────────│
│ [+] ajouter  [/] filtrer  [⇅] trier  [⚡] [⋯]  │
└───────────────────────────────────────────────┘
```

QB Remote est un client Android natif pour [qBittorrent](https://www.qbittorrent.org/). Il parle directement à l'interface web du serveur (API WebUI v2), sans service intermédiaire ni compte à créer.

## Ce qui le distingue

**Le chemin de destination se remplit tout seul.** Quand tu ajoutes un torrent, l'app te propose :
- les **dossiers du serveur** au fur et à mesure de la frappe, comme une complétion de terminal ;
- les **dossiers que tu as déjà utilisés**, mémorisés par serveur et triés par fréquence, avec épinglage ★.

Le même champ sert pour changer l'emplacement d'un torrent ou pour les règles RSS.

**Une vraie interface de terminal.** Police à chasse fixe, cadres, barres de progression en blocs `███▌░░`, courbe de vitesse `▁▂▃▅▇` et une barre de touches en bas plutôt qu'un bouton flottant.

## Fonctionnalités

| | |
|---|---|
| **Torrents** | Liste rafraîchie toutes les 2 s avec une synchronisation incrémentale · tri sur 7 critères · filtres par état, catégorie et tag · sélection multiple pour agir sur plusieurs torrents à la fois |
| **Ajout** | Liens magnet, adresses ou fichiers `.torrent`, plusieurs d'un coup · depuis le bouton « Partager » d'une autre app ou un lien magnet · catégorie, tags · choisir les fichiers avant de télécharger · séquentiel, premières et dernières pièces, sans vérification, organisation du contenu |
| **Détail** | Changer l'emplacement · renommer le torrent, un fichier ou un dossier · priorité de chaque fichier · limites de vitesse et de ratio · forcer le démarrage · revérifier, réannoncer · file d'attente · trackers et pairs · copier le lien magnet |
| **Serveur** | Vitesse réduite en un geste · limites globales · tout mettre en pause ou reprendre · espace disque libre |
| **Recherche** | Avec les plugins de recherche installés sur qBittorrent, résultats triables, ajout en un geste |
| **RSS** | Flux et articles · règles de téléchargement automatique avec dossier, catégorie et flux surveillés |
| **En arrière-plan** | Notification quand un téléchargement se termine · widget d'écran d'accueil avec les vitesses |
| **Serveurs** | Plusieurs serveurs · test de connexion · certificat HTTPS auto-signé · authentification de reverse proxy |

## Installation

1. Télécharge le fichier `qbremote-x.y.z.apk` de la [dernière release](https://github.com/OkilSaber/qbremote/releases/latest).
2. Ouvre-le sur ton téléphone. Android te demandera d'autoriser l'installation depuis cette source.
3. Dans l'app, ajoute ton serveur : son adresse avec le port (par exemple `http://192.168.1.20:8080`), ton identifiant et ton mot de passe, puis **Tester**.

### Côté qBittorrent

Active l'interface web dans qBittorrent : **Outils › Options › Interface web**, coche « Interface utilisateur Web (contrôle distant) » et note le port. L'autocomplétion des dossiers du serveur demande un qBittorrent récent (5.x). Sans elle, l'historique de tes dossiers fonctionne quand même.

## Sécurité et vie privée

- L'app ne contacte que tes serveurs. Pas de statistiques, pas de publicité, pas de compte.
- Les mots de passe sont chiffrés sur le téléphone avec une clé du Keystore Android, qui ne quitte jamais l'appareil. La sauvegarde Android de l'app est désactivée.
- L'option « certificat auto-signé » ne s'applique qu'au serveur pour lequel tu l'actives.

## Compiler

Il faut le SDK Android (compileSdk 35) et un JDK 17 ou plus récent.

```bash
./gradlew assembleDebug      # app/build/outputs/apk/debug/
./gradlew assembleRelease    # app/build/outputs/apk/release/
```

<details>
<summary>Organisation du code</summary>

```
app/src/main/java/fr/qbremote/
├── MainActivity.kt          liens magnet, partages, notifications, navigation
├── data/
│   ├── QbClient.kt          client de l'API WebUI v2 (OkHttp), sync incrémentale
│   ├── Models.kt            torrents, serveurs, RSS, recherche
│   ├── Stores.kt            serveurs, historique des dossiers, réglages
│   ├── Secrets.kt           chiffrement des mots de passe (Keystore)
│   └── InfoHash.kt          hash d'un magnet ou d'un .torrent avant l'ajout
├── bg/Background.kt         notifications, tâche périodique, widget
└── ui/
    ├── Tui.kt               thème terminal et composants (cadres, barres, touches)
    ├── PathField.kt         champ de chemin : autocomplétion et historique
    └── …Screen.kt           liste, détail, ajout, serveurs, recherche, RSS
```

</details>

---

<div align="center">
<sub>Projet personnel, non affilié à l'équipe de qBittorrent.</sub>
</div>
