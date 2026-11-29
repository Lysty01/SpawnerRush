# Changelog

Toutes les modifications notables du projet sont listées ici.
Format : [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/). Versions : [SemVer](https://semver.org/lang/fr/).

## [0.2.0] — Non publiée

Phase 1 : socle et économie. **Validée par le fondateur le 2026-11-29** (13/13 tests manuels, voir le [rapport de validation](docs/validation/phase-1.md)).

### Ajouté — SR-Core
- Pool de connexions MariaDB partagé (HikariCP), publié comme service Bukkit `Database`.
- Exécuteur dédié aux requêtes (`SpawnerRush-DB-n`) et aides `withConnection`, `inTransaction`, `supplyAsync`, `transactionAsync`.
- Migrations de schéma versionnées par module (`SchemaMigrator`, table `sr_schema_versions`).
- Services communs `ConfigFile` (fichiers YAML avec valeurs par défaut) et `Messages` (MiniMessage, balise `<prefix>`).
- Commande `/srcore status|reload`, permission `spawnerrush.core.admin`.
- Démarrage et arrêt propres : désactivation claire si MariaDB est injoignable, attente des requêtes en cours avant la fermeture du pool.
- HikariCP et le pilote MariaDB sont téléchargés par Paper (`libraries`) : JAR léger.

### Ajouté — SR-Economy (nouveau plugin)
- Comptes économiques créés à la première connexion, solde initial configurable (0 par défaut).
- Soldes enregistrés dans MariaDB (`sr_eco_accounts`), historique complet (`sr_eco_transactions`).
- Dépôts, retraits et transferts atomiques : contrainte `CHECK` anti-solde négatif, verrouillage ordonné anti-interblocage, plafond `max-balance`, arrondi vers le bas.
- Commandes `/balance`, `/pay`, `/baltop`, `/eco give|take|set|reset|history|reload`, avec une permission par commande et par sous-commande.
- Montants abrégés acceptés : `2k`, `1.5m`, `3b`.
- Fournisseur Vault (priorité la plus haute).
- Placeholders PlaceholderAPI `%sreco_balance%`, `%sreco_rank%`, `%sreco_top_<n>_name%`, etc.
- Messages en jeu en anglais, modifiables dans `messages.yml`.

### Modifié
- Toute la documentation passe en français (README, CHANGELOG, ROADMAP, `docs/`, site documentaire).
- La CI démarre un conteneur MariaDB 11.4 et échoue si un test base de données est ignoré.

### Ajouté — Outillage
- Serveur de développement local documenté (`docs/developpement/serveur-dev.md`) : Paper 1.21.11, MariaDB, LuckPerms, Vault, PlaceholderAPI, scripts de démarrage, sauvegarde et déploiement.

### Corrigé
- Gradle ne réutilise plus un résultat de tests en cache obtenu sans base de données : l'URL de la base de test fait partie des entrées de la tâche `test`.

### Tests
- Validation manuelle en jeu avec deux vrais comptes : 13/13 tests réussis, masse monétaire vérifiée en base, aucun bug.
- Placeholders vérifiés en jeu dans un scoreboard temporaire de test (TAB 6.2.1, serveur de dev uniquement, retiré après le test, pas l'interface définitive).
- 26 tests automatisés : transactions, persistance après redémarrage, 50 retraits simultanés, 400 transferts simultanés, montants invalides, permissions déclarées.
- Test sur un vrai serveur Paper 1.21.11 avec Vault 1.7.3 et PlaceholderAPI 2.11.6 : chargement, commandes, Vault, placeholders, redémarrage, base injoignable.

## [0.1.0] — 2026-11-29

Initialisation du projet.

### Ajouté
- Projet Gradle multimodule (Java 21, API Paper 1.21.11, wrapper Gradle).
- Module `spawnerrush-core` : squelette de plugin vide.
- CI GitHub Actions : compilation, tests, JARs en artefacts.
- Site documentaire privé et dossier `docs/`.
- Dossiers `assets/` pour les ressources graphiques, key art validé dans `assets/branding/`.
- README, CHANGELOG, ROADMAP, CONTRIBUTING, modèle de Pull Request.
