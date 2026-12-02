# Contrat de données entre les plugins et le site web

Le site web Spawner Rush lit les données du jeu au moyen de **SR-WebAPI**, une API HTTP en lecture seule développée dans un chat dédié, sur sa propre branche. SR-WebAPI lit directement certaines tables MariaDB des autres plugins, **sans jamais y écrire**.

Ces tables et colonnes forment un **contrat** : elles ne sont ni renommées ni supprimées sans prévenir l'équipe du site web. Toute évolution passe par une nouvelle migration (`SchemaMigrator`), une entrée au CHANGELOG et une mise à jour de cette page.

## Tables lues par le site

| Table | Plugin propriétaire | Colonnes utilisées | Disponible depuis |
|-------|---------------------|--------------------|-------------------|
| `sr_eco_accounts` | SR-Economy | `uuid`, `name`, `balance`, `created_at`, `updated_at` | 0.2.0 (`main`) |
| `sr_spawners` | SR-Spawners | `rarity`, `state`, `level`, `owner_uuid` | 0.3.0 (PR #2) |
| `sr_collectors` | SR-Spawners | `owner_uuid`, `state` | 0.3.0 (PR #2) |

## Valeurs

| Colonne | Type / valeurs |
|---------|----------------|
| `balance` | `DECIMAL(19,2)`, toujours ≥ 0 |
| `state` (spawners) | `ITEM`, `STACKED`, `PLACED`, `MERGED` (`STACKED` ajouté pendant la PR #2 : spawner vide empilable, sans propriétaire) |
| `state` (collecteurs) | `ITEM`, `PLACED` |
| `rarity` | `COMMON`, `UNCOMMON`, `RARE`, `EPIC`, `LEGENDARY`, `MYTHIC` |
| `level` | entier ≥ 1 |
| `uuid`, `owner_uuid` | UUID texte (36 caractères) |

## Règles

- Le site ne lit aucune autre table. Pour une nouvelle donnée, on la demande à l'équipe plugins, qui l'expose proprement.
- Les tables de SR-Spawners n'existent qu'à partir de la version 0.3.0 : SR-WebAPI vérifie leur présence avant de les lire.
- Un spawner à l'état `STACKED` est un spawner vide en inventaire, interchangeable avec les autres du même type, de la même rareté et du même niveau. Il n'a **pas de propriétaire** (`owner_uuid` vide) tant qu'il n'est pas posé. Pour compter les spawners existants, inclure `ITEM`, `STACKED` et `PLACED` ; `MERGED` correspond aux spawners consommés par une fusion.
- Aucune donnée privée n'est exposée par l'API (pas d'historique de transactions, pas de positions de spawners).

## Organisation

| Élément | Plugins (SR-Core, SR-Economy, SR-Spawners) | Site web (SR-WebAPI) |
|---------|--------------------------------------------|----------------------|
| Dépôt | `Lysty01/SpawnerRush` | `Lysty01/SpawnerRush` (module `spawnerrush-webapi`) |
| Branches | `feature/phaseN-…` | `feature/webapi…` (branche et dossier de travail séparés) |
| Fusion | Sur accord du fondateur | Sur accord du fondateur |
| Coordination | Message à l'autre session pour tout changement de schéma, d'API ou de version | Idem |
