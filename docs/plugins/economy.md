# SR-Economy

Économie des joueurs : comptes, soldes enregistrés dans MariaDB, paiements, classement, historique, Vault et PlaceholderAPI. **Aucune interface graphique.**

- Nom du plugin : `SpawnerRush-Economy`
- Module : `spawnerrush-economy`
- Dépend de : SR-Core
- Dépendances optionnelles : Vault, PlaceholderAPI

## Commandes

| Commande | Alias | Description | Permission |
|----------|-------|-------------|------------|
| `/balance` | `/bal`, `/money` | Affiche son solde. | `spawnerrush.economy.balance` |
| `/balance <joueur>` | | Affiche le solde d'un autre joueur. | `spawnerrush.economy.balance.others` |
| `/pay <joueur> <montant>` | | Envoie de l'argent à un joueur (joueurs uniquement). | `spawnerrush.economy.pay` |
| `/baltop [page]` | `/balancetop`, `/moneytop` | Classement des plus riches, et son propre rang. | `spawnerrush.economy.baltop` |
| `/eco give <joueur> <montant> [raison]` | `/economy` | Ajoute de l'argent. | `spawnerrush.economy.admin.give` |
| `/eco take <joueur> <montant> [raison]` | | Retire de l'argent (refusé si le solde est insuffisant). | `spawnerrush.economy.admin.take` |
| `/eco set <joueur> <montant> [raison]` | | Fixe le solde (0 accepté). | `spawnerrush.economy.admin.set` |
| `/eco reset <joueur>` | | Remet le solde au solde initial. | `spawnerrush.economy.admin.reset` |
| `/eco history <joueur> [page]` | | Historique des transactions du joueur. | `spawnerrush.economy.admin.history` |
| `/eco reload` | | Recharge `config.yml` et `messages.yml`. | `spawnerrush.economy.admin.reload` |

Les commandes `/eco` sont utilisables depuis la console. Le joueur ciblé doit s'être déjà connecté au moins une fois.

### Montants acceptés

| Saisie | Valeur |
|--------|--------|
| `100`, `12.5`, `0.01` | Montants simples, 2 décimales maximum |
| `2k`, `1.5m`, `3b` | Milliers, millions, milliards |
| `1,234` | Les virgules de séparation sont ignorées |
| `-5`, `0`, `1e5`, `1.234`, `abc` | Refusés |

## Permissions

| Nœud | Par défaut | Description |
|------|------------|-------------|
| `spawnerrush.economy.balance` | tous | `/balance` |
| `spawnerrush.economy.balance.others` | tous | `/balance <joueur>` |
| `spawnerrush.economy.pay` | tous | `/pay` |
| `spawnerrush.economy.baltop` | tous | `/baltop` |
| `spawnerrush.economy.admin.give` | op | `/eco give` |
| `spawnerrush.economy.admin.take` | op | `/eco take` |
| `spawnerrush.economy.admin.set` | op | `/eco set` |
| `spawnerrush.economy.admin.reset` | op | `/eco reset` |
| `spawnerrush.economy.admin.history` | op | `/eco history` |
| `spawnerrush.economy.admin.reload` | op | `/eco reload` |
| `spawnerrush.economy.admin` | op | Donne toutes les permissions `admin.*` ci-dessus. |

Exemple LuckPerms pour un modérateur qui peut consulter l'historique sans modifier les soldes :

```
/lp group moderateur permission set spawnerrush.economy.admin.history true
```

## Configuration — `plugins/SpawnerRush-Economy/config.yml`

| Clé | Type | Défaut | Description |
|-----|------|--------|-------------|
| `starting-balance` | décimal | `0` | Solde d'un nouveau compte (première connexion). |
| `max-balance` | décimal | `1000000000000` | Solde maximum d'un compte. Les dépôts et paiements qui le dépasseraient sont refusés. |
| `currency.symbol` | texte | `$` | Symbole de la monnaie. |
| `currency.singular` | texte | `coin` | Nom au singulier (affiché si le montant vaut exactement 1). |
| `currency.plural` | texte | `coins` | Nom au pluriel. |
| `currency.format` | texte | `{symbol}{amount}` | Format d'affichage. Variables : `{symbol}`, `{amount}`, `{currency}`. |
| `pay.minimum-amount` | décimal | `0.01` | Montant minimum de `/pay`. |
| `baltop.entries-per-page` | entier | `10` | Lignes par page de `/baltop`. |
| `baltop.cache-size` | entier | `100` | Comptes gardés dans le classement en cache (aussi utilisé par les placeholders `top` et `rank`). |
| `baltop.refresh-seconds` | entier | `60` | Fréquence de mise à jour du classement (redémarrage requis). |
| `history.entries-per-page` | entier | `10` | Lignes par page de `/eco history`. |

