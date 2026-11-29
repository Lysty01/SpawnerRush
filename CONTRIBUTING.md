# Contribuer

## Principes
- **Simplicité d'abord.** Ce sont des plugins Minecraft, pas un moteur de jeu.
- **Un plugin indépendant par domaine fonctionnel**, un JAR par plugin. Aucun monolithe.
- **Aucune interface sans maquette validée** fournie par la direction artistique.
- **Langues** : documentation en français, commandes et messages en jeu en anglais.

## Ajouter un plugin
1. Créer `spawnerrush-<nom>/` avec `src/main/java`, `src/main/resources/plugin.yml` et `build.gradle.kts`.
2. Ajouter `include("spawnerrush-<nom>")` dans `settings.gradle.kts`.
3. Dans `plugin.yml` : `version: '${version}'` et `depend: [SpawnerRush-Core]`.
4. Dans `build.gradle.kts` : `compileOnly(project(":spawnerrush-core"))`.
5. Récupérer la base avec `getServer().getServicesManager().load(Database.class)`.
6. Créer la page `docs/plugins/<nom>.md` et la section correspondante du site.

## La documentation est obligatoire
Chaque fonctionnalité documente, en français : commandes, permissions, configuration, mécaniques, économie, et une entrée dans `CHANGELOG.md`. Voir [Règles de documentation](docs/developpement/regles-documentation.md).

Une Pull Request sans sa documentation n'est pas terminée.

## Méthode de travail
- Brancher depuis `main` : `feature/<nom>`, `fix/<nom>`, `docs/<nom>`.
- `./gradlew build` doit passer en local et dans la CI.
- Ouvrir une Pull Request. Le fondateur valide en jeu avant la publication.
