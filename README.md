# Spawner Rush

[![Build](https://github.com/Lysty01/SpawnerRush/actions/workflows/build.yml/badge.svg)](https://github.com/Lysty01/SpawnerRush/actions/workflows/build.yml)

Suite de plugins Paper indépendants pour le serveur Minecraft **Spawner Rush**.

> État : **phase 2, spawners et collecteurs (en test)**. Voir la [ROADMAP](ROADMAP.md).

## Plugins

| Plugin | Module | Rôle |
|--------|--------|------|
| SR-Core (`SpawnerRush-Core`) | `spawnerrush-core` | Configuration, pool MariaDB partagé, services communs. Aucun gameplay. |
| SR-Economy (`SpawnerRush-Economy`) | `spawnerrush-economy` | Comptes, soldes MariaDB, `/balance` `/pay` `/baltop` `/eco`, Vault, PlaceholderAPI. |
| SR-Spawners (`SpawnerRush-Spawners`) | `spawnerrush-spawners` | Spawners producteurs d'argent, fusion, vol, collecteurs automatiques, `/srspawner` `/srcollector`. |
| SR-Spawn (`SpawnerRush-Spawn`) | `spawnerrush-spawn` | `/spawn` avec délai, retour sécurisé au spawn officiel. |

Un module Gradle = un plugin = un JAR. Aucun plugin monolithique.

## Environnement

| Composant | Version / rôle |
|-----------|----------------|
| Paper | 1.21.11 |
| Java | 21 |
| Build | Gradle (wrapper, Kotlin DSL) |
| Base de données | MariaDB (pool HikariCP) |
| Économie | Vault |
| Placeholders | PlaceholderAPI |
| Permissions | LuckPerms |
| Objets / pack | Oraxen (plus tard) |

## Arborescence

```
SpawnerRush/
├── spawnerrush-core/       SR-Core
├── spawnerrush-economy/    SR-Economy
├── spawnerrush-spawners/   SR-Spawners
├── spawnerrush-spawn/      SR-Spawn
├── assets/                 ressources graphiques (direction artistique)
├── docs/                   documentation Markdown (français)
├── site/                   site documentaire privé
└── .github/workflows/      CI : compilation + tests avec MariaDB
```

## Compilation

```bash
./gradlew build
```

Les JARs sont dans `<module>/build/libs/`. Ils sont aussi téléchargeables depuis chaque exécution GitHub Actions (artefact `spawnerrush-plugins`).

Tests base de données en local : définir `SR_TEST_DB_URL` (ex. `jdbc:mariadb://127.0.0.1:3306/spawnerrush_test`), `SR_TEST_DB_USER` et `SR_TEST_DB_PASSWORD`. Sans ces variables, ces tests sont ignorés. La CI les exécute toujours.

## Documentation

- Site documentaire privé : https://claude.ai/artifact/VTtT7UTUkG8c2X4ckJUqNB (accès sur invitation)
- Sources Markdown : [`docs/`](docs/README.md)
- [CHANGELOG](CHANGELOG.md) · [ROADMAP](ROADMAP.md) · [Contribuer](CONTRIBUTING.md)

## Équipe

| Rôle | Responsable |
|------|-------------|
| Développement, intégration, tests, GitHub, documentation | Claude |
| Direction artistique, UI/UX, maquettes, ressources graphiques | ChatGPT |
| Validation et tests en jeu | Fondateur |
