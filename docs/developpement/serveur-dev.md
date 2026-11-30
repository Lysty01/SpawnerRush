# Serveur de développement local

Serveur Paper utilisé pendant tout le développement pour tester les plugins. Il tourne uniquement sur le PC de développement et n'est pas exposé sur Internet.

## Emplacement

Dossier `SpawnerRush-Dev`, à côté du dépôt et en dehors de lui :

```
Helix DEV/
├── Spawner Rush/        dépôt GitHub
└── SpawnerRush-Dev/     serveur de développement (jamais versionné)
```

Mondes, logs, identifiants MariaDB et données joueurs restent dans ce dossier et ne vont jamais sur GitHub.

## Composants

| Élément | Version | Source officielle |
|---------|---------|-------------------|
| Java | Temurin 21 | Adoptium |
| Paper | 1.21.11 (build 132) | PaperMC |
| MariaDB | 11.4.14 (version portable) | mariadb.org |
| LuckPerms | 5.5.93 | luckperms.net |
| Vault | 1.7.3 | GitHub MilkBowl |
| PlaceholderAPI | 2.12.3 | Hangar |
| Multiverse-Core | 5.8.2 | Modrinth (équipe Multiverse) |
| FastAsyncWorldEdit | 2.16.3 | Modrinth (IntellectualSites) |
| WorldGuard | 7.0.17 | Modrinth (EngineHub) |
| Oraxen | non installé | Plugin payant : licence à acheter par le fondateur |

## Mondes

| Monde | Rôle | Réinitialisé à chaque saison |
|-------|------|------------------------------|
| `spawn` | Spawn officiel Skyrald v2, protégé ([détails](monde-spawn.md)) | **Jamais** |
| `world`, `world_nether`, `world_the_end` | Survie | Oui (procédure à définir) |

## Réglages

| Réglage | Valeur |
|---------|--------|
| Nom (MOTD) | Spawner Rush DEV |
| Adresse | `localhost:25565` (écoute sur 127.0.0.1 seulement) |
| RAM | 2 Go minimum, 6 Go maximum |
| Online Mode | activé |
| Whitelist | activée |
| Langue des plugins | anglais (forcée au lancement de Java) |
| Base de données | `spawnerrush_dev` sur 127.0.0.1:3306, utilisateur dédié |
| Base des tests automatiques | `spawnerrush_test` |

## Scripts

| Script | Rôle |
|--------|------|
| `start.bat` | Démarre MariaDB si besoin, puis le serveur. Arrêt : `stop` dans la console. |
| `backup.bat` | Sauvegarde la base (SQL) et les mondes, plugins et configurations (zip) dans `backups\<date>\`. |
| `update-plugins.bat` | Serveur arrêté : compile la branche actuelle du dépôt, lance les tests contre `spawnerrush_test`, puis déploie les JARs Spawner Rush. Rien n'est déployé si un test échoue. |
| `tools\db-start.bat` / `tools\db-stop.bat` | Démarre / arrête MariaDB seule. |

## Profils de permissions

| Profil | Groupe LuckPerms | Droits |
|--------|------------------|--------|
| Administrateur | `admin` | `*` |
| Joueur standard | `default` | `/balance`, `/balance <joueur>`, `/pay`, `/baltop` |

Le compte administrateur n'est pas op : un op contournerait les permissions et fausserait les tests.

## Méthode pour chaque nouveau plugin

1. Arrêter le serveur, lancer `update-plugins.bat`.
2. Démarrer avec `start.bat`, vérifier les logs (aucune erreur, plugin activé).
3. Faire les tests automatisables depuis la console.
4. Transmettre au fondateur la liste des tests à faire en jeu (`TESTS.md` du dossier du serveur).
5. Mettre à jour GitHub et le site documentaire.
