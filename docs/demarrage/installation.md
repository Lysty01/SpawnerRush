# Installation

1. Récupérer les JARs : artefact `spawnerrush-plugins` du dernier build GitHub Actions, ou une release.
2. Installer les dépendances listées dans les [prérequis](prerequis.md) et créer la base MariaDB.
3. Copier dans `plugins/` :
   - `spawnerrush-core-<version>.jar`
   - `spawnerrush-economy-<version>.jar`
4. Démarrer le serveur une première fois. SR-Core échoue à se connecter (mot de passe par défaut) et se désactive : c'est normal.
5. Renseigner la section `database` de `plugins/SpawnerRush-Core/config.yml`.
6. Redémarrer. Les logs doivent afficher :
   ```
   [SpawnerRush-Core] Connected to MariaDB at …
   [SpawnerRush-Economy] Registered as Vault economy provider.
   [SpawnerRush-Economy] PlaceholderAPI placeholders registered (%sreco_...%).
   ```
7. Vérifier avec `/srcore status` puis `/vault-info` (ligne `Economy: SpawnerRush-Economy`).

## Ordre de chargement

SR-Economy déclare `depend: [SpawnerRush-Core]` : Paper charge toujours le Core en premier. Si le Core ne peut pas se connecter à MariaDB, il se désactive, et SR-Economy aussi, avec un message explicite dans les logs.

## Autre plugin d'économie

SR-Economy s'enregistre auprès de Vault avec la priorité la plus haute. Retirer tout autre plugin d'économie (EssentialsX Economy, CMI…) pour éviter les conflits de commandes `/balance`, `/pay`, `/baltop` et `/eco`.

## Compiler depuis les sources

```bash
./gradlew build
# → spawnerrush-<module>/build/libs/spawnerrush-<module>-<version>.jar
```

Les tests base de données s'exécutent si `SR_TEST_DB_URL` est défini (par exemple `jdbc:mariadb://127.0.0.1:3306/spawnerrush_test`), avec `SR_TEST_DB_USER` et `SR_TEST_DB_PASSWORD`. Sinon ils sont ignorés.
