# Contributing

## Principles
- **Simplicity first.** These are Minecraft plugins, not a game engine.
- **One plugin per module, one JAR per plugin.** No monolith.
- **No UI without a validated mockup.** Interfaces come from the art direction only.

## Adding a new plugin
1. Create a folder `spawnerrush-<name>/` with `src/main/java` and `src/main/resources/plugin.yml`.
2. Add `include("spawnerrush-<name>")` to `settings.gradle.kts`.
3. Use `version: '${version}'` in `plugin.yml` (filled in by Gradle).
4. Add `depend: [SpawnerRush-Core]` if it uses shared services.
5. Create its documentation page in `docs/plugins/`; it is then added to the documentation site (`site/`).

## Documentation is mandatory
Every feature must document, in `docs/` (English):
- **Commands** — syntax, description, permission
- **Permissions** — node, default, description
- **Configuration** — every key, type, default value
- **Mechanics** — how it works in game
- **Economy** — prices, rewards, sinks (if any)
- **Changes** — an entry in `CHANGELOG.md`

A pull request without its documentation is not complete.

## Workflow
- Branch from `main`: `feature/<name>`, `fix/<name>`, `docs/<name>`.
- `./gradlew build` must pass locally and in CI.
- Open a pull request; the founder validates in game before release.
