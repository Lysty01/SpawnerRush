# SR-Spawners

Spawners qui produisent de l'argent, fusion, vol et collecteurs automatiques.

- Nom du plugin : `SpawnerRush-Spawners`
- Module : `spawnerrush-spawners`
- Dépend de : SR-Core (base de données), SR-Economy (crédit des joueurs). Aucune dépendance inverse.
- Interfaces : **menus fonctionnels temporaires**, uniquement pour tester. L'interface finale suivra les maquettes de la direction artistique.

> Toutes les valeurs d'équilibrage (raretés, chances, production) sont **provisoires** et réglables dans `config.yml`.

## Commandes

### `/srspawner`

| Commande | Description | Permission |
|----------|-------------|------------|
| `/srspawner give <joueur> <mob> [niveau] [quantité]` | Crée des spawners (enregistrés en base) et les donne à un joueur connecté. Quantité max. 64. | `spawnerrush.spawners.admin.give` |
| `/srspawner inspect [id]` | Fiche complète : type, rareté, niveau, état, propriétaire, position, production, argent en direct, collecteur. Sans id : le bloc visé (6 blocs max). | `spawnerrush.spawners.admin.inspect` |
| `/srspawner list <joueur> [page]` | Spawners d'un joueur (posés ou en objet), 10 par page. | `spawnerrush.spawners.admin.list` |
| `/srspawner history <id> [page]` | Journal d'un spawner : création, pose, casse, récupération, fusion, refus d'objet dupliqué… | `spawnerrush.spawners.admin.history` |
| `/srspawner reload` | Règle la production de tous les spawners avec les anciennes valeurs, puis recharge `config.yml` et `messages.yml`. | `spawnerrush.spawners.admin.reload` |

### `/srcollector`

| Commande | Description | Permission |
|----------|-------------|------------|
| `/srcollector give <joueur> [quantité]` | Crée des collecteurs et les donne à un joueur connecté. | `spawnerrush.collectors.admin.give` |
| `/srcollector inspect [id]` | Fiche : état, propriétaire, position, spawners reliés, production, argent en direct. | `spawnerrush.collectors.admin.inspect` |
| `/srcollector list <joueur> [page]` | Collecteurs d'un joueur. | `spawnerrush.collectors.admin.list` |
| `/srcollector history <id> [page]` | Journal d'un collecteur. | `spawnerrush.collectors.admin.history` |

Les identifiants complets (UUID) s'obtiennent avec `inspect`, ou depuis les 8 premiers caractères affichés sur l'objet et dans `list`.

## Permissions

| Nœud | Défaut | Description |
|------|--------|-------------|
| `spawnerrush.spawners.use` | tous | Ouvrir le menu d'un spawner |
| `spawnerrush.spawners.claim` | tous | Récupérer l'argent d'un spawner |
| `spawnerrush.spawners.place` | tous | Poser un spawner |
| `spawnerrush.spawners.break` | tous | Casser (et voler) un spawner |
| `spawnerrush.spawners.fusion` | tous | Fusionner deux spawners |
| `spawnerrush.collectors.use` | tous | Ouvrir le menu d'un collecteur |
| `spawnerrush.collectors.claim` | tous | Récupérer l'argent d'un collecteur |
| `spawnerrush.collectors.place` | tous | Poser un collecteur |
| `spawnerrush.collectors.break` | tous | Casser (et voler) un collecteur |
| `spawnerrush.spawners.bypass.access` | op | Récupérer l'argent des spawners et collecteurs des autres |
| `spawnerrush.spawners.admin.give` / `.inspect` / `.list` / `.history` / `.reload` | op | Une permission par sous-commande de `/srspawner` |
| `spawnerrush.spawners.admin` | op | Toutes les sous-commandes de `/srspawner` |
| `spawnerrush.collectors.admin.give` / `.inspect` / `.list` / `.history` | op | Une permission par sous-commande de `/srcollector` |
| `spawnerrush.collectors.admin` | op | Toutes les sous-commandes de `/srcollector` |

## Configuration — `plugins/SpawnerRush-Spawners/config.yml`

### Raretés (provisoire)

Règle de drop **définitive** : chaque mob éligible tué par un joueur donne exactement un spawner de son type (100 %), quelle que soit sa rareté. Looting n'a aucun effet. Les valeurs de production restent provisoires (équilibrage économique en cours de révision).

| Rareté | Clé | Production / minute (niveau 1) | Couleur |
|--------|-----|-------------------------------:|---------|
| Common | `rarities.COMMON` | 5 $ | gris |
| Uncommon | `rarities.UNCOMMON` | 10 $ | vert |
| Rare | `rarities.RARE` | 25 $ | cyan |
| Epic | `rarities.EPIC` | 50 $ | violet |
| Legendary | `rarities.LEGENDARY` | 100 $ | or |
| Mythic | `rarities.MYTHIC` | 250 $ | rouge |

### Autres clés

Anciennes clés supprimées le 2026-12-02 : `drop-chance` (raretés et mobs) et `drops.looting-bonus-per-level`. Si elles restent dans un ancien `config.yml`, elles sont ignorées et un avertissement est écrit dans la console au démarrage.

