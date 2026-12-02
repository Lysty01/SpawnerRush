# SR-Spawn

Commande `/spawn` et retour sécurisé au spawn officiel. Petit plugin qui complète Multiverse-Core sans le remplacer.

- Nom du plugin : `SpawnerRush-Spawn`
- Module : `spawnerrush-spawn`
- Dépend de : SR-Core (configuration, messages). Dépendance optionnelle : Multiverse-Core (ordre de chargement).

## Pourquoi un plugin

Avant d'écrire du code, j'ai vérifié ce que couvrent les outils existants :

| Besoin | Couvert par | Code ajouté ? |
|--------|-------------|---------------|
| Première connexion au spawn | Multiverse-Core (`first-spawn-override`) | Non |
| Reconnexion à la dernière position | Paper (comportement normal) | Non |
| Réapparition : lit ou ancre valide, sinon spawn | Multiverse-Core (`respawn-world: spawn` sur les mondes de survie) | Non |
| Mode aventure au spawn, survie ailleurs | Multiverse-Core (`gamemode` par monde, `enforce-gamemode`) | Non |
| `/spawn` vers un **autre** monde, délai de 5 s annulé si déplacement ou dégâts | Rien (Multiverse 5 n'a ni délai ni téléportation vers le spawn d'un autre monde) | **Oui** |
| Retour au spawn si la position enregistrée n'est plus valide (monde supprimé ou régénéré, position dangereuse) | Rien | **Oui** |
| Ne jamais mourir dans le vide autour de l'île du spawn | Rien | **Oui** |

EssentialsX aurait couvert `/spawn`, mais il est volumineux et entre en conflit avec SR-Economy (`/balance`, `/pay`, `/baltop`, `/eco`).

## Commandes

| Commande | Description | Permission |
|----------|-------------|------------|
| `/spawn` | Téléporte au spawn officiel après 5 secondes. Annulé si le joueur change de bloc ou subit des dégâts. | `spawnerrush.spawn.use` (tous) |
| `/spawn <joueur>` | Envoie immédiatement un joueur au spawn. | `spawnerrush.spawn.others` (op) |
| `/spawn reload` | Recharge `config.yml` et `messages.yml`. | `spawnerrush.spawn.others` (op) |

## Permissions

| Nœud | Défaut | Description |
|------|--------|-------------|
| `spawnerrush.spawn.use` | tous | `/spawn` |
| `spawnerrush.spawn.bypass-delay` | op | `/spawn` sans délai |
| `spawnerrush.spawn.others` | op | `/spawn <joueur>`, `/spawn reload` |

## Configuration — `plugins/SpawnerRush-Spawn/config.yml`

| Clé | Type | Défaut | Description |
|-----|------|--------|-------------|
| `spawn-world` | texte | `spawn` | Monde du spawn officiel. Le point exact est celui du monde, réglé avec `/mvsetspawn`. |
| `teleport-delay-seconds` | entier | `5` | Délai de `/spawn` (0 = immédiat) |
| `cancel-on-move` | booléen | `true` | Annule si le joueur change de bloc (tourner la tête ne compte pas) |
| `cancel-on-damage` | booléen | `true` | Annule si le joueur subit des dégâts |
| `void-rescue.enabled` | booléen | `true` | Ramène au spawn un joueur qui tombe sous l'île, avant toute mort |
| `void-rescue.below-y` | décimal | `-64` | Hauteur sous laquelle le joueur est ramené (monde `spawn` uniquement) |
| `join.fix-invalid-location` | booléen | `true` | À la reconnexion, renvoie au spawn si le monde enregistré a été supprimé ou régénéré, ou si la position est dangereuse |

## Messages

Messages en anglais dans `messages.yml` : `teleport-pending`, `already-pending`, `cancelled-move`, `cancelled-damage`, `teleported`, `relocated`, `void-rescued`, `blocked-combat`, `spawn-unavailable`, `sent-other`, `reloaded`, `no-permission`, `usage`, `player-not-found`.

## Fonctionnement

- **Position invalide à la reconnexion** : à chaque déconnexion, l'identifiant unique (UID) du monde du joueur est mémorisé dans ses données. À la reconnexion, si ce monde n'existe plus (supprimé, ou régénéré lors d'une nouvelle saison), ou si la position est dangereuse (dans un bloc, dans la lave, hors du monde), le joueur est envoyé au spawn avec un message.
- **Première connexion** : non gérée ici, c'est Multiverse-Core qui s'en charge.
- **Vide autour du spawn** : sous `void-rescue.below-y` dans le monde `spawn`, le joueur est ramené au point de spawn, sans dégâts de chute.

## Point d'intégration Combat Tag

`fr.helix.spawnerrush.spawn.api.SpawnTeleportGuard` : un futur plugin Combat Tag pourra interdire `/spawn` en combat en enregistrant une implémentation dans le ServicesManager. SR-Spawn la consulte au lancement de `/spawn`, puis juste avant la téléportation. Le message `blocked-combat` est déjà prévu.
