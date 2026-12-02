# Rapport de développement — Phase 2 (SR-Spawners & Collectors)

| | |
|---|---|
| Date | 2026-11-29 |
| Version | 0.3.0-SNAPSHOT |
| Branche | `feature/phase2-spawners-collectors` |
| Environnement de test | Paper 1.21.11, Java 21, MariaDB 11.4.14, LuckPerms 5.5.93, Vault 1.7.3, PlaceholderAPI 2.12.3 |
| État | **Développé et testé automatiquement. Tests en jeu à faire par le fondateur.** |

## 1. Ce qui a été développé

| Élément | Détail |
|---------|--------|
| Nouveau module | `spawnerrush-spawners` (plugin `SpawnerRush-Spawners`), dépend de SR-Core et SR-Economy, sans dépendance circulaire |
| Obtention | Drop sur les mobs apparus naturellement : exactement un spawner par kill éligible (100 %, règle définitive du 2026-12-02, sans bonus Looting), protection de 10 s pour le tueur, boss, raids et Trial Spawners isolés et désactivés |
| Raretés | 6 raretés, valeurs du cahier des charges, toutes dans `config.yml` (surcharges possibles par mob) |
| Production | Argent uniquement, ×1,5 par niveau, calculée à partir d'horodatages en base (hors ligne et chunks déchargés compris), aucune tâche de fond, aucun chunk chargé |
| Menus | Spawner et collecteur : **menus fonctionnels temporaires**, 54 cases, emplacements configurables |
| Récupération | Crédit du solde SR-Economy dans la même transaction que la remise à zéro, historisé (`SPAWNER_CLAIM`, `COLLECTOR_CLAIM`) |
| Fusion | Deux spawners de même type et niveau dans une table de craft → niveau supérieur, argent additionné, aucun coût |
| Vol | Casse à la pioche, conservation de toutes les données, nouveau propriétaire à la pose, pas de production sous forme d'objet |
| Collecteurs | Un par chunk, raccordement automatique, collecte hors ligne, stockage virtuel, jamais de versement automatique, récupérable et volable |
| Administration | `/srspawner give / inspect / list / history / reload`, `/srcollector give / inspect / list / history`, une permission par sous-commande |
| Traçabilité | Table `sr_spawner_events` : chaque création, pose, casse, raccordement, récupération, fusion et refus d'objet invalide |
| SR-Factions | Point d'intégration `SpawnerAccessPolicy` (récupération, casse, pose), sans développer les factions |
| SR-Economy | Nouvelle API `depositUpTo` (crédit dans la transaction d'un autre plugin) et service publié |

## 2. Sécurité

| Exigence | Mise en œuvre | Vérification |
|----------|---------------|--------------|
| Duplication d'objets | UUID par objet ; passage ITEM → PLACED ou ITEM → MERGED une seule fois (mise à jour conditionnelle + verrou) | Test : 8 poses simultanées → 1 ; objet déjà posé ou fusionné refusé |
| Identifiants vérifiés côté serveur | La base fait foi ; les données inscrites sur l'objet ne servent qu'à l'affichage | Test : identifiant inventé refusé (NOT_FOUND) |
| Double récupération | Verrou de ligne + crédit dans la même transaction | Test : 20 récupérations simultanées → payé une fois |
| Double placement / double casse | Verrou mémoire par objet + état en base + position unique | Test : position occupée refusée, double casse refusée |
| Fusion concurrente | Deux identifiants verrouillés dans un ordre fixe, consommés ensemble | Test : 8 fusions simultanées → 1 |
| Bloc copié (créatif) | Identifiant retiré du bloc copié ; casse refusée si la position ne correspond pas | Test : casse à une autre position refusée (MISMATCH) |
| Transactions atomiques | Toute opération = une transaction ; interblocage MariaDB → nouvelle tentative (3 max) | Tests de concurrence sans erreur |
| Coupure MariaDB | Erreur renvoyée, rien n'est modifié ; le bloc reste en place, l'objet est rendu | Test : pool fermé → statut ERROR, données intactes |
| Crash / redémarrage | Aucune donnée en mémoire seule | Test : redémarrage du pool → données identiques |
| Traçabilité de l'argent | Historique SR-Economy + journal des spawners | Test : chaque opération journalisée |
| Thread principal | Toutes les requêtes sur l'exécuteur de SR-Core ; le monde n'est modifié qu'après la réponse | Revue de code |
| Dépassements numériques | Niveau max. technique 100, stock max. technique 10^18, DECIMAL(30,6), arrondi vers le bas | Test des limites |

**Capacité :** l'architecture (aucune tâche périodique, requêtes indexées, calcul à la demande) est pensée pour plusieurs centaines de joueurs. **Aucun test de charge n'a été réalisé** : cette capacité n'est pas validée.

## 3. Tests automatisés

57 tests, 0 échec, 0 ignoré, contre une vraie base MariaDB (CI et serveur de dev).

| Module | Tests | Couverture principale |
|--------|------:|-----------------------|
| SR-Core | 6 | Pool, transactions, migrations |
| SR-Economy | 21 | Phase 1 + nouvelle API `depositUpTo` (plafond, historique, annulation avec l'appelant) |
| SR-Spawners | 30 | Production (en ligne, hors ligne, 3 jours), niveaux, drop à 100 % sans Looting, exclusions de drop, cas spéciaux, placement unique, position occupée, casse et vol, fusion (règles, conservation, concurrence), collecteurs (raccordement, SAME_OWNER, un par chunk, collecte, vol du collecteur, casse d'un spawner relié), limites techniques, redémarrage, coupure MariaDB, rechargement, journal, permissions |

Régression phase 1 : tous les tests de la phase 1 passent toujours.

## 4. Tests sur le serveur Paper

| Vérification | Résultat |
|--------------|----------|
| Démarrage : LuckPerms, Vault, PlaceholderAPI, SR-Core, SR-Economy, SR-Spawners | ✅ sans erreur (copie du serveur de dev) |
| Création des tables `sr_spawners`, `sr_collectors`, `sr_spawner_events` | ✅ |
| Commandes console : aide, `give` sur un joueur hors ligne, `list`, `inspect`, `history`, `reload` | ✅ |
| Drop, pose, casse, menus, fusion, collecteurs **en jeu** | ⏳ demandent un vrai joueur : voir le protocole ci-dessous |

Le serveur de dev tournait pendant le développement. Les nouveaux JARs y sont déployés et se chargeront au prochain redémarrage.

## 5. Protocole de tests manuels

Prérequis : arrêter le serveur (`stop`), relancer `start.bat`, vérifier dans la console « SpawnerRush Spawners 0.3.0-SNAPSHOT enabled ». Compte A = administrateur, compte B = joueur standard.

| # | Test | Étapes | Attendu |
|---|------|--------|---------|
| S1 | Obtention admin | A : `/srspawner give A zombie` | Un « Zombie Spawner » niveau 1 dans l'inventaire |
| S2 | Pose | A pose le spawner | Message de pose, le spawner affiche un zombie, **aucun mob n'apparaît** |
| S3 | Menu | Clic droit | Menu temporaire : type, rareté, niveau 1, 300 $/h, argent stocké, « Not connected » |
| S4 | Production | Attendre 2 min, rouvrir | Environ 10 $ stockés |
| S5 | Récupération | Bouton « Claim » | Solde +10 $ (`/balance`), stock à 0 |
| S6 | Double clic | Cliquer très vite plusieurs fois sur « Claim » | Un seul crédit |
| S7 | Hors ligne | A se déconnecte 5 min puis revient | Environ 25 $ stockés |
| S8 | Casse | A casse le spawner à la pioche | Objet avec le niveau et l'argent stocké dans sa description |
| S9 | Sans pioche | Casser à la main | Refusé : « You need a pickaxe » |
| S10 | Pas de production en objet | Garder l'objet 3 min, le reposer | Argent identique à celui de la casse |
| S11 | Vol | B casse le spawner de A, le repose, ouvre le menu | B est propriétaire ; B récupère l'argent ; A ne peut plus le récupérer |
| S12 | Drop naturel | Tuer plusieurs mobs naturels de raretés différentes (ex. zombie, araignée, enderman) | Chaque kill donne exactement un spawner du type du mob ; message « A Zombie Spawner dropped! » |
| S13 | Protection 10 s | B tente de ramasser le spawner tombé du kill de A | Impossible pendant 10 s, puis possible |
| S14 | Exclusions | Tuer un zombie d'œuf (`spawn egg`), un mob de spawner vanilla, un animal issu de reproduction | Aucun spawner |
| S15 | Sans Looting | Tuer un mob naturel avec une épée Looting III | Exactement un spawner, comme sans Looting |
| S16 | Fusion | `/srspawner give A zombie 1 2`, poser les 2 dans une table de craft | Aperçu « Zombie Spawner (level 2) » ; en le prenant : un spawner niveau 2, 450 $/h, argent additionné |
| S17 | Fusion refusée | Zombie niveau 1 + Squelette niveau 1 ; ou niveau 1 + niveau 2 | Aucun résultat |
| S18 | Fusion shift-clic | Refaire S16 en shift-clic | Un seul spawner niveau 2, grille vide |
| S19 | Collecteur | A : `/srcollector give A`, poser le collecteur dans un chunk avec des spawners de A | « N spawner(s) connected » ; menu spawner : « Connected to a collector » |
| S20 | Un par chunk | Poser un second collecteur dans le même chunk | Refusé, collecteur rendu |
| S21 | Raccordement auto | Poser un nouveau spawner de A dans le chunk | « connected to the collector of this chunk » |
| S22 | Collecte | Attendre 2 min, ouvrir le collecteur, « Claim » | Production de tous les spawners reliés créditée |
| S23 | Spawner de B | B pose un spawner dans le chunk du collecteur de A | Non relié (réglage SAME_OWNER) |
| S24 | Vol du collecteur | B casse le collecteur de A, le repose ailleurs, récupère | Argent conservé et récupéré par B ; les spawners de A ne sont plus reliés |
| S25 | Persistance | `stop`, `start.bat`, rouvrir spawners et collecteur | Tout est conservé, production comptée pendant l'arrêt |
| S26 | Permissions | B (joueur standard) : `/srspawner give`, `/srcollector inspect` | Refusés |
| S27 | Diagnostic | A : `/srspawner inspect` (en visant), `/srspawner list A`, `/srspawner history <id>` | Fiches et journal cohérents |
| S28 | Explosion | TNT à côté d'un spawner et d'un collecteur | Ils restent en place |
| S29 | Coupure MariaDB | Serveur lancé, fermer la fenêtre « Spawner Rush DEV - MariaDB », puis casser un spawner et cliquer « Claim » ; relancer MariaDB avec `tools\db-start.bat` | Message d'erreur, bloc et argent intacts ; après le redémarrage de MariaDB, tout refonctionne sans redémarrer le serveur |

## 6. Points ouverts

- Valeurs d'équilibrage provisoires (raretés, chances, production).
- Règles provisoires configurables : accès à la récupération, raccordement au collecteur, raisons d'apparition, pioche requise (voir [SR-Spawners](../plugins/spawners.md#choix-provisoires-à-valider)).
- Prix du collecteur en boutique, recette de craft et collecteur offert aux factions : à valider.
- Interfaces finales : en attente des maquettes et ressources de la direction artistique (architecture 54 cases et Oraxen prévue).
- Cas limite connu : si le serveur s'arrête pendant les quelques millisecondes entre la validation en base d'une casse et la remise de l'objet, l'objet n'est pas remis. Il n'y a jamais de duplication : la base indique le spawner « en objet », et le bloc resté en place est retiré sans rien lâcher au prochain coup de pioche. Le journal (`/srspawner history <id>`) permet à un administrateur de le recréer avec `/srspawner give`.

## 7. Spawn officiel et correctifs (2026-11-30)

### Tests manuels du spawn (fondateur)

| # | Test | Résultat |
|---|------|----------|
| SP1–SP7 | Rejoindre le spawn, construction intacte, protections, PvP, spawner interdit, mobs, retour en survie | ✅ 7/7 pour les protections principales |

Problèmes relevés puis corrigés :

| Problème | Cause exacte | Correction |
|----------|--------------|------------|
| « Missing message: disabled-world » | `messages.yml` créé par une version précédente ; la lecture n'utilisait pas les valeurs du JAR | Lecture corrigée, ajout automatique des nouvelles clés, deux messages distincts (spawners, collecteurs) |
| Trappes, fleurs, cultures modifiables | Drapeaux `use`/`interact` autorisés, piétinement et objets non couverts | 25 drapeaux WorldGuard supplémentaires et une liste noire (trappes, poudre d'os, seaux, briquet) |
| Inventaire perdu entre le spawn et la survie | Mort dans le vide autour de l'île (journal : « fell out of the world ») ; aucune séparation des données par monde | Sauvetage du vide (SR-Spawn) et `keep_inventory` au spawn |
| Contournement par `*` ou opérateur | Aucune permission dédiée | `worldguard.region.bypass.spawn`, uniquement via le groupe `spawn-builder` |

### Vérifications automatiques (serveur de dev, serveur réel)

| Vérification | Résultat |
|--------------|----------|
| 70 tests automatisés, dont 13 de régression (clés de messages des 4 plugins, fusion des messages, SR-Spawn, drop à 100 % et anciennes clés de drop) | ✅ |
| Démarrage : 10 plugins, aucune erreur | ✅ |
| « Added 2 new key(s) to messages.yml (existing values kept) » pour SR-Economy et SR-Spawners | ✅ |
| Drapeaux WorldGuard appliqués sur `__global__` du monde `spawn` | ✅ |
| `keep_inventory` : true au spawn, inchangé dans `world` | ✅ |
| `respawn-world: spawn` sur `world`, `world_nether`, `world_the_end` | ✅ |
| `worldguard.region.bypass.spawn` : false pour `default` et `admin`, true pour `spawn-builder` | ✅ |
| Sauvegarde complète avant intervention, fiches joueurs sauvegardées à part | ✅ |

### Nouveaux tests en jeu à faire

Compte standard = sans opérateur, sans `spawn-builder` (`deop <pseudo>` et vérifier `lp user <pseudo> info`).

| # | Test | Étapes | Attendu |
|---|------|--------|---------|
| SP8 | Nouveau joueur | Arrêter le serveur, mettre de côté `world\playerdata\<uuid>.dat` d'un compte, redémarrer, se connecter | Arrivée directe au spawn (0.5, 83, 0.5), en aventure |
| SP9 | Reconnexion | Se déconnecter dans `world`, se reconnecter | Même position, en survie |
| SP10 | `/spawn` | Taper `/spawn` et attendre 5 s | Téléportation au spawn, « Welcome to the spawn! » |
| SP11 | Annulation | `/spawn` puis bouger, ou recevoir des dégâts | « Teleport cancelled » |
| SP12 | Réapparition | Mourir dans `world` sans lit | Réapparition au spawn |
| SP13 | Réapparition au lit | Dormir dans un lit dans `world`, mourir | Réapparition au lit |
| SP14 | Chute dans le vide | Sauter de l'île du spawn | Retour au point de spawn, inventaire intact |
| SP15 | Protection intégrale (compte standard) | Casser une fleur, récolter, piétiner une terre labourée, poudre d'os, seau, briquet, ouvrir porte, trappe, portillon, coffre, tonneau, bouton, levier, cadre, tableau, porte-armure | Tout est refusé |
| SP16 | Contournement | `lp user <pseudo> parent add spawn-builder`, modifier un bloc, puis `parent remove` | Autorisé avec le groupe, refusé sans |
| SP17 | Données partagées | Inventaire, armure, seconde main, Ender Chest, XP, vie, faim, effet de potion ; aller-retour spawn ↔ world ↔ nether | Tout est identique ; aventure au spawn, survie ailleurs |
| SP18 | Persistance | Se déconnecter, redémarrer le serveur, revenir | Données identiques |
| SP19 | Messages | Poser un spawner puis un collecteur au spawn | « You cannot place spawners / collectors in this world. » avec le préfixe SR |
