# Monde spawn officiel (Skyrald v2)

Le spawn officiel est un monde indépendant nommé `spawn`, géré par Multiverse-Core et protégé par WorldGuard.

> La map n'est **pas** publiée dans ce dépôt public. Ses fichiers sources restent sur le PC de développement (`Helix DEV\Assets\Spawn`).

## 1. Analyse de compatibilité

| Source fournie | Version | Compatible Paper 1.21.11 ? |
|----------------|---------|----------------------------|
| Monde `Skyblock Spawn Skyrald v2` | Minecraft **26.2** (DataVersion 4903), créé sous Fabric (mods Axiom, Voxy, XaeroMap) | **Non.** Minecraft ne sait pas ramener un monde vers une version plus ancienne (1.21.11 = DataVersion 4671). |
| Schéma `Skyrald26+.schem` | DataVersion **4671 = 1.21.11**, export FastAsyncWorldEdit 2.15.2 | **Oui**, format exact du serveur |
| Schéma `Skyrald1.21.5.schem` | DataVersion 4325 (1.21.5) | Oui, mais nécessite une mise à niveau : non utilisé |

Contenu vérifié du schéma utilisé : 1001 × 370 × 1001 blocs, 14 530 blocs à données (pancartes, tonneaux, bibliothèques, coffres, chaudrons, crânes…).

Le monde d'origine ne contient **aucune entité** (fichiers d'entités vides). Le schéma ne contient pas de biomes : le monde `spawn` utilise le biome `the_void`.

## 2. Méthode d'import

1. Sauvegarde complète du serveur de dev (mondes, plugins, base MariaDB) avec `backup.bat`.
2. Sur une **copie** du serveur, création d'un monde vide (void) :
   ```
   mv create spawn normal --world-type flat --generator-settings {"layers":[{"block":"minecraft:air","height":1}],"biome":"minecraft:the_void","features":false} --no-structures --no-adjust-spawn
   ```
3. Collage du schéma `Skyrald26+.schem` en **(0, 83, 0)**, ce qui conserve les hauteurs d'origine (y −58 à 311) : 72 487 299 blocs posés en 11 s par FastAsyncWorldEdit. Seuls les blocs non vides sont collés.
4. Configuration (voir ci-dessous), puis copie du dossier `spawn` et des configurations vers le serveur de dev.

Fichiers **exclus** : le monde 26.2 n'a pas été copié. Aucun fichier client (Voxy, XaeroMap, `icon.png`, `essential-world-settings.json`) et aucune donnée de joueur (`players/` : inventaires, statistiques, progrès) ne se retrouvent sur le serveur. Le monde `spawn` ne contient que les blocs reconstruits.

## 3. Plugins ajoutés

| Plugin | Version | Rôle | Source |
|--------|---------|------|--------|
| Multiverse-Core | 5.8.2 | Gestion des mondes, point d'apparition, arrivée des nouveaux joueurs | Modrinth (équipe Multiverse), SHA-512 vérifié |
| FastAsyncWorldEdit | 2.16.3 | Collage du schéma ; fournit l'API WorldEdit requise par WorldGuard | Modrinth (IntellectualSites), SHA-512 vérifié |
| WorldGuard | 7.0.17 | Protection du monde spawn | Modrinth (EngineHub), SHA-512 vérifié |

## 4. Configuration du monde `spawn`

### Multiverse (`plugins/Multiverse-Core/worlds.yml` et `config.yml`)

| Réglage | Valeur |
|---------|--------|
| Point d'apparition | **0.5, 83, 0.5** (sol en verre orange, sous l'abri central : position de l'auteur lors de l'export) |
| Alias | `Spawn` |
| Mode de jeu | **Aventure** au spawn, **Survie** dans `world`, `world_nether`, `world_the_end` (`enforce-gamemode: true`) |
| Difficulté | Paisible |
| PvP | Désactivé |
| Faim | Ne diminue pas au spawn (la valeur est conservée) |
| Apparition des mobs (toutes catégories) | Désactivée |
| Première connexion | `first-spawn-override: true`, `first-spawn-location: spawn` |
| Reconnexion | Dernière position conservée (`enable-join-destination: false`) |
| Réapparition après une mort | Lit ou ancre valide, sinon spawn officiel (`respawn-world: spawn` sur les trois mondes de survie) |

