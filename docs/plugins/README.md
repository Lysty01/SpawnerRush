# Plugins

Un plugin indépendant par domaine fonctionnel. Un module Gradle produit un JAR.

| Plugin | Module | Rôle | Dépend de | État |
|--------|--------|------|-----------|------|
| [SR-Core](core.md) (`SpawnerRush-Core`) | `spawnerrush-core` | Socle : configuration, pool MariaDB, services communs | — | 0.2.0 |
| [SR-Economy](economy.md) (`SpawnerRush-Economy`) | `spawnerrush-economy` | Comptes, soldes, transactions, Vault, PlaceholderAPI | SR-Core | 0.2.0 |