## Messages — `plugins/SpawnerRush-Economy/messages.yml`

Messages en anglais, format MiniMessage, modifiables. Un message vide (`""`) n'est pas envoyé.

| Variable | Contenu |
|----------|---------|
| `<player>` | Pseudo du joueur concerné |
| `<amount>` | Montant de l'opération, formaté |
| `<balance>` | Nouveau solde, formaté |
| `<label>` | Nom de la commande tapée |
| `<page>`, `<pages>`, `<next>`, `<rank>` | Pagination et classement |
| `<id>`, `<date>`, `<type>`, `<other>`, `<actor>`, `<reason>` | Lignes d'historique |

Les libellés des types de transaction sont dans `history-types`.

## Placeholders (PlaceholderAPI)

Préfixe `sreco`. Les placeholders lisent uniquement le cache, sans aucune requête SQL : ils peuvent être utilisés dans un scoreboard rafraîchi souvent.

| Placeholder | Exemple | Description |
|-------------|---------|-------------|
| `%sreco_balance%` | `$1,000.50` | Solde du joueur, formaté |
| `%sreco_balance_raw%` | `1000.50` | Solde brut |
| `%sreco_balance_short%` | `1K` | Solde abrégé (K, M, B, T) |
| `%sreco_rank%` | `3` | Rang dans le classement, `-` si absent |
| `%sreco_top_<n>_name%` | `Steve` | Pseudo du n-ième plus riche |
| `%sreco_top_<n>_balance%` | `$5,000.00` | Solde du n-ième, formaté |
| `%sreco_top_<n>_balance_raw%` | `5000.00` | Solde du n-ième, brut |
| `%sreco_top_<n>_balance_short%` | `5K` | Solde du n-ième, abrégé |

Pour un joueur hors ligne, `%sreco_balance%` n'est connu que s'il figure dans le classement en cache. Sinon le placeholder est vide.

## Intégration Vault

SR-Economy est le fournisseur d'économie Vault (priorité la plus haute). Les autres plugins (boutiques, jobs, enchères…) lisent et modifient les soldes à travers lui.

- Un compte est créé automatiquement si un plugin crédite un joueur qui n'en a pas encore.
- Les montants reçus de Vault sont arrondis **vers le bas** à 2 décimales.
- Les retraits sans fonds suffisants et les dépôts au-delà du maximum sont refusés (`FAILURE`).
- Les banques Vault ne sont pas gérées (`NOT_IMPLEMENTED`). Le monde est ignoré : l'économie est globale.

## Base de données

| Table | Contenu |
|-------|---------|
| `sr_eco_accounts` | Un compte par joueur : `uuid`, `name`, `balance` DECIMAL(19,2), dates. Une contrainte `CHECK (balance >= 0)` interdit les soldes négatifs. |
| `sr_eco_transactions` | Historique : `type`, compte débité (`source_uuid`), compte crédité (`target_uuid`), `amount`, soldes après l'opération, `actor`, `reason`, date. |

Types de transaction : `INITIAL`, `PAY`, `VAULT_DEPOSIT`, `VAULT_WITHDRAW`, `ADMIN_GIVE`, `ADMIN_TAKE`, `ADMIN_SET`, `SPAWNER_CLAIM`, `COLLECTOR_CLAIM`.

## API pour les autres plugins

SR-Economy publie `EconomyService` dans le ServicesManager de Bukkit (depuis 0.3.0). Méthode utilisée par SR-Spawners :

```java
PendingDeposit depositUpTo(Connection connection, UUID player, BigDecimal amount,
                           TransactionType type, String actor, String reason)
```

- Le crédit est fait **dans la transaction SQL de l'appelant** : si son opération échoue, le crédit est annulé avec elle.
- Le compte est verrouillé jusqu'au commit. Le dépôt est plafonné au solde maximum : `deposited` indique le montant réellement crédité.
- L'opération est enregistrée dans l'historique avec le type et la raison donnés.
- Après le commit, l'appelant exécute `afterCommit()` pour mettre à jour le cache des soldes.

Le détail des règles de sécurité est sur la page [Économie](../jeu/economie.md).