### Règles de jeu du monde `spawn`

| Règle (noms 1.21.11) | Valeur | But |
|----------------------|--------|-----|
| `keep_inventory` | **true** | Aucune perte d'objets en cas de mort au spawn (au spawn seulement) |
| `spawn_mobs` | false | Aucune apparition naturelle |
| `mob_griefing` | false | Aucune destruction par les mobs |
| `random_tick_speed` | 0 | Décor figé : feuilles, cultures, glace, herbe |
| `fire_spread_radius_around_player` | 0 | Pas de propagation du feu |
| `spawn_patrols`, `spawn_wandering_traders`, `spawn_phantoms`, `raids` | false | Aucun événement de mobs |
| `advance_weather` | false | Météo fixe |

### WorldGuard — drapeaux de la région `__global__` du monde `spawn`

| Catégorie | Drapeaux (tous à `deny` sauf mention) |
|-----------|----------------------------------------|
| Blocs | `build`, `block-break`, `block-place` (pose et destruction de tous les blocs, fleurs, herbes et cultures, récolte comprise) |
| Interactions avec le décor | `use` (portes, trappes, portillons, boutons, leviers, plaques), `interact` (tout bloc utilisable), `chest-access` (coffres, tonneaux), `use-anvil`, `use-dripleaf`, `respawn-anchors` |
| Terres agricoles | `block-trampling` (piétinement), `soil-dry`, `moisture-change`, `crop-growth` |
| Entités du décor | `item-frame-rotation`, `entity-item-frame-destroy`, `entity-painting-destroy`, `vehicle-place`, `vehicle-destroy`, `ride`, `damage-animals` |
| Liquides | `water-flow`, `lava-flow` |
| Feu | `fire-spread`, `lava-fire`, `lighter`, `lightning` |
| Explosions | `tnt`, `creeper-explosion`, `other-explosion`, `ghast-fireball`, `enderdragon-block-damage`, `wither-damage`, `ravager-grief`, `wind-charge-burst`, `breeze-charge-explosion`, `firework-damage`, `potion-splash` |
| Évolution du décor | `leaf-decay`, `ice-melt`, `ice-form`, `snow-melt`, `snow-fall`, `frosted-ice-form`, `frosted-ice-melt`, `vine-growth`, `grass-growth`, `mushroom-growth`, `mycelium-spread`, `coral-fade`, `copper-fade`, `sculk-growth`, `rock-growth`, `enderman-grief`, `snowman-trails` |
| Mobs et combat | `mob-spawning`, `pvp` |
| Autorisé | `enderpearl` (`allow`) |

### WorldGuard — liste noire du monde `spawn` (`plugins/WorldGuard/worlds/spawn/blacklist.txt`)

| Objets | Événement | Message |
|--------|-----------|---------|
| Les 21 types de trappes (bois, fer, cuivre) | `on-interact` (ouvrir ou fermer) | `You cannot use trapdoors here.` |
| Poudre d'os, seaux (eau, lave, neige poudreuse, vide, poissons, axolotl, têtard), briquet, boule de feu | `on-use` | `You cannot use this item here.` |

La liste noire double les drapeaux pour les objets les plus sensibles, avec un message clair.