| Clé | Type | Défaut | Description |
|-----|------|--------|-------------|
| `level-multiplier` | décimal | `1.5` | Production multipliée à chaque niveau (niv. 2 = ×1,5 ; niv. 3 = ×2,25…) |
| `mobs.<TYPE>.rarity` | rareté | — | Obligatoire. Un mob listé donne un spawner à chaque kill éligible (100 %) ; un mob absent n'en donne jamais. |
| `mobs.<TYPE>.production-per-minute` | décimal | rareté | Surcharge facultative de la production |
| `drops.owner-protection-seconds` | entier | `10` | Durée pendant laquelle seul le tueur peut ramasser le spawner |
| `drops.allow-creative-kills` | booléen | `false` | Les kills en créatif donnent-ils des spawners ? |
| `drops.allowed-spawn-reasons` | liste | `NATURAL, CHUNK_GEN, PATROL, JOCKEY` | Raisons d'apparition qui autorisent un drop |
| `special.bosses.enabled` | booléen | `false` | Boss (dragon, Wither, Elder Guardian, Warden) |
| `special.bosses.mobs` | liste | 4 boss | Liste des mobs traités comme boss |
| `special.raid.enabled` | booléen | `false` | Mobs apparus lors d'un raid |
| `special.trial-spawner.enabled` | booléen | `false` | Mobs des Trial Spawners |
| `spawner.require-pickaxe` | booléen | `true` | Pioche obligatoire pour casser un spawner ou un collecteur |
| `spawner.claim-access` | `OWNER` / `ANYONE` | `OWNER` | Qui peut récupérer l'argent d'un objet posé |
| `spawner.disabled-worlds` | liste | `[spawn]` | Mondes où la pose de spawners et de collecteurs est interdite à tous (administrateurs compris). Messages : `disabled-world-spawner` (« You cannot place spawners in this world. ») et `disabled-world-collector` (« You cannot place collectors in this world. ») |
| `collector.block` | matériau | `BEACON` | Bloc temporaire du collecteur (doit avoir une entité de bloc) |
| `collector.link-mode` | `SAME_OWNER` / `ANY` | `SAME_OWNER` | Spawners reliés automatiquement : ceux du propriétaire du collecteur, ou tous |
| `items.protect-dropped` | booléen | `true` | Spawners et collecteurs au sol indestructibles et sans disparition |
| `limits.max-level` | entier | `100` | Limite **technique** de niveau (anti-dépassement numérique) |
| `limits.max-stored` | décimal | `10^18` | Limite **technique** d'argent stocké par objet |
| `menus.spawner` / `menus.collector` | taille, emplacements | 54 cases | Menus temporaires |

### Choix provisoires (à valider)

Ces règles n'étaient pas définitivement fixées : elles sont configurables, et le choix par défaut reste modifiable.

| Règle | Choix par défaut | Alternative |
|-------|------------------|-------------|
| Qui récupère l'argent d'un spawner posé | Le propriétaire (celui qui l'a posé) | `ANYONE`, ou les règles de SR-Factions plus tard |
| Spawners reliés au collecteur | Ceux du même propriétaire | `ANY` : tous les spawners du chunk |
| Argent déjà stocké dans un spawner au moment du raccordement | Transféré dans le collecteur | — |
| Raisons d'apparition autorisées | NATURAL, CHUNK_GEN, PATROL, JOCKEY | Liste modifiable |
| Kills en créatif | Aucun drop | `true` |
| Pioche requise | Pour les spawners et les collecteurs | `false` |
| Protection de 10 s | Aussi appliquée à l'objet lâché quand on casse un spawner | — |
| Bloc du collecteur | `BEACON`, temporaire | Tout bloc avec entité de bloc |

## Placeholders

Aucun pour l'instant.

## Base de données

| Table | Contenu |
|-------|---------|
| `sr_spawners` | Un spawner : UUID, type, rareté, niveau, propriétaire, état (`ITEM`, `PLACED`, `MERGED`), position et chunk, argent stocké (DECIMAL(30,6)), date du dernier calcul (ms), collecteur relié, spawner issu d'une fusion |
| `sr_collectors` | Un collecteur : UUID, propriétaire, état, position, argent stocké. Unicité par chunk. |
| `sr_spawner_events` | Journal de toutes les opérations : objet, action, auteur, position, montant, détails, date |

Contraintes : argent ≥ 0, niveau ≥ 1, une seule position par objet, un seul collecteur par chunk.

## Points d'intégration pour SR-Factions

L'interface `fr.helix.spawnerrush.spawners.api.SpawnerAccessPolicy` décide qui peut récupérer l'argent, casser ou poser. SR-Factions pourra enregistrer sa propre politique (priorité supérieure à `Lowest`) sans modifier SR-Spawners. Le « collecteur offert à la création d'une faction » pourra utiliser la même création que `/srcollector give`.

Le fonctionnement détaillé (production, fusion, vol, collecteurs, sécurité) est décrit dans [Mécaniques](../jeu/mecaniques.md) et [Économie](../jeu/economie.md).
