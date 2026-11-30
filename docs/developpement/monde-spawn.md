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

### Multiverse (`plugins/Multiverse-Core/worlds.yml`)

| Réglage | Valeur |
|---------|--------|
| Point d'apparition | **0.5, 83, 0.5** (sol en verre orange, sous l'abri central : position de l'auteur lors de l'export) |
| Alias | `Spawn` |
| Mode de jeu | Aventure (impossible de casser ou poser des blocs, même sans WorldGuard) |
| Difficulté | Paisible |
| PvP | Désactivé |
| Faim | Désactivée |
| Apparition des mobs (toutes catégories) | Désactivée |

`plugins/Multiverse-Core/config.yml` : `first-spawn-override: true` et `first-spawn-location: spawn`. Un **nouveau joueur** arrive au spawn. Les joueurs existants reviennent là où ils se sont déconnectés (`enable-join-destination: false`, modifiable).

### Règles de jeu du monde `spawn`

| Règle (noms 1.21.11) | Valeur | But |
|----------------------|--------|-----|
| `spawn_mobs` | false | Aucune apparition naturelle |
| `mob_griefing` | false | Aucune destruction par les mobs |
| `random_tick_speed` | 0 | Constructions figées : feuilles, cultures, glace, herbe |
| `fire_spread_radius_around_player` | 0 | Pas de propagation du feu |
| `spawn_patrols`, `spawn_wandering_traders`, `spawn_phantoms`, `raids` | false | Aucun événement de mobs |
| `advance_weather` | false | Météo fixe |

### WorldGuard (région `__global__` du monde `spawn`)

| Catégorie | Drapeaux |
|-----------|----------|
| Combat | `pvp deny` |
| Construction / destruction | `build deny`, `block-break deny`, `block-place deny`, `chest-access deny`, `item-frame-rotation deny`, `vehicle-destroy deny`, `entity-item-frame-destroy deny`, `entity-painting-destroy deny` |
| Interactions autorisées | `use allow` (portes, boutons, leviers), `interact allow`, `enderpearl allow` |
| Explosions | `tnt deny`, `creeper-explosion deny`, `other-explosion deny`, `ghast-fireball deny`, `enderdragon-block-damage deny`, `wither-damage deny`, `ravager-grief deny` |
| Mobs | `mob-spawning deny` |
| Feu et météo | `fire-spread deny`, `lava-fire deny`, `lighter deny`, `lightning deny` |
| Préservation du décor | `leaf-decay`, `ice-melt`, `snow-melt`, `ice-form`, `snow-fall`, `vine-growth`, `grass-growth`, `mycelium-spread`, `crop-growth`, `coral-fade` : `deny` |

Les administrateurs (groupe LuckPerms `admin`, permission `*`) contournent WorldGuard et le mode aventure : ils peuvent modifier le spawn.

### SR-Spawners

`config.yml` → `spawner.disabled-worlds: [spawn]` : la pose de spawners et de collecteurs y est refusée pour **tout le monde**, administrateurs compris, avec le message « Spawners and collectors can't be placed in this world. ». Cette règle s'applique avant la politique d'accès (et donc avant SR-Factions plus tard).

## 5. Rejoindre le spawn

| Qui | Comment |
|-----|---------|
| Nouveau joueur | Automatique à la première connexion |
| Joueur standard | `/mvtp spawn` (permission `multiverse.teleport.self.w.spawn` donnée au groupe `default`) |
| Administrateur | `/mvtp spawn`, ou `/mvtp <joueur> spawn` pour un autre joueur |

## 6. Changements de saison

Le monde `spawn` est **permanent** :

- Il n'est jamais supprimé ni régénéré. Seuls les mondes de survie (`world`, `world_nether`, `world_the_end`) peuvent être réinitialisés.
- Un fichier `spawn/NE_PAS_REINITIALISER.txt` le rappelle dans le dossier du monde.
- Une copie d'origine intacte est conservée hors du serveur : `SpawnerRush-Dev\backups\spawn-original\spawn-skyrald-v2-1.21.11.zip`.
- Procédure de saison (à formaliser plus tard) : arrêter le serveur, sauvegarder, ne supprimer que les dossiers des mondes de survie, ne jamais toucher `spawn/`, `plugins/Multiverse-Core/worlds.yml` (bloc `minecraft:spawn`) ni `plugins/WorldGuard/worlds/spawn/`.

## 7. Restaurer le spawn d'origine

1. Arrêter le serveur.
2. Supprimer `server\spawn`.
3. Extraire `backups\spawn-original\spawn-skyrald-v2-1.21.11.zip` dans `server\`.
4. Redémarrer : la configuration Multiverse et WorldGuard est conservée.
