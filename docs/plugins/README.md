# Plugins

Un plugin indépendant par domaine fonctionnel. Un module Gradle produit un JAR.

| Plugin | Module | Rôle | Dépend de | État |
|--------|--------|------|-----------|------|
| [SR-Core](core.md) (`SpawnerRush-Core`) | `spawnerrush-core` | Socle : configuration, pool MariaDB, services communs | — | 0.3.0 |
| [SR-Economy](economy.md) (`SpawnerRush-Economy`) | `spawnerrush-economy` | Comptes, soldes, transactions, Vault, PlaceholderAPI | SR-Core | 0.3.0 |
| [SR-Spawners](spawners.md) (`SpawnerRush-Spawners`) | `spawnerrush-spawners` | Spawners producteurs d'argent, fusion, vol, collecteurs | SR-Core, SR-Economy | 0.3.0, en test |
| [SR-Spawn](spawn.md) (`SpawnerRush-Spawn`) | `spawnerrush-spawn` | `/spawn` avec délai, retour au spawn si position invalide ou chute dans le vide | SR-Core | 0.3.0, en test |

Graphe des dépendances (sans cycle) : `SR-Spawners → SR-Economy → SR-Core`, et `SR-Spawners → SR-Core`.
