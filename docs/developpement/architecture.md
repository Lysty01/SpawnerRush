# Architecture

## Principes

- **Un plugin indépendant par domaine fonctionnel.** Un module Gradle = un plugin = un JAR. Aucun monolithe.
- **SR-Core reste léger** : configuration, pool MariaDB, services communs. Aucun gameplay.
- Les autres plugins déclarent `depend: [SpawnerRush-Core]` et récupèrent la base via le service `Database`.
- **Simplicité** : ce sont des plugins Minecraft, pas un moteur de jeu.

## Modules

```
SpawnerRush/
├── spawnerrush-core/       SR-Core : configuration, pool MariaDB, services
├── spawnerrush-economy/    SR-Economy : comptes, transactions, Vault, PlaceholderAPI
├── spawnerrush-spawners/   SR-Spawners : spawners, fusion, vol, collecteurs
├── spawnerrush-spawn/      SR-Spawn : /spawn, retour sécurisé au spawn officiel
├── assets/                 ressources graphiques (direction artistique validée)
├── docs/                   sources Markdown de la documentation (français)
├── site/                   site documentaire privé
└── .github/workflows/      CI : compilation + tests avec MariaDB
```

## Dépendances entre plugins

```
SR-Spawners ──▶ SR-Economy ──▶ SR-Core
     └────────────────────────▶ SR-Core
SR-Spawn ──────────────────────▶ SR-Core
```

Aucune dépendance circulaire. Les services sont échangés par le ServicesManager de Bukkit (`Database`, `EconomyService`, `SpawnerAccessPolicy`).

## Pile technique

| Élément | Choix |
|---------|-------|
| Serveur | Paper 1.21.11, `plugin.yml` |
| Langage | Java 21 |
| Build | Gradle 9 (wrapper, Kotlin DSL) |
| Base de données | MariaDB, pool HikariCP partagé |
| Bibliothèques | Téléchargées par Paper (`libraries` dans `plugin.yml`), pas de JAR « fat » |
| Messages | MiniMessage (Adventure, inclus dans Paper) |
| Tests | JUnit 5, contre une vraie base MariaDB |

## Conventions

- Package racine : `fr.helix.spawnerrush.<module>`.
- Tables : `sr_<module>_<nom>`. Migrations versionnées via `SchemaMigrator`.
- Objets uniques (spawners, collecteurs) : UUID stocké dans le PersistentDataContainer de l'objet et du bloc ; la base fait foi.
- Production : calculée à partir d'horodatages persistants, jamais par une tâche périodique.
- Tests base de données : exécutés un module après l'autre (verrou Gradle `testDatabaseLock`), car ils partagent `spawnerrush_test`.
- Code et commentaires : commentaires en français, identifiants en anglais.
- Textes en jeu en anglais, dans `messages.yml`, modifiables par le serveur.
- Aucune interface graphique sans maquette validée fournie par la direction artistique.
