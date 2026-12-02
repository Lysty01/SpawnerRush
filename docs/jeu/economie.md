# Économie

## Monnaie

- Une seule monnaie, globale à tout le serveur. Affichage par défaut : `$1,234.50`.
- Toujours 2 décimales.
- Solde initial : **0** (configurable).
- Solde maximum par compte : 1 000 000 000 000 (configurable).

## Sources et dépenses d'argent

| Source | État |
|--------|------|
| Commandes administrateur (`/eco give`, `/eco set`) | Disponible |
| Autres plugins via Vault (boutiques, jobs…) | Disponible |
| Spawners posés (production continue, récupérée via le menu du spawner) | Disponible (provisoire) |
| Collecteurs (production des spawners reliés, récupérée via le menu du collecteur) | Disponible (provisoire) |
| Autres mécaniques de jeu Spawner Rush | À venir |

| Dépense | État |
|---------|------|
| `/eco take` | Disponible |
| Autres plugins via Vault | Disponible |
| Mécaniques de jeu Spawner Rush (boutique, collecteurs…) | À venir |

`/pay` déplace de l'argent entre joueurs sans en créer ni en détruire.

## Règles de sécurité

| Risque | Protection |
|--------|------------|
| Solde négatif | Chaque retrait est une requête conditionnelle (`balance >= montant`), et MariaDB refuse tout solde négatif grâce à une contrainte `CHECK`. |
| Duplication par envois simultanés | Chaque opération est une transaction SQL atomique. Testé : 50 retraits lancés en même temps sur un compte de 100 → exactement 10 réussissent. |
| Transfert à moitié fait | Débit, crédit et historique sont dans la même transaction : tout ou rien. |
| Interblocage entre deux paiements croisés | Les deux comptes sont verrouillés dans un ordre fixe. Testé : 400 transferts simultanés entre 3 comptes, aucune erreur, total conservé. |
| Argent créé par arrondi | Tous les montants sont arrondis vers le bas à 2 décimales. |
| Montants piégés (`-5`, `1e5`, `NaN`, `Infinity`) | Refusés à la saisie et à l'entrée Vault. |
| Dépassement de capacité | Plafond `max-balance`, vérifié dans la même requête que le dépôt. |
| Perte au crash du serveur | Le solde est écrit dans MariaDB à chaque opération, aucune sauvegarde différée. |
| Se payer soi-même | Refusé. |

## Spawners et collecteurs

L'argent produit par les spawners est une **nouvelle source d'argent**. Chaque mob naturel éligible tué donne exactement un spawner de son type (100 %, quelle que soit sa rareté, sans effet de Looting). Les valeurs de production ci-dessous sont **provisoires** : l'équilibrage économique est en cours de révision complète.

| Rareté | Production niveau 1 | Niveau 2 | Niveau 3 |
|--------|--------------------:|---------:|---------:|
| Common | 5 $/min (300 $/h) | 7,50 $/min | 11,25 $/min |
| Uncommon | 10 $/min (600 $/h) | 15 $/min | 22,50 $/min |
| Rare | 25 $/min (1 500 $/h) | 37,50 $/min | 56,25 $/min |
| Epic | 50 $/min (3 000 $/h) | 75 $/min | 112,50 $/min |
| Legendary | 100 $/min (6 000 $/h) | 150 $/min | 225 $/min |
| Mythic | 250 $/min (15 000 $/h) | 375 $/min | 562,50 $/min |

| Risque | Protection |
|--------|------------|
| Double récupération (double clic, deux joueurs, deux serveurs) | Ligne du spawner verrouillée, remise à zéro et crédit du joueur dans la même transaction. Testé : 20 récupérations simultanées → payé une seule fois. |
| Spawner ou collecteur dupliqué | L'identifiant ne peut être posé qu'une fois (ITEM → PLACED). Une copie est refusée et retirée. Testé : 8 poses simultanées du même identifiant → 1 réussite. |
| Fusion avec une copie ou en double | Les deux spawners sont consommés (MERGED) dans une transaction. Testé : 8 fusions simultanées de la même paire → 1 réussite ; fusions simultanées depuis une pile → jamais plus de fusions que de paires en base. |
| Objet empilable copié | Les objets empilables n'ont pas d'identifiant, mais chaque pose ou fusion consomme une ligne `STACKED` en base. Testé : 10 poses simultanées pour 3 spawners en base → 3 réussites ; la copie est refusée et retirée. |
| Shift-clic, touches numériques, crafts multiples | Une seule fusion par clic, exactement deux spawners consommés, verrou par joueur. Testé sur un vrai serveur Paper. |
| Bloc copié en créatif | L'identifiant est retiré du bloc copié ; casser un bloc dont la position ne correspond pas à la base ne rend rien. |
| Coupure MariaDB pendant une opération | Annulation complète : aucun argent, aucun objet, aucun bloc modifié. Testé. |
| Crash du serveur | Production calculée à partir de l'heure enregistrée en base ; aucune donnée en mémoire seule. |
| Montants énormes | Limite technique : 10^18 $ stockés par objet (pas de niveau maximum ; production plafonnée à cette valeur) ; dépôt plafonné au solde maximum du compte, le reste reste stocké. |
| Fractions de centime | Conservées dans le spawner ou le collecteur, jamais arrondies vers le haut. |

## Traçabilité

Chaque mouvement d'argent est enregistré dans `sr_eco_transactions` : qui a payé, qui a reçu, combien, les soldes après l'opération, l'auteur (pseudo, `CONSOLE` ou `VAULT`) et une raison facultative. Consultation en jeu : `/eco history <joueur>`.

Les récupérations sur un spawner ou un collecteur apparaissent dans cet historique avec les types `SPAWNER_CLAIM` et `COLLECTOR_CLAIM`. Chaque opération sur un spawner ou un collecteur (création, pose, casse, raccordement, récupération, fusion, refus d'objet invalide) est aussi enregistrée dans `sr_spawner_events`, et se consulte avec `/srspawner history <id>` et `/srcollector history <id>`.
