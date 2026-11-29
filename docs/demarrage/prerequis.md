# Prérequis

| Logiciel       | Version  | Obligatoire | Rôle                                   |
|----------------|----------|-------------|----------------------------------------|
| Paper          | 1.21.11  | Oui         | Serveur                                |
| Java           | 21       | Oui         | Environnement d'exécution              |
| MariaDB        | 10.6+    | Oui         | Base de données (testé avec 11.4)      |
| Vault          | 1.7.3    | Recommandé  | Partage de l'économie avec les autres plugins |
| PlaceholderAPI | 2.11+    | Recommandé  | Placeholders (scoreboard, tab, chat…)  |
| LuckPerms      | dernière | Recommandé  | Gestion des permissions                |
| Oraxen         | dernière | Plus tard   | Objets personnalisés, pack de ressources |

## Base de données

Créer une base et un utilisateur dédiés :

```sql
CREATE DATABASE spawnerrush CHARACTER SET utf8mb4;
CREATE USER 'spawnerrush'@'%' IDENTIFIED BY 'mot-de-passe-solide';
GRANT ALL PRIVILEGES ON spawnerrush.* TO 'spawnerrush'@'%';
FLUSH PRIVILEGES;
```

Les tables sont créées automatiquement par les plugins au démarrage.

## Accès Internet au premier démarrage

SR-Core demande à Paper de télécharger ses bibliothèques (HikariCP et le pilote MariaDB) depuis Maven Central au premier lancement. Elles sont ensuite gardées dans le dossier `libraries/` du serveur.
