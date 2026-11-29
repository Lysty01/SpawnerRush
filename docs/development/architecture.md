# Architecture

* **One Gradle module = one plugin = one JAR.** No monolithic plugin.
* `spawnerrush-core` holds shared services; other plugins declare `depend: [SpawnerRush-Core]` when they need them.
* Build: Gradle wrapper, Java 21, Paper 1.21.11 API.
* Storage: MariaDB.
* Integrations: LuckPerms (permissions), Vault (economy), PlaceholderAPI (placeholders), Oraxen (custom items and resource pack).
* Graphic resources live in the `assets/` folder of the repository and come exclusively from the validated art direction.
