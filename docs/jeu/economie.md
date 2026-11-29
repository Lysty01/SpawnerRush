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
| Mécaniques de jeu Spawner Rush | À venir |

| Dépense | État |
|---------|------|
| `/eco take` | Disponible |
| Autres plugins via Vault | Disponible |
| Mécaniques de jeu Spawner Rush | À venir |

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

## Traçabilité

Chaque mouvement d'argent est enregistré dans `sr_eco_transactions` : qui a payé, qui a reçu, combien, les soldes après l'opération, l'auteur (pseudo, `CONSOLE` ou `VAULT`) et une raison facultative. Consultation en jeu : `/eco history <joueur>`.
