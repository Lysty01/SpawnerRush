# Changelog

Toutes les modifications notables du projet sont listées ici.
Format : [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/). Versions : [SemVer](https://semver.org/lang/fr/).

## [0.3.0] — Non publiée

Phase 2 : SR-Spawners & Collectors. Développée et testée automatiquement ; tests en jeu à faire (voir le [rapport de développement](docs/validation/phase-2.md)).

### Ajouté — SR-Spawners (nouveau plugin)
- Obtention de spawners en tuant des mobs apparus naturellement : exactement un spawner du type du mob à chaque kill éligible (100 %, quelle que soit la rareté, sans bonus Looting), protection de 10 s pour le tueur, exclusion des mobs de spawners, d'œufs, de reproduction, de commandes, etc.
- Boss, raids et Trial Spawners isolés et désactivés par défaut.
- Six raretés configurables (Common à Mythic), valeurs provisoires du cahier des charges, surcharges par mob.
- Production d'argent uniquement, ×1,5 par niveau, calculée à partir d'horodatages persistants : hors ligne et chunks déchargés compris, sans tâche de fond ni chargement de chunk.
- Menu fonctionnel temporaire du spawner (type, rareté, niveau, production horaire, argent, collecteur) et récupération sécurisée vers SR-Economy.
- Fusion de deux spawners de même type et niveau en table de craft, argent additionné, sécurisée contre les shift-clics et les opérations concurrentes.
- Casse à la pioche et vol : type, rareté, niveau et argent conservés, pas de production sous forme d'objet.
- Collecteurs : un par chunk, raccordement automatique des spawners du propriétaire, collecte hors ligne, stockage virtuel, récupérables et volables.
- Commandes `/srspawner give|inspect|list|history|reload` et `/srcollector give|inspect|list|history`, une permission par sous-commande.
- Journal de toutes les opérations (`sr_spawner_events`) et outils de diagnostic.
- Point d'intégration `SpawnerAccessPolicy` pour le futur SR-Factions.

### Ajouté — SR-Economy
- API `depositUpTo` : crédit d'un joueur dans la transaction d'un autre plugin, plafonné et historisé.
- `EconomyService` publié dans le ServicesManager.
- Types de transaction `SPAWNER_CLAIM` et `COLLECTOR_CLAIM`.

### Ajouté — Monde spawn (serveur de dev)
- Spawn officiel Skyrald v2 importé comme monde indépendant `spawn` (Multiverse-Core 5.8.2), reconstruit à partir du schéma 1.21.11 car la map d'origine est en Minecraft 26.2.
- Protections WorldGuard 7.0.17 : PvP, construction, destruction, explosions, apparition des mobs, feu et évolution du décor désactivés.
- SR-Spawners : `spawner.disabled-worlds` (par défaut `[spawn]`) interdit la pose de spawners et de collecteurs.
- Documentation : `docs/developpement/monde-spawn.md`.

### Ajouté — SR-Spawn (nouveau plugin)
- Commande `/spawn` pour tous : téléportation au spawn officiel après 5 secondes, annulée par un déplacement ou des dégâts. `/spawn <joueur>` et `/spawn reload` pour les administrateurs.
- Retour au spawn à la reconnexion si le monde enregistré a été supprimé ou régénéré, ou si la position est dangereuse.
- Sauvetage du vide : un joueur qui tombe sous l'île du spawn est ramené au point de spawn avant de mourir.
- Point d'intégration `SpawnTeleportGuard` pour interdire `/spawn` en combat (futur Combat Tag).

### Corrigé — tests manuels du spawn
- Message « Missing message: disabled-world » à la pose d'un spawner ou d'un collecteur au spawn. Cause : un `messages.yml` créé par une version précédente, et une lecture qui ignorait les valeurs du JAR. Deux messages distincts : « You cannot place spawners in this world. » et « You cannot place collectors in this world. ».
- Les nouvelles clés de message sont désormais ajoutées automatiquement aux `messages.yml` existants, sans écraser les personnalisations (SR-Core, tous les plugins).
- Perte d'inventaire en passant par le spawn. Cause : la mort dans le vide autour de l'île, et non une séparation des données par monde (les données des joueurs sont communes à tous les mondes). Correction : sauvetage du vide (SR-Spawn) et `keep_inventory` au spawn uniquement.
- Les joueurs pouvaient casser fleurs et cultures et ouvrir les trappes. Protection intégrale du spawn par WorldGuard : 25 drapeaux supplémentaires (interactions, piétinement, liquides, cultures, explosions…) et une liste noire (trappes, poudre d'os, seaux, briquet).
- Contournement des protections du spawn réservé à une permission dédiée (`worldguard.region.bypass.spawn`, groupe LuckPerms `spawn-builder`) : la permission `*` et le statut d'opérateur ne suffisent plus.
- Réapparition au spawn officiel en l'absence de lit ou d'ancre valide (Multiverse-Core `respawn-world`).

### Corrigé — empilement et fusion des spawners (tests en jeu, 2026-12-02)
- Les spawners identiques ne s'empilaient pas. Cause : un identifiant unique (UUID) dans chaque objet. Les spawners vides (moins de 0,01 $) deviennent des objets sans identifiant, définis par leur type, leur rareté et leur niveau, empilables jusqu'à 64. Un spawner qui contient de l'argent reste individuel.
- La fusion ne fonctionnait pas en jeu. Causes : table de craft seulement (interdite au spawn par WorldGuard), objets à l'unité seulement, niveau limité à 100. La fusion fonctionne désormais dans la table de craft et la grille 2×2, depuis une pile ou deux cases, sans niveau maximum ; chaque action consomme exactement deux spawners (clic, shift-clic, touche numérique, Ctrl+Q).
- Sécurité : chaque spawner garde sa ligne en base. Poser ou fusionner un objet empilable consomme une ligne `STACKED` (`FOR UPDATE SKIP LOCKED`) : un objet copié ne crée jamais de spawner en plus, il est refusé et retiré.
- Anciens objets convertis automatiquement à la connexion et à la fermeture d'inventaire, sans perte de spawner ni d'argent. Migration 2 : index `idx_sr_spawners_stack`.
- `config.yml` : `limits.max-level` supprimé (signalé au démarrage s'il reste). Message `invalid-level` remplacé par `invalid-level-min`.
- **Contrat de données** : nouvel état `STACKED` dans `sr_spawners.state` (spawner vide en inventaire, `owner_uuid` vide). Voir `docs/developpement/contrat-donnees.md`.
- Inchangés : valeurs de production et multiplicateur ×1,5.

### Ajouté — SR-Core
- `Messages.rawList` et `Messages.parse` pour les textes sur plusieurs lignes.

### Modifié — règle de drop (définitive, 2026-12-02)
- Le drop des spawners passe à 100 % pour tous les mobs naturels éligibles, indépendamment de leur rareté : chaque mob tué donne exactement un spawner de son type.
- Le bonus Looting propre aux drops de spawners est supprimé.
- `config.yml` : clés `drop-chance` (raretés et mobs) et `drops.looting-bonus-per-level` supprimées. Dans un ancien fichier, elles sont ignorées avec un avertissement au démarrage.
- Inchangé : exclusion des mobs générés artificiellement, protection de 10 s, boss / raids / Trial Spawners désactivés, valeurs de production et multiplicateur de fusion (×1,5), en attente de la révision de l'équilibrage économique.

### Modifié
- Les tests base de données des différents modules ne s'exécutent plus en parallèle (ils partagent la même base de test).

### Tests
- 84 tests automatisés, dont 14 de régression pour l'empilement et la fusion ; scénarios vérifiés sur un vrai serveur Paper avec un joueur simulé (36/36).
- 70 tests automatisés (57 + 13 de régression : clés de messages des 4 plugins, fusion des messages, SR-Spawn, drop à 100 % et anciennes clés de drop).
- 57 tests automatisés contre MariaDB, dont 30 pour SR-Spawners : concurrence (récupérations, poses, fusions), duplication, vol, collecteurs, limites, redémarrage, coupure MariaDB.
- Démarrage vérifié sur Paper 1.21.11 avec LuckPerms, Vault et PlaceholderAPI.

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