**Conservé :** les interactions avec les entités PNJ (WorldGuard ignore les PNJ de Citizens et des plugins compatibles), les menus des plugins (ouverts par commande ou par PNJ) et les portails (traverser un portail n'est pas une interaction avec un bloc).

### Permission de contournement dédiée

| Élément | Réglage LuckPerms |
|---------|-------------------|
| Permission | `worldguard.region.bypass.spawn` (contourne les drapeaux et la liste noire du monde `spawn`) |
| Groupe `default` | `worldguard.region.bypass.spawn = false`, explicite : ni la permission `*` du groupe `admin`, ni le statut d'opérateur ne suffisent |
| Groupe `spawn-builder` (poids 200) | `worldguard.region.bypass.spawn = true` |
| Donner l'accès | `lp user <pseudo> parent add spawn-builder` |
| Retirer l'accès | `lp user <pseudo> parent remove spawn-builder` |

Vérifié : `lp group admin permission check worldguard.region.bypass.spawn` → **false** ; même commande sur `spawn-builder` → **true**.

### SR-Spawners

`config.yml` → `spawner.disabled-worlds: [spawn]` : la pose de spawners et de collecteurs y est refusée pour **tout le monde**, administrateurs compris, avec un message propre à chaque objet :
- `You cannot place spawners in this world.`
- `You cannot place collectors in this world.`

Les deux messages portent le préfixe SR. Cette règle passe avant la politique d'accès, donc avant SR-Factions plus tard.

## 5. Rejoindre le spawn

| Situation | Comportement |
|-----------|--------------|
| Première connexion | Arrivée automatique au spawn officiel (Multiverse-Core) |
| Reconnexion | Dernière position conservée |
| Monde de la dernière position supprimé ou régénéré, ou position dangereuse | Envoi au spawn, avec un message (SR-Spawn) |
| Mort avec un lit ou une ancre valide | Réapparition au lit ou à l'ancre |
| Mort sans point de réapparition valide | Réapparition au spawn officiel (Multiverse-Core) |
| Chute sous l'île du spawn | Retour au point de spawn avant toute mort (SR-Spawn) |
| `/spawn` | Téléportation après 5 s, annulée par un déplacement ou des dégâts (SR-Spawn, [détails](../plugins/spawn.md)) |
| Combat (futur Combat Tag) | `/spawn` refusé, via le point d'intégration `SpawnTeleportGuard` |

## 6. Données partagées entre les mondes

**Cause du problème constaté pendant les tests** : il n'y a **aucune** séparation des données par monde. Paper garde une seule fiche par joueur (`world/playerdata/<uuid>.dat`), partagée par tous les mondes, et aucun plugin d'inventaire par monde n'est installé.

L'inventaire a disparu parce que le joueur est **tombé dans le vide autour de l'île du spawn**. Journal du serveur, 18:39:09 : « fell out of the world ». Sa fiche précédente (18:34) contenait 1 spawner et 1 collecteur, sa fiche suivante (18:39) un inventaire vide et une position de mort dans `spawn`. Les objets tombés dans le vide sont détruits par le jeu.

**Corrections :**
- **SR-Spawn** ramène au spawn tout joueur qui tombe sous l'île, avant la mort.
- **`keep_inventory`** est activé uniquement dans le monde `spawn`.

**Données partagées par tous les mondes**, actuels et futurs (Resource World compris), sans aucun réglage : inventaire, armure, seconde main, Ender Chest, expérience et niveaux, points de vie, faim et saturation, effets de potion. Seul le mode de jeu change automatiquement (Multiverse-Core).

**Règle :** n'installer aucun plugin d'inventaire par monde (par exemple Multiverse-Inventories), qui recréerait le problème.

**Sauvegardes avant intervention :** `backups\playerdata-2026-11-30_18-45-avant-correction\` et `backups\2026-11-30_18-45-45\` (sauvegarde complète, serveur arrêté).

## 7. Changements de saison

Le monde `spawn` est **permanent** :

- Il n'est jamais supprimé ni régénéré. Seuls les mondes de survie (`world`, `world_nether`, `world_the_end`) peuvent être réinitialisés.
- Un fichier `spawn/NE_PAS_REINITIALISER.txt` le rappelle dans le dossier du monde.
- Une copie d'origine intacte est conservée hors du serveur : `SpawnerRush-Dev\backups\spawn-original\spawn-skyrald-v2-1.21.11.zip`.
- Procédure de saison (à formaliser plus tard) : arrêter le serveur, sauvegarder, ne supprimer que les dossiers des mondes de survie, ne jamais toucher `spawn/`, `plugins/Multiverse-Core/worlds.yml` (bloc `minecraft:spawn`) ni `plugins/WorldGuard/worlds/spawn/`.

## 8. Restaurer le spawn d'origine

1. Arrêter le serveur.
2. Supprimer `server\spawn`.
3. Extraire `backups\spawn-original\spawn-skyrald-v2-1.21.11.zip` dans `server\`.
4. Redémarrer : la configuration Multiverse et WorldGuard est conservée.
