# SR-Core

Socle commun des plugins Spawner Rush. **Aucune mécanique de gameplay.**

- Nom du plugin : `SpawnerRush-Core`
- Module : `spawnerrush-core`
- Dépendances optionnelles : LuckPerms, PlaceholderAPI, Vault, Oraxen
- Bibliothèques téléchargées par Paper : HikariCP 6.2.1, pilote MariaDB 3.5.1

## Ce que fournit le Core

| Service | Pour qui | Description |
|---------|----------|-------------|
| Pool MariaDB partagé | Tous les plugins | Un seul pool HikariCP pour tout le serveur, publié comme service Bukkit `Database`. |
| Exécuteur base de données | Tous les plugins | Threads dédiés (`SpawnerRush-DB-n`) pour les requêtes, hors du thread principal. |
| Transactions | Tous les plugins | `inTransaction` / `transactionAsync` : commit si tout réussit, rollback sinon. |
| Migrations de schéma | Tous les plugins | `SchemaMigrator` : versions de schéma par module, table `sr_schema_versions`. |
| Fichiers de configuration | Tous les plugins | `ConfigFile` : copie le fichier par défaut, complète les clés manquantes. |
| Messages | Tous les plugins | `Messages` : messages MiniMessage dans `messages.yml`, balise `<prefix>`. |
| Textes multilignes | Tous les plugins | `Messages.rawList(clé)` et `Messages.parse(texte)` : descriptions d'objets et lignes de menu (depuis 0.3.0). |
| Mise à jour de messages.yml | Tous les plugins | Au démarrage et au rechargement, les nouvelles clés du JAR sont ajoutées au `messages.yml` existant, avec leurs commentaires, **sans modifier les textes personnalisés** (depuis 0.3.0). Une clé absente du fichier utilise toujours la valeur du JAR. |

## Commandes

| Commande | Description | Permission |
|----------|-------------|------------|
| `/srcore status` | État de la base : en ligne ou non, connexions actives / libres / totales / en attente. | `spawnerrush.core.admin` |
| `/srcore reload` | Recharge `config.yml` et `messages.yml`. Les réglages de base de données exigent un redémarrage. | `spawnerrush.core.admin` |

## Permissions

| Nœud | Par défaut | Description |
|------|------------|-------------|
| `spawnerrush.core.admin` | op | Utiliser `/srcore`. |

## Configuration — `plugins/SpawnerRush-Core/config.yml`

| Clé | Type | Défaut | Description |
|-----|------|--------|-------------|
| `database.host` | texte | `localhost` | Adresse du serveur MariaDB. |
| `database.port` | entier | `3306` | Port MariaDB. |
| `database.name` | texte | `spawnerrush` | Nom de la base. |
| `database.username` | texte | `spawnerrush` | Utilisateur. |
| `database.password` | texte | `change-me` | Mot de passe. **À changer.** |
| `database.use-ssl` | booléen | `false` | Connexion chiffrée. |
| `database.pool.maximum-size` | entier | `10` | Connexions maximum, partagées par tous les plugins. Fixe aussi le nombre de threads de l'exécuteur. |
| `database.pool.minimum-idle` | entier | `2` | Connexions gardées ouvertes au repos. |
| `database.pool.connection-timeout-ms` | entier | `5000` | Attente maximum pour obtenir une connexion (min. 250). |
| `database.pool.max-lifetime-ms` | entier | `1800000` | Durée de vie d'une connexion (min. 30000). |

## Messages — `plugins/SpawnerRush-Core/messages.yml`

Format MiniMessage. Un message vide (`""`) n'est pas envoyé.

| Clé | Utilisation |
|-----|-------------|
| `prefix` | Préfixe inséré par `<prefix>`. |
| `no-permission` | Permission manquante. |
| `usage` | Aide de `/srcore`. Variable : `<label>`. |
| `reloaded` | Après `/srcore reload`. |
| `status-ok` / `status-down` | Résultat de `/srcore status`. Variables : `<active>`, `<idle>`, `<total>`, `<waiting>`. |

## Démarrage et arrêt

- **Démarrage** : lecture de la configuration, ouverture du pool. Si MariaDB est injoignable, le Core affiche l'erreur et se désactive. Les plugins qui en dépendent se désactivent ensuite proprement.
- **Arrêt** : Paper désactive d'abord les plugins dépendants. Le Core attend ensuite la fin des requêtes en cours (10 secondes maximum), puis ferme le pool.

## Utiliser le Core dans un futur plugin

```java
// plugin.yml : depend: [SpawnerRush-Core]
Database db = getServer().getServicesManager().load(Database.class);

SchemaMigrator.migrate(db, "monmodule", List.of(
        Migration.of(1, "CREATE TABLE IF NOT EXISTS sr_mon_module (...)")));

db.transactionAsync(connection -> {
    // requêtes SQL
    return result;
}).thenAccept(result -> { /* ... */ });
```

Règles : préfixer les tables par `sr_<module>_`, ne jamais modifier une migration déjà publiée (en ajouter une nouvelle), ne jamais faire de requête lourde sur le thread principal.
