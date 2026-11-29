# Spawner Rush

[![Build](https://github.com/Lysty01/SpawnerRush/actions/workflows/build.yml/badge.svg)](https://github.com/Lysty01/SpawnerRush/actions/workflows/build.yml)

A suite of independent Paper plugins for the **Spawner Rush** Minecraft server.

> Status: **project setup**. No gameplay is implemented yet. See the [ROADMAP](ROADMAP.md).

## Stack

| Component     | Version / role                  |
|---------------|---------------------------------|
| Paper         | 1.21.11                         |
| Java          | 21                              |
| Build         | Gradle (wrapper, Kotlin DSL)    |
| Database      | MariaDB                         |
| Items / pack  | Oraxen                          |
| Permissions   | LuckPerms                       |
| Placeholders  | PlaceholderAPI                  |
| Economy       | Vault                           |

## Architecture

One Gradle module = one plugin = one JAR. There is no monolithic plugin.

```
SpawnerRush/
├── spawnerrush-core/    # Shared foundation (database, config, integrations)
├── assets/              # Graphic resources delivered by the art direction
├── docs/                # Documentation sources (Markdown, English)
├── site/                Private documentation site (generated from docs/)
└── .github/workflows/   # CI: build + tests
```

| Module             | Plugin name        | Purpose                         |
|--------------------|--------------------|---------------------------------|
| `spawnerrush-core` | `SpawnerRush-Core` | Shared services, no gameplay    |

New plugins are added as new modules (see [Contributing](CONTRIBUTING.md)).

## Build

```bash
./gradlew build
```

Each plugin JAR is written to `<module>/build/libs/<module>-<version>.jar`.
CI artifacts are also available on every GitHub Actions run.

## Documentation

- Private documentation site (French): https://claude.ai/artifact/VTtT7UTUkG8c2X4ckJUqNB (access on invitation)
- Markdown sources: [`docs/`](docs/README.md)
- [CHANGELOG](CHANGELOG.md)
- [ROADMAP](ROADMAP.md)
- [Contributing](CONTRIBUTING.md)

## Team

| Role                                         | Owner     |
|----------------------------------------------|-----------|
| Development, integration, tests, GitHub, documentation | Claude |
| Art direction, UI/UX, mockups, graphics      | ChatGPT   |
| Validation and in-game testing               | Founder   |
